package local.crux

import android.app.Activity
import android.content.Intent
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.crux.core.*

private class Phase(val name: String, val minutes: Int, val goal: String, val gate: String)

private val phases = listOf(
    Phase("Questions", 5, "Ask only what changes the design. Say what you'd do for each answer.", "Can you say in one sentence what you're building, and for how many people?"),
    Phase("Scope and numbers", 5, "List what's in and what you're cutting. Estimate the one number that matters most.", "Which single number rules a design in or out?"),
    Phase("Skeleton", 10, "Draw the smallest design that works from end to end, on paper. API, data, boxes. No details yet.", "Does every requirement have a path through your drawing? Name the assumption that would hurt most if it were wrong."),
    Phase("Deep dive", 15, "Name the crux, and go deep there. Give two options and what each one costs.", "Did you go deep on the hard part, or on the part you know best?"),
    Phase("Stress it", 7, "Ten times the traffic. A dead node. A slow dependency. What breaks first?", "What would wake you up at night?"),
    Phase("Wrap up", 3, "Summarize: the crux, the main tradeoff, and what you'd do next.", "Stop here, even in mid-sentence. The interviewer would."),
)

/** Only facts that make sense whatever you drew. The others describe a specific design you may not have made. */
private fun pivots(p: Problem) = p.drills.filter { it.skill == Skill.Backtrack && !it.options.last().right }

fun startMock(m: AppModel, p: Problem) {
    val t = System.currentTimeMillis()
    m.updateMock(MockState(p.id, 0, t, t, List(phases.size) { "" }, pivots(p).indices.random(), null)); m.go(Screen.Mock)
}

@Composable
fun MockScreen(m: AppModel) {
    val s = m.mock ?: return
    val p = m.bank.problemById.getValue(s.problem)
    val window = (LocalContext.current as? Activity)?.window
    DisposableEffect(Unit) { window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } }
    if (s.phase >= phases.size) { Review(m, s, p); return }

    val ph = phases[s.phase]; val now = now()
    val left = s.phaseStarted + ph.minutes * 60_000 - now
    val total = s.started + phases.sumOf { it.minutes } * 60_000 - now
    var gate by remember { mutableStateOf(false) }
    var quit by remember { mutableStateOf(false) }
    Page("Mock · ${clock(total)} left", m::back, actions = { TextButton({ quit = true }) { Text("End") } }, footer = { Big(if (s.phase == phases.lastIndex) "Finish" else "Move on") { gate = true } }) {
        Text(p.prompt, style = MaterialTheme.typography.titleMedium)
        Row { Text("${s.phase + 1}. ${ph.name}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(clock(left), style = MaterialTheme.typography.titleLarge, color = if (left < 0) tones.bad else MaterialTheme.colorScheme.onBackground) }
        Quiet(ph.goal)
        if (left < 0) Text("You're over time on this part. Move on with what you have. Going too deep here is what costs you the rest.", color = tones.bad)

        // Midway through the deep dive, the interviewer changes something.
        if (s.phase == 3 && now - s.phaseStarted > 5 * 60_000) {
            val d = pivots(p)[s.pivot]
            Panel(color = MaterialTheme.colorScheme.primaryContainer) {
                Text("The interviewer cuts in", style = MaterialTheme.typography.labelLarge); Text(d.question.removePrefix("You're mid-design. "))
                d.options.forEachIndexed { i, o -> Row { RadioButton(s.pivotAnswer == i, { m.updateMock(s.copy(pivotAnswer = i)) }); Text(o.text, Modifier.padding(top = 12.dp)) } }
            }
        }
        var text by remember(s.phase) { mutableStateOf(s.notes[s.phase]) }
        OutlinedTextField(text, { text = it; m.updateMock(m.mock!!.copy(notes = s.notes.toMutableList().also { l -> l[s.phase] = it })) }, Modifier.fillMaxWidth(), minLines = 7, placeholder = { Text("Talk out loud. Keep short notes here.") })
    }
    if (gate) AlertDialog({ gate = false }, title = { Text("Before you move on") }, text = { Text(ph.gate) },
        confirmButton = { TextButton({ gate = false; m.updateMock(m.mock!!.copy(phase = s.phase + 1, phaseStarted = System.currentTimeMillis())) }) { Text("Move on") } },
        dismissButton = { TextButton({ gate = false }) { Text("Not yet") } })
    if (quit) AlertDialog({ quit = false }, title = { Text("End this mock?") }, text = { Text("Your notes will be deleted, and it won't be scored.") },
        confirmButton = { TextButton({ m.updateMock(null); m.back() }) { Text("End it") } }, dismissButton = { TextButton({ quit = false }) { Text("Keep going") } })
}

@Composable
private fun Review(m: AppModel, s: MockState, p: Problem) {
    fun List<Opt>.keep() = filter { it.right }.map { Item(it.text, it.why) }
    val parts = remember {
        listOf(Skill.Clarify to p.asks.keep(), Skill.Scope to p.functional.keep() + p.quality.keep(), Skill.Crux to listOf(p.crux), Skill.Data to p.data.map { Item(it, "") }, Skill.Bottleneck to p.bottlenecks.keep(),
            Skill.Failure to p.drills.filter { it.skill == Skill.Failure }.map { d -> Item(d.question + " " + d.options.first { it.right }.text, d.explain) },
            Skill.Build to p.stages.map { Item(it.goal, it.needs.joinToString("\n") { n -> n.label }) })
    }
    val got = remember { mutableStateListOf<String>() }
    val pivot = pivots(p)[s.pivot]; val ctx = LocalContext.current
    Page("Review: ${p.title}", m::back, footer = {
        Big("Save the result") {
            parts.forEach { (k, items) -> m.record("m:${p.id}:$k", k, p.concepts.take(3), items.indices.count { "$k$it" in got }.toFloat() / items.size) }
            s.pivotAnswer?.let { m.record(pivot.id, pivot.skill, pivot.concepts, if (pivot.options[it].right) 1f else 0f) }
            m.updateMock(null); m.replace(Screen.Stats)
        }
    }) {
        val took = (s.phaseStarted - s.started) / 60_000
        Text("You used $took of 45 minutes", style = MaterialTheme.typography.titleMedium)
        Quiet("Tick only what you said during the mock. You don't need all of it: a strong interview covers the crux and most of the questions.")
        parts.forEach { (k, items) -> Head(k.label); items.forEachIndexed { i, it -> val id = "$k$i"; CheckRow(it.text, it.why, id in got) { if (id in got) got -= id else got += id } } }
        Head("The interruption"); Panel { Text(pivot.question.removePrefix("You're mid-design. ")); s.pivotAnswer?.let { a -> Quiet("You chose: ${pivot.options[a].text}") }; Text(pivot.options.first { it.right }.text, fontWeight = FontWeight.SemiBold); Quiet(pivot.explain) }
        if (s.notes.any { it.isNotBlank() }) { Head("Your notes"); s.notes.forEachIndexed { i, n -> if (n.isNotBlank()) Panel { Text(phases[i].name, fontWeight = FontWeight.SemiBold); Text(n) } } }
        OutlinedButton({
            val text = "Act as a strict system design interviewer. This is my 45-minute mock. Tell me where my reasoning is weak and what I missed, then ask three follow-up questions I'd struggle with. Don't be polite.\n\nProblem: ${p.prompt}\n\n" +
                s.notes.mapIndexed { i, n -> "${phases[i].name}:\n${n.ifBlank { "(no notes)" }}" }.joinToString("\n\n")
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share for feedback"))
        }, Modifier.fillMaxWidth()) { Text("Share notes for outside feedback") }
        Head("Carry to other problems"); Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text(p.takeaway) }
    }
}
