@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.material3.ColorScheme
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamiccolor.DynamicColor
import com.materialkolor.dynamiccolor.MaterialDynamicColors
import com.materialkolor.hct.Hct as KHct
import com.materialkolor.scheme.*
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Matiz HCT del morado por defecto (0xFF6750A4). */
const val DEFAULT_HUE = 281f

/** Variantes oficiales de esquema dinámico de Material 3 (material-color-utilities). */
enum class ColorVariant(val label: String, val desc: String) {
    tonalSpot("Tonal Spot", "El estándar de Material 3 (spec 2025): colores suaves con el tono del juego"),
    auto("Automático (Metrolist)", "Elige Neutral, Tonal Spot o Vibrant según la intensidad del color"),
    vibrant("Vibrant", "Colores intensos y muy saturados"),
    expressive("Expressive", "Juguetón: los colores secundarios giran lejos del principal"),
    neutral("Neutral", "Casi gris, con un toque mínimo de color"),
    monochrome("Monochrome", "Solo grises, sin color"),
    rainbow("Rainbow", "Acentos vivos con superficies completamente grises"),
    fruitSalad("Fruit Salad", "Colores alegres, con el principal girado 50°"),
    fidelity("Fidelity", "Fiel al color del juego: conserva su intensidad y el terciario es su complementario"),
    content("Content", "Como Fidelity, pero el terciario es un color análogo (más armonioso)"),
}

/** Semilla por defecto: el morado de Metrolist (0xFF6750A4). */
const val DEFAULT_SEED = 0xFF6750A4.toInt()

private val schemeCache = HashMap<Pair<Int, ColorVariant>, ColorScheme>()

/**
 * Esquema oscuro generado con la librería oficial material-color-utilities (la misma que usa MaterialKolor), spec 2025,
 * a partir del color semilla exacto. "Tonal Spot" aquí es el modo automático de Metrolist: según la intensidad del
 * color elige Neutral (<24), TonalSpot (<48) o Vibrant.
 */
fun schemeFor(seed: Int, variant: ColorVariant = ColorVariant.tonalSpot): ColorScheme {
    val key = Pair(seed, variant)
    return schemeCache.getOrPut(key) { buildScheme(seed, variant) }.also { if (schemeCache.size > 300) schemeCache.clear() }
}

/** Compatibilidad: esquema a partir de un matiz HCT (usa un color de intensidad media). */
fun schemeFor(hue: Float, variant: ColorVariant = ColorVariant.tonalSpot): ColorScheme =
    schemeFor(Hct.solve(hue.toDouble(), 48.0, 50.0).toArgb(), variant)

private fun buildScheme(seed: Int, variant: ColorVariant): ColorScheme {
    val src = KHct.fromInt(seed)
    val spec = ColorSpec.SpecVersion.SPEC_2025
    val plat = DynamicScheme.Platform.PHONE
    val s: DynamicScheme = when (variant) {
        ColorVariant.tonalSpot -> SchemeTonalSpot(src, true, 0.0, spec, plat)
        ColorVariant.auto -> when {
            src.chroma < 24 -> SchemeNeutral(src, true, 0.0, spec, plat)
            src.chroma < 48 -> SchemeTonalSpot(src, true, 0.0, spec, plat)
            else -> SchemeVibrant(src, true, 0.0, spec, plat)
        }
        ColorVariant.vibrant -> SchemeVibrant(src, true, 0.0, spec, plat)
        ColorVariant.expressive -> SchemeExpressive(src, true, 0.0, spec, plat)
        ColorVariant.neutral -> SchemeNeutral(src, true, 0.0, spec, plat)
        ColorVariant.monochrome -> SchemeMonochrome(src, true, 0.0, spec, plat)
        ColorVariant.rainbow -> SchemeRainbow(src, true, 0.0, spec, plat)
        ColorVariant.fruitSalad -> SchemeFruitSalad(src, true, 0.0, spec, plat)
        ColorVariant.fidelity -> SchemeFidelity(src, true, 0.0, spec, plat)
        ColorVariant.content -> SchemeContent(src, true, 0.0, spec, plat)
    }
    val m = MaterialDynamicColors()
    fun c(d: DynamicColor) = Color(d.getArgb(s))
    return darkColorScheme(
        primary = c(m.primary()), onPrimary = c(m.onPrimary()),
        primaryContainer = c(m.primaryContainer()), onPrimaryContainer = c(m.onPrimaryContainer()),
        inversePrimary = c(m.inversePrimary()),
        secondary = c(m.secondary()), onSecondary = c(m.onSecondary()),
        secondaryContainer = c(m.secondaryContainer()), onSecondaryContainer = c(m.onSecondaryContainer()),
        tertiary = c(m.tertiary()), onTertiary = c(m.onTertiary()),
        tertiaryContainer = c(m.tertiaryContainer()), onTertiaryContainer = c(m.onTertiaryContainer()),
        background = c(m.background()), onBackground = c(m.onBackground()),
        surface = c(m.surface()), onSurface = c(m.onSurface()),
        surfaceVariant = c(m.surfaceVariant()), onSurfaceVariant = c(m.onSurfaceVariant()),
        surfaceTint = c(m.surfaceTint()),
        inverseSurface = c(m.inverseSurface()), inverseOnSurface = c(m.inverseOnSurface()),
        error = c(m.error()), onError = c(m.onError()),
        errorContainer = c(m.errorContainer()), onErrorContainer = c(m.onErrorContainer()),
        outline = c(m.outline()), outlineVariant = c(m.outlineVariant()),
        scrim = c(m.scrim()),
        surfaceDim = c(m.surfaceDim()), surfaceBright = c(m.surfaceBright()),
        surfaceContainerLowest = c(m.surfaceContainerLowest()), surfaceContainerLow = c(m.surfaceContainerLow()),
        surfaceContainer = c(m.surfaceContainer()), surfaceContainerHigh = c(m.surfaceContainerHigh()),
        surfaceContainerHighest = c(m.surfaceContainerHighest()),
    )
}

/** Google Sans Flex (licencia OFL), incluida en resources/fonts. Si no carga, se usa la fuente por defecto. */
private val googleSansFlex: FontFamily? = runCatching {
    fun f(w: Int, weight: FontWeight) = androidx.compose.ui.text.platform.Font(
        "GoogleSansFlex-$w",
        Thread.currentThread().contextClassLoader.getResourceAsStream("fonts/GoogleSansFlex-$w.ttf")!!.readBytes(),
        weight,
    )
    FontFamily(f(400, FontWeight.Normal), f(500, FontWeight.Medium), f(600, FontWeight.SemiBold), f(700, FontWeight.Bold))
}.getOrNull()

private fun buildTypography(ff: FontFamily?): Typography = Typography().let { t ->
    fun TextStyle.g() = if (ff != null) copy(fontFamily = ff) else this
    t.copy(
        displayLarge = t.displayLarge.g(), displaySmall = t.displaySmall.g(),
        displayMedium = t.displayMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-1).sp).g(),
        headlineLarge = t.headlineLarge.g(), headlineSmall = t.headlineSmall.g(),
        headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold).g(),
        titleLarge = t.titleLarge.g(), titleSmall = t.titleSmall.g(),
        titleMedium = t.titleMedium.copy(fontWeight = FontWeight.Medium).g(),
        bodyLarge = t.bodyLarge.g(), bodyMedium = t.bodyMedium.g(), bodySmall = t.bodySmall.g(),
        // Botones: labelLarge en negrita con Google Sans Flex, igual que el botón de Metrolist.
        labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Bold).g(), labelMedium = t.labelMedium.g(), labelSmall = t.labelSmall.g(),
    )
}

/** Fuentes elegibles en Configuración → Apariencia. */
enum class AppFont(val label: String) { flex("Google Sans Flex"), system("Sistema"), serif("Serif"), mono("Monoespaciada") }

private val typographies = mapOf(
    AppFont.flex to buildTypography(googleSansFlex),
    AppFont.system to buildTypography(FontFamily.Default),
    AppFont.serif to buildTypography(FontFamily.Serif),
    AppFont.mono to buildTypography(FontFamily.Monospace),
)

private val appShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun LibraTheme(hue: Float, content: @Composable () -> Unit) =
    LibraTheme(Hct.solve(hue.toDouble(), 48.0, 50.0).toArgb(), content)

@Composable
fun LibraTheme(seed: Int, content: @Composable () -> Unit) {
    val base = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * UiSettings.uiScale, base.fontScale),
    ) {
        MaterialExpressiveTheme(
            colorScheme = animatedScheme(schemeFor(seed, UiSettings.variant)),
            motionScheme = if (UiSettings.calmMotion) MotionScheme.standard() else MotionScheme.expressive(),
            shapes = appShapes,
            typography = typographies.getValue(UiSettings.font),
            content = content,
        )
    }
}

/** Transición suave de todos los colores al cambiar de juego. */
@Composable
fun animatedScheme(t: ColorScheme): ColorScheme {
    @Composable
    fun a(c: Color): Color = animateColorAsState(c, tween(500)).value
    return t.copy(
        primary = a(t.primary), onPrimary = a(t.onPrimary),
        primaryContainer = a(t.primaryContainer), onPrimaryContainer = a(t.onPrimaryContainer),
        secondary = a(t.secondary), onSecondary = a(t.onSecondary),
        secondaryContainer = a(t.secondaryContainer), onSecondaryContainer = a(t.onSecondaryContainer),
        tertiary = a(t.tertiary), onTertiary = a(t.onTertiary),
        tertiaryContainer = a(t.tertiaryContainer), onTertiaryContainer = a(t.onTertiaryContainer),
        background = a(t.background), onBackground = a(t.onBackground),
        surface = a(t.surface), onSurface = a(t.onSurface),
        surfaceVariant = a(t.surfaceVariant), onSurfaceVariant = a(t.onSurfaceVariant),
        surfaceDim = a(t.surfaceDim), surfaceBright = a(t.surfaceBright),
        surfaceContainerLowest = a(t.surfaceContainerLowest), surfaceContainerLow = a(t.surfaceContainerLow),
        surfaceContainer = a(t.surfaceContainer), surfaceContainerHigh = a(t.surfaceContainerHigh),
        surfaceContainerHighest = a(t.surfaceContainerHighest),
        outline = a(t.outline), outlineVariant = a(t.outlineVariant),
    )
}
