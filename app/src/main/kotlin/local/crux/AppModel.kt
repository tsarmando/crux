package local.crux

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import local.crux.core.*
import java.io.File
import java.util.TimeZone

sealed interface Screen {
    data object Home : Screen
    data object Problems : Screen
    data object Concepts : Screen
    data object Stats : Screen
    /** An endless feed. [skill] null means the full firehose. [rows] limits it to the review cards of one walkthrough. */
    data class Drills(val title: String, val skill: Skill? = null, val weak: Boolean = false, val timed: Boolean = false, val rows: String? = null) : Screen
    data class ProblemPage(val id: String) : Screen
    data class Guided(val id: String) : Screen
    data class Stages(val id: String) : Screen
    data class Recall(val id: String) : Screen
    data class Build(val id: String) : Screen
    /** The one-pager. */
    data class Reference(val id: String) : Screen
    data object Mock : Screen
}

/** A running mock interview. Times are wall-clock, so leaving the app doesn't stop the clock. */
data class MockState(val problem: String, val part: Int, val timed: Boolean, val started: Long, val question: Int = 0)

class AppModel(app: Application) : AndroidViewModel(app) {
    val bank = Parser.parse(app.assets.list("")!!.filter { it.endsWith(".txt") }.associateWith { app.assets.open(it).bufferedReader().readText() })
    private val dir: File = app.filesDir
    private val log = File(dir, "log.tsv")
    private val flags = File(dir, "flags.txt")
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var progress = Progress(); private set
    /** Bumped on every answer so screens that show progress redraw. */
    var rev by mutableIntStateOf(0); private set
    val stack = mutableStateListOf<Screen>(Screen.Home)
    var answerFirst by mutableStateOf(prefs.getBoolean("answerFirst", true)); private set
    var domain by mutableStateOf(prefs.getString("domain", null)); private set
    var flagCount by mutableIntStateOf(0); private set
    var mock by mutableStateOf(loadMock()); private set

    init { replay(); flagCount = readFlags().size }

    private fun replay() {
        progress = Progress()
        if (log.exists()) log.forEachLine { l -> Event.decode(l)?.let { progress.apply(it, ::day) } }
        rev++
    }

    /** Local calendar day, so late-evening practice counts for the right day. */
    fun day(t: Long) = Math.floorDiv(t + TimeZone.getDefault().getOffset(t), Progress.DAY)

    fun go(s: Screen) { stack += s }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }

    private val walks = HashMap<String, Walk>()
    fun walk(kind: String, p: String) = walks.getOrPut("$kind:$p") { Walk() }
    /** Opens a walkthrough where you left it, or from the start if you'd finished. */
    fun openWalk(kind: String, p: String) {
        if (walks["$kind:$p"]?.finished == true) walks -= "$kind:$p"
        go(if (kind == "guided") Screen.Guided(p) else Screen.Recall(p))
    }

    private val stages = HashMap<String, StagesState>()
    fun stages(p: String) = stages.getOrPut(p) { StagesState(bank.walks.getValue(p)) }
    fun openStages(p: String) {
        if (stages[p]?.let { it.i == it.end } == true) stages -= p
        go(Screen.Stages(p))
    }

    fun toggleAnswerFirst(on: Boolean) { answerFirst = on; prefs.edit().putBoolean("answerFirst", on).apply() }
    fun focus(d: String?) { domain = d; prefs.edit().putString("domain", d).apply() }

    fun record(id: String, skill: Skill, concepts: List<String>, score: Float, sure: Sure = Sure.Think) {
        val e = Event(System.currentTimeMillis(), id, skill, concepts, score, sure)
        log.appendText(e.encode() + "\n"); progress.apply(e, ::day); rev++
    }

    fun pool(s: Screen.Drills): List<Drill> {
        if (s.rows != null) return bank.drills.filter { it.problem == s.rows && (":row:" in it.id || ":change:" in it.id) }
        val weak = progress.concepts.entries.sortedBy { it.value.value }.take(8).map { it.key }.toSet()
        return bank.drills.filter { d ->
            (s.skill == null || d.skill == s.skill) && (!s.weak || d.concepts.any { it in weak }) &&
                (domain == null || s.skill != null || s.weak || d.domain.isEmpty() || d.domain == domain)
        }
    }

    fun dueCount() = progress.due(System.currentTimeMillis(), bank.drills).size

    fun done(p: String, what: String) = when (what) {
        "guided" -> bank.problemById.getValue(p).guided.let { g -> g.count { it.id in progress.cards } >= g.size - 1 }
        "m" -> p in mocked || progress.cards.keys.any { it.startsWith("m:$p:") }
        else -> progress.cards.keys.any { it.startsWith("$what:$p:") }
    }

    // --- Flags: feedback on cards, to fix the bank later ---
    fun flag(id: String, question: String, note: String) {
        flags.appendText("$id | ${question.replace("\n", " ")} | ${note.replace("\n", " ")}\n"); flagCount++
    }
    fun readFlags(): List<String> = if (flags.exists()) flags.readLines().filter { it.isNotBlank() } else emptyList()
    fun clearFlags() { flags.delete(); flagCount = 0 }

    // --- Designs: the working drawing plus one checkpoint per stage passed ---
    private fun designFile(p: String, n: Int) = File(dir, "design-$p-$n.txt")
    fun loadDesign(p: String, n: Int = -1): Design? = designFile(p, n).takeIf { it.exists() }?.let { Design.decode(it.readText()) }
    fun saveDesign(p: String, d: Design, n: Int = -1) = designFile(p, n).writeText(d.encode())
    fun dropCheckpoint(p: String, n: Int) { designFile(p, n).delete() }
    fun clearDesign(p: String) { (-1..9).forEach { designFile(p, it).delete() } }

    // --- Mock interview ---
    private val mockFile get() = File(getApplication<Application>().filesDir, "mock3.txt")
    private fun loadMock(): MockState? = runCatching {
        val p = mockFile.readText().split(' ')
        MockState(p[0], p[1].toInt(), p[2].toBoolean(), p[3].toLong(), p[4].toInt()).takeIf { it.problem in bank.problemById }
    }.getOrNull()

    fun updateMock(k: MockState?) {
        mock = k
        if (k == null) mockFile.delete() else mockFile.writeText("${k.problem} ${k.part} ${k.timed} ${k.started} ${k.question}")
    }

    private var mocked = prefs.getStringSet("mocked", emptySet())!!.toSet()
    fun finishMock(k: MockState) {
        mocked = mocked + k.problem; prefs.edit().putStringSet("mocked", mocked).apply()
        updateMock(null); rev++; replace(Screen.ProblemPage(k.problem)); go(Screen.Reference(k.problem))
    }

    // --- Backup: the log is the whole history ---
    fun export(to: Uri) = runCatching { getApplication<Application>().contentResolver.openOutputStream(to, "wt")!!.use { o -> o.write(if (log.exists()) log.readBytes() else ByteArray(0)) } }.isSuccess

    /** Merges a backup into the current history. Returns how many answers were added, or null if it isn't a backup. */
    fun import(from: Uri): Int? {
        val lines = runCatching { getApplication<Application>().contentResolver.openInputStream(from)!!.bufferedReader().readLines() }.getOrNull() ?: return null
        val good = lines.filter { Event.decode(it) != null }
        if (good.isEmpty()) return null
        val old = if (log.exists()) log.readLines() else emptyList()
        val all = (old + good).distinct().sortedBy { it.substringBefore('\t').toLongOrNull() ?: 0 }
        log.writeText(all.joinToString("\n", postfix = "\n")); replay()
        return all.size - old.distinct().size
    }
}
