package local.crux

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CruxTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) { App(model) }
                }
            }
        }
    }
}

@Composable
private fun App(m: AppModel) {
    BackHandler(m.stack.size > 1) { m.back() }
    val s = m.stack.last()
    key(m.stack.size, s) {
        when (s) {
            Screen.Home -> HomeScreen(m)
            Screen.Problems -> ProblemsScreen(m)
            Screen.Concepts -> ConceptsScreen(m)
            Screen.Stats -> StatsScreen(m)
            is Screen.Drills -> DrillsScreen(m, s)
            is Screen.ProblemPage -> ProblemScreen(m, m.bank.problemById.getValue(s.id))
            is Screen.Guided -> GuidedScreen(m, m.bank.problemById.getValue(s.id))
            is Screen.Stages -> StagesScreen(m, m.bank.problemById.getValue(s.id))
            is Screen.Recall -> RecallScreen(m, m.bank.problemById.getValue(s.id))
            is Screen.Build -> BuildScreen(m, m.bank.problemById.getValue(s.id))
            is Screen.Reference -> ReferenceScreen(m, m.bank.problemById.getValue(s.id))
            Screen.Mock -> MockScreen(m)
        }
    }
}

data class Tones(val good: Color, val goodBg: Color, val bad: Color, val badBg: Color)

val tones @Composable get() = if (isSystemInDarkTheme()) Tones(Color(0xFF7FD6A2), Color(0xFF17342A), Color(0xFFFF9B8E), Color(0xFF3F2120))
    else Tones(Color(0xFF1B6B43), Color(0xFFDDF3E5), Color(0xFFA5352A), Color(0xFFFCE4E0))

@Composable
fun CruxTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFF2B84B), onPrimary = Color(0xFF2B1D00), primaryContainer = Color(0xFF4A3710), onPrimaryContainer = Color(0xFFFFE2AB),
        background = Color(0xFF14161B), onBackground = Color(0xFFE8EAF0), surface = Color(0xFF14161B), onSurface = Color(0xFFE8EAF0),
        surfaceVariant = Color(0xFF23262E), onSurfaceVariant = Color(0xFFB4B9C6), surfaceContainerLow = Color(0xFF1C1F26), surfaceContainerHighest = Color(0xFF23262E),
        outline = Color(0xFF5A6070), outlineVariant = Color(0xFF353944), secondaryContainer = Color(0xFF353944), onSecondaryContainer = Color(0xFFE8EAF0),
    ) else lightColorScheme(
        primary = Color(0xFF7A5200), onPrimary = Color.White, primaryContainer = Color(0xFFFFDF9F), onPrimaryContainer = Color(0xFF271900),
        background = Color(0xFFFAFAFC), onBackground = Color(0xFF1A1C22), surface = Color(0xFFFAFAFC), onSurface = Color(0xFF1A1C22),
        surfaceVariant = Color(0xFFE9EBF1), onSurfaceVariant = Color(0xFF50566A), surfaceContainerLow = Color.White, surfaceContainerHighest = Color(0xFFE9EBF1),
        outline = Color(0xFF888EA0), outlineVariant = Color(0xFFD3D7E1), secondaryContainer = Color(0xFFE1E5F0), onSecondaryContainer = Color(0xFF1A1C22),
    )
    MaterialTheme(colors, content = content)
}
