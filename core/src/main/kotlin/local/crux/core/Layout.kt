package local.crux.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** Arranges a reference design top to bottom for a phone screen. Units are dp for a canvas [WIDTH] wide. */
object Layout {
    const val WIDTH = 328f; const val W = 98f; const val H = 50f; const val PITCH = 92f
    private const val SLOTS = 7

    fun row(p: Part) = when (p) {
        Part.Client -> 0; Part.Cdn, Part.Gateway -> 1; Part.Service, Part.Socket -> 2
        Part.Queue, Part.Cache, Part.Coord, Part.Scheduler -> 3; Part.Worker, Part.Stream -> 4; else -> 5
    }

    /** Tries many arrangements and keeps the one with the fewest hidden and crossing arrows. Same input, same result. */
    fun arrange(d: Design): Design {
        val used = d.nodes.map { row(it.part) }.distinct().sorted()
        val rows = d.nodes.groupBy { used.indexOf(row(it.part)) }.toSortedMap()
        val r = Random(7); val step = (WIDTH - W) / (SLOTS - 1)
        // Every way to put n boxes into a row, in every order.
        fun spots(n: Int): List<List<Int>> = if (n == 0) listOf(emptyList()) else spots(n - 1).flatMap { s -> (0 until SLOTS).filter { x -> s.all { abs(it - x) * step >= W + 8 } }.map { s + it } }
        val choices = rows.mapValues { (_, ns) -> spots(ns.size).ifEmpty { listOf(ns.indices.map { it * SLOTS / ns.size }) } }
        fun build(pick: Map<Int, List<Int>>) = d.copy(nodes = rows.flatMap { (y, ns) -> ns.mapIndexed { i, n -> n.copy(x = pick.getValue(y)[i] * step, y = y * PITCH) } })
        var best: Design? = null; var low = Float.MAX_VALUE
        repeat(40) {
            val pick = choices.mapValues { it.value.random(r) }.toMutableMap()
            var here = cost(build(pick)); var better = true
            while (better) {
                better = false
                for ((y, all) in choices) for (c in all) { val old = pick.getValue(y); pick[y] = c; val k = cost(build(pick)); if (k < here - .01f) { here = k; better = true } else pick[y] = old }
            }
            if (here < low) { low = here; best = build(pick) }
        }
        return best!!
    }

    private fun cost(d: Design): Float {
        val at = d.nodes.associateBy { it.id }; val e = d.edges
        val length = e.sumOf { val a = at.getValue(it.from); val b = at.getValue(it.to); hypot(a.x - b.x, a.y - b.y).toDouble() }.toFloat()
        var cross = 0
        for (i in e.indices) for (j in 0 until i) {
            if (setOf(e[i].from, e[i].to, e[j].from, e[j].to).size < 4) continue
            val (a, b) = at.getValue(e[i].from) to at.getValue(e[i].to); val (c, f) = at.getValue(e[j].from) to at.getValue(e[j].to)
            fun side(p: Node, q: Node, r: Node) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
            if (side(a, b, c) * side(a, b, f) < 0 && side(c, f, a) * side(c, f, b) < 0) cross++
        }
        return hidden(d) * 10_000f + cross * 400f + length
    }

    /** How many arrows run behind a box they don't belong to. */
    fun hidden(d: Design): Int {
        val at = d.nodes.associateBy { it.id }
        return d.edges.sumOf { e ->
            val a = at.getValue(e.from); val b = at.getValue(e.to)
            d.nodes.count { n -> n.id != e.from && n.id != e.to && (1..39).any { i ->
                val t = i / 40f; abs(a.x + (b.x - a.x) * t - n.x) < W / 2 + 3 && abs(a.y + (b.y - a.y) * t - n.y) < H / 2 + 3
            } }
        }
    }
}
