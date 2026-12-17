import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

private fun toHsv(rgb: Int): FloatArray {
    val r = (rgb shr 16 and 255) / 255f; val g = (rgb shr 8 and 255) / 255f; val b = (rgb and 255) / 255f
    val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
    val h = when {
        d == 0f -> 0f
        mx == r -> 60f * (((g - b) / d) % 6f)
        mx == g -> 60f * ((b - r) / d + 2f)
        else -> 60f * ((r - g) / d + 4f)
    }.let { if (it < 0) it + 360f else it }
    return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
}

private fun hexOf(h: Float, s: Float, v: Float): String = "#%06X".format(Color.hsv(h, s, v).let {
    ((it.red * 255).toInt() shl 16) or ((it.green * 255).toInt() shl 8) or (it.blue * 255).toInt()
})

/** Barra con degradado que se arrastra: devuelve un valor 0..1. */
@Composable
private fun GradientBar(value: Float, colors: List<Color>, thumb: Color, onChange: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().height(32.dp)) {
        val w = maxWidth
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(Brush.horizontalGradient(colors))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val d = awaitFirstDown()
                        onChange((d.position.x / size.width).coerceIn(0f, 1f))
                        drag(d.id) { onChange((it.position.x / size.width).coerceIn(0f, 1f)); it.consume() }
                    }
                },
        )
        Box(
            Modifier.offset(x = (w - 28.dp) * value + 0.dp, y = 2.dp).size(28.dp)
                .shadow(3.dp, CircleShape).clip(CircleShape).background(thumb).border(3.dp, cs.surface, CircleShape),
        )
    }
}

private val presets = listOf("#EF5350", "#FF7043", "#FFCA28", "#9CCC65", "#26A69A", "#29B6F6", "#5C6BC0", "#AB47BC", "#EC407A", "#8D6E63", "#78909C")

/** Selector de color visual: matiz, saturación y brillo, más una fila de colores rápidos. */
@Composable
fun ColorPicker(hex: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val parsed = hex.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)
    var hsv by remember { mutableStateOf(parsed?.let { toHsv(it) } ?: floatArrayOf(260f, 0.55f, 0.85f)) }
    // Si el texto cambia desde fuera (escrito a mano), se sincroniza el selector.
    LaunchedEffect(hex) {
        if (parsed != null && !hexOf(hsv[0], hsv[1], hsv[2]).equals("#%06X".format(parsed), true)) hsv = toHsv(parsed)
    }
    fun set(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2]) { hsv = floatArrayOf(h, s, v); onChange(hexOf(h, s, v)) }
    val cur = Color.hsv(hsv[0], hsv[1], hsv[2])

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Matiz", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        GradientBar(hsv[0] / 360f, (0..6).map { Color.hsv(it * 60f, 1f, 1f) }, Color.hsv(hsv[0], 1f, 1f)) { set(h = it * 360f) }
        Text("Intensidad del color", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        GradientBar(hsv[1], listOf(Color.hsv(hsv[0], 0f, hsv[2]), Color.hsv(hsv[0], 1f, hsv[2])), cur) { set(s = it) }
        Text("Brillo", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        GradientBar(hsv[2], listOf(Color.Black, Color.hsv(hsv[0], hsv[1], 1f)), cur) { set(v = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            presets.forEach { p ->
                val c = Color(0xFF000000.toInt() or p.removePrefix("#").toInt(16))
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(c)
                        .border(if (parsed != null && "#%06X".format(parsed) == p) 3.dp else 0.dp, cs.onSurface, CircleShape)
                        .clickable { hsv = toHsv(p.removePrefix("#").toInt(16)); onChange(p) },
                )
            }
        }
    }
}
