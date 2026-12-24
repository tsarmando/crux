package local.crux

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.crux.core.*

@Composable
fun DrillsScreen(m: AppModel, s: Screen.Drills) {
    val feed = remember { Feed(m.pool(s), m.progress, numbers = s.skill == null || s.skill == Skill.Estimate) }
    var n by remember { mutableIntStateOf(1) }
    var d by remember { mutableStateOf(feed.next(System.currentTimeMillis())) }
    var right by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    key(n) {
        DrillPage(m, d, if (total == 0) s.title else "${s.title} · $right of $total", timed = s.timed, onScore = { total++; if (it >= Progress.PASS) right++ }) {
            d = d.then ?: feed.next(System.currentTimeMillis()); n++
        }
    }
}

/** One question: think, commit to an answer and a confidence level, then see why. */
@Composable
fun DrillPage(m: AppModel, d: Drill, title: String, timed: Boolean = false, onScore: (Float) -> Unit = {}, onNext: () -> Unit) {
    val order = remember { d.options.indices.toList().let { if (d.fixedOrder || d.kind == Kind.Recall) it else it.shuffled() } }
    val picked = remember { mutableStateListOf<Int>() }
    var shown by remember { mutableStateOf(false) }
    // Naming the answer yourself is what an interview demands; options only test whether you recognise it.
    val hideable = d.kind == Kind.Single && d.skill in setOf(Skill.Crux, Skill.Failure, Skill.Bottleneck, Skill.Concept)
    var open by remember { mutableStateOf(!hideable || !m.answerFirst) }
    val asking = d.skill == Skill.Clarify
    val budget = d.options.count { it.right }
    var flagging by remember { mutableStateOf(false) }
    val start = remember { System.currentTimeMillis() }

    fun finish(score: Float, sure: Sure) { shown = true; m.record(d.id, d.skill, d.concepts, score, sure); onScore(score) }

    fun tap(i: Int) {
        if (shown) return
        when {
            asking -> if (i !in picked) { picked += i; if (picked.size == budget) finish(Progress.score(d.options, picked.toSet()), Sure.Think) }
            d.kind == Kind.Single -> { picked.clear(); picked += i }
            else -> if (i in picked) picked -= i else picked += i
        }
    }

    Page(title, m::back, actions = { TextButton({ flagging = true }) { Text("Flag") } }, footer = {
        when {
            shown && d.kind != Kind.Recall -> Big(if (d.then != null) "Flip it" else "Next", onClick = onNext)
            shown -> {
                Quiet("How much of that did you say?")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Little" to 0f, "Some" to .5f, "All of it" to 1f).forEach { (t, v) ->
                        FilledTonalButton({ m.record(d.id, d.skill, d.concepts, v); onScore(v); onNext() }, Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(4.dp)) { Text(t) }
                    }
                }
            }
            d.kind == Kind.Recall -> Big("I've said it. Show me") { shown = true }
            !open -> Big("I've said my answer. Show options") { open = true }
            asking -> Quiet("${budget - picked.size} question${if (budget - picked.size == 1) "" else "s"} left. Tap one to ask it.")
            else -> {
                Quiet(if (picked.isEmpty()) "Pick, then say how sure you are." else "How sure are you?")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sure.entries.forEach { c ->
                        FilledTonalButton({ finish(Progress.score(d.options, picked.toSet()), c) }, Modifier.weight(1f).heightIn(min = 48.dp), picked.isNotEmpty(), contentPadding = PaddingValues(4.dp)) { Text(c.label) }
                    }
                }
            }
        }
    }) {
        Row {
            Text(d.skill.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (timed && !shown) { val left = start + 60_000 - now(); Text(if (left > 0) clock(left) else "Time. Commit!", style = MaterialTheme.typography.labelLarge) }
        }
        if (d.context.isNotEmpty()) Text(d.context, style = MaterialTheme.typography.bodyLarge)
        Text(d.question, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (!open) Quiet("Say your answer out loud first. In the interview there won't be a list to choose from.")

        if (d.kind == Kind.Recall) { if (shown) d.options.forEach { Panel { Text(it.text) } } }
        else if (open) order.forEach { i ->
            val o = d.options[i]; val on = i in picked
            val reveal = shown || (asking && on)
            Panel(
                onClick = { tap(i) }, enabled = !shown,
                color = when { reveal && o.right -> tones.goodBg; reveal && on -> tones.badBg; on -> MaterialTheme.colorScheme.primaryContainer; else -> MaterialTheme.colorScheme.surfaceContainerLow },
                border = when { reveal && o.right -> tones.good; reveal && on -> tones.bad; on -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.outlineVariant },
            ) {
                Text((if (reveal && o.right) "✓ " else if (reveal && on) "✗ " else "") + o.text, style = MaterialTheme.typography.bodyLarge)
                if (reveal && shown && o.right && !on && d.kind == Kind.Multi) Text("You missed this one", style = MaterialTheme.typography.labelMedium, color = tones.bad)
                if (reveal && o.why.isNotEmpty()) Quiet(o.why)
            }
        }
        if (shown && d.explain.isNotEmpty()) Panel(color = MaterialTheme.colorScheme.surfaceVariant) { Text(d.explain) }
        if (shown) { Quiet(d.skill.tip); Spacer(Modifier.height(8.dp)) }
    }

    if (flagging) {
        var note by remember { mutableStateOf("") }
        AlertDialog({ flagging = false }, title = { Text("What's wrong with this card?") },
            text = { OutlinedTextField(note, { note = it }, placeholder = { Text("Too easy, unclear, I disagree because...") }) },
            confirmButton = { TextButton({ m.flag(d.id, d.question, note); flagging = false }) { Text("Save") } },
            dismissButton = { TextButton({ flagging = false }) { Text("Cancel") } })
    }
}

private val order = listOf(Skill.Clarify, Skill.Scope, Skill.Estimate, Skill.Crux, Skill.Data, Skill.Bottleneck, Skill.Failure, Skill.Tradeoff, Skill.Backtrack)

/** Walks one problem through the framework, always in the same order, so the order itself becomes a habit. */
@Composable
fun GuidedScreen(m: AppModel, p: Problem) {
    val steps = remember { p.drills.sortedBy { order.indexOf(it.skill) } }
    var i by remember { mutableIntStateOf(0) }
    var flip by remember { mutableStateOf(false) }
    var right by remember { mutableIntStateOf(0) }
    if (i < steps.size) key(i, flip) {
        val d = if (flip) steps[i].then!! else steps[i]
        DrillPage(m, d, "${p.title} · ${i + 1} of ${steps.size}", onScore = { if (it >= Progress.PASS) right++ }) {
            if (!flip && steps[i].then != null) flip = true else { flip = false; i++ }
        }
    } else Page(p.title, m::back, footer = {
        Big("See the full design") { m.go(Screen.Reference(p.id)) }
        OutlinedButton({ m.replace(Screen.Recall(p.id)) }, Modifier.fillMaxWidth()) { Text("Do it from memory") }
        OutlinedButton({ m.replace(Screen.Build(p.id)) }, Modifier.fillMaxWidth()) { Text("Build the design") }
    }) {
        Text("$right of ${steps.size + steps.count { it.then != null }} right", style = MaterialTheme.typography.headlineMedium)
        Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text("What to carry to other problems", style = MaterialTheme.typography.labelLarge); Text(p.takeaway) }
        Quiet("Picking from a list is the easy part. Doing it from memory, preferably tomorrow, is what makes it stick.")
    }
}

private class Step(val key: String, val skill: Skill, val ask: String, val items: List<Item>)

@Composable
fun RecallScreen(m: AppModel, p: Problem) {
    fun List<Opt>.keep() = filter { it.right }.map { Item(it.text, it.why) }
    val steps = remember {
        listOf(
            Step("ask", Skill.Clarify, "What would you ask, and how would each answer change your design?", p.asks.keep()),
            Step("scope", Skill.Scope, "What must it do? Which qualities drive the design? What do you cut?", p.functional.keep() + p.quality.keep() + p.functional.filter { !it.right }.map { Item("Cut: ${it.text}", it.why) }),
            Step("crux", Skill.Crux, "What makes this one hard?", listOf(p.crux)),
            Step("data", Skill.Data, "What are the main API calls? Which records do you store, and under what key?", p.data.map { Item(it, "") }),
            Step("bn", Skill.Bottleneck, "Where does it saturate first, and what do you do about it?", p.bottlenecks.keep()),
        ) + p.drills.filter { it.skill == Skill.Failure }.mapIndexed { n, d -> Step("brk$n", Skill.Failure, d.question, listOf(Item(d.options.first { it.right }.text, d.explain))) }
    }
    var i by remember { mutableIntStateOf(0) }
    if (i >= steps.size) {
        Page(p.title, m::back, footer = {
            Big("Compare with the full design") { m.go(Screen.Reference(p.id)) }
            OutlinedButton({ m.replace(Screen.Build(p.id)) }, Modifier.fillMaxWidth()) { Text("Build the design") }
        }) {
            Text("Done from memory", style = MaterialTheme.typography.headlineMedium)
            Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text(p.takeaway) }
        }
        return
    }
    key(i) {
        val s = steps[i]
        var text by remember { mutableStateOf("") }
        var shown by remember { mutableStateOf(false) }
        val got = remember { mutableStateListOf<Int>() }
        Page("${p.title} · ${i + 1} of ${steps.size}", m::back, footer = {
            if (!shown) Big("Compare") { shown = true }
            else Big("Covered ${got.size} of ${s.items.size}. Next") {
                m.record("r:${p.id}:${s.key}", s.skill, p.concepts.take(3), got.size.toFloat() / s.items.size); i++
            }
        }) {
            Text(s.skill.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(p.prompt)
            Text(s.ask, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 4, readOnly = shown, placeholder = { Text("Say it out loud, or type notes here") })
            if (shown) {
                Quiet("Tick what you actually covered. Be strict: half a thought doesn't count.")
                s.items.forEachIndexed { n, it -> CheckRow(it.text, it.why, n in got) { if (n in got) got -= n else got += n } }
            }
        }
    }
}
