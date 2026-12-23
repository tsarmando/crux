package local.crux.core

import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.random.Random

/** Endless back-of-envelope questions. Options are far enough apart that rounding never decides the answer. */
object Numbers {
    private val templates: List<(Random) -> Drill> = listOf(
        { r ->
            val dau = pick(r, 1e6, 5e6, 20e6, 100e6, 500e6); val per = pick(r, 2.0, 10.0, 50.0)
            q("qps", "${n(dau)} daily users each make ${n(per)} requests a day. Average requests per second?", dau * per / 1e5, "/s", r,
                "A day is 86,400 s, so call it 100k. ${n(dau)} × ${n(per)} = ${n(dau * per)} a day, ÷ 100k ≈ ${n(dau * per / 1e5)}/s. Peak is usually 2-5x that.")
        },
        { r ->
            val per = pick(r, 1e6, 10e6, 100e6, 1e9); val size = pick(r, 200.0, 1e3, 10e3, 500e3)
            q("store", "${n(per)} new items a day at ${bytes(size)} each. Raw storage after a year?", per * size * 365, "B", r,
                "${n(per)} × ${bytes(size)} = ${bytes(per * size)} a day. × 365 (call it 400) ≈ ${bytes(per * size * 365)}. Triple it for 3 replicas.")
        },
        { r ->
            val qps = pick(r, 1e3, 10e3, 100e3); val size = pick(r, 2e3, 50e3, 1e6)
            q("band", "${n(qps)} responses a second at ${bytes(size)} each. Outbound bandwidth in bits per second?", qps * size * 8, "bps", r,
                "${n(qps)} × ${bytes(size)} = ${bytes(qps * size)}/s. × 8 bits ≈ ${bps(qps * size * 8)}. A single server NIC is typically 10-100 Gbps, so this tells you if you need a CDN.")
        },
        { r ->
            val qps = pick(r, 20e3, 200e3, 2e6); val one = pick(r, 500.0, 2e3, 5e3)
            q("servers", "Peak is ${n(qps)} requests/s and one server handles ${n(one)}/s. Servers needed, running each at about half load?", qps / one * 2, "", r,
                "${n(qps)} ÷ ${n(one)} = ${n(qps / one)}. Double it for headroom: ${n(qps / one * 2)}. The spare half is what survives a zone failure or a spike.")
        },
        { r ->
            val rps = pick(r, 1e3, 10e3, 50e3); val lat = pick(r, 0.02, 0.1, 0.5)
            q("little", "${n(rps)} requests/s, each taking ${(lat * 1000).toInt()} ms. How many are in flight at once?", rps * lat, "", r,
                "Little's law: in flight = rate × time = ${n(rps)} × $lat s = ${n(rps * lat)}. If latency doubles, so do the threads or connections you need.")
        },
        { r ->
            val total = pick(r, 100e12, 1e15, 20e15); val shard = pick(r, 1e12, 2e12, 5e12)
            q("shards", "You store ${bytes(total)} and keep each shard under ${bytes(shard)}. How many shards, before replicas?", total / shard, "", r,
                "${bytes(total)} ÷ ${bytes(shard)} = ${n(total / shard)}. Check write rate per shard too: storage and throughput can give different answers, and you need the bigger one.")
        },
        { r ->
            val items = pick(r, 10e6, 100e6, 1e9); val size = pick(r, 1e3, 5e3, 20e3)
            q("cache", "${n(items)} items at ${bytes(size)} each. Memory to cache the hottest 20%?", items * size * 0.2, "B", r,
                "${n(items)} × ${bytes(size)} = ${bytes(items * size)}. 20% is ${bytes(items * size * 0.2)}. One cache node holds roughly 50-500 GB, so you can see if one box is enough.")
        },
        { r ->
            val (nines, min) = listOf("99%" to 5256.0, "99.9%" to 525.6, "99.99%" to 52.56, "99.999%" to 5.256).random(r)
            q("nines", "An SLO of $nines allows about how much downtime a year?", min, "min", r,
                "A year is about 525,600 minutes. $nines leaves ${time(min)}. At four nines a human can't respond in time, so failover must be automatic.")
        },
        { r ->
            val size = pick(r, 1e9, 10e9, 100e9); val bps = pick(r, 100e6, 1e9, 10e9)
            q("xfer", "How long to move ${bytes(size)} over a ${bps(bps)} link?", size * 8 / bps / 60, "min", r,
                "${bytes(size)} × 8 = ${bps(size * 8).dropLast(2)}. ÷ ${bps(bps)} = ${time(size * 8 / bps / 60)} at best. Real links reach maybe 70% of that.")
        },
        { r ->
            val users = pick(r, 1e6, 10e6, 50e6); val per = pick(r, 50e3, 100e3, 500e3)
            q("conns", "${n(users)} users hold open connections and one gateway handles ${n(per)}. How many gateways, before spares?", users / per, "", r,
                "${n(users)} ÷ ${n(per)} = ${n(users / per)}. Also ask what happens when one dies: ${n(per)} clients reconnect at once.")
        },
    )

    fun next(r: Random) = templates.random(r)(r)

    private fun pick(r: Random, vararg x: Double) = x[r.nextInt(x.size)]

    private fun q(key: String, text: String, value: Double, unit: String, r: Random, why: String): Drill {
        // Neighbours are always 10x apart, with the true answer at a random rank.
        val rank = r.nextInt(4)
        val opts = (0..3).map { i -> value * 10.0.pow(i - rank) }.map { v ->
            Opt("≈ " + when (unit) { "B" -> bytes(v); "min" -> time(v); "/s" -> n(v) + unit; "bps" -> bps(v); else -> n(v) }, v == value)
        }
        return Drill("num:$key", Skill.Estimate, Kind.Single, text, opts, "Napkin math: round everything", why, fixedOrder = true)
    }

    private fun trim(v: Double) = when {
        v >= 9.95 -> v.roundToLong().toString()
        v >= 0.995 -> ((v * 10).roundToLong() / 10.0).toString().removeSuffix(".0")
        else -> ((v * 1000).roundToLong() / 1000.0).toString()
    }

    fun n(v: Double) = when { v >= 0.9995e15 -> "%,d".format((v / 1e12).roundToLong()) + "T"; v >= 0.9995e12 -> trim(v / 1e12) + "T"; v >= 0.9995e9 -> trim(v / 1e9) + "B"; v >= 0.9995e6 -> trim(v / 1e6) + "M"; v >= 0.9995e3 -> trim(v / 1e3) + "k"; else -> trim(v) }

    /** Bits per second use G where counts use B. */
    fun bps(v: Double) = n(v).replace("B", "G") + "bps"

    fun bytes(v: Double): String {
        val u = listOf("B", "KB", "MB", "GB", "TB", "PB", "EB"); var x = v; var i = 0
        while (x >= 999.5 && i < u.lastIndex) { x /= 1000; i++ }
        return "${trim(x)} ${u[i]}"
    }

    fun time(min: Double): String = when {
        min >= 1440 -> "${trim(min / 1440)} days"; min >= 60 -> "${trim(min / 60)} hours"; min >= 1 -> "${trim(min)} min"
        min >= 1.0 / 60 -> "${trim(min * 60)} s"; else -> "${trim(min * 60_000)} ms"
    }
}
