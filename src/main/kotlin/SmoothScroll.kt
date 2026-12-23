import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

/**
 * Rueda del mouse con desplazamiento suave (inercia): cada «tick» se acumula y se aplica poco a poco en cada fotograma.
 * Con initialPass = false (por defecto) respeta lo que ya consumieron los hijos (links, filas horizontales, listas internas):
 * ponlo DESPUÉS de verticalScroll. Con initialPass = true actúa primero (para cuadrículas/listas cuyo contenido no hace scroll).
 * En los extremos deja pasar el evento al contenedor de arriba.
 */
fun Modifier.smoothWheel(state: ScrollableState, initialPass: Boolean = false, pixelsPerTick: Float = 110f, smoothing: Float = 0.09f): Modifier =
    this.pointerInput(state) {
        coroutineScope {
            var pending = 0f
            var job: Job? = null
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(if (initialPass) PointerEventPass.Initial else PointerEventPass.Main)
                    if (e.type != PointerEventType.Scroll) continue
                    val c = e.changes.firstOrNull() ?: continue
                    if (c.isConsumed) continue
                    val dy = c.scrollDelta.y
                    if (dy == 0f || c.scrollDelta.x != 0f) continue
                    if ((dy > 0 && !state.canScrollForward) || (dy < 0 && !state.canScrollBackward)) continue
                    pending += dy * pixelsPerTick
                    e.changes.forEach { it.consume() }
                    if (job?.isActive != true) {
                        job = launch {
                            var last = withFrameNanos { it }
                            while (abs(pending) > 0.5f) {
                                val now = withFrameNanos { it }
                                val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                                last = now
                                val step = pending * (1f - exp(-dt / smoothing))
                                val used = state.dispatchRawDelta(step)
                                pending -= step
                                if (abs(used) < abs(step) * 0.5f) pending = 0f
                            }
                            pending = 0f
                        }
                    }
                }
            }
        }
    }

/** Sustituye a `verticalScroll(rememberScrollState())` con rueda suave. */
@Composable
fun Modifier.smoothVScroll(): Modifier {
    val s: ScrollState = rememberScrollState()
    return this.verticalScroll(s).smoothWheel(s)
}
