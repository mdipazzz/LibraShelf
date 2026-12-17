import androidx.compose.ui.graphics.Color
import kotlin.math.*

/**
 * Espacio de color HCT de Material (CAM16 + tono L*): permite generar las paletas tonales oficiales de M3
 * (tonalSpot), igual que la versión Flutter.
 */
object Hct {
    private val M16 = arrayOf(doubleArrayOf(0.401288, 0.650173, -0.051461), doubleArrayOf(-0.250268, 1.204414, 0.045854), doubleArrayOf(-0.002079, 0.048952, 0.953127))
    private val M16INV = arrayOf(doubleArrayOf(1.86206786, -1.01125463, 0.14918677), doubleArrayOf(0.38752654, 0.62144744, -0.00897398), doubleArrayOf(-0.01584150, -0.03412294, 1.04996444))
    private val TO_XYZ = arrayOf(doubleArrayOf(0.41233895, 0.35762064, 0.18051042), doubleArrayOf(0.2126, 0.7152, 0.0722), doubleArrayOf(0.01932141, 0.11916382, 0.95034478))
    private val FROM_XYZ = arrayOf(
        doubleArrayOf(3.2413774792388685, -1.5376652402851851, -0.49885366846268053),
        doubleArrayOf(-0.9691452513005321, 1.8758853451067872, 0.04156585616912061),
        doubleArrayOf(0.05562093689691305, -0.20395524564742123, 1.0571799111220335),
    )
    private val WHITE = doubleArrayOf(95.047, 100.0, 108.883)

    private fun yFromL(l: Double): Double = if (l > 8.0) 100.0 * ((l + 16.0) / 116.0).pow(3) else 100.0 * l / 903.2962962962963

    // Condiciones de visión estándar de sRGB
    private val la = 200.0 / PI * yFromL(50.0) / 100.0
    private val n = yFromL(50.0) / WHITE[1]
    private val z = 1.48 + sqrt(n)
    private val nbb = 0.725 / n.pow(0.2)
    private val cc = 0.69
    private val nc = 1.0
    private val fl: Double
    private val rgbD: DoubleArray
    private val aw: Double

    init {
        val k = 1.0 / (5.0 * la + 1.0)
        val k4 = k * k * k * k
        fl = k4 * la + 0.1 * (1.0 - k4) * (1.0 - k4) * cbrt(5.0 * la)
        val d = (1.0 * (1.0 - (1.0 / 3.6) * exp((-la - 42.0) / 92.0))).coerceIn(0.0, 1.0)
        val rw = mul(M16, WHITE)
        rgbD = DoubleArray(3) { d * (100.0 / rw[it]) + 1.0 - d }
        val af = DoubleArray(3) { (fl * rgbD[it] * rw[it] / 100.0).pow(0.42) }
        val a = DoubleArray(3) { 400.0 * af[it] / (af[it] + 27.13) }
        aw = (40.0 * a[0] + 20.0 * a[1] + a[2]) / 20.0 * nbb
    }

    private fun mul(m: Array<DoubleArray>, v: DoubleArray) =
        DoubleArray(3) { m[it][0] * v[0] + m[it][1] * v[1] + m[it][2] * v[2] }

    private fun lin(c: Double): Double { val v = c.coerceIn(0.0, 1.0); return 100.0 * if (v <= 0.040449936) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
    private fun delin(c: Double): Double { val v = (c / 100.0).coerceIn(0.0, 1.0); return if (v <= 0.0031308) 12.92 * v else 1.055 * v.pow(1.0 / 2.4) - 0.055 }

    /** Matiz y croma CAM16 de un color (los dos valores que usa el algoritmo de puntuación de colores semilla). */
    fun hueChromaOf(color: Color): Pair<Double, Double> {
        val xyz = mul(TO_XYZ, doubleArrayOf(lin(color.red.toDouble()), lin(color.green.toDouble()), lin(color.blue.toDouble())))
        val rgbC = mul(M16, xyz)
        val a = DoubleArray(3) {
            val d = rgbD[it] * rgbC[it]
            val f = (fl * abs(d) / 100.0).pow(0.42)
            sign(d) * 400.0 * f / (f + 27.13)
        }
        val aa = a[0] - 12.0 * a[1] / 11.0 + a[2] / 11.0
        val b = (a[0] + a[1] - 2.0 * a[2]) / 9.0
        val deg = atan2(b, aa) * 180.0 / PI
        val hue = if (deg < 0) deg + 360.0 else deg
        val u = (20.0 * a[0] + 20.0 * a[1] + 21.0 * a[2]) / 20.0
        val ac = (40.0 * a[0] + 20.0 * a[1] + a[2]) / 20.0 * nbb
        val j = 100.0 * (ac / aw).coerceAtLeast(0.0).pow(cc * z)
        val eHue = 0.25 * (cos(Math.toRadians(hue) + 2.0) + 3.8)
        val p1 = 50000.0 / 13.0 * eHue * nc * nbb
        val t = p1 * sqrt(aa * aa + b * b) / (u + 0.305)
        val alpha = t.coerceAtLeast(0.0).pow(0.9) * (1.64 - 0.29.pow(n)).pow(0.73)
        return hue to alpha * sqrt(j / 100.0)
    }

    /** Matiz CAM16 (0..360) de un color. */
    fun hueOf(color: Color): Double {
        val xyz = mul(TO_XYZ, doubleArrayOf(lin(color.red.toDouble()), lin(color.green.toDouble()), lin(color.blue.toDouble())))
        val rgbC = mul(M16, xyz)
        val a = DoubleArray(3) {
            val d = rgbD[it] * rgbC[it]
            val f = (fl * abs(d) / 100.0).pow(0.42)
            sign(d) * 400.0 * f / (f + 27.13)
        }
        val aa = a[0] - 12.0 * a[1] / 11.0 + a[2] / 11.0
        val b = (a[0] + a[1] - 2.0 * a[2]) / 9.0
        val deg = atan2(b, aa) * 180.0 / PI
        return if (deg < 0) deg + 360.0 else deg
    }

    private fun xyzFromJch(j: Double, c: Double, h: Double): DoubleArray {
        val alpha = if (c == 0.0 || j == 0.0) 0.0 else c / sqrt(j / 100.0)
        val t = (alpha / (1.64 - 0.29.pow(n)).pow(0.73)).pow(1.0 / 0.9)
        val hr = h * PI / 180.0
        val eHue = 0.25 * (cos(hr + 2.0) + 3.8)
        val ac = aw * (j / 100.0).pow(1.0 / (cc * z))
        val p1 = 50000.0 / 13.0 * eHue * nc * nbb
        val p2 = ac / nbb
        val hs = sin(hr); val hc = cos(hr)
        val gamma = 23.0 * (p2 + 0.305) * t / (23.0 * p1 + 11.0 * t * hc + 108.0 * t * hs)
        val a = gamma * hc; val b = gamma * hs
        val ra = (460.0 * p2 + 451.0 * a + 288.0 * b) / 1403.0
        val ga = (460.0 * p2 - 891.0 * a - 261.0 * b) / 1403.0
        val ba = (460.0 * p2 - 220.0 * a - 6300.0 * b) / 1403.0
        fun un(x: Double): Double = sign(x) * (100.0 / fl) * max(0.0, 27.13 * abs(x) / (400.0 - abs(x))).pow(1.0 / 0.42)
        val f = doubleArrayOf(un(ra) / rgbD[0], un(ga) / rgbD[1], un(ba) / rgbD[2])
        return mul(M16INV, f)
    }

    private fun attempt(hue: Double, chroma: Double, y: Double): DoubleArray? {
        var lo = 0.0; var hi = 100.0
        repeat(40) {
            val mid = (lo + hi) / 2
            if (xyzFromJch(mid, chroma, hue)[1] < y) lo = mid else hi = mid
        }
        val rgb = mul(FROM_XYZ, xyzFromJch((lo + hi) / 2, chroma, hue))
        return if (rgb.all { it in -0.5..100.5 }) rgb else null
    }

    /** Color con matiz [hue], croma [chroma] (se recorta si no cabe en sRGB) y tono [tone] (0..100). */
    fun solve(hue: Double, chroma: Double, tone: Double): Color {
        if (chroma < 1.0 || tone <= 0.0 || tone >= 100.0) {
            val g = delin(yFromL(tone.coerceIn(0.0, 100.0))).toFloat()
            return Color(g, g, g)
        }
        val y = yFromL(tone)
        val h = ((hue % 360.0) + 360.0) % 360.0
        var rgb = attempt(h, chroma, y)
        if (rgb == null) {
            var lo = 0.0; var hi = chroma
            var best = attempt(h, 0.0, y)
            repeat(22) {
                val mid = (lo + hi) / 2
                val r = attempt(h, mid, y)
                if (r != null) { best = r; lo = mid } else hi = mid
            }
            rgb = best
        }
        val r = rgb ?: doubleArrayOf(y, y, y)
        return Color(delin(r[0]).toFloat(), delin(r[1]).toFloat(), delin(r[2]).toFloat())
    }
}
