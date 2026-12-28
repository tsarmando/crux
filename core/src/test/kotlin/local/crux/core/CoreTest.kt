package local.crux.core

import java.io.File
import kotlin.random.Random
import kotlin.test.*

class CoreTest {
    private val bank = Parser.parse(File("../content").listFiles()!!.filter { it.extension == "txt" }.associate { it.name to it.readText() })

    @Test fun bankIsLargeAndWellFormed() {
        println("problems=${bank.problems.size} concepts=${bank.concepts.size} drills=${bank.drills.size} by skill=${bank.drills.groupingBy { it.skill }.eachCount()}")
        assertTrue(bank.problems.size >= 40 && bank.drills.size >= 600)
        bank.drills.forEach { d ->
            assertTrue(d.kind == Kind.Recall || d.options.any { !it.right }, d.id)
            if (d.kind == Kind.Single) assertEquals(1, d.options.count { it.right }, d.id)
            assertEquals(d.options.size, d.options.map { it.text }.distinct().size, "repeated option in ${d.id}")
        }
        bank.problems.forEach { p -> assertTrue(p.level in 1..3 && p.cruxWrong.size == 3, p.id) }
        val used = bank.problems.flatMap { it.drills }.flatMap { it.concepts }.toSet()
        println("concepts never used in a problem: ${bank.concepts.map { it.id } - used}")
        println("pivot answers: " + bank.drills.filter { it.skill == Skill.Backtrack }.groupingBy { d -> d.options.first { it.right }.text.take(9) }.eachCount())
    }

    /** If the right answer is usually the longest one, the drills teach test-taking instead of design. */
    @Test fun lengthDoesNotGiveAwayTheAnswer() {
        val single = bank.drills.filter { it.kind == Kind.Single && it.options.size >= 3 && !it.fixedOrder && it.skill != Skill.Estimate }
        val by = single.groupBy { it.skill }.mapValues { (_, ds) -> ds.count { d -> d.options.maxBy { it.text.length }.right } * 100 / ds.size }
        println("right answer is the longest, % by skill: $by (chance is about 25-33)")
        println("right answer on average ${"%.2f".format(single.map { d -> d.options.first { it.right }.text.length / d.options.filter { !it.right }.map { it.text.length }.average() }.average())}x as long as the wrong ones")
        println(System.getProperty("java.version"))
    }

    /** The guess test only looks at wording. This looks at position and order. */
    @Test fun answersFollowNoPattern() {
        bank.drills.filter { it.kind == Kind.Single }.forEach { assertTrue(it.options.size >= 3, "${it.id} is a coin flip") }
        fun verdict(d: Drill) = d.options.indexOfFirst { it.right }
        fun share(what: String, picks: List<Int>, most: Double) {
            val top = picks.groupingBy { it }.eachCount(); println("$what: keep=${top[0] ?: 0} patch=${top[1] ?: 0} backtrack=${top[2] ?: 0}")
            assertTrue(top.values.max() <= picks.size * most, "$what can be guessed: $top")
        }
        share("first mid-design question in a mock", bank.problems.map { p -> p.drills.filter { it.skill == Skill.Backtrack }.map(::verdict).filter { it < 2 } }.filter { it.distinct().size == 2 }.map { it.first() }, .65)
    }

    @Test fun walkthroughsAreConnected() = bank.walks.values.forEach { w ->
        assertTrue(w.facts.size - w.useful.size >= 3, "${w.problem} needs decoys, or asking everything is always right")
        assertTrue(w.time < w.facts.size && w.time >= w.useful.size)
        assertTrue(w.useful.size < w.decisions.size, "${w.problem}: one fact should settle two decisions, or the last one is free")
        assertTrue(w.decisions.count { d -> d.choices.maxBy { it.text.length }.right } <= w.decisions.size / 2, "${w.problem}: the longest option is right too often")
        w.decisions.forEach { d -> assertTrue(w.changes.any { d.id in it.redo }, "${w.problem}: nothing ever breaks '${d.id}'") }
        assertTrue(w.changes.map { it.redo.size }.groupingBy { it }.eachCount().values.max() <= w.changes.size / 2)
        repeat(300) { n ->
            val four = w.pickChanges(Random(n)); assertEquals(4, four.distinct().size)
            assertTrue(four.any { it.redo.isEmpty() } && four.any { it.redo.size > 1 })
        }
    }

    @Test fun walkthroughScoring() {
        val w = bank.walks.getValue("ride-sharing"); val two = w.changes.first { it.redo.size == 2 }; val none = w.changes.first { it.redo.isEmpty() }
        assertEquals(1f, w.changeScore(two, two.redo.keys)); assertEquals(.5f, w.changeScore(two, setOf(two.redo.keys.first())))
        assertEquals(0f, w.changeScore(two, emptySet())); assertEquals(1f, w.changeScore(none, emptySet())); assertEquals(0f, w.changeScore(none, setOf("pos")))
        assertTrue(w.changeScore(two, w.decisions.map { it.id }.toSet()) == 0f, "ticking everything earns nothing")
        assertEquals(1f, w.askScore(w.facts.map { it.id })); assertEquals(.5f, w.askScore(w.useful.take(2).map { it.id } + "gps"))
        w.cards(bank.problemById.getValue("ride-sharing")).also { println("review cards from the walkthrough: ${it.size}") }.forEach { d ->
            assertTrue(d.options.size >= 5, d.id); if (d.kind == Kind.Multi) assertEquals(d.options.last().right, d.options.dropLast(1).none { it.right }, d.id)
        }
    }

    @Test fun abbreviationsKeepTheirCapitals() {
        assertEquals("trips almost never leave", "Trips almost never leave".lower()); assertEquals("CI adds 10,000 images", "CI adds 10,000 images".lower()); assertEquals("GPUs are scarce", "GPUs are scarce".lower())
    }

    @Test fun parserRejectsMistakes() {
        fun bad(s: String) = assertFailsWith<ContentError> { Parser.parse(mapOf("x" to s)) }
        bad("@walk x\ngoal: g\ntime: 5\nask: a | q | r | n\nopen: d | o | nofact | b"); bad("prompt: orphan"); bad("@concept a | b"); bad("@quick a | b | c\nprompt: x\ncrux: y :: z #nope\ncrux-: a :: b\ncrux-: c :: d\nask: e")
    }

    @Test fun passedCardsComeBackFromMemory() {
        val easy = bank.drills.first { ":brk:" in it.id && !it.id.endsWith(":say") }; val hard = bank.drills.single { it.after == easy.id }; val p = Progress()
        assertTrue(easy in p.open(bank.drills) && hard !in p.open(bank.drills))
        p.apply(Event(0, easy.id, easy.skill, emptyList(), 1f, Sure.Think))
        assertTrue(easy !in p.open(bank.drills) && hard in p.open(bank.drills))
    }

    /** A guesser with a feel for which options tend to be right must not beat chance on generated cards. */
    @Test fun generatedCardsCannotBeGuessed() {
        for (kind in listOf(":pattern", ":fix:")) {
            val ds = bank.drills.filter { kind in it.id }
            val hits = ds.sumOf { d ->
                fun freq(t: String) = ds.filter { it.id != d.id }.sumOf { x -> x.options.sumOf { o -> if (o.text == t) (if (o.right) 1.0 else -1.0 / 3) else 0.0 } }
                val best = d.options.maxOf { freq(it.text) }; val top = d.options.filter { freq(it.text) == best }
                top.count { it.right }.toDouble() / top.size
            }
            println("popularity guesser on '$kind': ${(hits * 100 / ds.size).toInt()}% of ${ds.size} cards, chance 25%; longest-option guesser ${ds.count { d -> d.options.maxBy { it.text.length }.right } * 100 / ds.size}%")
            assertTrue(hits / ds.size < 0.4, "$kind can be guessed")
        }
    }

    private fun design(vararg parts: Part) = parts.fold(Design()) { d, p -> d.add(p, 0f, 0f) }
    private fun need(s: String) = Need.parse(s, "t")

    @Test fun needsFollowPathsThroughOtherNodes() {
        val d = design(Part.Client, Part.Gateway, Part.Service, Part.Sql).toggle(1, 2).toggle(2, 3).toggle(3, 4)
        assertTrue(need("client>service>sql/kv").met(d)); assertTrue(need("client>sql").met(d))
        assertFalse(need("sql>client").met(d)); assertFalse(need("client>service*rep").met(d))
        assertTrue(need("client>service*rep").met(d.edit(3) { it.copy(copies = true) }))
        assertFalse(need("client>service").met(d.toggle(2, 3)), "toggling an existing arrow removes it")
        assertEquals(d, Design.decode(d.encode()))
    }

    @Test fun killFindsSinglePointsOfFailure() {
        val s = listOf(Stage("", listOf(need("client>service>sql")), ""))
        var d = design(Part.Client, Part.Service, Part.Service, Part.Sql).toggle(1, 2).toggle(1, 3).toggle(2, 4).toggle(3, 4)
        assertTrue(Review.kill(d, 2, s).isEmpty()); assertEquals(1, Review.kill(d, 4, s).size)
        d = d.edit(4) { it.copy(copies = true) }; assertTrue(Review.kill(d, 4, s).isEmpty())
    }

    @Test fun smells() {
        val d = design(Part.Client, Part.Sql, Part.Queue, Part.Service).toggle(1, 2).toggle(4, 3)
        val s = Review.smells(d).joinToString()
        assertTrue("straight to a database" in s && "who reads it" in s)
    }

    /** Every stage must be solvable: build exactly what it asks for and check that it passes. */
    @Test fun everyStageCanBeMet() = bank.problems.forEach { p ->
        var d = Design()
        p.stages.forEach { st ->
            st.needs.forEach { n ->
                var last = 0
                n.hops.forEach { h ->
                    val alt = h.alts.first(); d = d.add(alt.part, 0f, 0f); val id = d.nodes.last().id
                    d = d.edit(id) { it.copy(copies = alt.rep, shards = alt.shard) }
                    if (last != 0) d = d.toggle(last, id); last = id
                }
            }
            assertTrue(Review.unmet(d, st).isEmpty(), "${p.id}: ${st.goal}")
        }
    }

    /** The reference design has to pass the same checks as yours. */
    @Test fun referenceDesignsPassTheirOwnStages() {
        val bad = bank.problems.flatMap { p ->
            val g = bank.pages.getValue(p.id)
            p.stages.flatMap { s -> Review.unmet(g.design, s).map { "${p.id}: ${it.label}" } } + Review.smells(g.design).map { "${p.id}: $it" }
        }
        assertEquals("", bad.joinToString("\n"))
        bank.pages.values.forEach { g ->
            assertTrue(g.hard.size == 3 && g.soft.size == 3 && g.how.size == 4 && g.alternatives.size >= 3, g.id)
            assertTrue(g.labels.values.all { it.length <= 28 }, "${g.id}: ${g.labels.values.maxBy { it.length }}")
        }
    }

    /** Managed stores and CDNs bring their own copies, and losing a cache only makes things slower. */
    @Test fun referenceDesignsHaveNoSinglePointOfFailure() {
        val fine = setOf(Part.Client, Part.Cdn, Part.Blob, Part.Cache, Part.Warehouse)
        val bad = bank.problems.flatMap { p -> val d = bank.pages.getValue(p.id).design
            d.nodes.filter { it.part !in fine && Review.kill(d, it.id, p.stages).isNotEmpty() }.map { "${p.id}: ${it.part}" } }
        assertEquals("", bad.joinToString())
    }

    @Test fun referenceDrawingsAreReadable() {
        val bad = bank.pages.values.mapNotNull { g -> Layout.hidden(Layout.arrange(g.design)).takeIf { it > 0 }?.let { n -> "${g.id}: $n" } }
        assertEquals("", bad.joinToString(), "arrows that pass behind an unrelated box")
    }

    private fun ev(t: Long, id: String, score: Float, sure: Sure) = Event(t, id, Skill.Crux, listOf("hot-key"), score, sure)

    @Test fun confidentMistakesComeBackFirst() {
        val p = Progress(); p.apply(ev(0, "a", 0f, Sure.Sure)); p.apply(ev(0, "b", 0f, Sure.Guess)); p.apply(ev(0, "c", 1f, Sure.Guess)); p.apply(ev(0, "d", 1f, Sure.Sure))
        assertEquals(listOf("a", "b", "c", "d"), p.cards.entries.sortedBy { it.value.due }.map { it.key })
        assertEquals(1, p.sureWrong)
        val first = p.cards["d"]!!.days; p.apply(ev(1, "d", 1f, Sure.Sure)); assertTrue(p.cards["d"]!!.days > first)
        val e = ev(5, "x", .5f, Sure.Think); assertEquals(e, Event.decode(e.encode())); assertNull(Event.decode("junk"))
    }

    @Test fun scoring() {
        val o = listOf(Opt("a", true), Opt("b", true), Opt("c", false), Opt("d", false))
        assertEquals(1f, Progress.score(o, setOf(0, 1))); assertEquals(.5f, Progress.score(o, setOf(0)))
        assertEquals(0f, Progress.score(o, setOf(0, 1, 2, 3)), "picking everything earns nothing")
    }

    /** Simulates a learner who misses half of the cards, to check what the firehose really serves. */
    @Test fun firehoseMixesAndRepeats() {
        val p = Progress(); val f = Feed(bank.drills, p, Random(1)); val r = Random(2); var now = 0L
        val served = (1..600).map { val d = f.next(now); p.apply(Event(now, d.id, d.skill, d.concepts, if (r.nextFloat() < .5f) 1f else 0f, Sure.Think)); now += 40_000; d }
        println("600 cards: distinct=${served.distinctBy { it.id }.size} by skill=${served.groupingBy { it.skill }.eachCount()}")
        assertTrue(served.distinctBy { it.id }.size > 200); assertEquals(Skill.entries.toSet() - Skill.Build, served.map { it.skill }.toSet())
        served.zipWithNext().forEach { (a, b) -> if (a.problem != null) assertNotEquals(a.problem, b.problem) }
    }

    @Test fun numbersHaveOneRightAnswer() {
        val r = Random(3); val seen = mutableSetOf<String>()
        repeat(2000) { val d = Numbers.next(r); assertEquals(1, d.options.count { it.right }); assertEquals(4, d.options.map { it.text }.distinct().size, d.toString()); if (seen.add(d.id)) println("${d.question} -> ${d.options.first { it.right }.text} | ${d.explain}") }
    }
}
