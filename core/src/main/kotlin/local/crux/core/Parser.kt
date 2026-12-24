package local.crux.core

class ContentError(msg: String) : Exception(msg)

/** Reads the plain-text bank. The format is described in content/FORMAT.md. */
object Parser {
    private class Block(val type: String, val head: List<String>, val where: String) {
        val fields = mutableListOf<Triple<String, String, String>>()
        fun all(k: String) = fields.filter { it.first == k }.map { it.second to it.third }
        fun one(k: String) = all(k).singleOrNull()?.first ?: throw ContentError("$where: needs exactly one '$k'")
    }

    val pivotOptions = listOf(
        "keep" to "Keep going: the design already covers it",
        "patch" to "Patch: change or add one component",
        "backtrack" to "Backtrack: a core decision was wrong",
    )

    fun parse(files: Map<String, String>): Bank {
        val blocks = files.toSortedMap().flatMap { (name, text) -> blocks(name, text) }
        val concepts = blocks.filter { it.type == "concept" }.map(::concept)
        val byGroup = concepts.groupBy { it.group }
        val problems = blocks.filter { it.type == "problem" }.map(::problem)
        val quick = blocks.filter { it.type == "quick" }.map(::quick)
        val named = concepts.associateBy { it.id }
        // The main concept of every system, repeats included, so common concepts are also common as wrong options.
        val main = problems.map { it.concepts.first() } + quick.map { it.concepts.first() }
        fun pattern(id: String, title: String, prompt: String, tags: List<String>, answer: String, p: String?, domain: String): Drill? {
            val right = named[tags.first()] ?: return null
            val wrong = main.filter { it !in tags }.mixed(id).distinct().take(3).mapNotNull { named[it] }
            return Drill("$id:pattern", Skill.Crux, Kind.Single, "Which of these is at the heart of it?",
                listOf(Opt(right.name, true, right.problem)) + wrong.map { Opt(it.name, false, "You'd hear: ${it.signal}") },
                "$title\n\n$prompt", answer, tags.take(3), p, domain)
        }
        val fixes = problems.flatMap { p -> p.bottlenecks.filter { it.right }.map { p to it } }
        val generated = problems.mapNotNull { pattern("p:${it.id}", it.title, it.prompt, it.concepts, "${it.crux.text}\n\n${it.crux.why}", it.id, it.domain) } +
            quick.mapNotNull { q -> pattern(q.id.removeSuffix(":crux"), q.context.substringBefore(": "), q.context.substringAfter(": "), q.concepts, "${q.options[0].text}\n\n${q.explain}", null, q.domain) } +
            fixes.map { (p, b) ->
                val wrong = fixes.filter { it.first.id != p.id }.mixed(p.id + b.text).take(3)
                Drill("p:${p.id}:fix:${hash(b.text)}", Skill.Bottleneck, Kind.Single, "${b.text}. What do you do about it?",
                    listOf(Opt(b.why, true)) + wrong.map { (o, w) -> Opt(w.why, false, "That's for ${o.title.lowercase()}: ${w.text.replaceFirstChar { it.lowercase() }}") }, p.title, "", p.concepts.take(2), p.id, p.domain)
            }
        val walks = blocks.filter { it.type == "walk" }.map(::walk)
        walks.forEach { w -> if (problems.none { it.id == w.problem }) throw ContentError("walk for an unknown problem: ${w.problem}") }
        val drills = problems.flatMap { it.feed } + walks.flatMap { w -> w.cards(problems.first { it.id == w.problem }) } + quick.map { fromMemory(it) } + generated + concepts.flatMap { conceptDrills(it, byGroup.getValue(it.group)) }

        fun dupes(what: String, ids: List<String>) {
            val d = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (d.isNotEmpty()) throw ContentError("duplicate $what: $d")
        }
        dupes("concept", concepts.map { it.id }); dupes("problem", problems.map { it.id }); dupes("drill", drills.map { it.id }); dupes("walk", walks.map { it.problem })
        val known = concepts.map { it.id }.toSet()
        drills.forEach { d -> d.concepts.forEach { if (it !in known) throw ContentError("${d.id}: unknown concept #$it") } }
        val pages = blocks.filter { it.type == "page" }.map(::page)
        dupes("page", pages.map { it.id })
        val missing = problems.map { it.id }.toSet() - pages.map { it.id }.toSet(); val extra = pages.map { it.id }.toSet() - problems.map { it.id }.toSet()
        if (missing.isNotEmpty() || extra.isNotEmpty()) throw ContentError("problems without a page: $missing, pages without a problem: $extra")
        return Bank(problems, concepts, drills, pages.associateBy { it.id }, walks.associateBy { it.problem })
    }

    private fun blocks(file: String, text: String): List<Block> {
        val out = mutableListOf<Block>()
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim(); val at = "$file:${i + 1}"
            when {
                line.isEmpty() || line.startsWith("//") -> {}
                line.startsWith("@") -> {
                    val type = line.drop(1).substringBefore(' ')
                    out += Block(type, line.substringAfter(' ').split("|").map { it.trim() }, at)
                }
                else -> {
                    if (": " !in line) throw ContentError("$at: expected 'key: value'")
                    (out.lastOrNull() ?: throw ContentError("$at: field before any @block"))
                        .fields += Triple(line.substringBefore(": "), line.substringAfter(": ").trim(), at)
                }
            }
        }
        return out
    }

    private fun item(s: String, at: String): Item {
        val p = s.split("::").map { it.trim() }
        if (p.size > 2 || p.any { it.isEmpty() }) throw ContentError("$at: expected 'text :: why'")
        return Item(p[0], p.getOrElse(1) { "" })
    }

    /** Splits a trailing "#a #b" off the text. */
    private fun tags(s: String): Pair<String, List<String>> {
        val m = Regex("""((?:\s+#[a-z0-9-]+)+)$""").find(s) ?: return s to emptyList()
        return s.substring(0, m.range.first) to m.value.trim().split(Regex("\\s+")).map { it.drop(1) }
    }

    /** The same shuffle every time for the same key. */
    private fun <T> List<T>.mixed(key: String) = shuffled(kotlin.random.Random(key.hashCode()))

    private fun hash(s: String) = Integer.toHexString(s.hashCode())

    private fun choice(s: String, at: String): Triple<String, List<Opt>, String> {
        val (q, why) = item(s, at)
        val p = q.split("|").map { it.trim() }
        if (p.size < 4) throw ContentError("$at: expected 'question | right | wrong | wrong'")
        return Triple(p[0], p.drop(1).mapIndexed { i, t -> Opt(t, i == 0) }, why)
    }

    /** Turns a multiple-choice card into one you answer out loud, with the tempting wrong ideas shown afterwards. */
    private fun fromMemory(d: Drill, ask: String = "What makes this one hard? Say it in one sentence.", after: String? = null) = d.copy(
        id = "${d.id}:say", kind = Kind.Recall, question = ask, after = after,
        options = d.options.filter { it.right }.map { Opt(if (it.why.isEmpty()) it.text else "${it.text}\n${it.why}", true) },
        explain = listOfNotNull(d.explain.ifEmpty { null }, d.options.filter { !it.right && it.why.isNotEmpty() }.takeIf { it.isNotEmpty() }?.joinToString("\n") { "• ${it.text}: ${it.why}" }?.let { "Tempting, but no:\n$it" }).joinToString("\n\n"))

    /** Fails on anything that would make a stage disconnected: a decision without a fact, or a change that points nowhere. */
    private fun walk(b: Block): Walkthrough {
        fun row(s: String, n: Int, at: String) = s.split("|").map { it.trim() }.also { p -> if (p.size != n || p.any { it.isEmpty() }) throw ContentError("$at: expected $n parts") }
        val facts = b.all("ask").map { (s, at) -> row(s, 4, at).let { Fact(it[0], it[1], it[2], it[3]) } }
        val decisions = mutableListOf<Decision>()
        b.fields.forEach { (k, v, at) ->
            if (k == "open") {
                val (t, tg) = tags(v); val p = row(t, 4, at); val by = p[2].split(" ")
                by.forEach { f -> if (facts.none { it.id == f }) throw ContentError("$at: no question gives the fact '$f'") }
                decisions += Decision(p[0], p[1], by, p[3], emptyList(), tg)
            }
            if (k == "pick") {
                val i = item(v.drop(2), at); val d = decisions.lastOrNull() ?: throw ContentError("$at: 'pick' before any 'open'")
                if (v.take(2) !in listOf("+ ", "- ") || i.why.isEmpty()) throw ContentError("$at: expected 'pick: + text :: what happens'")
                decisions[decisions.lastIndex] = d.copy(choices = d.choices + Choice(i.text, v[0] == '+', i.why))
            }
        }
        decisions.forEach { d -> if (d.choices.size < 3 || d.choices.count { it.right } != 1) throw ContentError("${b.where}: '${d.id}' needs 3+ picks and one '+'") }
        val changes = b.all("change").map { (s, at) ->
            val (t, tg) = tags(s); val i = item(t, at)
            val effects = i.why.split(";;").map { e -> e.split(" = ", limit = 2).map { it.trim() }.also { if (it.size != 2) throw ContentError("$at: expected 'decision = what changes'") } }
            effects.forEach { (id, _) -> if (id != "none" && decisions.none { it.id == id }) throw ContentError("$at: no decision '$id'") }
            val none = effects.singleOrNull()?.takeIf { it[0] == "none" }
            Change(i.text, if (none != null) emptyMap() else effects.associate { it[0] to it[1] }, none?.get(1) ?: "", tg)
        }
        if (changes.size < 4 || changes.none { it.redo.isEmpty() } || changes.none { it.redo.size > 1 }) throw ContentError("${b.where}: needs 4+ changes, with one that breaks nothing and one that breaks several")
        return Walkthrough(b.head[0], b.one("goal"), b.one("time").toInt(), facts, decisions, changes)
    }

    private fun page(b: Block): OnePager {
        fun bullets(k: String) = b.one(k).split(";;").map { it.trim() }.also { l -> if (l.any { it.isEmpty() }) throw ContentError("${b.where}: empty bullet in '$k'") }
        fun row(s: String, n: Int, at: String) = s.split("|").map { it.trim() }.also { if (it.size != n) throw ContentError("$at: expected $n parts") }
        val nodes = b.one("draw").split(";").map { it.trim() }
        val ids = nodes.mapIndexed { i, n -> n.substringBefore('=') to i + 1 }.toMap()
        val labels = HashMap<Int, String>()
        val boxes = nodes.mapIndexed { i, n ->
            val spec = n.substringAfter('=').substringBefore(' ').split("*"); labels[i + 1] = n.substringAfter(' ')
            Node(i + 1, Part.of(spec[0]) ?: throw ContentError("${b.where}: unknown part '${spec[0]}'"), 0f, 0f, "rep" in spec, "shard" in spec)
        }
        val edges = b.one("link").split(" ").map { e ->
            val (f, t) = e.split(">").map { ids[it] ?: throw ContentError("${b.where}: unknown box in '$e'") }
            Edge(f, t)
        }
        return OnePager(b.head[0], b.one("bg"), bullets("hard"), bullets("soft"), b.all("num").map { it.first }, Design(boxes, edges), labels, bullets("how"),
            b.all("alt").map { (s, at) -> row(s, 3, at).let { Alternative(it[0], it[1], it[2]) } }, b.one("cost"),
            b.all("fail").map { (s, at) -> row(s, 2, at).let { Item(it[0], it[1]) } })
    }

    private fun concept(b: Block): Concept {
        if (b.head.size != 3) throw ContentError("${b.where}: @concept id | name | group")
        return Concept(b.head[0], b.head[1], b.head[2], b.one("signal"), b.one("problem"), b.one("fix"), b.one("cost"), b.one("ask"))
    }

    private fun conceptDrills(c: Concept, group: List<Concept>): List<Drill> {
        // Fixed per concept so a repeated card tests memory of the signal, not a reshuffled guess.
        val others = group.filter { it.id != c.id }.mixed(c.id).take(3)
        return listOf(
            Drill("c:${c.id}:name", Skill.Concept, Kind.Single, "What is this a signal of?",
                listOf(Opt(c.name, true)) + others.map { Opt(it.name, false, "Its signal is: ${it.signal}") },
                context = c.signal, explain = "${c.problem}\n\nFix: ${c.fix}\n\nCost: ${c.cost}", concepts = listOf(c.id)),
            Drill("c:${c.id}:recall", Skill.Concept, Kind.Recall, "Out loud: what goes wrong, what's the fix, and what does the fix cost?",
                listOf(Opt("Problem: ${c.problem}", true), Opt("Fix: ${c.fix}", true), Opt("Cost: ${c.cost}", true)),
                context = "${c.name}\n\n${c.signal}", explain = "Question to ask: ${c.ask}", concepts = listOf(c.id)),
        )
    }

    private fun quick(b: Block): Drill {
        if (b.head.size != 3) throw ContentError("${b.where}: @quick id | title | domain")
        val (t, tg) = tags(b.one("crux")); val c = item(t, b.where)
        val wrong = b.all("crux-").map { item(it.first, it.second) }
        if (wrong.size < 2) throw ContentError("${b.where}: needs 2+ 'crux-'")
        return Drill("q:${b.head[0]}:crux", Skill.Crux, Kind.Single, "What is the crux?",
            listOf(Opt(c.text, true)) + wrong.map { Opt(it.text, false, it.why) },
            context = "${b.head[1]}: ${b.one("prompt")}", explain = "${c.why}\n\nFirst question to ask: ${b.one("ask")}",
            concepts = tg, domain = b.head[2])
    }

    private fun problem(b: Block): Problem {
        if (b.head.size != 4) throw ContentError("${b.where}: @problem id | title | domain | level")
        val (id, title, domain, level) = b.head
        val known = setOf("prompt", "crux", "crux-", "ask+", "ask-", "fr+", "fr-", "nfr+", "nfr-", "est", "bn+", "bn-", "break", "duel", "pivot", "stage", "need", "take", "data")
        b.fields.forEach { if (it.first !in known) throw ContentError("${it.third}: unknown field '${it.first}'") }
        fun opts(k: String): List<Opt> {
            val o = b.all("$k+").map { item(it.first, it.second).let { i -> Opt(i.text, true, i.why) } } +
                b.all("$k-").map { item(it.first, it.second).let { i -> Opt(i.text, false, i.why) } }
            if (o.none { it.right } || o.none { !it.right }) throw ContentError("${b.where}: needs both '$k+' and '$k-'")
            return o
        }
        val concepts = b.one("need").split(" ").filter { it.isNotBlank() }.map { it.removePrefix("#") }
        val prompt = b.one("prompt")
        val crux = item(b.one("crux"), b.where)
        val cruxWrong = b.all("crux-").map { item(it.first, it.second) }
        val asks = opts("ask"); val fr = opts("fr"); val nfr = opts("nfr"); val bn = opts("bn")
        val ctx = "$title\n\n$prompt"
        fun d(key: String, skill: Skill, kind: Kind, q: String, o: List<Opt>, why: String = "", tg: List<String> = concepts.take(2), context: String = ctx, fixed: Boolean = false) =
            Drill("p:$id:$key", skill, kind, q, o, context, why, tg.ifEmpty { concepts.take(2) }, id, domain, fixed)

        val data = b.one("data").split(" :: ").map { it.trim() }
        if (data.size != 3) throw ContentError("${b.where}: expected 'data: API :: records and keys :: watch out'")
        val model = listOf("API: ${data[0]}", "Data: ${data[1]}", "Watch out: ${data[2]}")
        val drills = buildList {
            add(d("ask", Skill.Clarify, Kind.Multi, "Pick the ${asks.count { it.right }} questions whose answers would change your design.", asks))
            add(d("fr", Skill.Scope, Kind.Multi, "Which functional requirements belong in a 45-minute version?", fr))
            add(d("nfr", Skill.Scope, Kind.Multi, "Which quality requirements actually drive this design?", nfr))
            b.all("est").forEach { (s, at) -> choice(s, at).let { (q, o, w) -> add(d("est:${hash(q)}", Skill.Estimate, Kind.Single, q, o, w, context = title)) } }
            add(d("crux", Skill.Crux, Kind.Single, "What is the crux?", listOf(Opt(crux.text, true)) + cruxWrong.map { Opt(it.text, false, it.why) }, crux.why))
            add(d("data", Skill.Data, Kind.Recall, "What are the main API calls? Which records do you store, and under what key?", model.map { Opt(it, true) }))
            add(d("bn", Skill.Bottleneck, Kind.Multi, "Which of these will really be bottlenecks?", bn))
            b.all("break").forEach { (s, at) ->
                val (t, tg) = tags(s)
                choice(t, at).let { (q, o, w) -> add(d("brk:${hash(q)}", Skill.Failure, Kind.Single, q, o, w, tg, context = title)) }
            }
            b.all("duel").forEach { (s, at) ->
                val (t, tg) = tags(s); val (ab, conds) = item(t, at)
                val names = ab.split("|").map { it.trim() }
                val parts = conds.split(";;").map { it.trim() }
                if (names.size != 2 || parts.size != 2) throw ContentError("$at: expected 'A | B :: when => A: why ;; when => B: why'")
                val sides = parts.map { p ->
                    val m = Regex("""(.+?) => ([AB]): (.+)""").matchEntire(p) ?: throw ContentError("$at: bad duel side '$p'")
                    Triple(m.groupValues[1], m.groupValues[2][0] - 'A', m.groupValues[3])
                }
                if (sides[0].second == sides[1].second) throw ContentError("$at: both duel sides pick the same option")
                // Two options to tap is a coin flip, and asking one side after the other gives the second away.
                // So each side is a card of its own, answered out loud, and the reason is what counts.
                sides.forEachIndexed { i, (cond, right, why) ->
                    val (otherCond, _, otherWhy) = sides[1 - i]
                    add(d("duel:${hash(ab)}:$i:say", Skill.Tradeoff, Kind.Recall, "\"${names[0]}\" or \"${names[1]}\"? Say which one, and why.",
                        listOf(Opt("${names[right]}\n$why", true)), "When it goes the other way: $otherCond. $otherWhy", tg, "$title\n\n$cond."))
                }
            }
            // Written as keep, patch, backtrack, so the order has to be mixed or it answers the question.
            b.all("pivot").mixed(id).forEach { (s, at) ->
                val (t, why) = item(s, at); val (fact, answer) = t.split("|").map { it.trim() }.also { if (it.size != 2) throw ContentError("$at: expected 'fact | keep|patch|backtrack :: why'") }
                if (pivotOptions.none { it.first == answer }) throw ContentError("$at: pivot must be keep, patch or backtrack")
                add(d("piv:${hash(fact)}", Skill.Backtrack, Kind.Single, "You're mid-design. New fact: $fact", pivotOptions.map { Opt(it.second, it.first == answer) }, why, context = title, fixed = true))
            }
        }
        val stages = b.all("stage").map { (s, at) ->
            val p = s.split("|").map { it.trim() }
            if (p.size != 3) throw ContentError("$at: expected 'goal | needs | hint'")
            Stage(p[0], p[1].split(",").map { Need.parse(it.trim(), at) }, p[2])
        }
        if (stages.size < 2) throw ContentError("${b.where}: needs 2+ stages")
        val single = setOf(Skill.Tradeoff, Skill.Backtrack)
        val guided = drills.filter { it.skill !in single } + single.mapNotNull { s -> drills.filter { it.skill == s }.mixed("$id guided $s").firstOrNull() }
        // The wording of hand-written wrong options gives them away, so the feed asks for these from memory once they've been passed.
        val feed = drills.flatMap { x -> when (x.id.substringAfterLast(':')) {
            "crux" -> listOf(fromMemory(x))
            "ask" -> listOf(x, fromMemory(x, "Which questions would you ask, and what would each answer change?", x.id))
            "fr" -> listOf(x, fromMemory(x, "What must a 45-minute version do, and what would you cut?", x.id))
            "nfr" -> listOf(x, fromMemory(x, "Which qualities drive this design?", x.id))
            "bn" -> listOf(fromMemory(x, "Where does this system saturate first? Name two places, and a fix for each."))
            else -> if (x.skill == Skill.Failure) listOf(x, fromMemory(x, x.question, x.id)) else listOf(x)
        } }
        return Problem(id, title, domain, level.toInt(), prompt, crux, cruxWrong, asks, fr, nfr, bn, stages, concepts, b.one("take"), model, drills, guided, feed)
    }
}
