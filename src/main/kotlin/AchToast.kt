import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/** Ajustes del aviso de logros (Configuración → Logros). */
enum class ToastPos(val label: String, val align: Alignment) {
    bottomEnd("Abajo a la derecha", Alignment.BottomEnd), bottomCenter("Abajo al centro", Alignment.BottomCenter), bottomStart("Abajo a la izquierda", Alignment.BottomStart),
    topEnd("Arriba a la derecha", Alignment.TopEnd), topCenter("Arriba al centro", Alignment.TopCenter), topStart("Arriba a la izquierda", Alignment.TopStart);
    val bottom get() = this == bottomEnd || this == bottomCenter || this == bottomStart
    val side get() = this == bottomEnd || this == bottomStart || this == topEnd || this == topStart
    val end get() = this == bottomEnd || this == topEnd
}

enum class ToastColor(val label: String) { icon("Del icono del logro"), custom("Color propio"), neutral("Neutro") }
enum class ToastAnim(val label: String) { slide("Deslizar"), bounce("Con rebote"), fade("Aparecer") }

enum class ToastBg(val label: String) { solid("Sólido"), gradient("Degradado"), blur("Icono difuminado"), aurora("Aurora") }

@Composable
private fun ToastBackdrop(kind: ToastBg, cs: androidx.compose.material3.ColorScheme, img: androidx.compose.ui.graphics.ImageBitmap?, modifier: Modifier) {
    Box(modifier) {
    val modifier = Modifier.matchParentSize()
    when (kind) {
        ToastBg.solid -> {}
        ToastBg.gradient -> Box(modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer, cs.secondaryContainer))))
        ToastBg.blur -> Box(modifier.clipToBounds()) {
            if (img != null) androidx.compose.foundation.Image(img, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.6f; scaleY = 1.6f }.blur(36.dp).alpha(0.75f))
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(cs.primaryContainer.copy(alpha = 0.55f), cs.primaryContainer.copy(alpha = 0.25f)))))
        }
        ToastBg.aurora -> {
            val tr = rememberInfiniteTransition()
            val ph by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse))
            Box(modifier.clipToBounds().drawBehind {
                val w = size.width; val h = size.height
                fun blob(c: Color, cx: Float, cy: Float, r: Float) = drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(c.copy(alpha = 0.85f), Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
                blob(cs.primary, w * (0.15f + 0.3f * ph), h * 0.2f, w * 0.5f)
                blob(cs.tertiary, w * (0.85f - 0.3f * ph), h * 0.9f, w * 0.5f)
                blob(cs.secondary, w * (0.5f + 0.2f * (1f - ph)), h * (0.5f + 0.3f * ph), w * 0.4f)
            }.alpha(0.55f))
        }
    }
    if (kind != ToastBg.solid) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = AchPopup.scrim)))
    }
}

object AchPopup {
    private var scrS by mutableFloatStateOf(Prefs.double("achToastScrim", 0.38).toFloat())
    /** Velo negro sobre el fondo (degradado, difuminado, aurora) para que el texto se lea. */
    var scrim: Float get() = scrS; set(v) { scrS = v }
    fun saveScrim() { Prefs.put("achToastScrim", scrS.toDouble()) }
    private var bgS by mutableStateOf(runCatching { ToastBg.valueOf(Prefs.str("achToastBg", "aurora")) }.getOrDefault(ToastBg.aurora))
    var background: ToastBg get() = bgS; set(v) { bgS = v; Prefs.put("achToastBg", v.name) }
    private var colS by mutableStateOf(runCatching { ToastColor.valueOf(Prefs.str("achToastColor", "icon").let { if (it == "theme") "custom" else it }) }.getOrDefault(ToastColor.icon))
    var colorMode: ToastColor get() = colS; set(v) { colS = v; Prefs.put("achToastColor", v.name) }
    private var seedS by mutableIntStateOf(Prefs.int("achToastSeed", 0xFFB4536B.toInt()))
    /** Color base cuando el modo es «Color propio» o el icono no aporta uno. */
    var seed: Int get() = seedS; set(v) { seedS = v; Prefs.put("achToastSeed", v) }
    private var varS by mutableStateOf(runCatching { ColorVariant.valueOf(Prefs.str("achToastVariant", "tonalSpot")) }.getOrDefault(ColorVariant.tonalSpot).let { if (it == ColorVariant.auto) ColorVariant.tonalSpot else it })
    /** Variante de la paleta M3E de los avisos, independiente del tema de la app. */
    var variant: ColorVariant get() = varS; set(v) { varS = v; Prefs.put("achToastVariant", v.name) }
    private var anS by mutableStateOf(runCatching { ToastAnim.valueOf(Prefs.str("achToastAnim", "slide")) }.getOrDefault(ToastAnim.slide))
    var anim: ToastAnim get() = anS; set(v) { anS = v; Prefs.put("achToastAnim", v.name) }
    private var shS by mutableStateOf(runCatching { AchShape.valueOf(Prefs.str("achToastShape", "")) }.getOrNull())
    /** null = la misma forma que en la lista de logros */
    var shape: AchShape? get() = shS; set(v) { shS = v; Prefs.put("achToastShape", v?.name ?: "") }
    private var wS by mutableFloatStateOf(Prefs.double("achToastWidth", 420.0).toFloat())
    var width: Float get() = wS; set(v) { wS = v }
    fun saveWidth() { Prefs.put("achToastWidth", wS.toDouble()) }
    private var isS by mutableFloatStateOf(Prefs.double("achToastIcon", 64.0).toFloat())
    var iconSize: Float get() = isS; set(v) { isS = v }
    fun saveIconSize() { Prefs.put("achToastIcon", isS.toDouble()) }
    private var opS by mutableFloatStateOf(Prefs.double("achToastOpacity", 1.0).toFloat())
    var opacity: Float get() = opS; set(v) { opS = v }
    fun saveOpacity() { Prefs.put("achToastOpacity", opS.toDouble()) }
    private var dsS by mutableStateOf(Prefs.bool("achToastDesc", true))
    var showDesc: Boolean get() = dsS; set(v) { dsS = v; Prefs.put("achToastDesc", v) }
    private var gmS by mutableStateOf(Prefs.bool("achToastGame", true))
    var showGame: Boolean get() = gmS; set(v) { gmS = v; Prefs.put("achToastGame", v) }
    private var brS by mutableStateOf(Prefs.bool("achToastBar", true))
    var showBar: Boolean get() = brS; set(v) { brS = v; Prefs.put("achToastBar", v) }
    private var enS by mutableStateOf(Prefs.bool("achToast", true))
    var enabled: Boolean get() = enS; set(v) { enS = v; Prefs.put("achToast", v) }
    private var posS by mutableStateOf(runCatching { ToastPos.valueOf(Prefs.str("achToastPos", "bottomEnd")) }.getOrDefault(ToastPos.bottomEnd))
    var position: ToastPos get() = posS; set(v) { posS = v; Prefs.put("achToastPos", v.name) }
    private var durS by mutableFloatStateOf(Prefs.double("achToastSec", 6.0).toFloat())
    var seconds: Float get() = durS; set(v) { durS = v }
    fun saveSeconds() { Prefs.put("achToastSec", durS.toDouble()) }
    private var sclS by mutableFloatStateOf(Prefs.double("achToastScale", 1.0).toFloat())
    var scale: Float get() = sclS; set(v) { sclS = v }
    fun saveScale() { Prefs.put("achToastScale", sclS.toDouble()) }
    private var rarS by mutableStateOf(Prefs.bool("achToastRarity", true))
    var rarity: Boolean get() = rarS; set(v) { rarS = v; Prefs.put("achToastRarity", v) }
    private var dkS by mutableStateOf(Prefs.bool("achToastDocked", true))
    var docked: Boolean get() = dkS; set(v) { dkS = v; Prefs.put("achToastDocked", v) }
    private var ovS by mutableStateOf(Prefs.bool("achToastOverlay", true))
    var overlay: Boolean get() = ovS; set(v) { ovS = v; Prefs.put("achToastOverlay", v) }
    private var winS by mutableStateOf(Prefs.bool("achToastWin", false))
    var windows: Boolean get() = winS; set(v) { winS = v; Prefs.put("achToastWin", v) }
    private var againS by mutableStateOf(Prefs.bool("achToastAgain", false))
    /** También avisar cuando se detecta un logro ya desbloqueado (una vez por sesión). */
    var notifyAlreadyUnlocked: Boolean get() = againS; set(v) { againS = v; Prefs.put("achToastAgain", v) }
}

class ToastData(val game: String, val ach: Achievement, val done: Int, val total: Int)

object AchToast {
    data class Item(val id: Long, val data: ToastData)

    /** Avisos activos: todos se muestran a la vez, sin esperar 6 s en cola entre logros. */
    var active by mutableStateOf<List<Item>>(emptyList()); private set
    private val seq = java.util.concurrent.atomic.AtomicLong()
    private val recent = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun push(t: ToastData) {
        // Evita avisos repetidos si dos vigilantes ven el mismo logro (p. ej. emulador y cliente).
        val key = t.game + "|" + t.ach.apiName
        val now = System.currentTimeMillis()
        if (t.ach.apiName != "TEST") { if ((recent[key] ?: 0L) > now - 120_000) return; recent[key] = now }
        if (!AchPopup.enabled && !AchPopup.windows) return
        AchSound.play()
        if (AchPopup.windows) winNotify(t)
        if (AchPopup.enabled) synchronized(this) { active = (active + Item(seq.incrementAndGet(), t)).takeLast(4) }
    }

    fun dismiss(id: Long) { synchronized(this) { active = active.filterNot { it.id == id } } }

    fun test() {
        val was = AchPopup.enabled
        AchPopup.enabled = true
        push(ToastData("LibraShelf", Achievement("TEST", "¡Primer paso!", "Así se verá el aviso al desbloquear un logro.", unlocked = true, percent = 3.2), 7, 40))
        AchPopup.enabled = was
    }

    private fun winNotify(t: ToastData) {
        runCatching {
            if (!java.awt.SystemTray.isSupported()) return
            val img = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB).also { b ->
                val g = b.createGraphics(); g.color = java.awt.Color(0xF2B8B5); g.fillOval(1, 1, 14, 14); g.dispose()
            }
            val icon = java.awt.TrayIcon(img, "LibraShelf")
            icon.isImageAutoSize = true
            val tray = java.awt.SystemTray.getSystemTray()
            tray.add(icon)
            icon.displayMessage("Logro desbloqueado · ${t.game}", t.ach.name + (if (t.ach.description.isNotBlank()) "\n" + t.ach.description else ""), java.awt.TrayIcon.MessageType.NONE)
            Thread { Thread.sleep(8000); runCatching { tray.remove(icon) } }.start()
        }
    }
}

/** Aviso dentro de la ventana de LibraShelf (solo si el aviso sobre otras ventanas está desactivado). */
@Composable
fun AchToastHost() {
    if (AchPopup.overlay) return
    AchToastLayer()
}

private const val OVERLAY_TITLE = "LibraShelf · logro"

/** Reafirma HWND_TOPMOST sin robar el foco: los juegos a pantalla completa tapan las ventanas TOPMOST al entrar. */
private fun assertOverlayTopmost() = runCatching {
    for (w in java.awt.Window.getWindows()) {
        if (w is java.awt.Dialog && w.title == OVERLAY_TITLE && w.isShowing) {
            w.setAlwaysOnTop(false)
            w.setAlwaysOnTop(true)
        }
    }
}

/** Ventana propia y persistente, siempre encima, para ver el aviso sobre juegos en ventana o a pantalla completa. */
@Composable
fun androidx.compose.ui.window.ApplicationScope.AchOverlayWindow() {
    val enabled = AchPopup.enabled && AchPopup.overlay
    val items = AchToast.active
    val sc = AchPopup.scale
    val pad = if (AchPopup.docked) 0f else 64f
    val dockedNow = AchPopup.docked
    val count = items.size.coerceAtLeast(1)
    val cardH = (AchPopup.iconSize + 126f) * sc
    val gap = 10f * sc
    val wDp = AchPopup.width * sc + pad
    val hDp = cardH * count + gap * (count - 1) + pad
    val pos = AchPopup.position
    // Pegado: pantalla completa real de la pantalla del cursor (incluso sobre la barra de tareas). Flotante: área de trabajo.
    val bnd = remember(items.firstOrNull()?.id, pos, dockedNow) {
        val ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        if (!dockedNow) ge.maximumWindowBounds
        else {
            val pt = runCatching { java.awt.MouseInfo.getPointerInfo().location }.getOrNull()
            val dev = ge.screenDevices.firstOrNull { d -> pt != null && d.defaultConfiguration.bounds.contains(pt) }
                ?: ge.defaultScreenDevice
            dev.defaultConfiguration.bounds
        }
    }
    // En reposo la ventana (que sigue abierta para estar lista sobre los juegos) se reduce a 1 px fuera de la pantalla:
    // si no, un rectángulo transparente en la esquina se come los clics de la app (p. ej. el botón Guardar del editor).
    val idle = items.isEmpty()
    val x = if (idle) -10_000f else when { pos.side && pos.end -> bnd.x + bnd.width - wDp; pos.side -> bnd.x.toFloat(); else -> bnd.x + (bnd.width - wDp) / 2f }
    val y = if (idle) -10_000f else if (pos.bottom) bnd.y + bnd.height - hDp else bnd.y.toFloat()
    val ww = if (idle) 1f else wDp
    val hh = if (idle) 1f else hDp
    val state = androidx.compose.ui.window.rememberDialogState(
        position = androidx.compose.ui.window.WindowPosition(x.dp, y.dp), size = androidx.compose.ui.unit.DpSize(ww.dp, hh.dp),
    )
    LaunchedEffect(x, y, ww, hh) {
        state.size = androidx.compose.ui.unit.DpSize(ww.dp, hh.dp)
        state.position = androidx.compose.ui.window.WindowPosition(x.dp, y.dp)
    }
    androidx.compose.ui.window.DialogWindow(
        onCloseRequest = {}, state = state, visible = enabled, title = OVERLAY_TITLE,
        undecorated = true, transparent = true, resizable = false, focusable = false, alwaysOnTop = true,
    ) {
        // Mantiene el aviso encima aunque el juego pase a pantalla exclusiva después de haberlo mostrado.
        LaunchedEffect(items.isNotEmpty()) {
            if (items.isEmpty()) return@LaunchedEffect
            while (true) { assertOverlayTopmost(); delay(200) }
        }
        if (items.isNotEmpty()) LibraTheme(0xFFB4536B.toInt()) { AchToastLayer(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun AchToastLayer(modifier: Modifier = Modifier.fillMaxSize()) {
    val dens = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density * AchPopup.scale, dens.fontScale)) {
    val docked = AchPopup.docked
    val pos = AchPopup.position
    Box(modifier.padding(if (docked) 0.dp else 24.dp), contentAlignment = pos.align) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = when { pos.side && pos.end -> Alignment.End; pos.side -> Alignment.Start; else -> Alignment.CenterHorizontally },
        ) {
            for (item in AchToast.active) key(item.id) { AchToastCard(item.id, item.data) }
        }
    }
    }
}

@Composable
private fun AchToastCard(id: Long, t: ToastData) {
    val tp = MaterialTheme.typography
    val settle = remember { Animatable(0f) }
    val leave = remember { Animatable(1f) }
    val bar = remember { Animatable(0f) }
    LaunchedEffect(id) {
        // Visible desde el primer fotograma: solo un asiento breve de 140 ms, sin colas ni esperas.
        launch { settle.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) }
        val total = (AchPopup.seconds * 1000).toInt().coerceAtLeast(1500)
        launch { bar.animateTo(1f, tween(total, easing = LinearEasing)) }
        delay((total - 280).coerceAtLeast(0).toLong())
        leave.animateTo(0f, tween(280, easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)))
        AchToast.dismiss(id)
    }
    val loaded by rememberImage(t.ach.icon, 64)
    val baseCs = MaterialTheme.colorScheme
    val mode = AchPopup.colorMode
    val tintSeed = when (mode) { ToastColor.icon -> loaded?.seed ?: AchPopup.seed; ToastColor.custom -> AchPopup.seed; ToastColor.neutral -> null }
    val iconTint = tintSeed != null
    val cs = if (tintSeed != null) schemeFor(tintSeed, AchPopup.variant) else baseCs
    val bg = if (iconTint) cs.primaryContainer else cs.surfaceContainerHigh
    val fg = if (iconTint) cs.onPrimaryContainer else cs.onSurface
    val sub = fg.copy(alpha = 0.75f)
    val chip = fg.copy(alpha = 0.14f)
    val docked = AchPopup.docked
    val pos = AchPopup.position
    val big = 30.dp
    val shape = if (!docked) RoundedCornerShape(big) else when (pos) {
        ToastPos.bottomEnd -> RoundedCornerShape(topStart = big)
        ToastPos.bottomStart -> RoundedCornerShape(topEnd = big)
        ToastPos.bottomCenter -> RoundedCornerShape(topStart = big, topEnd = big)
        ToastPos.topEnd -> RoundedCornerShape(bottomStart = big)
        ToastPos.topStart -> RoundedCornerShape(bottomEnd = big)
        ToastPos.topCenter -> RoundedCornerShape(bottomStart = big, bottomEnd = big)
    }
    val style = AchPopup.anim
    MaterialTheme(colorScheme = cs, typography = MaterialTheme.typography) {
    Surface(
        color = bg.copy(alpha = AchPopup.opacity), contentColor = fg, shape = shape,
        shadowElevation = if (docked || AchPopup.opacity < 0.95f) 0.dp else 16.dp,
        modifier = Modifier.width(AchPopup.width.dp).graphicsLayer {
            val e = settle.value
            alpha = leave.value * if (style == ToastAnim.fade) 0.75f + 0.25f * e else 1f
            val off = (1f - e) * 14f
            if (style != ToastAnim.fade) {
                if (pos.side) translationX = off * (if (pos.end) 1f else -1f)
                else translationY = off * (if (pos.bottom) 1f else -1f)
            }
            val s = if (style == ToastAnim.bounce) 0.95f + 0.05f * e else if (style == ToastAnim.fade) 0.97f + 0.03f * e else 1f
            scaleX = s; scaleY = s
        },
    ) {
        Box {
        ToastBackdrop(AchPopup.background, cs, loaded?.image, Modifier.matchParentSize())
        Column {
            Row(Modifier.padding(start = 18.dp, end = 22.dp, top = 18.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.graphicsLayer { val p = 0.94f + 0.06f * settle.value; scaleX = p; scaleY = p; rotationZ = (1f - p) * -18f }) {
                    AchIcon(t.ach.copy(unlocked = true), AchPopup.iconSize.dp, AchPopup.shape?.toShape())
                }
                Column(Modifier.weight(1f).graphicsLayer { alpha = leave.value }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(15.dp), tint = if (iconTint) cs.primary else baseCs.primary)
                        Text("Logro desbloqueado", style = tp.labelMedium, color = if (iconTint) cs.primary else baseCs.primary, maxLines = 1)
                    }
                    Text(t.ach.name, style = tp.titleMedium, color = fg, maxLines = 2)
                    if (AchPopup.showDesc && t.ach.description.isNotBlank()) Text(t.ach.description, style = tp.bodySmall, color = sub, maxLines = 2)
                    val p = t.ach.percent
                    val showRar = AchPopup.rarity && p != null
                    if (AchPopup.showGame || showRar) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (AchPopup.showGame) Box(Modifier.weight(1f, fill = false).clip(CircleShape).background(chip).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            Text("${t.done}/${t.total} · ${t.game}", style = tp.labelSmall, color = fg, maxLines = 1)
                        }
                        if (showRar && p != null) Box(Modifier.clip(CircleShape).background(if (p < 15) cs.tertiaryContainer else chip).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            Text("%.1f %%".format(p), style = tp.labelSmall, color = if (p < 15) cs.onTertiaryContainer else fg)
                        }
                    }
                }
            }
            if (AchPopup.showBar) LinearProgressIndicator(progress = { 1f - bar.value }, Modifier.fillMaxWidth().height(3.dp), color = if (iconTint) cs.primary else baseCs.primary, trackColor = Color.Transparent, gapSize = 0.dp, drawStopIndicator = {})
        }
        }
    }
    }
}

/** Vigila en tiempo real Steam, RetroAchievements y Newgrounds y lanza los efectos (aviso, sonido, Windows) al instante. */
object AchWatcher {
    private const val POLL_MS = 350L            // archivos locales de Steam
    private const val ONLINE_MS = 1_000L        // RetroAchievements y Steam online mientras juegas
    private const val NG_MS = 1_200L            // Newgrounds (página HTML más pesada)
    private const val BACKGROUND_MS = 8_000L    // cuando el juego no está abierto
    private const val EXTERNAL_SCAN_MS = 2_000L // detección de juegos lanzados fuera de LibraShelf

    private val seen = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    // Logros ya notificados en esta sesión (evita repetir al activar "notificar ya desbloqueados").
    private val notified = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lastEmuScan = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val lastOnline = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val wasRunning = java.util.Collections.synchronizedSet(HashSet<String>())
    private val pctRefreshing = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val checking = java.util.concurrent.ConcurrentHashMap<String, Boolean>()       // camino local, rápido
    private val checkingOnline = java.util.concurrent.ConcurrentHashMap<String, Boolean>() // consultas de red, independientes
    /** Scope propio para la red: no bloquea el `coroutineScope` del bucle de sondeo ni se cancela con él. */
    private var netScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    /** gameId → (fuente, logros conseguidos, total) para el estado mostrado en Integraciones. */
    private val progress = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Int, Int>>()
    private val notes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun note(id: String, msg: String?) { if (msg == null) notes.remove(id) else notes[id] = msg }

    suspend fun run(lib: Library) = coroutineScope {
        netScope = CoroutineScope(coroutineContext + SupervisorJob())
        // Al arrancar, intenta vincular solos los juegos sin fuente de logros en paralelo, sin bloquear el vigilante.
        launch(Dispatchers.IO) {
            runCatching {
                for (g in lib.games.toList()) {
                    if (g.source == GameSource.steam || g.steamAppId != null) continue
                    if (g.newgroundsAppId.isBlank()) lib.autoLinkRa(g)
                    lib.autoLinkSteamAch(g.id); delay(1200)
                }
            }
        }
        var external = emptySet<String>()
        var lastExternal = 0L
        while (true) {
            val now = System.currentTimeMillis()
            if (now - lastExternal >= EXTERNAL_SCAN_MS) {
                external = runCatching { lib.externalRunning() }.getOrDefault(emptySet())
                lastExternal = now
            }
            runCatching {
                coroutineScope {
                    for (g in lib.games.toList()) {
                        if (g.steamAppId == null && RaLinks.get(g.id) == null && g.newgroundsAppId.isBlank()) continue
                        val runningNow = g.id in external
                        launch(Dispatchers.IO) { runCatching { check(lib, g.id, runningNow) } }
                    }
                }
            }
            delay(POLL_MS)
        }
    }

    private suspend fun CoroutineScope.check(lib: Library, id: String, externalRunning: Boolean) {
        if (checking.putIfAbsent(id, true) != null) return   // nunca solapar sondeos locales del mismo juego
        try {
            val g = lib.byId(id) ?: return
            val ra = RaLinks.get(id)
            val isNg = ra == null && g.newgroundsAppId.isNotBlank() && NgPrefs.user.isNotBlank()
            val steamId = if (ra == null && !isNg) g.steamAppId else null
            val running = lib.isRunning(id) || externalRunning
            val now = System.currentTimeMillis()
            val justLaunched = running && synchronized(wasRunning) { wasRunning.add(id) }
            if (!running) synchronized(wasRunning) { wasRunning.remove(id) }
            val interval = if (running) ONLINE_MS else BACKGROUND_MS

            // 1) Camino local: no hace red, así que un HTTP lento nunca retrasa el aviso de Steam.
            var local: List<Achievement>? = null
            if (steamId != null) {
                if (justLaunched || (running && (lastEmuScan[steamId] ?: 0L) < now - 30_000)) {
                    LocalEmuAch.invalidate(steamId)
                    lastEmuScan[steamId] = now
                }
                val st = LocalEmuAch.stamp(steamId)
                if (st.isNotBlank() && st != "#" && stamps[id] != st) {
                    val found = LocalEmuAch.read(steamId, g.exePath) ?: SteamLocalAch.read(steamId)
                    if (found != null) {
                        stamps[id] = st
                        if (pctRefreshing.add(steamId)) netScope.launch(Dispatchers.IO) {
                            runCatching { Achievements.percentages(steamId) }; pctRefreshing.remove(steamId)
                        }
                        local = found
                    }
                }
                if (local != null) publish(lib, g, ra, isNg, steamId, local, Achievements.readCache(id))
            }

            // 2) Red en un scope aparte: Ra.achievements / Ng.medals / Achievements.online pueden tardar hasta 25 s
            //    y no deben bloquear el sondeo local ni el ciclo de sondeo de los demás juegos.
            if (checkingOnline.putIfAbsent(id, true) != null) return
            netScope.launch(Dispatchers.IO) {
                try {
                    val doOnline = when {
                        ra != null -> {
                            if (!RaPrefs.ready) note(id, "Faltan usuario o clave de RetroAchievements")
                            RaPrefs.ready && (justLaunched || now - (lastOnline[id] ?: 0L) >= interval)
                        }
                        isNg -> justLaunched || now - (lastOnline[id] ?: 0L) >= (if (running) NG_MS else BACKGROUND_MS)
                        steamId != null -> running && SteamAccount.id.isNotBlank() && (justLaunched || now - (lastOnline[id] ?: 0L) >= ONLINE_MS)
                        else -> false
                    }
                    if (!doOnline) return@launch
                    lastOnline[id] = now
                    // Línea base ANTES de consultar: Ra.achievements, Ng.medals y Achievements.online ya escriben el caché.
                    val before = Achievements.readCache(id)
                    val net = when {
                        ra != null -> runCatching { Ra.achievements(id, ra.raId) }.also { res -> note(id, res.exceptionOrNull()?.message?.take(140)) }.getOrNull()
                        isNg -> runCatching { Ng.medals(id, g.newgroundsAppId) }.also { res -> note(id, res.exceptionOrNull()?.message?.take(140)) }.getOrNull()
                        else -> runCatching { Achievements.online(id, steamId!!, g.exePath) }.getOrNull()
                    }
                    val after = Achievements.readCache(id)
                    val found = if (net == null) after else Achievements.mergeUnlocks(net, before, after)
                    publish(lib, g, ra, isNg, steamId, found, before)
                } finally { checkingOnline.remove(id) }
            }
        } finally { checking.remove(id) }
    }

    private fun publish(lib: Library, g: Game, ra: RaLink?, isNg: Boolean, steamId: Int?, found: List<Achievement>?, prior: List<Achievement>?) {
        val id = g.id
        if (found == null) { publishStatus(null); return }
        val pct = steamId?.let { Achievements.cachedPercentages(it) } ?: emptyMap()
        val live = if (pct.isEmpty()) found else found.map { it.copy(percent = Achievements.pctFor(pct, it.apiName) ?: it.percent) }
        // Nunca dejes que una fuente con menos datos ponga todos los logros a 0.
        val final = Achievements.mergeUnlocks(live, prior)
        val unlocked = final.filter { it.unlocked }.map { it.apiName.uppercase() }.toSet()
        val priorUnlocked = prior?.filter { it.unlocked }?.map { it.apiName.uppercase() }?.toSet()
        val before = seen[id]?.let { s -> priorUnlocked?.let { s + it } ?: s } ?: priorUnlocked
        seen[id] = unlocked
        val changed = prior == null || prior.size != final.size || priorUnlocked != unlocked ||
            final.any { a -> val p = prior?.firstOrNull { it.apiName.equals(a.apiName, true) }; p?.unlockedAt != a.unlockedAt || p?.percent != a.percent }
        val fresh = if (before == null) emptyList() else final.filter { a ->
            if (!a.unlocked) return@filter false
            val key = a.apiName.uppercase()
            val isNew = key !in before
            val notifyKey = "$id|$key"
            val repeat = AchPopup.notifyAlreadyUnlocked && !isNew && notified.add(notifyKey)
            if (isNew) notified.add(notifyKey)
            isNew || repeat
        }
        if (changed) {
            Achievements.write(id, final)
            lib.update((lib.byId(id) ?: g).copy(achievementsDone = unlocked.size, achievementsTotal = final.size))
        }
        // Efectos inmediatos: sin esperas ni refrescos extra antes del aviso.
        var n = before?.size ?: 0
        fresh.sortedBy { it.unlockedAt ?: Long.MAX_VALUE }.forEach { a ->
            n++
            val toastAch = if (ra != null) {
                val pts = a.description.substringAfter("  ·  ", "").substringBefore(' ').toIntOrNull()
                a.copy(unlocked = true, description = a.description.substringBefore("  ·  ") + if (pts != null) "  ·  $pts pts" else "")
            } else a.copy(unlocked = true)
            AchToast.push(ToastData(g.name, toastAch, n, final.size))
        }
        val src = when { ra != null -> "RetroAchievements"; isNg -> "Newgrounds"; else -> "Steam" }
        progress[id] = Triple(src, unlocked.size, final.size)
        publishStatus(if (fresh.isNotEmpty()) "¡${fresh.size} nuevo(s) en ${g.name}!" else null)
    }

    private fun publishStatus(event: String?) {
        val msg = "Vigilando en tiempo real · " + progress.values.groupBy({ it.first }, { it.second to it.third })
            .entries.sortedBy { it.key }.joinToString(" · ") { (name, pairs) ->
                "$name (${pairs.size} juegos): ${pairs.sumOf { it.first }}/${pairs.sumOf { it.second }}"
            } + (if (event != null) " · $event" else "") +
            (notes.values.firstOrNull()?.let { " · Aviso: $it" } ?: "")
        if (RaLive.status != msg) RaLive.status = msg
    }
}

/** Sonidos del aviso: el de LibraShelf, tres huecos (PS5, Steam y Xbox, que rellenas tú) o un .wav tuyo. */
enum class AchSoundKind(val label: String, val res: String?) {
    none("Ninguno", null), libra("LibraShelf", "sounds/ach_librashelf.wav"), ps5("PS5", "sounds/ach_ps5.wav"), steam("Steam", "sounds/ach_steam.wav"), xbox("Xbox", "sounds/ach_xbox.wav"), custom("Propio", null),
}

object AchSound {
    private var kindS by mutableStateOf(runCatching { AchSoundKind.valueOf(Prefs.str("achSound", "libra")) }.getOrDefault(AchSoundKind.libra))
    var kind: AchSoundKind get() = kindS; set(v) { kindS = v; Prefs.put("achSound", v.name) }
    private var pathS by mutableStateOf(Prefs.str("achSoundPath", ""))
    var customPath: String get() = pathS; set(v) { pathS = v; Prefs.put("achSoundPath", v) }
    private var volS by mutableFloatStateOf(Prefs.double("achSoundVol", 0.8).toFloat())
    var volume: Float get() = volS; set(v) { volS = v }
    fun saveVolume() { Prefs.put("achSoundVol", volS.toDouble()) }

    fun play() {
        val k = kind
        if (k == AchSoundKind.none) return
        Thread {
            runCatching {
                val raw: java.io.InputStream = when {
                    k == AchSoundKind.custom -> java.io.File(customPath).takeIf { it.isFile }?.inputStream() ?: return@runCatching
                    else -> Thread.currentThread().contextClassLoader.getResourceAsStream(k.res!!) ?: return@runCatching
                }
                val ais = javax.sound.sampled.AudioSystem.getAudioInputStream(java.io.BufferedInputStream(raw))
                val clip = javax.sound.sampled.AudioSystem.getClip()
                clip.open(ais)
                (clip.getControl(javax.sound.sampled.FloatControl.Type.MASTER_GAIN) as? javax.sound.sampled.FloatControl)?.let { c ->
                    val db = 20f * kotlin.math.log10(volume.coerceIn(0.01f, 1f))
                    c.value = db.coerceIn(c.minimum, c.maximum)
                }
                clip.addLineListener { e -> if (e.type == javax.sound.sampled.LineEvent.Type.STOP) clip.close() }
                clip.start()
            }
        }.also { it.isDaemon = true }.start()
    }
}
