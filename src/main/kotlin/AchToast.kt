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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Ajustes del aviso de logros (Configuración → Logros). */
enum class ToastPos(val label: String, val align: Alignment) {
    bottomEnd("Abajo a la derecha", Alignment.BottomEnd), bottomCenter("Abajo al centro", Alignment.BottomCenter), bottomStart("Abajo a la izquierda", Alignment.BottomStart),
    topEnd("Arriba a la derecha", Alignment.TopEnd), topCenter("Arriba al centro", Alignment.TopCenter), topStart("Arriba a la izquierda", Alignment.TopStart);
    val bottom get() = this == bottomEnd || this == bottomCenter || this == bottomStart
    val side get() = this == bottomEnd || this == bottomStart || this == topEnd || this == topStart
    val end get() = this == bottomEnd || this == topEnd
}

object AchPopup {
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

    fun push(t: ToastData) {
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
    val wDp = 420f * sc + pad
    val hDp = 190f * sc + pad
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
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val dens = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density * AchPopup.scale, dens.fontScale)) {
    val docked = AchPopup.docked
    Box(modifier.padding(if (docked) 0.dp else (24 * 1f).dp), contentAlignment = AchPopup.position.align) {
        val t = AchToast.current
        var shown by remember { mutableStateOf(false) }
        var progress by remember { mutableStateOf(0f) }
        LaunchedEffect(t) {
            if (t == null) return@LaunchedEffect
            shown = false; delay(40); shown = true
            val total = (AchPopup.seconds * 1000).toLong().coerceAtLeast(1500)
            val start = System.currentTimeMillis()
            while (System.currentTimeMillis() - start < total) { progress = (System.currentTimeMillis() - start) / total.toFloat(); delay(33) }
            shown = false; delay(380)
            AchToast.next()
        }
        val pos = AchPopup.position
        val fromRight = pos.end
        AnimatedVisibility(
            visible = shown && t != null,
            enter = (if (pos.side) slideInHorizontally(spring(0.8f, 420f)) { if (fromRight) it else -it } else slideInVertically(spring(0.8f, 420f)) { if (pos.bottom) it else -it }) + fadeIn(tween(160)),
            exit = (if (pos.side) slideOutHorizontally(tween(280)) { if (fromRight) it else -it } else slideOutVertically(tween(280)) { if (pos.bottom) it else -it }) + fadeOut(tween(220)),
        ) {
            if (t != null) {
                val big = 30.dp
                val shape = if (!docked) RoundedCornerShape(big) else when (pos) {
                    ToastPos.bottomEnd -> RoundedCornerShape(topStart = big)
                    ToastPos.bottomStart -> RoundedCornerShape(topEnd = big)
                    ToastPos.bottomCenter -> RoundedCornerShape(topStart = big, topEnd = big)
                    ToastPos.topEnd -> RoundedCornerShape(bottomStart = big)
                    ToastPos.topStart -> RoundedCornerShape(bottomEnd = big)
                    ToastPos.topCenter -> RoundedCornerShape(bottomStart = big, bottomEnd = big)
                }
                Surface(
                    color = cs.surfaceContainerHigh, shape = shape, tonalElevation = 6.dp, shadowElevation = if (docked) 0.dp else 16.dp,
                    modifier = Modifier.width(420.dp),
                ) {
                    Column {
                        Row(Modifier.padding(start = 18.dp, end = 22.dp, top = 18.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            AchIcon(t.ach.copy(unlocked = true), 64.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(15.dp), tint = cs.primary)
                                    Text("Logro desbloqueado", style = tp.labelMedium, color = cs.primary, maxLines = 1)
                                }
                                Text(t.ach.name, style = tp.titleMedium, maxLines = 2)
                                if (t.ach.description.isNotBlank()) Text(t.ach.description, style = tp.bodySmall, color = cs.onSurfaceVariant, maxLines = 2)
                                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.clip(CircleShape).background(cs.secondaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                                        Text("${t.done}/${t.total} · ${t.game}", style = tp.labelSmall, color = cs.onSecondaryContainer, maxLines = 1)
                                    }
                                    val p = t.ach.percent
                                    if (AchPopup.rarity && p != null) Box(Modifier.clip(CircleShape).background(if (p < 15) cs.tertiaryContainer else cs.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 3.dp)) {
                                        Text("%.1f %%".format(p), style = tp.labelSmall, color = if (p < 15) cs.onTertiaryContainer else cs.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        LinearProgressIndicator(progress = { 1f - progress }, Modifier.fillMaxWidth().height(3.dp), color = cs.primary, trackColor = cs.surfaceContainerHigh, gapSize = 0.dp, drawStopIndicator = {})
                    }
                }
            }
        }
    }
    }
}

/** Vigila el progreso de los emuladores de Steam de los juegos vinculados y avisa de cada logro nuevo, aunque abras el juego por fuera. */
object AchWatcher {
    private val seen = HashMap<String, Set<String>>()
    private val stamps = HashMap<String, Long>()

    suspend fun run(lib: Library) {
        // Al arrancar, intenta vincular solos los juegos sin fuente de logros (una vez por sesión y juego, con pausa entre búsquedas).
        runCatching {
            for (g in lib.games.toList()) {
                if (g.source == GameSource.steam || g.steamAppId != null) continue
                lib.autoLinkSteamAch(g.id); delay(1200)
            }
        }
        while (true) {
            runCatching {
                withContext(Dispatchers.IO) {
                    for (g in lib.games.toList()) {
                        val appId = g.steamAppId ?: continue
                        if (g.source == GameSource.steam) continue
                        runCatching { check(lib, g.id, appId) }
                    }
                }
            }
            delay(3000)
        }
    }

    private suspend fun check(lib: Library, id: String, appId: Int) {
        val st = LocalEmuAch.stamp(appId)
        if (st == 0L) return
        if (stamps[id] == st) return
        stamps[id] = st
        val g = lib.byId(id) ?: return
        val list = LocalEmuAch.read(appId, g.exePath) ?: return
        val unlocked = list.filter { it.unlocked }.map { it.apiName }.toSet()
        val before = seen[id]
        seen[id] = unlocked
        if (before == null) {                       // primera lectura: se guarda el estado actual sin avisar
            if (g.achievementsDone != unlocked.size || g.achievementsTotal != list.size)
                lib.update(g.copy(achievementsDone = unlocked.size, achievementsTotal = list.size))
            return
        }
        val fresh = list.filter { it.unlocked && it.apiName !in before }
        if (fresh.isEmpty()) return
        Achievements.write(id, list)
        lib.update((lib.byId(id) ?: g).copy(achievementsDone = unlocked.size, achievementsTotal = list.size))
        var n = before.size
        fresh.sortedBy { it.unlockedAt ?: Long.MAX_VALUE }.forEach { a ->
            n++
            AchToast.push(ToastData(g.name, a, n, list.size))
        }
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
