package local.crux

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.crux.core.*

val domains = listOf("Infra", "Platform", "Product", "Commerce", "Data")

private val rungs = listOf("guided" to "Guided", "r" to "From memory", "b" to "Build", "m" to "Mock")

/** The next problem to work on: finish what's started first, otherwise the easiest untouched one in focus. */
private fun suggestion(m: AppModel): Pair<Problem, String>? {
    val pool = m.bank.problems.filter { m.domain == null || it.domain == m.domain }
    val started = pool.filter { p -> rungs.any { m.done(p.id, it.first) } && rungs.any { !m.done(p.id, it.first) } }
    val p = started.firstOrNull() ?: pool.filter { p -> rungs.none { m.done(p.id, it.first) } }.minByOrNull { it.level } ?: return null
    return p to rungs.first { !m.done(p.id, it.first) }.second
}

@Composable
fun HomeScreen(m: AppModel) {
    val now = remember { System.currentTimeMillis() }
    val info = remember(m.rev, m.domain) { Triple(m.dueCount(), m.progress.streak(m.day(now)), suggestion(m)) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Crux", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Quiet(if (info.second > 0) "${info.second}-day streak" else "${m.bank.drills.size} cards")
        }
        m.mock?.let { k -> Panel({ m.go(Screen.Mock) }, MaterialTheme.colorScheme.primaryContainer) { Text("Mock in progress", fontWeight = FontWeight.SemiBold); Text(if (k.part < 0) "Ready to start" else m.bank.problemById.getValue(k.problem).title) } }

        Big("Firehose" + if (info.first > 0) " · ${info.first} due" else "") { m.go(Screen.Drills("Firehose")) }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            (listOf<String?>(null) + domains).forEach { d -> FilterChip(m.domain == d, { m.focus(d) }, { Text(d ?: "Everything") }) }
        }
        info.third?.let { (p, step) ->
            Panel({ m.go(Screen.ProblemPage(p.id)) }) {
                Text("Next problem", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(p.title, style = MaterialTheme.typography.titleMedium); Quiet("$step · ${p.domain}, level ${p.level}")
            }
        }
        Head("Train one skill")
        listOf(
            listOf(Screen.Drills("Find the crux", Skill.Crux, timed = true) to "60 seconds each", Screen.Drills("Ask questions", Skill.Clarify) to "Three to spend"),
            listOf(Screen.Drills("Backtrack?", Skill.Backtrack) to "Keep, patch or redo", Screen.Drills("Break it", Skill.Failure) to "What fails, and then?"),
            listOf(Screen.Drills("Tradeoffs", Skill.Tradeoff) to "Which one, and why", Screen.Drills("Bottlenecks", Skill.Bottleneck) to "Real or a decoy?"),
            listOf(Screen.Drills("Napkin math", Skill.Estimate) to "Endless", Screen.Drills("API and data", Skill.Data) to "Calls, records, keys"),
            listOf(Screen.Drills("Concepts", Skill.Concept) to "Signal to fix", Screen.Drills("Weak spots", weak = true) to "Your lowest concepts"),
        ).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(12.dp)) {
                row.forEach { (s, sub) -> Box(Modifier.weight(1f)) { Panel({ m.go(s) }) { Text(s.title, style = MaterialTheme.typography.titleMedium); Quiet(sub) } } }
            }
        }
        Head("Full problems")
        if (m.mock == null) Panel({
            val fresh = m.bank.problems.filter { (m.domain == null || it.domain == m.domain) && !m.done(it.id, "m") }.ifEmpty { m.bank.problems }
            startMock(m, fresh.random())
        }) { Text("Mock interview", style = MaterialTheme.typography.titleMedium); Quiet("A surprise problem, worked on paper. Timer optional.") }
        Panel({ m.go(Screen.Problems) }) { Text("All ${m.bank.problems.size} problems", style = MaterialTheme.typography.titleMedium); Quiet("Guided, from memory, build, mock") }
        Panel({ m.go(Screen.Concepts) }) { Text("Concept library", style = MaterialTheme.typography.titleMedium); Quiet("${m.bank.concepts.size} signals and fixes to look up") }
        Panel({ m.go(Screen.Stats) }) { Text("Progress", style = MaterialTheme.typography.titleMedium); Quiet("Weak spots, confidence, backup") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Answer before seeing options"); Quiet("Harder, and much closer to the real thing") }
            Switch(m.answerFirst, m::toggleAnswerFirst)
        }
    }
}

@Composable
fun ProblemsScreen(m: AppModel) {
    Column {
        Bar("Problems", m::back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            domains.forEach { d ->
                item { Head(d) }
                items(m.bank.problems.filter { it.domain == d }.sortedBy { it.level }, { it.id }) { p ->
                    val done = remember(m.rev) { rungs.filter { m.done(p.id, it.first) }.map { it.second } }
                    Panel({ m.go(Screen.ProblemPage(p.id)) }) {
                        Row { Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Quiet("Level ${p.level}") }
                        if (done.isNotEmpty()) Text("✓ " + done.joinToString(" · "), style = MaterialTheme.typography.labelLarge, color = tones.good)
                    }
                }
            }
        }
    }
}

@Composable
fun ProblemScreen(m: AppModel, p: Problem) {
    Page(p.title, m::back) {
        Text(p.prompt, style = MaterialTheme.typography.titleLarge)
        Quiet("Each step gives you less help than the one before.")
        @Composable
        fun rung(key: String, title: String, sub: String, go: () -> Unit) {
            val done = remember(m.rev) { m.done(p.id, key) }
            Panel(go) { Text((if (done) "✓ " else "") + title, style = MaterialTheme.typography.titleMedium); Quiet(sub) }
        }
        if (p.id in m.bank.walks) {
            Panel({ m.openStages(p.id) }, MaterialTheme.colorScheme.primaryContainer) { Text("Guided in stages (trial)", style = MaterialTheme.typography.titleMedium); Text("A vague goal, your questions, a design, then changes") }
            Panel({ m.go(Screen.Drills("Review", rows = p.id)) }, MaterialTheme.colorScheme.primaryContainer) { Text("Review one decision (trial)", style = MaterialTheme.typography.titleMedium); Text("Short cards that each make sense on their own") }
        }
        rung("guided", "1. Guided", "Walk through every step, choosing from options") { m.openWalk("guided", p.id) }
        rung("r", "2. From memory", "Same steps, but you supply the answers") { m.openWalk("memory", p.id) }
        rung("b", "3. Build", "Draw it in stages, with checkpoints to roll back to") { m.go(Screen.Build(p.id)) }
        rung("m", "4. Mock", "On paper and out loud, then compare with the full design") { startMock(m, p) }
        var ask by remember { mutableStateOf(false) }
        Panel({ if (listOf("guided", "r", "b", "m").any { m.done(p.id, it) }) m.go(Screen.Reference(p.id)) else ask = true }, MaterialTheme.colorScheme.surfaceVariant) {
            Text("Full design (spoiler)", style = MaterialTheme.typography.titleMedium); Quiet("One page: requirements, design, tradeoffs, mid-design questions")
        }
        if (ask) AlertDialog({ ask = false }, title = { Text("Look at the answer?") }, text = { Text("You haven't tried this one yet. A few minutes of your own thinking first makes it stick far better.") },
            confirmButton = { TextButton({ ask = false }) { Text("Try it first") } }, dismissButton = { TextButton({ ask = false; m.go(Screen.Reference(p.id)) }) { Text("Show it") } })
    }
}

@Composable
fun ConceptsScreen(m: AppModel) {
    var q by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val found = remember(q) { m.bank.concepts.filter { c -> q.isBlank() || listOf(c.name, c.signal, c.problem, c.fix).any { it.contains(q.trim(), true) } } }
    Column {
        Bar("Concepts", m::back)
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text("Search, e.g. retry or celebrity") })
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            found.groupBy { it.group }.forEach { (g, cs) ->
                item { Head(g.replaceFirstChar { it.uppercase() }) }
                items(cs, { it.id }) { c ->
                    Panel({ open = if (open == c.id) null else c.id }) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium); Quiet(c.signal)
                        if (open == c.id) listOf("Problem" to c.problem, "Fix" to c.fix, "Cost" to c.cost, "Ask" to c.ask).forEach { (k, v) ->
                            Text(k, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary); Text(v)
                        }
                    }
                }
            }
            if (found.isEmpty()) item { Quiet("No concept matches that.") }
        }
    }
}

@Composable
fun StatsScreen(m: AppModel) {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { u -> if (u != null) msg = if (m.export(u)) "Progress saved." else "Couldn't write that file." }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) msg = m.import(u)?.let { "Added $it answers." } ?: "That file isn't a Crux backup." }
    m.rev
    val p = m.progress
    Page("Progress", m::back) {
        if (p.answers == 0) Quiet("Answer some cards and your weak spots will show up here.")
        else {
            Text("${p.answers} answers over ${p.days.size} day${if (p.days.size == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium)
            if (p.sureCount >= 5) Panel {
                Text("When you're certain, you're right ${100 - p.sureWrong * 100 / p.sureCount}% of the time")
                Quiet(if (p.sureWrong * 100 / p.sureCount > 15) "You trust some wrong ideas. Those cards come back first." else "Your confidence is a good guide.")
            }
            Head("Skills")
            Skill.entries.forEach { s ->
                val v = p.skills[s]
                Row { Text(s.label, Modifier.weight(1f)); Quiet(if (v == null) "Not tried" else "${v.n} answer${if (v.n == 1) "" else "s"}") }
                if (v != null) Meter(v.value)
            }
            Head("Weakest concepts")
            p.concepts.entries.sortedBy { it.value.value }.take(8).forEach { (id, v) -> m.bank.conceptById[id]?.let { Text(it.name); Meter(v.value) } }
            Big("Drill these") { m.go(Screen.Drills("Weak spots", weak = true)) }
        }
        Head("Your data")
        if (m.flagCount > 0) Panel {
            Text("${m.flagCount} flagged card${if (m.flagCount == 1) "" else "s"}"); Quiet("Send these back so the bank can be fixed.")
            Row {
                TextButton({ ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.readFlags().joinToString("\n")), "Share flags")) }) { Text("Share") }
                TextButton({ m.clearFlags() }) { Text("Clear") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ save.launch("crux-progress.txt") }) { Text("Back up") }
            OutlinedButton({ load.launch(arrayOf("*/*")) }) { Text("Restore") }
        }
        msg?.let { Quiet(it) }
        Quiet("Everything stays on this phone. Uninstalling the app deletes it, so back up first.")
    }
}
