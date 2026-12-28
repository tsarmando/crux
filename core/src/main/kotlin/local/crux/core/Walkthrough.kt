package local.crux.core

import kotlin.random.Random

/** Lowercases the first letter for use inside a sentence, but leaves abbreviations such as CI or GPUs alone. */
fun String.lower() = if (length > 1 && this[1].isUpperCase()) this else replaceFirstChar { it.lowercase() }

/** One thing you can ask the interviewer. It only matters if a decision rests on it. */
data class Fact(val id: String, val ask: String, val reply: String, val note: String)

data class Choice(val text: String, val right: Boolean, val outcome: String)

/** Something the goal leaves open, the facts that settle it, and what you could build. [built] states the result on its own. */
data class Decision(val id: String, val open: String, val by: List<String>, val built: String, val choices: List<Choice>, val concepts: List<String>) {
    val right get() = choices.single { it.right }
}

/** A new fact, and what it does to each decision it breaks. An empty [redo] means everything still holds, and [why] says so. */
data class Change(val fact: String, val redo: Map<String, String>, val why: String, val concepts: List<String>)

/**
 * One problem as a design conversation: a vague goal, questions, decisions that rest on the answers, then changes.
 * The first visit goes through it stage by stage. Reviewing takes one decision or one change at a time, see [cards].
 */
data class Walkthrough(val problem: String, val goal: String, val time: Int, val facts: List<Fact>, val decisions: List<Decision>, val changes: List<Change>) {
    private val byId = facts.associateBy { it.id }
    fun fact(id: String) = byId.getValue(id)
    val useful = facts.filter { f -> decisions.any { f.id in it.by } }

    /** What an answer leads to, for example "Every 4 seconds. → Positions live in memory." */
    fun leadsTo(f: Fact) = "${f.reply} → " + decisions.filter { f.id in it.by }.joinToString(" ") { "${it.built}." }

    /** Decoys cost you a question but aren't mistakes, so only what you missed counts. */
    fun askScore(asked: Collection<String>) = useful.count { it.id in asked }.toFloat() / useful.size

    fun changeScore(c: Change, picked: Set<String>): Float {
        if (c.redo.isEmpty()) return if (picked.isEmpty()) 1f else 0f
        val hit = picked.count { it in c.redo }
        return ((hit - (picked.size - hit)).toFloat() / c.redo.size).coerceIn(0f, 1f)
    }

    /** Four changes. At least one breaks nothing and one breaks several decisions; the rest are open, so you can't count them off. */
    fun pickChanges(r: Random): List<Change> {
        val none = changes.filter { it.redo.isEmpty() }.random(r); val several = changes.filter { it.redo.size > 1 }.random(r)
        return (listOf(none, several) + (changes - none - several).shuffled(r).take(2)).shuffled(r)
    }

    /** Review cards. Each one carries everything it needs, so it makes sense weeks later and in any order. */
    fun cards(p: Problem): List<Drill> {
        fun mix(key: String) = Random("$problem $key".hashCode())
        fun card(id: String, skill: Skill, kind: Kind, q: String, o: List<Opt>, context: String, why: String, tags: List<String>) =
            Drill("p:$problem:$id", skill, kind, q, o, "${p.title}\n\n$context", why, tags, problem, p.domain)
        fun others(d: Decision, key: String) = facts.filter { it.id !in d.by }.shuffled(mix("${d.id} $key")).take(4)
        fun elsewhere(f: Fact) = decisions.firstOrNull { f.id in it.by }

        return decisions.flatMap { d ->
            val settles = fact(d.by.first())
            listOf(
                card("row:${d.id}:ask", Skill.Clarify, Kind.Single, "${d.open} What would you ask to settle it?",
                    listOf(Opt(settles.ask, true, "“${settles.reply}”")) + others(d, "ask").map { f ->
                        Opt(f.ask, false, "“${f.reply}” " + (elsewhere(f)?.let { "That settles something else: ${it.open.lower()}" } ?: "That doesn't settle anything."))
                    }, "“$goal”", "${d.built}.\n\n${d.right.outcome}", d.concepts),
                card("row:${d.id}:fact", Skill.Tradeoff, Kind.Single, "Which fact makes this the right call?",
                    listOf(Opt(settles.note, true)) + others(d, "fact").map { f ->
                        Opt(f.note, false, elsewhere(f)?.let { "That one decides something else: ${it.open.lower()}" } ?: "True, but nothing rests on it.")
                    }, "${d.built}.", d.right.outcome, d.concepts),
            )
        } + changes.map { c ->
            card("change:${Integer.toHexString(c.fact.hashCode())}", Skill.Backtrack, Kind.Multi, "What has to be redone?",
                decisions.map { Opt(it.built, it.id in c.redo, c.redo[it.id] ?: "") } + Opt("Nothing", c.redo.isEmpty(), c.why, last = true),
                "Your design is done. Then the interviewer says: “${c.fact}”", "", c.concepts)
        }
    }
}
