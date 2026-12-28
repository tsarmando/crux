package local.crux

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import local.crux.core.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** An arrow between two boxes given by their top-left corners, stopping at the edge of the target. Sizes are in pixels. */
fun DrawScope.arrow(a: Offset, b: Offset, w: Float, h: Float, twoWay: Boolean, color: Color, unit: Float) {
    var s = a + Offset(w / 2, h / 2); var t = b + Offset(w / 2, h / 2)
    val ang = atan2(t.y - s.y, t.x - s.x)
    if (twoWay) { val o = Offset(-sin(ang), cos(ang)) * (7 * unit); s += o; t += o }
    val dx = abs(cos(ang)); val dy = abs(sin(ang))
    t -= Offset(cos(ang), sin(ang)) * min(if (dx > .001f) w / 2 / dx else 1e6f, if (dy > .001f) h / 2 / dy else 1e6f)
    drawLine(color, s, t, 2 * unit)
    val q = 9 * unit
    drawPath(Path().apply { moveTo(t.x, t.y); lineTo(t.x - q * cos(ang - .45f), t.y - q * sin(ang - .45f)); lineTo(t.x - q * cos(ang + .45f), t.y - q * sin(ang + .45f)); close() }, color)
}

@Composable
fun Drawing(g: OnePager) {
    val d = remember(g) { Layout.arrange(g.design) }
    val byId = d.nodes.associateBy { it.id }
    val scale = LocalDensity.current.fontScale
    val said = d.edges.joinToString(". ") { "${g.labels[it.from]} to ${g.labels[it.to]}" }
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = "Diagram. $said" }) {
        val sx = (maxWidth.value - Layout.W) / (Layout.WIDTH - Layout.W); val line = MaterialTheme.colorScheme.outline
        Box(Modifier.fillMaxWidth().height((d.nodes.maxOf { it.y } + Layout.H).dp)) {
            Canvas(Modifier.matchParentSize()) {
                val u = density
                fun at(id: Int) = byId.getValue(id).let { Offset(it.x * sx * u, it.y * u) }
                d.edges.forEach { arrow(at(it.from), at(it.to), Layout.W * u, Layout.H * u, Edge(it.to, it.from) in d.edges, line, u) }
            }
            d.nodes.forEach { n ->
                Column(
                    Modifier.offset((n.x * sx).dp, n.y.dp).size(Layout.W.dp, Layout.H.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                        .border(1.dp, if (n.copies) MaterialTheme.colorScheme.primary else line, RoundedCornerShape(10.dp)).padding(horizontal = 4.dp),
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Text(g.labels.getValue(n.id), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2)
                    val marks = listOfNotNull("copies".takeIf { n.copies }, "shards".takeIf { n.shards }).joinToString(" + ")
                    // A label that wraps leaves no room for a second line. The border still marks the copies.
                    if (marks.isNotEmpty() && g.labels.getValue(n.id).length * scale <= 15) Text(marks, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String, lead: String? = null) = Row {
    Text("•", Modifier.width(16.dp))
    Text(buildAnnotatedString { if (lead != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("$lead ") }; append(text) })
}

@Composable
private fun Sub(text: String) = Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

@Composable
private fun Part(n: Int, title: String) = Text("$n. $title", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)

/** The verdict word that opens a mid-design answer. */
fun verdict(d: Drill) = when (d.options.indexOfFirst { it.right }) { 0 -> "Keep." 1 -> "Patch." else -> "Backtrack." }
fun fact(d: Drill) = d.question.removePrefix("You're mid-design. New fact: ").replaceFirstChar { it.uppercase() }

/** The full design on one page, in the same four parts as the mock. */
@Composable
fun ReferenceScreen(m: AppModel, p: Problem) {
    val g = m.bank.pages.getValue(p.id); val w = m.bank.walks.getValue(p.id)
    Page("Full design", m::back) {
        Text(p.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Quiet(p.prompt)
        Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text("The crux", style = MaterialTheme.typography.labelLarge); Text(p.crux.text, fontWeight = FontWeight.SemiBold); Text(p.crux.why) }

        Part(1, "Requirements")
        Sub("Background"); Text(g.background)
        Sub("Questions that shape the design"); w.useful.forEach { Bullet(w.leadsTo(it), it.ask) }
        Sub("It has to"); p.functional.filter { it.right }.forEach { Bullet(it.text) }
        Sub("Hard requirements"); Quiet("The design fails without these."); g.hard.forEach { Bullet(it) }
        Sub("Soft requirements"); Quiet("Targets you can negotiate."); g.soft.forEach { Bullet(it) }
        Sub("Out of scope"); p.functional.filter { !it.right }.forEach { Bullet(it.why, "${it.text}.") }
        Sub("Numbers")
        p.drills.filter { it.skill == Skill.Estimate }.forEach { Bullet(it.explain, "${it.question} ${it.options.first { o -> o.right }.text}.") }
        g.numbers.forEach { Bullet(it) }

        Part(2, "Design")
        Drawing(g)
        if (g.design.nodes.any { it.copies }) Quiet("Highlighted boxes need several copies. Object stores and CDNs bring their own, and losing a cache should only make things slower.")
        Sub("How it works"); g.how.forEach { Bullet(it) }
        Sub("API and data"); p.data.forEach { Bullet(it.substringAfter(": "), it.substringBefore(": ") + ":") }

        Part(3, "Tradeoffs")
        g.alternatives.forEach { a -> Panel { Text(a.chosen, fontWeight = FontWeight.SemiBold); Quiet("Instead of: ${a.other.replaceFirstChar { it.lowercase() }}"); Text(a.why) } }
        Sub("What this design gives up"); Text(g.cost)
        Sub("Bottlenecks"); p.bottlenecks.filter { it.right }.forEach { Bullet(it.why, "${it.text}.") }
        Sub("When it breaks")
        p.drills.filter { it.skill == Skill.Failure }.forEach { d -> Bullet("${d.options.first { it.right }.text}. ${d.explain}", d.question) }
        g.failures.forEach { Bullet(it.why, it.text) }

        Part(4, "Mid-design questions")
        Quiet("Some of these describe a different starting design, so you can practise spotting a wrong turn.")
        p.drills.filter { it.skill == Skill.Backtrack }.forEach { d -> Panel { Text(fact(d), fontWeight = FontWeight.SemiBold); Text(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(verdict(d)) }; append(" ${d.explain}") }) } }
        Panel(color = MaterialTheme.colorScheme.primaryContainer) { Text("Carry to other problems", style = MaterialTheme.typography.labelLarge); Text(p.takeaway) }
        Spacer(Modifier.height(16.dp))
    }
}
