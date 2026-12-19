import androidx.compose.runtime.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PadKey { Left, Right, Up, Down, A, B, X, Y, Start, LB, RB, LT, RT }

/**
 * Lee el mando con el mismo `Pads` de la pantalla de Mandos (mismo hilo, mismo GLFW) y emite pulsaciones,
 * con repetición al mantener una dirección. Si GLFW no está disponible no hace nada.
 */
object Pad {
    val events = Channel<PadKey>(Channel.BUFFERED)
    @Volatile var connected = false

    suspend fun run() {
        var lastSeen = System.currentTimeMillis()
        val held = HashMap<PadKey, Long>()
        val since = HashMap<PadKey, Long>()
        val repeats = setOf(PadKey.Left, PadKey.Right, PadKey.Up, PadKey.Down, PadKey.LB, PadKey.RB, PadKey.LT, PadKey.RT)
        while (true) {
            // La pantalla de Mandos cierra GLFW al salir; start() lo reabre si hace falta.
            val pads = try {
                withContext(Pads.thread) { if (Pads.start()) Pads.poll() else emptyList() }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (_: Throwable) {
                // GLFW quedó en mal estado (p. ej. lo cerró otra pantalla): se reinicia y se sigue intentando.
                runCatching { withContext(Pads.thread) { Pads.stop() } }
                delay(500); continue
            }
            val p = pads.firstOrNull { it.standard && it.buttons.size >= 15 && it.axes.size >= 2 }
            connected = p != null
            val now = System.currentTimeMillis()
            // Sin mando detectado durante un rato: reinicia GLFW para volver a enumerar los dispositivos.
            if (p != null) lastSeen = now
            else if (now - lastSeen > 4000) { lastSeen = now; runCatching { withContext(Pads.thread) { Pads.stop() } } }
            if (p != null) {
                val b = p.buttons
                val down = buildSet {
                    if (b[14] || p.axes[0] < -0.6f) add(PadKey.Left)
                    if (b[12] || p.axes[0] > 0.6f) add(PadKey.Right)
                    if (b[11] || p.axes[1] < -0.6f) add(PadKey.Up)
                    if (b[13] || p.axes[1] > 0.6f) add(PadKey.Down)
                    if (b[0]) add(PadKey.A); if (b[1]) add(PadKey.B); if (b[2]) add(PadKey.X); if (b[3]) add(PadKey.Y)
                    if (b[4]) add(PadKey.LB); if (b[5]) add(PadKey.RB); if (b[7]) add(PadKey.Start)
                    if (p.axes.size > 5) { if (p.axes[4] > 0.5f) add(PadKey.LT); if (p.axes[5] > 0.5f) add(PadKey.RT) }
                }
                for (k in PadKey.values()) {
                    if (k in down) {
                        val first = since.getOrPut(k) { now }
                        val last = held[k]
                        if (last == null) { events.trySend(k); held[k] = now }
                        else if (k in repeats && now - first > 400 && now - last > 120) { events.trySend(k); held[k] = now }
                    } else { held.remove(k); since.remove(k) }
                }
            }
            delay(16)
        }
    }
}

/**
 * Conecta el mando con la pantalla completa: ←/→ (o LB/RB) cambian de juego, A juega o detiene, B sale,
 * X marca favorito, Y abre las notas y Start entra o sale de la pantalla completa.
 */
@Composable
fun PadEffect(lib: Library, fullscreen: Boolean, setFullscreen: (Boolean) -> Unit) {
    val fs by rememberUpdatedState(fullscreen)
    LaunchedEffect(Unit) {
        launch { Pad.run() }
        for (k in Pad.events) {
            // Si LibraShelf no es la ventana activa (p. ej. estás jugando), el mando no es suyo: no tocar nada.
            if (java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow == null) continue
            runCatching {
                when (k) {
                    PadKey.Start -> setFullscreen(!fs)
                    else -> if (fs) TvNav.handle(lib, k) { setFullscreen(false) } else PadKeys.send(k)
                }
            }
        }
    }
}

/**
 * Fuera de la pantalla completa, el mando se traduce a teclas para que funcione en toda la app:
 * cruceta/stick = flechas (mueven el foco), A = Intro (pulsa), B = Escape (cierra/atrás), LB/RB = Shift+Tab / Tab.
 */
object PadKeys {
    fun send(k: PadKey) {
        val (code, shift) = when (k) {
            PadKey.Up -> java.awt.event.KeyEvent.VK_UP to false
            PadKey.Down -> java.awt.event.KeyEvent.VK_DOWN to false
            PadKey.Left -> java.awt.event.KeyEvent.VK_LEFT to false
            PadKey.Right -> java.awt.event.KeyEvent.VK_RIGHT to false
            PadKey.A -> java.awt.event.KeyEvent.VK_ENTER to false
            PadKey.B -> java.awt.event.KeyEvent.VK_ESCAPE to false
            PadKey.LB -> java.awt.event.KeyEvent.VK_TAB to true
            PadKey.RB -> java.awt.event.KeyEvent.VK_TAB to false
            else -> return
        }
        java.awt.EventQueue.invokeLater {
            val target = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: return@invokeLater
            val mods = if (shift) java.awt.event.InputEvent.SHIFT_DOWN_MASK else 0
            val ch = if (code == java.awt.event.KeyEvent.VK_ENTER) '\n' else java.awt.event.KeyEvent.CHAR_UNDEFINED
            fun ev(id: Int) = java.awt.event.KeyEvent(target, id, System.currentTimeMillis(), mods, code, ch)
            target.dispatchEvent(ev(java.awt.event.KeyEvent.KEY_PRESSED))
            target.dispatchEvent(ev(java.awt.event.KeyEvent.KEY_RELEASED))
        }
    }
}
