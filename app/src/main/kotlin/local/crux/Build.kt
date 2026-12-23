package local.crux

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import local.crux.core.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val W = 86f
private const val H = 44f

/** Rows from top to bottom, so new boxes land roughly where they belong. */
private fun row(p: Part) = when (p) {
    Part.Client -> 0; Part.Cdn, Part.Gateway -> 1; Part.Service, Part.Socket -> 2
    Part.Queue, Part.Cache, Part.Coord, Part.Scheduler -> 3; Part.Worker, Part.Stream -> 4; else -> 5
}

private fun place(d: Design, p: Part, w: Float, h: Float): Offset {
    val cols = maxOf(1, (w / (W + 8)).toInt()); val dy = (h - H - 8) / 5
    fun free(x: Float, y: Float) = d.nodes.none { abs(it.x - x) < W && abs(it.y - y) < H }
    val rows = (0..5).sortedBy { abs(it - row(p)) }
    for (r in rows) for (c in (0 until cols).sortedBy { abs(it - (cols - 1) / 2f) }) {
        val x = 4 + c * (W + 8) + (w - cols * (W + 8)) / 2; val y = 4 + r * dy
        if (free(x, y)) return Offset(x, y)
    }
    return Offset(w / 2, h / 2)
}

/** The design canvas. It grows in stages, and every stage you pass is a checkpoint you can return to. */
@Composable
fun BuildScreen(m: AppModel, p: Problem) {
    var d by remember { mutableStateOf(m.loadDesign(p.id) ?: Design()) }
    // Stage n is open once checkpoint n-1 exists.
    var passed by remember { mutableIntStateOf((0..p.stages.lastIndex).takeWhile { m.loadDesign(p.id, it) != null }.size) }
    val undo = remember { mutableStateListOf<Design>() }
    var sel by remember { mutableStateOf<Int?>(null) }
    var report by remember { mutableStateOf<List<String>?>(null) }
    var peeked by remember { mutableStateOf(false) }
    var kill by remember { mutableStateOf<Int?>(null) }
    var rollback by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(Offset(360f, 400f)) }
    val done = passed >= p.stages.size
    val stage = p.stages[min(passed, p.stages.lastIndex)]

    fun change(n: Design) { undo += d; if (undo.size > 50) undo.removeAt(0); d = n; m.saveDesign(p.id, n) }
    fun advance(score: Float) {
        m.record("b:${p.id}:$passed", Skill.Build, p.concepts.take(2), score)
        m.saveDesign(p.id, d, passed); passed++; report = null; peeked = false; sel = null
    }

    Column(Modifier.fillMaxSize()) {
        Bar(p.title, m::back) {
            TextButton({ if (undo.isNotEmpty()) { d = undo.removeAt(undo.lastIndex); m.saveDesign(p.id, d); sel = null } }, enabled = undo.isNotEmpty()) { Text("Undo") }
            TextButton({ rollback = true }) { Text("Roll back") }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(if (done) "All stages done. Tap a box and kill it to test your design." else "Stage ${passed + 1} of ${p.stages.size}: ${stage.goal}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val tip = when {
                done -> null
                Review.tooDeep(d, passed, stage) -> "You have ${d.nodes.size} boxes and the simple version doesn't work yet. Stop adding and trace one request from start to end."
                d.nodes.isEmpty() -> "Tap a part below to add it. Tap a box, then another, to draw an arrow. An arrow means 'calls' or 'sends to'. Drag to move."
                else -> null
            }
            tip?.let { Quiet(it) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(14.dp)).pointerInput(Unit) { detectTapGestures { sel = null } }) {
            val w = maxWidth.value; val h = maxHeight.value; val px = LocalDensity.current.density
            val line = MaterialTheme.colorScheme.outline; val hot = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                d.edges.forEach { e ->
                    val a = d.nodes.firstOrNull { it.id == e.from } ?: return@forEach; val b = d.nodes.firstOrNull { it.id == e.to } ?: return@forEach
                    // Opposite arrows are shifted apart so both stay visible.
                    val twoWay = Edge(e.to, e.from) in d.edges
                    var s = Offset((a.x + W / 2) * px, (a.y + H / 2) * px); var t = Offset((b.x + W / 2) * px, (b.y + H / 2) * px)
                    val ang = atan2(t.y - s.y, t.x - s.x)
                    if (twoWay) { val o = Offset(-sin(ang), cos(ang)) * (7 * px); s += o; t += o }
                    // Stop at the border of the target box.
                    val dx = abs(cos(ang)); val dy = abs(sin(ang))
                    val cut = min(if (dx > .001f) W / 2 / dx else 1e6f, if (dy > .001f) H / 2 / dy else 1e6f) * px
                    t -= Offset(cos(ang), sin(ang)) * cut
                    val c = if (sel == e.from || sel == e.to) hot else line
                    drawLine(c, s, t, 2 * px)
                    val q = 9 * px
                    drawPath(Path().apply { moveTo(t.x, t.y); lineTo(t.x - q * cos(ang - .45f), t.y - q * sin(ang - .45f)); lineTo(t.x - q * cos(ang + .45f), t.y - q * sin(ang + .45f)); close() }, c)
                }
            }
            d.nodes.forEach { n ->
                key(n.id) {
                    val on = sel == n.id
                    Box(
                        Modifier.offset { IntOffset((n.x * px).roundToInt(), (n.y * px).roundToInt()) }.size(W.dp, H.dp)
                            .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                            .border(if (on) 2.dp else 1.dp, if (on) hot else line, RoundedCornerShape(10.dp))
                            .pointerInput(n.id) { detectTapGestures { val s = sel; if (s == null) sel = n.id else if (s == n.id) sel = null else { change(d.toggle(s, n.id)); sel = null } } }
                            .pointerInput(n.id) {
                                detectDragGestures(onDragStart = { undo += d }, onDragEnd = { m.saveDesign(p.id, d) }) { c, by ->
                                    c.consume()
                                    d = d.edit(n.id) { it.copy(x = (it.x + by.x / px).coerceIn(0f, maxOf(0f, w - W)), y = (it.y + by.y / px).coerceIn(0f, maxOf(0f, h - H))) }
                                }
                            },
                        Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(n.part.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
                            val marks = listOfNotNull("copies".takeIf { n.copies }, "shards".takeIf { n.shards })
                            if (marks.isNotEmpty()) Text(marks.joinToString(" + "), style = MaterialTheme.typography.labelSmall, color = hot, maxLines = 1)
                        }
                    }
                }
            }
            LaunchedEffect(w, h) {
                // A drawing made on a taller screen, or before the keyboard closed, must stay reachable.
                if (d.nodes.any { it.x > w - W || it.y > h - H }) d = d.copy(nodes = d.nodes.map { it.copy(x = it.x.coerceIn(0f, maxOf(0f, w - W)), y = it.y.coerceIn(0f, maxOf(0f, h - H))) })
            }
            SideEffect { size = Offset(w, h) }
        }
        Column(Modifier.height(92.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.Center) {
            val n = d.nodes.firstOrNull { it.id == sel }
            if (n != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(n.copies, { change(d.edit(n.id) { it.copy(copies = !it.copies) }) }, { Text("Copies") })
                FilterChip(n.shards, { change(d.edit(n.id) { it.copy(shards = !it.shards) }) }, { Text("Shards") })
                AssistChip({ kill = n.id }, { Text("Kill it") })
                AssistChip({ change(d.remove(n.id)); sel = null }, { Text("Delete") })
            } else Part.entries.chunked(8).forEach { half ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    half.forEach { part -> AssistChip({ val at = place(d, part, size.x, size.y); change(d.add(part, at.x, at.y)) }, { Text(part.label) }, Modifier.height(44.dp)) }
                }
            }
        }
        if (sel != null) Quiet("Tap another box to connect or disconnect it.", Modifier.padding(horizontal = 16.dp))
        if (!done) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Big("Check this stage", d.nodes.isNotEmpty()) {
                val smells = Review.smells(d); val miss = Review.unmet(d, stage)
                report = smells + when {
                    miss.isEmpty() -> emptyList()
                    peeked -> miss.map { "I can't trace this path: ${it.label}" }
                    else -> listOf("${stage.needs.size - miss.size} of ${stage.needs.size} paths I'd expect are there. Trace a request out loud and find what's missing.", "Hint: ${stage.hint}")
                }
                if (miss.isEmpty() && smells.isEmpty()) advance(if (peeked) .6f else 1f)
            }
        }
    }

    report?.let { r ->
        val miss = Review.unmet(d, stage).isNotEmpty()
        AlertDialog({ report = null }, title = { Text(if (miss) "Not there yet" else "It works, but...") },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) { r.forEach { Text(it) } } },
            confirmButton = { TextButton({ report = null }) { Text("Keep working") } },
            dismissButton = {
                if (miss && !peeked) TextButton({ peeked = true; report = null }) { Text("Show paths next time") }
                else TextButton({ advance(if (miss) .3f else .8f) }) { Text("I can defend it") }
            })
    }
    kill?.let { id ->
        val node = d.nodes.firstOrNull { it.id == id }
        if (node != null) {
            val lost = Review.kill(d, id, p.stages.take(passed + 1))
            AlertDialog({ kill = null }, title = { Text("${node.part.label} just died") }, text = {
                Text(when {
                    node.copies -> "It has copies, so another one takes over. How long does that take, and what happens to requests in progress?"
                    lost.isEmpty() -> "No required path breaks. Is this box needed at all, or does something else cover for it?"
                    else -> "These stop working:\n\n" + lost.joinToString("\n") { "• " + it.label } + "\n\nWhat does the user see? Would you add copies, or fall back to something simpler?"
                })
            }, confirmButton = { TextButton({ kill = null }) { Text("OK") } })
        }
    }
    if (rollback) AlertDialog({ rollback = false }, title = { Text("Roll back to") }, text = {
        Column {
            Quiet("Going back early is cheap. Say out loud which decision you're undoing, and why.")
            (passed - 1 downTo 0).forEach { n ->
                TextButton({ m.loadDesign(p.id, n)?.let { change(it) }; for (k in n + 1..p.stages.lastIndex) m.dropCheckpoint(p.id, k); passed = n + 1; sel = null; rollback = false }) { Text("After stage ${n + 1}: ${p.stages[n].goal}") }
            }
            TextButton({ m.clearDesign(p.id); undo += d; d = Design(); passed = 0; sel = null; rollback = false }) { Text("Empty canvas") }
        }
    }, confirmButton = { TextButton({ rollback = false }) { Text("Cancel") } })
}
