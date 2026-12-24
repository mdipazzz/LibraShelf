import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Cómo se pinta el fondo de las pantallas con banner (HowLongToBeat, Logros…). */
enum class BackdropMode(val label: String) {
    blur("Desenfoque"), solid("Sólido"), gradient("Degradado"), aurora("Aurora"),
}

object Backdrop {
    private var modeS by mutableStateOf(runCatching { BackdropMode.valueOf(Prefs.str("backdrop_mode", "blur")) }.getOrDefault(BackdropMode.blur))
    var mode: BackdropMode get() = modeS; set(v) { modeS = v; Prefs.put("backdrop_mode", v.name) }
}

/**
 * Fondo a pantalla completa para las pantallas de un juego. Elige según el ajuste Configuración → Apariencia:
 * imagen desenfocada, color sólido, degradado con el color del tema o "Aurora" (fluido y animado, sacado de la portada).
 */
@Composable
fun ScreenBackdrop(src: String?, modifier: Modifier = Modifier.fillMaxSize()) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.background(cs.surface).clipToBounds()) {
        when (Backdrop.mode) {
            BackdropMode.blur -> {
                GameImage(src, "", 900, Modifier.fillMaxSize().blur(UiSettings.heroBlur.dp, BlurredEdgeTreatment.Unbounded), androidx.compose.foundation.shape.RoundedCornerShape(0.dp))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), cs.surface.copy(alpha = 0.92f)))))
            }
            BackdropMode.solid -> Box(Modifier.fillMaxSize().background(cs.surfaceContainer))
            BackdropMode.gradient -> Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(cs.primaryContainer.copy(alpha = 0.55f), cs.surfaceContainer, cs.surface))))
            BackdropMode.aurora -> {
                KawarpBackground(src, Modifier.fillMaxSize(), speedScale = 0.3f)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = UiSettings.auroraDim)))
            }
        }
    }
}
