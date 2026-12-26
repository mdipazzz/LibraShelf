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
}

class ToastData(val game: String, val ach: Achievement, val done: Int, val total: Int)

object AchToast {
    var current by mutableStateOf<ToastData?>(null); private set
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<ToastData>()

    private val recent = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun push(t: ToastData) {
        // Evita avisos repetidos si dos vigilantes ven el mismo logro (p. ej. emulador y cliente).
        val key = t.game + "|" + t.ach.apiName
        val now = System.currentTimeMillis()
        if (t.ach.apiName != "TEST") { if ((recent[key] ?: 0L) > now - 120_000) return; recent[key] = now }
        if (!AchPopup.enabled && !AchPopup.windows) return
        AchSound.play()
        if (AchPopup.windows) winNotify(t)
        if (AchPopup.enabled) { if (current == null) current = t else queue.add(t) }
    }

    fun next() { current = queue.poll() }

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

/** Ventana propia, siempre encima y sin marco, para ver el aviso sobre los juegos (en ventana o sin bordes). */
@Composable
fun androidx.compose.ui.window.ApplicationScope.AchOverlayWindow() {
    if (!AchPopup.enabled || !AchPopup.overlay) return
    val t = AchToast.current
    val sc = AchPopup.scale
    val pad = if (AchPopup.docked) 0f else 64f
    val wDp = AchPopup.width * sc + pad
    val hDp = (AchPopup.iconSize + 126f) * sc + pad
    val dockedNow = AchPopup.docked
    // Pegado: pantalla completa (esquina real, incluso sobre la barra de tareas). Flotante: área de trabajo, sin tapar la barra.
    val bnd = remember(t, AchPopup.position, dockedNow) {
        val ge = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
        if (dockedNow) ge.defaultScreenDevice.defaultConfiguration.bounds else ge.maximumWindowBounds
    }
    val pos = AchPopup.position
    val x = when { pos.side && pos.end -> bnd.x + bnd.width - wDp; pos.side -> bnd.x.toFloat(); else -> bnd.x + (bnd.width - wDp) / 2f }
    val y = if (pos.bottom) bnd.y + bnd.height - hDp else bnd.y.toFloat()
    val state = androidx.compose.ui.window.rememberDialogState(
        position = androidx.compose.ui.window.WindowPosition(x.dp, y.dp), size = androidx.compose.ui.unit.DpSize(wDp.dp, hDp.dp),
    )
    LaunchedEffect(x, y, wDp, hDp) {
        state.position = androidx.compose.ui.window.WindowPosition(x.dp, y.dp)
        state.size = androidx.compose.ui.unit.DpSize(wDp.dp, hDp.dp)
    }
    androidx.compose.ui.window.DialogWindow(
        onCloseRequest = {}, state = state, visible = t != null, title = "LibraShelf · logro",
        undecorated = true, transparent = true, resizable = false, focusable = false, alwaysOnTop = true,
    ) {
        LibraTheme(0xFFB4536B.toInt()) { AchToastLayer(Modifier.fillMaxSize()) }
    }
}

@Composable
private fun AchToastLayer(modifier: Modifier = Modifier.fillMaxSize()) {
    val tp = MaterialTheme.typography
    val dens = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density * AchPopup.scale, dens.fontScale)) {
    val docked = AchPopup.docked
    val pos = AchPopup.position
    Box(modifier.padding(if (docked) 0.dp else 24.dp), contentAlignment = pos.align) {
        val t = AchToast.current
        val enter = remember { Animatable(0f) }
        val pop = remember { Animatable(0f) }
        val bar = remember { Animatable(0f) }
        LaunchedEffect(t) {
            if (t == null) { enter.snapTo(0f); pop.snapTo(0f); bar.snapTo(0f); return@LaunchedEffect }
            enter.snapTo(0f); pop.snapTo(0f); bar.snapTo(0f)
            val total = (AchPopup.seconds * 1000).toInt().coerceAtLeast(1500)
            val style = AchPopup.anim
            launch {
                when (style) {
                    ToastAnim.slide -> enter.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 260f))
                    ToastAnim.bounce -> enter.animateTo(1f, spring(dampingRatio = 0.52f, stiffness = 200f))
                    ToastAnim.fade -> enter.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                }
            }
            launch { delay(140); pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f)) }
            launch { bar.animateTo(1f, tween(total, easing = LinearEasing)) }
            delay(total.toLong())
            enter.animateTo(0f, tween(340, easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)))
            AchToast.next()
        }
        if (t != null) {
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
                    val e = enter.value
                    if (style == ToastAnim.fade) {
                        alpha = e.coerceIn(0f, 1f); val s = 0.92f + 0.08f * e.coerceIn(0f, 1f); scaleX = s; scaleY = s
                    } else {
                        alpha = (e * 4f).coerceIn(0f, 1f)
                        if (pos.side) translationX = (1f - e) * size.width * (if (pos.end) 1f else -1f)
                        else translationY = (1f - e) * size.height * (if (pos.bottom) 1f else -1f)
                    }
                },
            ) {
                Box {
                ToastBackdrop(AchPopup.background, cs, loaded?.image, Modifier.matchParentSize())
                Column {
                    Row(Modifier.padding(start = 18.dp, end = 22.dp, top = 18.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.graphicsLayer { val p = pop.value; scaleX = p; scaleY = p; rotationZ = (1f - p) * -18f }) {
                            AchIcon(t.ach.copy(unlocked = true), AchPopup.iconSize.dp, AchPopup.shape?.toShape())
                        }
                        Column(Modifier.weight(1f).graphicsLayer { alpha = ((enter.value - 0.25f) / 0.75f).coerceIn(0f, 1f) }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    }
    }
}

/** Vigila en tiempo real Steam, RetroAchievements y Newgrounds y lanza los efectos (aviso, sonido, Windows) al instante. */
object AchWatcher {
    private const val POLL_MS = 700L          // archivos locales de Steam
    private const val ONLINE_MS = 1_500L      // RetroAchievements y Steam online mientras juegas
    private const val NG_MS = 2_500L          // Newgrounds (página HTML más pesada)
    private const val BACKGROUND_MS = 15_000L // cuando el juego no está abierto desde LibraShelf

    private val seen = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    private val stamps = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val lastEmuScan = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    private val lastOnline = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val wasRunning = java.util.Collections.synchronizedSet(HashSet<String>())
    private val pctRefreshing = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val checking = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    /** gameId → (fuente, logros conseguidos, total) para el estado mostrado en Integraciones. */
    private val progress = java.util.concurrent.ConcurrentHashMap<String, Triple<String, Int, Int>>()
    private val notes = java.util.concurrent.ConcurrentHashMap<String, String>()
    private fun note(id: String, msg: String?) { if (msg == null) notes.remove(id) else notes[id] = msg }

    suspend fun run(lib: Library) = coroutineScope {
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
        while (true) {
            runCatching {
                coroutineScope {
                    for (g in lib.games.toList()) {
                        if (g.steamAppId == null && RaLinks.get(g.id) == null && g.newgroundsAppId.isBlank()) continue
                        launch(Dispatchers.IO) { runCatching { check(lib, g.id) } }
                    }
                }
            }
            delay(POLL_MS)
        }
    }

    private suspend fun CoroutineScope.check(lib: Library, id: String) {
        if (checking.putIfAbsent(id, true) != null) return   // nunca solapar consultas del mismo juego
        try {
            val g = lib.byId(id) ?: return
            val ra = RaLinks.get(id)
            val isNg = ra == null && g.newgroundsAppId.isNotBlank() && NgPrefs.user.isNotBlank()
            val steamId = if (ra == null && !isNg) g.steamAppId else null
            val running = lib.isRunning(id)
            val now = System.currentTimeMillis()
            val justLaunched = running && synchronized(wasRunning) { wasRunning.add(id) }
            if (!running) synchronized(wasRunning) { wasRunning.remove(id) }

            // Línea base ANTES de consultar: Ra.achievements, Ng.medals y Achievements.online ya escriben el caché.
            val prior = Achievements.readCache(id)
            val interval = if (running) ONLINE_MS else BACKGROUND_MS
            var list: List<Achievement>? = null
            when {
                ra != null -> {
                    if (!RaPrefs.ready) note(id, "Faltan usuario o clave de RetroAchievements")
                    if (RaPrefs.ready && (justLaunched || now - (lastOnline[id] ?: 0L) >= interval)) {
                        lastOnline[id] = now
                        val res = runCatching { Ra.achievements(id, ra.raId) }
                        list = res.getOrNull()
                        note(id, res.exceptionOrNull()?.message?.take(140))
                    }
                }
                isNg -> if (justLaunched || now - (lastOnline[id] ?: 0L) >= (if (running) NG_MS else BACKGROUND_MS)) {
                    lastOnline[id] = now
                    val res = runCatching { Ng.medals(id, g.newgroundsAppId) }
                    list = res.getOrNull()
                    note(id, res.exceptionOrNull()?.message?.take(140))
                }
                steamId != null -> {
                    if (justLaunched || (running && (lastEmuScan[steamId] ?: 0L) < now - 30_000)) {
                        LocalEmuAch.invalidate(steamId)
                        lastEmuScan[steamId] = now
                    }
                    val st = LocalEmuAch.stamp(steamId)
                    if (st.isNotBlank() && st != "#" && stamps[id] != st) {
                        val local = LocalEmuAch.read(steamId, g.exePath) ?: SteamLocalAch.read(steamId)
                        if (local != null) {
                            stamps[id] = st
                            if (pctRefreshing.add(steamId)) launch(Dispatchers.IO) {
                                runCatching { Achievements.percentages(steamId) }; pctRefreshing.remove(steamId)
                            }
                            list = local
                        }
                    }
                    // Steam online mientras juegas: detecta desbloqueos en la nube o en otro equipo.
                    if (running && SteamAccount.id.isNotBlank() && (justLaunched || now - (lastOnline[id] ?: 0L) >= ONLINE_MS)) {
                        lastOnline[id] = now
                        val net = runCatching { Achievements.online(id, steamId, g.exePath) }.getOrNull()
                        list = if (list == null) net else net?.let { Achievements.mergeUnlocks(list!!, it) } ?: list
                    }
                }
            }
            val found = list
            if (found == null) { publishStatus(null); return }
            val pct = steamId?.let { Achievements.cachedPercentages(it) } ?: emptyMap()
            val live = if (pct.isEmpty()) found else found.map { it.copy(percent = Achievements.pctFor(pct, it.apiName) ?: it.percent) }
            // Nunca dejes que una fuente con menos datos ponga todos los logros a 0.
            val final = Achievements.mergeUnlocks(live, prior)
            val unlocked = final.filter { it.unlocked }.map { it.apiName.uppercase() }.toSet()
            val priorUnlocked = prior?.filter { it.unlocked }?.map { it.apiName.uppercase() }?.toSet()
            val before = seen[id]?.let { s -> priorUnlocked?.let { s + it } ?: s } ?: priorUnlocked
            seen[id] = unlocked
            val changed = prior == null || prior.size != final.size || priorUnlocked != unlocked
            val fresh = if (before == null) emptyList() else final.filter { it.unlocked && it.apiName.uppercase() !in before }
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
        } finally { checking.remove(id) }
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
