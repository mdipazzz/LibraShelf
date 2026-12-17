import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import java.awt.Cursor
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle

/** Barra superior integrada (sin marco del sistema): a la izquierda va [leading] (menú, pestañas, búsqueda), el hueco se arrastra y a la derecha están los botones de ventana. */
@Composable
fun WindowScope.TitleBar(state: WindowState, onClose: () -> Unit, leading: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val maxed = state.placement == WindowPlacement.Maximized
    val toggle = { state.placement = if (maxed) WindowPlacement.Floating else WindowPlacement.Maximized }
    Row(Modifier.fillMaxWidth().height(56.dp).background(cs.surfaceContainer)) {
        Row(Modifier.padding(start = 12.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leading()
        }
        var dragFrom by remember { mutableStateOf<Pair<Point, Point>?>(null) }
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .pointerInput(maxed) { detectTapGestures(onDoubleTap = { toggle() }) }
                .pointerInput(maxed) {
                    detectDragGestures(
                        onDragStart = { dragFrom = MouseInfo.getPointerInfo().location to window.location },
                        onDragEnd = { dragFrom = null },
                        onDragCancel = { dragFrom = null },
                    ) { change, _ ->
                        change.consume()
                        val (p0, w0) = dragFrom ?: return@detectDragGestures
                        if (maxed) return@detectDragGestures
                        val p = MouseInfo.getPointerInfo().location
                        window.setLocation(w0.x + p.x - p0.x, w0.y + p.y - p0.y)
                    }
                },
        )
        Box(Modifier.fillMaxHeight().padding(end = 8.dp), contentAlignment = Alignment.Center) { TitleExtras.content?.invoke() }
        Row(Modifier.height(40.dp)) {
            CaptionButton(Icons.Rounded.Remove, false) { state.isMinimized = true }
            CaptionButton(if (maxed) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare, false) { toggle() }
            CaptionButton(Icons.Rounded.Close, true) { onClose() }
        }
    }
}

@Composable
private fun CaptionButton(icon: ImageVector, close: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val bg = when {
        hover && close -> Color(0xFFC42B1C)
        hover -> cs.onSurface.copy(alpha = 0.10f)
        else -> Color.Transparent
    }
    Box(
        Modifier.width(46.dp).fillMaxHeight().background(bg).clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (hover && close) Color.White else cs.onSurface)
    }
}

/** Bordes y esquinas invisibles para redimensionar una ventana sin marco. */
@Composable
fun BoxScope.WindowResizeHandles(window: java.awt.Window, enabled: Boolean) {
    // Se mira el estado real de la ventana: maximizada o a pantalla completa no se puede redimensionar.
    var filled by remember { mutableStateOf(false) }
    LaunchedEffect(window) { while (true) { filled = isFilled(window); kotlinx.coroutines.delay(150) } }
    // Windows deja un borde de redimensionado nativo e invisible en las ventanas sin marco: se quita al estar maximizada o a pantalla completa.
    val canResize = enabled && !filled
    LaunchedEffect(window, canResize) { (window as? java.awt.Frame)?.let { f -> if (f.isResizable != canResize) f.isResizable = canResize } }
    if (!canResize) return
    val t = 5.dp
    val c = 10.dp

    @Composable
    fun Handle(mod: Modifier, cursor: Int, dx: Int, dy: Int) {
        var start by remember { mutableStateOf<Pair<Point, Rectangle>?>(null) }
        Box(
            mod.pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(cursor))).pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start = MouseInfo.getPointerInfo().location to window.bounds },
                    onDragEnd = { start = null },
                    onDragCancel = { start = null },
                ) { change, _ ->
                    change.consume()
                    val (p0, b0) = start ?: return@detectDragGestures
                    val p = MouseInfo.getPointerInfo().location
                    val ddx = p.x - p0.x
                    val ddy = p.y - p0.y
                    val min = window.minimumSize
                    var x = b0.x; var y = b0.y; var w = b0.width; var h = b0.height
                    if (dx < 0) { w = (b0.width - ddx).coerceAtLeast(min.width); x = b0.x + b0.width - w }
                    else if (dx > 0) w = (b0.width + ddx).coerceAtLeast(min.width)
                    if (dy < 0) { h = (b0.height - ddy).coerceAtLeast(min.height); y = b0.y + b0.height - h }
                    else if (dy > 0) h = (b0.height + ddy).coerceAtLeast(min.height)
                    window.setBounds(x, y, w, h)
                }
            },
        )
    }

    Handle(Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(vertical = c).width(t), Cursor.W_RESIZE_CURSOR, -1, 0)
    Handle(Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = c).width(t), Cursor.E_RESIZE_CURSOR, 1, 0)
    Handle(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(horizontal = c).height(t), Cursor.N_RESIZE_CURSOR, 0, -1)
    Handle(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = c).height(t), Cursor.S_RESIZE_CURSOR, 0, 1)
    Handle(Modifier.align(Alignment.TopStart).size(c), Cursor.NW_RESIZE_CURSOR, -1, -1)
    Handle(Modifier.align(Alignment.TopEnd).size(c), Cursor.NE_RESIZE_CURSOR, 1, -1)
    Handle(Modifier.align(Alignment.BottomStart).size(c), Cursor.SW_RESIZE_CURSOR, -1, 1)
    Handle(Modifier.align(Alignment.BottomEnd).size(c), Cursor.SE_RESIZE_CURSOR, 1, 1)
}

private fun isFilled(w: java.awt.Window): Boolean {
    val f = w as? java.awt.Frame
    if (f != null && (f.extendedState and java.awt.Frame.MAXIMIZED_BOTH) == java.awt.Frame.MAXIMIZED_BOTH) return true
    val gc = w.graphicsConfiguration ?: return false
    if (gc.device.fullScreenWindow === w) return true
    val sb = gc.bounds
    val b = w.bounds
    return b.width >= sb.width - 2 && b.height >= sb.height - 2
}
