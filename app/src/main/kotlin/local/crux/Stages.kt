package local.crux

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import local.crux.core.*

private const val NONE = "none"
private val names = listOf("Goal", "Ask", "Decide", "Change")

/** Your place and your answers in one staged walkthrough. It lives in the model, so looking at another screen doesn't lose it. */
class StagesState(val w: Walkthrough) {
    var i by mutableIntStateOf(0)
    var opened by mutableStateOf(false)
    /** Facts you asked for in time, facts you asked for in the middle of a decision, and facts the interviewer had to bring up. */
    val asked = mutableStateListOf<String>()
    val later = mutableStateListOf<String>()
    var asking by mutableStateOf(false)
    val questions = w.facts.shuffled()
    val decisions = w.decisions.map { DecisionState(it) }
    val changes = w.pickChanges(kotlin.random.Random.Default).map { ChangeState(it) }
    var askSaved = false

    val known get() = asked + later
    val end get() = 2 + decisions.size + 1 + changes.size
}

class DecisionState(val d: Decision) {
    /** The fact you say settles it, or [NONE]. */
    var note by mutableStateOf<String?>(null)
    var assuming by mutableStateOf(false)
    var said by mutableStateOf(false)
    /** You never asked for the fact, so the interviewer brought it up after you'd decided. */
    var told by mutableStateOf(false)
    val tried = mutableStateListOf<Int>()
    val order = d.choices.indices.shuffled()
    val done get() = tried.any { d.choices[it].right }
    val firstTry get() = tried.firstOrNull()?.let { d.choices[it].right } == true
}

class ChangeState(val c: Change) {
    val picked = mutableStateListOf<String>()
    var shown by mutableStateOf(false)
}

/** Which of the four stages you're in. */
@Composable
private fun StageBar(now: Int) = Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Stage ${now + 1} of 4: ${names[now]}" }, Arrangement.spacedBy(6.dp)) {
    names.forEachIndexed { i, t ->
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            Text(t, style = MaterialTheme.typography.labelMedium, color = if (i == now) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Says(text: String) = Panel(color = MaterialTheme.colorScheme.surfaceVariant) {
    Text("Interviewer", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("“$text”", style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

@Composable
private fun Lines(items: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { items.forEach { Row { Text("•", Modifier.width(16.dp)); Text(it) } } }

/** A design conversation in four stages. Each stage only has what the one before it produced. */
@Composable
fun StagesScreen(m: AppModel, p: Problem) {
    val s = m.stages(p.id); val w = s.w
    val back: () -> Unit = { if (s.asking) s.asking = false else if (s.i > 0) s.i -= 1 else m.back() }
    BackHandler { back() }
    val change = s.i - 3 - s.decisions.size
    key(s.i, s.asking) {
        when {
            s.i == 0 -> Goal(m, p, s, back)
            s.i == 1 || s.asking -> Ask(m, p, s, back)
            s.i < 2 + s.decisions.size -> Decide(m, p, s, s.decisions[s.i - 2], back)
            s.i == 2 + s.decisions.size -> Step(m, p, back, 2, { Big("Next") { s.i++ } }) {
                Title("Your design")
                Drawing(m.bank.pages.getValue(p.id))
                Head("What you decided"); Lines(w.decisions.map { it.built })
            }
            change < s.changes.size -> Changed(m, p, s, s.changes[change], back)
            else -> Page(p.title, back, actions = { TextButton(m::back) { Text("Leave") } }, footer = {
                Big("Review one decision") { m.go(Screen.Drills("Review", rows = p.id)) }
                OutlinedButton({ m.go(Screen.Reference(p.id)) }, Modifier.fillMaxWidth()) { Text("See the full design") }
                OutlinedButton({ m.back(); m.openMemory(p.id) }, Modifier.fillMaxWidth()) { Text("Do it from memory") }
            }) {
                Title("How it went")
                Lines(listOf(
                    "You asked ${w.useful.count { it.id in s.asked }} of the ${w.useful.size} questions that mattered before you started designing.",
                    "${s.decisions.count { it.firstTry }} of ${s.decisions.size} decisions were right the first time.",
                    "You judged ${s.changes.count { w.changeScore(it.c, it.picked.toSet()) == 1f }} of ${s.changes.size} changes right.",
                ))
            }
        }
    }
}

@Composable
private fun Step(m: AppModel, p: Problem, back: () -> Unit, stage: Int, footer: @Composable ColumnScope.() -> Unit, body: @Composable ColumnScope.() -> Unit) =
    Page(p.title, back, actions = { TextButton(m::back) { Text("Leave") } }, footer = footer) { StageBar(stage); body() }

@Composable
private fun Goal(m: AppModel, p: Problem, s: StagesState, back: () -> Unit) = Step(m, p, back, 0, {
    if (s.opened) Big("Ask the interviewer") { s.i++ } else Big("I've said mine") { s.opened = true }
}) {
    Says(s.w.goal)
    Title("What can't you tell yet?")
    if (!s.opened) Quiet("Say out loud what you'd have to settle before you could draw this.")
    else { Head("Still open"); Lines(s.w.decisions.map { it.open }) }
}

@Composable
private fun Ask(m: AppModel, p: Problem, s: StagesState, back: () -> Unit) {
    val left = s.w.time - s.asked.size
    val late = s.asking || s.askSaved
    Step(m, p, back, if (s.asking) 2 else 1, {
        // Asking late is allowed: noticing that you need to is the point.
        if (s.asking) Big("Back to the decision") { s.asking = false; s.decisions[s.i - 2].note = null }
        else {
            Quiet(when { late -> "You can still ask."; left <= 0 -> "No time for more questions."; s.asked.isEmpty() -> "You have time for ${s.w.time} questions."; else -> "Time for $left more. You can also stop here." })
            Big("Start designing", s.asked.isNotEmpty()) {
                if (!s.askSaved) { s.askSaved = true; m.record("s:${p.id}:ask", Skill.Clarify, p.concepts.take(2), s.w.askScore(s.asked)) }
                s.i++
            }
        }
    }) {
        Title("What do you ask?")
        // Kept short, so that what's open and what you can ask fit on one screen.
        Quiet(if (s.asking) "You need to settle: ${s.decisions[s.i - 2].d.open.lower()}" else "Still open: " + s.w.decisions.joinToString(" ") { it.open }.lower())
        s.questions.forEach { f ->
            val got = f.id in s.known
            Panel({ if (late) s.later += f.id else s.asked += f.id }, enabled = !got && (late || left > 0)) {
                Text(f.ask, color = if (got || late || left > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                if (got) Text("“${f.reply}”", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Decide(m: AppModel, p: Problem, s: StagesState, t: DecisionState, back: () -> Unit) {
    val d = t.d; val w = s.w; val note = t.note
    val ready = note != null && (note != NONE || t.assuming)
    val hidden = !t.said && m.answerFirst && t.tried.isEmpty()

    fun choose(i: Int) {
        if (t.done || i in t.tried) return
        if (t.tried.isEmpty()) {
            m.record("s:${p.id}:${d.id}", Skill.Tradeoff, d.concepts, (if (note in d.by) .5f else 0f) + (if (d.choices[i].right) .5f else 0f))
            if (d.by.none { it in s.known }) { t.told = true; s.later += d.by.first() }
        }
        t.tried += i
    }

    Step(m, p, back, 2, {
        when {
            t.done -> Big("Next") { s.i++ }
            note == NONE && !t.assuming -> {
                Big("Ask a question") { s.asking = true }
                OutlinedButton({ t.assuming = true }, Modifier.fillMaxWidth()) { Text("Make an assumption") }
            }
            ready && hidden -> Big("I've said it. Show options") { t.said = true }
        }
    }) {
        Title(d.open)
        if (note == null) {
            Quiet("Which of your notes settles this?")
            s.known.forEach { id -> Panel({ t.note = id }) { Text(w.fact(id).note) } }
            Panel({ t.note = NONE }) { Text("None of these") }
            return@Step
        }
        val settles = w.fact(d.by.firstOrNull { it in s.known } ?: d.by.first())
        when {
            t.tried.isEmpty() -> Panel({ t.note = null; t.assuming = false; t.said = false }, MaterialTheme.colorScheme.primaryContainer) {
                Text(if (note == NONE) "None of your notes settles this" else w.fact(note).note); Quiet("Tap to change")
            }
            note in d.by -> Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text(w.fact(note).note) }
            t.told -> Says("By the way, ${settles.note.lower()}.")
            else -> Panel(color = MaterialTheme.colorScheme.primaryContainer) { Quiet("What settles it"); Text(settles.note) }
        }
        if (!ready) return@Step
        if (hidden) Quiet(if (t.assuming) "Say what you're assuming, and what you'd build." else "Say what you'd build.")
        else {
            Quiet(if (t.tried.isEmpty() || t.done) "What do you build?" else "What else could you build?")
            t.order.forEach { i ->
                val c = d.choices[i]; val on = i in t.tried
                Panel({ choose(i) }, enabled = !on && !t.done,
                    color = when { !on -> MaterialTheme.colorScheme.surfaceContainerLow; c.right -> tones.goodBg; else -> tones.badBg },
                    border = when { !on -> MaterialTheme.colorScheme.outlineVariant; c.right -> tones.good; else -> tones.bad }) {
                    Text(c.text, fontWeight = if (on) FontWeight.SemiBold else null, color = if (t.done && !on) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    if (on) Text(c.outcome)
                }
            }
        }
    }
}

@Composable
private fun Changed(m: AppModel, p: Problem, s: StagesState, t: ChangeState, back: () -> Unit) {
    val n = t.picked.size
    Step(m, p, back, 3, {
        if (t.shown) Big("Next") { s.i++ }
        else Big(when (n) { 0 -> "Nothing has to be redone"; 1 -> "Redo this one"; else -> "Redo these $n" }) {
            t.shown = true; m.record("s:${p.id}:change:${Integer.toHexString(t.c.fact.hashCode())}", Skill.Backtrack, t.c.concepts, s.w.changeScore(t.c, t.picked.toSet()))
        }
    }) {
        Says(t.c.fact)
        Title("What has to be redone?")
        s.w.decisions.forEach { d ->
            val on = d.id in t.picked; val redo = t.c.redo[d.id]
            if (!t.shown) CheckRow(d.built, "", on, MaterialTheme.colorScheme.primaryContainer) { if (on) t.picked -= d.id else t.picked += d.id }
            else Panel(
                color = when { redo != null -> tones.goodBg; on -> tones.badBg; else -> MaterialTheme.colorScheme.surfaceContainerLow },
                border = when { redo != null -> tones.good; on -> tones.bad; else -> MaterialTheme.colorScheme.outlineVariant },
            ) {
                Text(d.built, color = if (redo == null && !on) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                if (redo != null) { if (!on) Text("You missed this one", style = MaterialTheme.typography.labelMedium, color = tones.bad); Text(redo, fontWeight = FontWeight.SemiBold) }
                else if (on) Text("This one can stay", fontWeight = FontWeight.SemiBold)
            }
        }
        if (t.shown && t.c.redo.isEmpty()) Panel(color = tones.goodBg, border = tones.good) { Text(t.c.why, fontWeight = FontWeight.SemiBold) }
    }
}
