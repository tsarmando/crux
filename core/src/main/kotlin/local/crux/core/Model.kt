package local.crux.core

/** The skills the app tracks, in the order you use them in an interview. */
enum class Skill(val label: String, val tip: String) {
    Clarify("Ask questions", "Before asking, finish this sentence: if they say X, I'd build it differently because..."),
    Scope("Scope", "Say what you're cutting out loud. A cut you name counts as judgment; one you don't looks like a miss."),
    Estimate("Estimate", "Round hard. You only need the order of magnitude that rules a design in or out."),
    Crux("Find the crux", "Ask: if I built this naively with one server and one database, what breaks first?"),
    Data("API and data", "Start from the hottest query. Its filter is your partition key."),
    Bottleneck("Bottlenecks", "Walk the hottest request hop by hop and ask what saturates at each one."),
    Failure("Failures", "For each box: what does the user see if it is slow, and what if it is gone?"),
    Tradeoff("Tradeoffs", "Name what you give up. 'It depends' is only an answer if you say on what."),
    Backtrack("Backtrack", "Ask which layer the new fact touches: a component, the data model, or the requirements."),
    Build("Build designs", "Get the smallest version working end to end before you improve any part of it."),
    Concept("Concepts", "Learn the signal, not the definition. The signal is what you'll hear in the prompt."),
}

/** [last] marks a 'none of these' option: it stays at the bottom and can't be combined with others. */
data class Opt(val text: String, val right: Boolean, val why: String = "", val last: Boolean = false)

enum class Kind { Single, Multi, Recall }

data class Drill(
    val id: String,
    val skill: Skill,
    val kind: Kind,
    val question: String,
    val options: List<Opt>,
    val context: String = "",
    val explain: String = "",
    val concepts: List<String> = emptyList(),
    val problem: String? = null,
    val domain: String = "",
    /** Keep option order (used where the order itself has meaning). */
    val fixedOrder: Boolean = false,
    /** This is the from-memory version of that card. It replaces it in the feed once that card is passed. */
    val after: String? = null,
)

data class Concept(
    val id: String, val name: String, val group: String,
    val signal: String, val problem: String, val fix: String, val cost: String, val ask: String,
)

data class Item(val text: String, val why: String)

data class Stage(val goal: String, val needs: List<Need>, val hint: String)

data class Problem(
    val id: String, val title: String, val domain: String, val level: Int,
    val prompt: String,
    val crux: Item, val cruxWrong: List<Item>,
    val asks: List<Opt>, val functional: List<Opt>, val quality: List<Opt>,
    val bottlenecks: List<Opt>,
    val stages: List<Stage>, val concepts: List<String>, val takeaway: String,
    val data: List<String>,
    /** Every card in its easiest form. */
    val drills: List<Drill>,
    /** The guided walk. It has one tradeoff and one mid-design question, because asking several lets you work out the rest by elimination. */
    val guided: List<Drill>,
    /** What the firehose draws from: harder forms that can't be passed on wording alone. */
    val feed: List<Drill>,
)

data class Alternative(val chosen: String, val other: String, val why: String)

/** The authored half of a one-pager. Questions, API, failures and mid-design answers come from the problem itself. */
data class OnePager(
    val id: String, val background: String, val hard: List<String>, val soft: List<String>, val numbers: List<String>,
    val design: Design, val labels: Map<Int, String>, val how: List<String>,
    val alternatives: List<Alternative>, val cost: String, val failures: List<Item>,
)

data class Bank(val problems: List<Problem>, val concepts: List<Concept>, val drills: List<Drill>, val pages: Map<String, OnePager> = emptyMap(), val walks: Map<String, Walkthrough> = emptyMap()) {
    val conceptById = concepts.associateBy { it.id }
    val problemById = problems.associateBy { it.id }
    val drillById = drills.associateBy { it.id }
}
