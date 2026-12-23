package local.crux.core

import kotlin.math.max
import kotlin.random.Random

enum class Sure(val label: String) { Guess("Guessing"), Think("Think so"), Sure("Certain") }

/** Everything the app knows about you is this log replayed, so scheduling rules can change without losing history. */
data class Event(val time: Long, val id: String, val skill: Skill, val concepts: List<String>, val score: Float, val sure: Sure) {
    fun encode() = listOf(time, id, skill.name, concepts.joinToString(","), score, sure.name).joinToString("\t")

    companion object {
        fun decode(s: String): Event? = runCatching {
            val p = s.split("\t")
            Event(p[0].toLong(), p[1], Skill.valueOf(p[2]), p[3].split(",").filter { it.isNotEmpty() }, p[4].toFloat(), Sure.valueOf(p[5]))
        }.getOrNull()
    }
}

data class Card(val due: Long, val days: Double, val seen: Int, val lastScore: Float)

/** Running average that starts pessimistic, so two lucky answers don't look like mastery. */
data class Mastery(val value: Float = 0.3f, val n: Int = 0) {
    fun plus(score: Float) = Mastery(value + (score - value) * 0.25f, n + 1)
}

class Progress {
    val cards = HashMap<String, Card>()
    val skills = HashMap<Skill, Mastery>()
    val concepts = HashMap<String, Mastery>()
    val days = sortedSetOf<Long>()
    var answers = 0; private set
    var sureCount = 0; private set
    var sureWrong = 0; private set

    fun apply(e: Event, dayOf: (Long) -> Long = { it / DAY }) {
        val old = cards[e.id]
        val pass = e.score >= PASS
        val days = when {
            !pass -> 0.0
            e.sure == Sure.Guess -> 1.0
            e.sure == Sure.Think -> max(2.0, (old?.days ?: 0.0) * 2)
            else -> max(4.0, (old?.days ?: 0.0) * 2.5)
        }
        // Confident and wrong is the most useful thing to fix, so it comes back soonest.
        val wait = if (pass) (days * DAY).toLong() else if (e.sure == Sure.Sure) 3 * MIN else 10 * MIN
        cards[e.id] = Card(e.time + wait, days, (old?.seen ?: 0) + 1, e.score)
        // A lucky guess is only half evidence that you know it.
        val credit = if (pass && e.sure == Sure.Guess) e.score * 0.6f else e.score
        skills[e.skill] = (skills[e.skill] ?: Mastery()).plus(credit)
        e.concepts.forEach { concepts[it] = (concepts[it] ?: Mastery()).plus(credit) }
        answers++
        if (e.sure == Sure.Sure) { sureCount++; if (!pass) sureWrong++ }
        this.days += dayOf(e.time)
    }

    /** Drops easy cards you've passed and from-memory cards you haven't reached yet. */
    fun open(pool: Collection<Drill>): List<Drill> {
        fun passed(id: String) = (cards[id]?.lastScore ?: 0f) >= PASS
        val replaced = pool.mapNotNull { it.after }.filter { passed(it) }.toSet()
        return pool.filter { it.id !in replaced && (it.after == null || it.after in replaced || it.id in cards) }
    }

    fun due(now: Long, pool: Collection<Drill>) = open(pool).filter { d -> cards[d.id]?.let { it.due <= now } == true }

    fun streak(today: Long): Int {
        var d = if (today in days) today else today - 1; var n = 0
        while (d in days) { n++; d-- }
        return n
    }

    companion object {
        const val MIN = 60_000L; const val DAY = 86_400_000L; const val PASS = 0.8f

        fun score(options: List<Opt>, picked: Set<Int>): Float {
            val right = options.count { it.right }
            val hit = picked.count { options[it].right }
            return ((hit - (picked.size - hit)).toFloat() / right).coerceIn(0f, 1f)
        }
    }
}

/** Picks the next firehose card: things due, then weak concepts in a new setting, then new material. */
class Feed(private val pool: List<Drill>, private val progress: Progress, private val rnd: Random = Random.Default, private val numbers: Boolean = true) {
    private val recent = ArrayDeque<String>()

    fun next(now: Long): Drill {
        val d = pick(now)
        recent += d.problem ?: d.id
        while (recent.size > 6) recent.removeFirst()
        return d
    }

    private fun pick(now: Long): Drill {
        val ready = progress.open(pool)
        val open = ready.filter { (it.problem ?: it.id) !in recent }.ifEmpty { ready }
        if (open.isEmpty()) return Numbers.next(rnd)
        val due = progress.due(now, open)
        val fresh = open.filter { it.id !in progress.cards }
        val roll = rnd.nextFloat()
        if (due.isNotEmpty() && (roll < 0.5f || fresh.isEmpty())) return due.sortedBy { progress.cards.getValue(it.id).due }.take(5).random(rnd)
        if (numbers && roll > 0.92f) return Numbers.next(rnd)
        if (roll < 0.75f) {
            val weak = progress.concepts.entries.filter { it.value.value < 0.6f }.sortedBy { it.value.value }.take(8).map { it.key }.toSet()
            fresh.filter { d -> d.concepts.any { it in weak } }.randomOrNull(rnd)?.let { return it }
        }
        // Even out skills: choosing the skill first stops the bigger piles from drowning the small ones.
        if (fresh.isNotEmpty()) return fresh.groupBy { it.skill }.values.random(rnd).random(rnd)
        return open.minBy { progress.cards.getValue(it.id).due }
    }
}
