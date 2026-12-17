import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Shape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Formas "expresivas" M3E hechas a mano (galleta, flor, trébol, sol...). Son un círculo
 * con ondulaciones: r(θ) = R · (1 + amplitud · cos(lados · θ)).
 */
fun wavyShape(sides: Int, amplitude: Float, rotationDeg: Float = 0f): Shape = GenericShape { size, _ ->
    val cx = size.width / 2f
    val cy = size.height / 2f
    val base = min(size.width, size.height) / 2f / (1f + amplitude)
    val steps = 240
    val rot = (rotationDeg * PI / 180.0).toFloat()
    for (i in 0..steps) {
        val t = (i.toFloat() / steps) * (2f * PI.toFloat())
        val r = base * (1f + amplitude * cos(sides * t))
        val x = cx + r * cos(t + rot)
        val y = cy + r * sin(t + rot)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

object ExpressiveShapes {
    /** Galleta de 9 lados, suave. */
    val Cookie9 = wavyShape(9, 0.055f)
    /** Galleta de 12 lados, muy suave ("sol"). */
    val Sunny = wavyShape(12, 0.04f)
    /** Flor de 8 pétalos. */
    val Flower = wavyShape(8, 0.11f)
    /** Trébol de 4 hojas. */
    val Clover4 = wavyShape(4, 0.13f, rotationDeg = 45f)
    /** Pétalo de 6 lados. */
    val Burst6 = wavyShape(6, 0.08f)
    /** Casi círculo con 5 lados (guijarro). */
    val Pebble5 = wavyShape(5, 0.05f, rotationDeg = -90f)
}
