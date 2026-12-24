package local.crux

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun Bar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Title bar, scrolling body, and an optional footer that stays within thumb reach. */
@Composable
fun Page(title: String, onBack: () -> Unit, footer: (@Composable ColumnScope.() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Bar(title, onBack, actions)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), content = body)
        if (footer != null) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(8.dp), content = footer)
    }
}

@Composable
fun Panel(onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, border: Color = MaterialTheme.colorScheme.outlineVariant, enabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp); val stroke = BorderStroke(1.dp, border)
    val inner = @Composable { Column(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(4.dp), content = content) }
    if (onClick != null) Surface(onClick, Modifier.fillMaxWidth(), enabled, shape, color, border = stroke, content = inner)
    else Surface(Modifier.fillMaxWidth(), shape, color, border = stroke, content = inner)
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Head(text: String) = Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)

@Composable
fun Big(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled, shape = RoundedCornerShape(14.dp)) { Text(text, style = MaterialTheme.typography.titleMedium) }

@Composable
fun Meter(value: Float) {
    val c = when { value < .45f -> tones.bad; value < .7f -> MaterialTheme.colorScheme.primary; else -> tones.good }
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(value.coerceIn(.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(c))
    }
}

/** Current time that ticks every second while on screen. */
@Composable
fun now(): Long {
    var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); t = System.currentTimeMillis() } }
    return t
}

fun clock(ms: Long): String { val s = kotlin.math.abs(ms) / 1000; return (if (ms < 0) "+" else "") + "%d:%02d".format(s / 60, s % 60) }

/** Ticking off what you covered is how recall and mock answers are scored. */
@Composable
fun CheckRow(text: String, why: String, on: Boolean, onColor: Color = tones.goodBg, toggle: () -> Unit) =
    Panel(toggle, if (on) onColor else MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(verticalAlignment = Alignment.Top) {
            Checkbox(on, { toggle() }, Modifier.size(28.dp).padding(end = 8.dp))
            Column { Text(text, style = MaterialTheme.typography.bodyLarge); if (why.isNotEmpty()) Quiet(why) }
        }
    }
