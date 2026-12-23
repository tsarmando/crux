package local.crux.core

enum class Part(val key: String, val label: String, val store: Boolean = false) {
    Client("client", "Client"), Cdn("cdn", "CDN"), Gateway("gateway", "Load balancer"), Service("service", "Service"),
    Socket("socket", "Push gateway"), Worker("worker", "Worker"), Queue("queue", "Queue / log"), Stream("stream", "Stream proc."),
    Cache("cache", "Cache"), Sql("sql", "SQL DB", true), Kv("kv", "KV store", true), Blob("blob", "Object store", true),
    Search("search", "Search index", true), Warehouse("warehouse", "Warehouse", true),
    Coord("coord", "Coordinator"), Scheduler("scheduler", "Scheduler");

    companion object { fun of(k: String) = entries.firstOrNull { it.key == k } }
}

data class Node(val id: Int, val part: Part, val x: Float, val y: Float, val copies: Boolean = false, val shards: Boolean = false)
data class Edge(val from: Int, val to: Int)

data class Design(val nodes: List<Node> = emptyList(), val edges: List<Edge> = emptyList()) {
    fun add(part: Part, x: Float, y: Float) = copy(nodes = nodes + Node((nodes.maxOfOrNull { it.id } ?: 0) + 1, part, x, y))
    fun remove(id: Int) = Design(nodes.filter { it.id != id }, edges.filter { it.from != id && it.to != id })
    fun edit(id: Int, f: (Node) -> Node) = copy(nodes = nodes.map { if (it.id == id) f(it) else it })
    /** Connects two nodes, or disconnects them if that arrow already exists. */
    fun toggle(from: Int, to: Int) = Edge(from, to).let { e -> if (from == to) this else copy(edges = if (e in edges) edges - e else edges + e) }

    fun encode() = nodes.joinToString("\n") { "n ${it.id} ${it.part.key} ${it.x} ${it.y} ${it.copies} ${it.shards}" } + "\n" + edges.joinToString("\n") { "e ${it.from} ${it.to}" }

    companion object {
        fun decode(s: String): Design {
            var d = Design()
            s.lines().map { it.split(" ") }.forEach { p ->
                if (p[0] == "n" && p.size == 7) Part.of(p[2])?.let { d = d.copy(nodes = d.nodes + Node(p[1].toInt(), it, p[3].toFloat(), p[4].toFloat(), p[5].toBoolean(), p[6].toBoolean())) }
                if (p[0] == "e" && p.size == 3) d = d.copy(edges = d.edges + Edge(p[1].toInt(), p[2].toInt()))
            }
            return d
        }
    }
}

/** One acceptable part, optionally required to be replicated (*rep) or sharded (*shard). */
data class Alt(val part: Part, val rep: Boolean, val shard: Boolean) {
    fun matches(n: Node) = n.part == part && (!rep || n.copies) && (!shard || n.shards)
    val label get() = part.label + listOfNotNull("replicated".takeIf { rep }, "sharded".takeIf { shard }).joinToString(", ").let { if (it.isEmpty()) "" else " ($it)" }
}

/** One step of a path: any of these alternatives will do. */
data class Hop(val alts: List<Alt>) {
    fun matches(n: Node) = alts.any { it.matches(n) }
    val label get() = alts.joinToString(" or ") { it.label }
}

/** A path the design must contain, e.g. "client>service>sql/kv*rep". Other nodes may sit in between. */
data class Need(val hops: List<Hop>) {
    fun met(d: Design): Boolean {
        var at = d.nodes.filter { hops[0].matches(it) }.map { it.id }.toSet()
        for (h in hops.drop(1)) {
            val reach = reachable(d, at)
            at = d.nodes.filter { it.id in reach && h.matches(it) }.map { it.id }.toSet()
        }
        return at.isNotEmpty()
    }

    val label get() = hops.joinToString(" → ") { it.label }

    companion object {
        fun parse(s: String, at: String) = Need(s.split(">").map { h ->
            Hop(h.trim().split("/").map { a ->
                val f = a.split("*")
                f.drop(1).forEach { if (it != "rep" && it != "shard") throw ContentError("$at: unknown flag *$it") }
                Alt(Part.of(f[0]) ?: throw ContentError("$at: unknown part '${f[0]}'"), "rep" in f, "shard" in f)
            })
        })

        private fun reachable(d: Design, from: Set<Int>): Set<Int> {
            val seen = mutableSetOf<Int>(); val todo = ArrayDeque(from)
            while (todo.isNotEmpty()) { val n = todo.removeFirst(); d.edges.filter { it.from == n && seen.add(it.to) }.forEach { todo += it.to } }
            return seen
        }
    }
}

object Review {
    /** Questions an interviewer would ask about the drawing itself, whatever the problem. */
    fun smells(d: Design): List<String> = buildList {
        val byId = d.nodes.associateBy { it.id }
        fun out(n: Node) = d.edges.filter { it.from == n.id }.mapNotNull { byId[it.to] }
        fun into(n: Node) = d.edges.filter { it.to == n.id }.mapNotNull { byId[it.from] }
        d.nodes.filter { out(it).isEmpty() && into(it).isEmpty() }.forEach { add("${it.part.label} isn't connected to anything. What is it for?") }
        d.nodes.filter { it.part == Part.Client && out(it).any { o -> o.part.store && o.part != Part.Blob } }
            .forEach { _ -> add("The client talks straight to a database. Who checks permissions and limits load?") }
        d.nodes.filter { it.part == Part.Queue && into(it).isNotEmpty() && out(it).isEmpty() }.forEach { _ -> add("Something writes to the queue, but who reads it?") }
        d.nodes.filter { it.part == Part.Queue && into(it).isEmpty() && out(it).isNotEmpty() }.forEach { _ -> add("The queue has readers but nothing writes to it.") }
        d.nodes.filter { it.part == Part.Cache && into(it).isEmpty() && out(it).isNotEmpty() }.forEach { _ -> add("Nothing reads the cache. Which request does it speed up?") }
        if (d.nodes.any { it.part == Part.Cache } && d.nodes.none { it.part.store }) add("There's a cache but no source of truth behind it. What happens on a restart?")
    }.distinct()

    fun unmet(d: Design, s: Stage) = s.needs.filter { !it.met(d) }

    /** Too many boxes before the simple version works is how you end up unable to backtrack. */
    fun tooDeep(d: Design, stage: Int, s: Stage) = stage == 0 && d.nodes.size > s.needs.flatMap { it.hops }.map { h -> h.alts.map { it.part } }.distinct().size + 3 && unmet(d, s).isNotEmpty()

    /** Paths from the stages so far that stop working if this node dies. Replicated nodes survive. */
    fun kill(d: Design, id: Int, stages: List<Stage>): List<Need> {
        if (d.nodes.first { it.id == id }.copies) return emptyList()
        val after = d.remove(id)
        return stages.flatMap { it.needs }.distinct().filter { it.met(d) && !it.met(after) }
    }
}
