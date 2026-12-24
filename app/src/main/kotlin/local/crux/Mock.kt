package local.crux

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.crux.core.*

private class MockPart(val name: String, val minutes: Int, val todo: List<String>)

/** The same four parts as the one-pager, so your paper can be compared with it section by section. */
private val parts = listOf(
    MockPart("Requirements", 10, listOf("Ask what would change the design. Make up a sensible answer and move on.", "Write down what it has to do, and what you're cutting.", "Split the rest into hard and soft requirements.", "Work out the one number that matters most.")),
    MockPart("Design", 20, listOf("Name the crux in one sentence.", "Draw the smallest version that works from end to end.", "Trace one request through it. Then list the API, the records and their keys.", "Only now go deep, and only on the crux.")),
    MockPart("Tradeoffs", 8, listOf("For your three biggest decisions, name what you rejected and why.", "Say what your design gives up.", "Find what saturates first, and what happens when each box dies.")),
    MockPart("Mid-design questions", 7, emptyList()),
)

/** Facts that make sense whatever you drew, then things going wrong. */
private fun questions(p: Problem) = p.drills.filter { it.skill == Skill.Backtrack && !it.options.last().right } + p.drills.filter { it.skill == Skill.Failure }

fun startMock(m: AppModel, p: Problem) {
    val t = System.currentTimeMillis()
    // Part -1 is the start screen, so the clock doesn't run until you're ready.
    m.updateMock(MockState(p.id, -1, true, t)); m.go(Screen.Mock)
}

@Composable
fun MockScreen(m: AppModel) {
    val s = m.mock ?: return
    val p = m.bank.problemById.getValue(s.problem)
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(Unit) { window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    var peek by remember { mutableStateOf(false) }
    var quit by remember { mutableStateOf(false) }
    fun go(part: Int) = m.updateMock(s.copy(part = part))
    // One step back: the previous question, then the previous part. Before the first part, leave and keep the mock.
    val back: () -> Unit = {
        when {
            s.part == parts.lastIndex && s.question > 0 -> m.updateMock(s.copy(question = s.question - 1))
            s.part > 0 -> go(s.part - 1)
            s.part < 0 -> { m.updateMock(null); m.back() }
            else -> m.back()
        }
    }
    BackHandler { back() }

    if (s.part < 0) Page("Mock interview", back, footer = { Big("Start") { m.updateMock(s.copy(part = 0, started = System.currentTimeMillis())) } }) {
        Text("Get some paper, and talk out loud as you work.", style = MaterialTheme.typography.titleLarge)
        parts.forEachIndexed { i, x -> Row { Text("${i + 1}. ${x.name}", Modifier.weight(1f)); if (s.timed) Quiet("${x.minutes} min") } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Use a timer"); Quiet("45 minutes in total") }
            Switch(s.timed, { m.updateMock(s.copy(timed = it)) })
        }
        Quiet("You'll see the problem when you start. The full design is there to compare with at the end.")
    } else {
        val part = parts[s.part]; val now = now(); 
        // Parts share one schedule, so going back never resets a clock, and finishing early gives the time to the next part.
        val left = s.started + parts.take(s.part + 1).sumOf { it.minutes } * 60_000 - now; val total = s.started + 45 * 60_000 - now
        val qs = remember(p) { questions(p) }; val last = s.part == parts.lastIndex
        var shown by remember(s.part, s.question) { mutableStateOf(false) }
        Page(if (s.timed) "Mock · ${clock(total)} left" else "Mock", back, actions = { TextButton({ peek = true }) { Text("Spoiler") }; TextButton({ quit = true }) { Text("Leave") } }, footer = {
            when {
                !last -> Big("Next: ${parts[s.part + 1].name.lowercase()}") { go(s.part + 1) }
                !shown -> Big("I've answered. Show me") { shown = true }
                s.question < qs.lastIndex -> Big("Next question") { m.updateMock(s.copy(question = s.question + 1)) }
                else -> Big("Compare with the full design") { m.finishMock(s) }
            }
        }) {
            Text(p.prompt, style = MaterialTheme.typography.titleMedium)
            Row {
                Text("${s.part + 1}. ${part.name}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                if (s.timed) Text(clock(left), style = MaterialTheme.typography.titleLarge, color = if (left < 0) tones.bad else MaterialTheme.colorScheme.onBackground)
            }
            if (s.timed && left < 0 && !last) Text("Time's up for this part. Move on with what you have.", color = tones.bad)
            part.todo.forEach { Row { Text("•", Modifier.width(16.dp)); Text(it, style = MaterialTheme.typography.bodyLarge) } }
            if (last) {
                val d = qs[s.question]; val pivot = d.skill == Skill.Backtrack
                Quiet("Question ${s.question + 1} of ${qs.size}")
                Text(if (pivot) fact(d) else d.question, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                if (pivot) Quiet("Keep going, patch one component, or backtrack? Say why.")
                if (shown) Panel(color = tones.goodBg) { Text(if (pivot) verdict(d) else d.options.first { it.right }.text, fontWeight = FontWeight.SemiBold); Text(d.explain) }
            }
        }
    }
    if (peek) AlertDialog({ peek = false }, title = { Text("See the full design?") }, text = { Text("It shows the answer to every part. Your mock stays open.") },
        confirmButton = { TextButton({ peek = false }) { Text("Not yet") } }, dismissButton = { TextButton({ peek = false; m.go(Screen.Reference(p.id)) }) { Text("Show it") } })
    if (quit) AlertDialog({ quit = false }, title = { Text("Leave this mock?") },
        text = { Text(if (s.timed) "You can come back to it from the home page. The clock keeps running." else "You can come back to it from the home page.") },
        confirmButton = { TextButton({ quit = false; m.back() }) { Text("Leave") } }, dismissButton = { TextButton({ m.updateMock(null); m.back() }) { Text("Delete it") } })
}
