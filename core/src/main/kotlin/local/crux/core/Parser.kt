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
        val drills = problems.flatMap { it.drills } + quick + concepts.flatMap { conceptDrills(it, byGroup.getValue(it.group)) }

        fun dupes(what: String, ids: List<String>) {
            val d = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (d.isNotEmpty()) throw ContentError("duplicate $what: $d")
        }
        dupes("concept", concepts.map { it.id }); dupes("problem", problems.map { it.id }); dupes("drill", drills.map { it.id })
        val known = concepts.map { it.id }.toSet()
        drills.forEach { d -> d.concepts.forEach { if (it !in known) throw ContentError("${d.id}: unknown concept #$it") } }
        return Bank(problems, concepts, drills)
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

    private fun hash(s: String) = Integer.toHexString(s.hashCode())

    private fun choice(s: String, at: String): Triple<String, List<Opt>, String> {
        val (q, why) = item(s, at)
        val p = q.split("|").map { it.trim() }
        if (p.size < 4) throw ContentError("$at: expected 'question | right | wrong | wrong'")
        return Triple(p[0], p.drop(1).mapIndexed { i, t -> Opt(t, i == 0) }, why)
    }

    private fun concept(b: Block): Concept {
        if (b.head.size != 3) throw ContentError("${b.where}: @concept id | name | group")
        return Concept(b.head[0], b.head[1], b.head[2], b.one("signal"), b.one("problem"), b.one("fix"), b.one("cost"), b.one("ask"))
    }

    private fun conceptDrills(c: Concept, group: List<Concept>): List<Drill> {
        // Fixed per concept so a repeated card tests memory of the signal, not a reshuffled guess.
        val others = group.filter { it.id != c.id }.sortedBy { hash(c.id + it.id) }.take(3)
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
        return Drill("q:${b.head[0]}", Skill.Crux, Kind.Single, "What is the crux?",
            listOf(Opt(c.text, true)) + wrong.map { Opt(it.text, false, it.why) },
            context = "${b.head[1]}: ${b.one("prompt")}", explain = "${c.why}\n\nFirst question to ask: ${b.one("ask")}",
            concepts = tg, domain = b.head[2])
    }

    private fun problem(b: Block): Problem {
        if (b.head.size != 4) throw ContentError("${b.where}: @problem id | title | domain | level")
        val (id, title, domain, level) = b.head
        val known = setOf("prompt", "crux", "crux-", "ask+", "ask-", "fr+", "fr-", "nfr+", "nfr-", "est", "bn+", "bn-", "break", "duel", "pivot", "stage", "need", "take")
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
        fun d(key: String, skill: Skill, kind: Kind, q: String, o: List<Opt>, why: String = "", tg: List<String> = concepts.take(2), context: String = ctx, then: Drill? = null, fixed: Boolean = false) =
            Drill("p:$id:$key", skill, kind, q, o, context, why, tg.ifEmpty { concepts.take(2) }, id, domain, then, fixed)

        val drills = buildList {
            add(d("ask", Skill.Clarify, Kind.Multi, "Pick the ${asks.count { it.right }} questions whose answers would change your design.", asks))
            add(d("fr", Skill.Scope, Kind.Multi, "Which functional requirements belong in a 45-minute version?", fr))
            add(d("nfr", Skill.Scope, Kind.Multi, "Which quality requirements actually drive this design?", nfr))
            b.all("est").forEach { (s, at) -> choice(s, at).let { (q, o, w) -> add(d("est:${hash(q)}", Skill.Estimate, Kind.Single, q, o, w, context = title)) } }
            add(d("crux", Skill.Crux, Kind.Single, "What is the crux?", listOf(Opt(crux.text, true)) + cruxWrong.map { Opt(it.text, false, it.why) }, crux.why))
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
                fun side(i: Int, then: Drill?) = sides[i].let { (cond, right, why) ->
                    d("duel:${hash(ab)}:$i", Skill.Tradeoff, Kind.Single, (if (i == 1) "Now flip it. " else "") + cond, names.mapIndexed { n, x -> Opt(x, n == right) }, why, tg, title, then, true)
                }
                add(side(0, side(1, null)))
            }
            b.all("pivot").forEach { (s, at) ->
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
        return Problem(id, title, domain, level.toInt(), prompt, crux, cruxWrong, asks, fr, nfr, bn, stages, concepts, b.one("take"), drills)
    }
}
