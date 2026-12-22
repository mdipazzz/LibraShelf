import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Color as AwtColor
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.net.URL
import javax.imageio.ImageIO
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

class Loaded(val image: ImageBitmap, val seed: Int) { val hue: Float get() = com.materialkolor.hct.Hct.fromInt(seed).hue.toFloat() }

private const val CDN = "https://cdn.cloudflare.steamstatic.com/steam/apps"

/** Origen de cada imagen: archivo local si existe; si no, la CDN de Steam. */
fun Game.coverSrc(): String? = coverPath?.takeIf { it.startsWith("http") || File(it).exists() }
    ?: steamAppId?.let { "$CDN/$it/library_600x900.jpg" }

fun Game.heroSrc(): String? = heroPath?.takeIf { it.startsWith("http") || File(it).exists() }
    ?: steamAppId?.let { "$CDN/$it/library_hero.jpg" }

fun Game.logoSrc(): String? = logoPath?.takeIf { File(it).exists() }

fun Game.iconSrc(): String? = iconPath?.takeIf { File(it).exists() }
    ?: coverSrc()

/** Color semilla del juego: el elegido a mano (si tiene color) o null para usar el de la portada. */
fun Game.manualSeed(): Int? = accentColor?.let {
    val hsb = FloatArray(3)
    AwtColor.RGBtoHSB((it shr 16) and 255, (it shr 8) and 255, it and 255, hsb)
    if (hsb[1] < 0.05f) null else it or (0xFF shl 24)
}

fun Game.manualHue(): Float? = manualSeed()?.let { com.materialkolor.hct.Hct.fromInt(it).hue.toFloat() }

private fun scaleDown(img: BufferedImage, maxDim: Int): BufferedImage {
    val big = max(img.width, img.height)
    if (maxDim <= 0 || big <= maxDim) return img
    val k = maxDim.toDouble() / big
    val w = (img.width * k).toInt().coerceAtLeast(1)
    val h = (img.height * k).toInt().coerceAtLeast(1)
    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.drawImage(img, 0, 0, w, h, null)
    g.dispose()
    return out
}

/** ImageIO no lee WebP; si falla se decodifica con Skia. */
private fun decodeAny(bytes: ByteArray): BufferedImage? =
    runCatching { ImageIO.read(java.io.ByteArrayInputStream(bytes)) }.getOrNull()
        ?: runCatching {
            org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap().toAwtImage()
        }.getOrNull()

suspend fun loadImage(src: String, maxDim: Int): Loaded? = withContext(Dispatchers.IO) {
    try {
        val raw: BufferedImage? = if (src.startsWith("http")) {
            val conn = URL(src).openConnection().apply {
                setRequestProperty("User-Agent", "Mozilla/5.0 LibraShelf")
                connectTimeout = 8000
                readTimeout = 12000
            }
            conn.getInputStream().use { decodeAny(it.readBytes()) }
        } else decodeAny(File(src).readBytes())
        raw ?: return@withContext null
        val seed = dominantSeed(raw)
        Loaded(scaleDown(raw, maxDim).toComposeImageBitmap(), seed)
    } catch (e: Throwable) {
        null
    }
}

/**
 * Color semilla de la imagen, igual que Metrolist: colores exactos de una muestra de 128×128 puntuados con Score
 * de material-color-utilities (el primero de la lista).
 */
private fun dominantSeed(img: BufferedImage): Int {
    val sw = minOf(img.width, 128); val sh = minOf(img.height, 128)
    val counts = HashMap<Int, Int>()
    for (i in 0 until sw * sh) {
        val argb = img.getRGB((i % sw) * img.width / sw, (i / sw) * img.height / sh)
        if ((argb ushr 24) >= 128 || !img.colorModel.hasAlpha()) counts.merge(argb or (0xFF shl 24), 1) { x, y -> x + y }
    }
    if (counts.isEmpty()) return DEFAULT_SEED
    return com.materialkolor.score.Score.score(counts, 1, DEFAULT_SEED).firstOrNull() ?: DEFAULT_SEED
}

/** Caché LRU en memoria (clave = origen + tamaño). */
private val cache = object : LinkedHashMap<String, Loaded?>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Loaded?>) = size > 260
}

@Composable
fun rememberImage(src: String?, maxDim: Int = 0): State<Loaded?> =
    produceState<Loaded?>(initialValue = src?.let { synchronized(cache) { cache["$it#$maxDim"] } }, src, maxDim) {
        if (src == null) { value = null; return@produceState }
        val key = "$src#$maxDim"
        val hit = synchronized(cache) { if (cache.containsKey(key)) cache[key] else Unit }
        if (hit !== Unit) { value = hit as Loaded?; return@produceState }
        val l = loadImage(src, maxDim)
        synchronized(cache) { cache[key] = l }
        value = l
    }
