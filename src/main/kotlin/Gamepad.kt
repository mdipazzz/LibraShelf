@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWGamepadState

/** Estado de un mando en un instante. [axes]/[buttons] siguen el orden estándar de GLFW si [standard]; si no, son los crudos. */
class PadState(
    val slot: Int, val name: String, val standard: Boolean,
    val axes: FloatArray, val buttons: BooleanArray, val hats: IntArray,
)

/** Lectura de mandos (XInput, DualShock/DualSense, Switch Pro, genéricos…) con GLFW y su base de mapeos estándar. */
object Pads {
    private var ready = false
    /** GLFW pide usar siempre el mismo hilo para iniciar, leer y cerrar. */
    val thread = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "mandos").apply { isDaemon = true } }
        .asCoroutineDispatcher()

    @Synchronized fun start(): Boolean {
        if (!ready) ready = runCatching { GLFW.glfwInit() }.getOrDefault(false)
        return ready
    }

    @Synchronized fun stop() {
        if (ready) { runCatching { GLFW.glfwTerminate() }; ready = false }
    }

    @Synchronized fun poll(): List<PadState> {
        if (!ready) return emptyList()
        val out = mutableListOf<PadState>()
        for (j in GLFW.GLFW_JOYSTICK_1..GLFW.GLFW_JOYSTICK_LAST) {
            if (!GLFW.glfwJoystickPresent(j)) continue
            val std = GLFW.glfwJoystickIsGamepad(j)
            val name = (if (std) GLFW.glfwGetGamepadName(j) else null) ?: GLFW.glfwGetJoystickName(j) ?: "Mando $j"
            var axes = FloatArray(0)
            var buttons = BooleanArray(0)
            if (std) {
                val st = GLFWGamepadState.calloc()
                try {
                    if (GLFW.glfwGetGamepadState(j, st)) {
                        axes = FloatArray(6) { st.axes(it) }
                        buttons = BooleanArray(15) { st.buttons(it).toInt() != 0 }
                    }
                } finally { st.free() }
            } else {
                GLFW.glfwGetJoystickAxes(j)?.let { b -> axes = FloatArray(b.remaining()) { b.get(it) } }
                GLFW.glfwGetJoystickButtons(j)?.let { b -> buttons = BooleanArray(b.remaining()) { b.get(it).toInt() != 0 } }
            }
            val hats = GLFW.glfwGetJoystickHats(j)?.let { b -> IntArray(b.remaining()) { b.get(it).toInt() } } ?: IntArray(0)
            out += PadState(j, name, std, axes, buttons, hats)
        }
        return out
    }
}

private val bounce = spring<Float>(dampingRatio = 0.45f, stiffness = 520f)

@Composable
fun GamepadSection() {
    var pads by remember { mutableStateOf<List<PadState>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val ok = withContext(Pads.thread) { Pads.start() }
        if (!ok) { failed = true; return@LaunchedEffect }
        try {
            while (true) {
                pads = withContext(Pads.thread) { Pads.poll() }
                delay(16)
            }
        } finally {
            withContext(kotlinx.coroutines.NonCancellable + Pads.thread) { Pads.stop() }
        }
    }

    SettingsLabel("Mandos conectados")
    if (failed) {
        SettingsTile("No se pudo iniciar la lectura de mandos", "Falta la biblioteca nativa de GLFW (LWJGL) en esta instalación.")
        return
    }
    if (pads.isEmpty()) { EmptyPads(); return }
    pads.forEach { PadCard(it) }
}

@Composable
private fun EmptyPads() {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(88.dp).clip(RoundedCornerShape(32.dp)).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Gamepad, null, Modifier.size(44.dp), tint = cs.onSecondaryContainer)
            }
            Text("Conecta un mando", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
            Text("Por USB, Bluetooth o receptor, y pulsa cualquier botón. Se detecta solo.",
                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun PadCard(p: PadState) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(20.dp)).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Gamepad, null, Modifier.size(30.dp), tint = cs.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleLarge, color = cs.onSurface, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text("Ranura ${p.slot + 1}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                Surface(color = if (p.standard) cs.tertiaryContainer else cs.errorContainer, shape = CircleShape) {
                    Text(
                        if (p.standard) "Mapeo estándar" else "Sin mapeo",
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge,
                        color = if (p.standard) cs.onTertiaryContainer else cs.onErrorContainer,
                    )
                }
            }
            Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.padding(20.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (p.standard && p.axes.size >= 6 && p.buttons.size >= 15) StandardPadView(p) else RawPadView(p)
                }
            }
            if (p.standard) Text("Lo que veas encendido es lo que detecta LibraShelf.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}

/** Botón que rebota al pulsarse y cambia de forma (círculo → esquinas suaves) y de color. */
@Composable
private fun PadButton(label: String, on: Boolean, w: Dp, h: Dp = w, wide: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val scale by animateFloatAsState(if (on) 1.12f else 1f, bounce)
    val corner by animateDpAsState(if (on) 12.dp else minOf(w, h) / 2, spring(dampingRatio = 0.5f, stiffness = 500f))
    val bg by animateColorAsState(if (on) cs.primary else cs.surfaceContainerHighest)
    val fg by animateColorAsState(if (on) cs.onPrimary else cs.onSurfaceVariant)
    Box(Modifier.size(w, h).scale(scale).clip(RoundedCornerShape(corner)).background(bg), contentAlignment = Alignment.Center) {
        Text(label, style = if (wide) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = fg)
    }
}

/** Gatillo: píldora vertical que se llena desde abajo. */
@Composable
private fun TriggerBar(label: String, value: Float) {
    val cs = MaterialTheme.colorScheme
    val v by animateFloatAsState(value, spring(dampingRatio = 0.8f, stiffness = 700f))
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(44.dp, 96.dp).clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHighest), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(v.coerceIn(0.0001f, 1f)).clip(RoundedCornerShape(22.dp)).background(cs.tertiary))
        }
        Text("$label ${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun StickRing(label: String, x: Float, y: Float, pressed: Boolean) {
    val cs = MaterialTheme.colorScheme
    val ring = 124.dp
    val thumb = 48.dp
    val travel = with(LocalDensity.current) { ((ring - thumb) / 2).toPx() }
    val ax by animateFloatAsState(x.coerceIn(-1f, 1f), spring(dampingRatio = 0.6f, stiffness = 900f))
    val ay by animateFloatAsState(y.coerceIn(-1f, 1f), spring(dampingRatio = 0.6f, stiffness = 900f))
    val corner by animateDpAsState(if (pressed) 14.dp else thumb / 2, spring(dampingRatio = 0.5f, stiffness = 500f))
    val color by animateColorAsState(if (pressed) cs.primary else cs.primaryContainer)
    val line = cs.outlineVariant
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(ring).clip(CircleShape).background(cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawLine(line, Offset(14f, size.height / 2), Offset(size.width - 14f, size.height / 2), 2f)
                drawLine(line, Offset(size.width / 2, 14f), Offset(size.width / 2, size.height - 14f), 2f)
            }
            Box(
                Modifier.offset { IntOffset((ax * travel).toInt(), (ay * travel).toInt()) }
                    .size(thumb).clip(RoundedCornerShape(corner)).background(color),
            )
        }
        Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
        Text("%.2f · %.2f".format(x, y), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun StandardPadView(p: PadState) {
    val b = p.buttons
    val lt = ((p.axes[4] + 1f) / 2f).coerceIn(0f, 1f)
    val rt = ((p.axes[5] + 1f) / 2f).coerceIn(0f, 1f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
        // Hombros, gatillos y botones centrales.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            TriggerBar("LT", lt)
            PadButton("LB", b[4], 84.dp, 40.dp, wide = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PadButton("Atrás", b[6], 64.dp, 34.dp, wide = true)
                PadButton("Guía", b[8], 64.dp, 34.dp, wide = true)
                PadButton("Inicio", b[7], 64.dp, 34.dp, wide = true)
            }
            PadButton("RB", b[5], 84.dp, 40.dp, wide = true)
            TriggerBar("RT", rt)
        }
        // Sticks, cruceta y botones de acción.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            StickRing("Stick izquierdo", p.axes[0], p.axes[1], b[9])
            DPad(up = b[11], right = b[12], down = b[13], left = b[14])
            FaceButtons(a = b[0], bb = b[1], x = b[2], y = b[3])
            StickRing("Stick derecho", p.axes[2], p.axes[3], b[10])
        }
    }
}

@Composable
private fun DPad(up: Boolean, right: Boolean, down: Boolean, left: Boolean) {
    val s = 40.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PadButton("↑", up, s)
        Row(horizontalArrangement = Arrangement.spacedBy(s + 8.dp)) { PadButton("←", left, s); PadButton("→", right, s) }
        PadButton("↓", down, s)
    }
}

@Composable
private fun FaceButtons(a: Boolean, bb: Boolean, x: Boolean, y: Boolean) {
    val s = 46.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PadButton("Y", y, s)
        Row(horizontalArrangement = Arrangement.spacedBy(s + 8.dp)) { PadButton("X", x, s); PadButton("B", bb, s) }
        PadButton("A", a, s)
    }
}

@Composable
private fun RawPadView(p: PadState) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        p.axes.forEachIndexed { i, v ->
            val a by animateFloatAsState(((v + 1f) / 2f).coerceIn(0f, 1f), spring(dampingRatio = 0.8f, stiffness = 800f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Eje $i", Modifier.width(52.dp), style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                Box(Modifier.weight(1f).height(16.dp).clip(CircleShape).background(cs.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(a.coerceAtLeast(0.02f)).clip(CircleShape).background(cs.primary))
                }
                Text("%.2f".format(v), Modifier.width(48.dp), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            p.buttons.forEachIndexed { i, on -> PadButton("$i", on, 44.dp) }
            p.hats.forEachIndexed { i, h -> PadButton("Hat $i", h != 0, 72.dp, 40.dp, wide = true) }
        }
    }
}
