import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import java.awt.GraphicsEnvironment
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** Matiz que está usando la interfaz ahora mismo (el del juego seleccionado), para colorear el menú de la bandeja. */
object CurrentTheme { var hue by mutableStateOf(DEFAULT_HUE) }

/** Carga un PNG de resources sin romper la app si falta (devuelve null). */
fun resourcePainter(path: String): Painter? = runCatching {
    Thread.currentThread().contextClassLoader.getResourceAsStream(path)?.use { BitmapPainter(loadImageBitmap(it)) }
}.getOrNull()

/** Ajustes de la bandeja del sistema (mismas claves que la versión Flutter). */
object TraySettings {
    private var enabledS by mutableStateOf(Prefs.bool("tray_enabled", false))
    var enabled: Boolean get() = enabledS; set(v) { enabledS = v; Prefs.put("tray_enabled", v) }

    private var closeS by mutableStateOf(Prefs.bool("close_to_tray", true))
    var closeToTray: Boolean get() = closeS; set(v) { closeS = v; Prefs.put("close_to_tray", v) }

    /** ¿La X debe ocultar la ventana en vez de cerrar la app? */
    val hideOnClose: Boolean get() = enabled && closeToTray && SystemTray.isSupported()
}

/**
 * Icono en la bandeja. El clic izquierdo muestra la ventana; el derecho abre un menú propio (con los iconos de
 * los juegos y los colores de la app) en lugar del menú nativo de Windows, que no admite imágenes.
 */
@Composable
fun ApplicationScope.LibraTray(lib: Library, onShow: () -> Unit) {
    if (!TraySettings.enabled || !SystemTray.isSupported()) return
    var menuPos by remember { mutableStateOf<java.awt.Point?>(null) }
    val show by rememberUpdatedState(onShow)

    DisposableEffect(Unit) {
        val img = runCatching {
            Thread.currentThread().contextClassLoader.getResourceAsStream("icons/tray.png")?.use { ImageIO.read(it) }
        }.getOrNull()
        if (img == null) return@DisposableEffect onDispose { }
        val ti = TrayIcon(img, "LibraShelf").apply { isImageAutoSize = true }
        ti.addMouseListener(object : MouseAdapter() {
            private fun popup(e: MouseEvent) = e.isPopupTrigger || e.button == MouseEvent.BUTTON3
            override fun mousePressed(e: MouseEvent) { if (popup(e)) menuPos = e.point }
            override fun mouseReleased(e: MouseEvent) {
                if (popup(e)) menuPos = e.point
                else if (e.button == MouseEvent.BUTTON1) SwingUtilities.invokeLater { show() }
            }
        })
        val tray = SystemTray.getSystemTray()
        runCatching { tray.add(ti) }
        onDispose { runCatching { tray.remove(ti) } }
    }

    menuPos?.let { p -> key(p) { TrayMenu(lib, p, onShow = { menuPos = null; onShow() }, onClose = { menuPos = null }) } }
}

@Composable
private fun ApplicationScope.TrayMenu(lib: Library, at: java.awt.Point, onShow: () -> Unit, onClose: () -> Unit) {
    val recent = lib.games.filter { it.lastPlayed != null }.sortedByDescending { it.lastPlayed }.take(5)
    val margin = 10
    val w = 236
    val h = 2 * margin + 12 + 38 * (2 + recent.size) + 9 * (if (recent.isEmpty()) 1 else 2)
    val area = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    val x = (at.x - w / 2).coerceIn(area.x, maxOf(area.x, area.x + area.width - w))
    val y = (if (at.y > area.y + area.height / 2) at.y - h + margin else at.y - margin).coerceIn(area.y, maxOf(area.y, area.y + area.height - h))

    DialogWindow(
        onCloseRequest = onClose,
        state = rememberDialogState(position = WindowPosition(x.dp, y.dp), size = DpSize(w.dp, h.dp)),
        undecorated = true, transparent = true, resizable = false, alwaysOnTop = true,
    ) {
        DisposableEffect(window) {
            val l = object : WindowAdapter() { override fun windowLostFocus(e: WindowEvent) { onClose() } }
            window.addWindowFocusListener(l)
            window.toFront(); window.requestFocus()
            onDispose { window.removeWindowFocusListener(l) }
        }
        LibraTheme(CurrentTheme.hue) {
            val cs = MaterialTheme.colorScheme
            Box(Modifier.fillMaxSize().padding(margin.dp)) {
                Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), shadowElevation = 10.dp, modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.padding(6.dp)) {
                        TrayItem("Abrir LibraShelf", { Icon(Icons.Rounded.Home, null, Modifier.size(20.dp), tint = cs.primary) }, onShow)
                        if (recent.isNotEmpty()) {
                            HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 6.dp), color = cs.outlineVariant)
                            recent.forEach { g ->
                                TrayItem(g.name, {
                                    GameImage(g.iconSrc() ?: g.coverSrc(), g.name, 64, Modifier.fillMaxSize(), RoundedCornerShape(6.dp))
                                }) { onClose(); lib.launch(g.id) }
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp, horizontal = 6.dp), color = cs.outlineVariant)
                        TrayItem("Salir", { Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant) }) { exitApplication() }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrayItem(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(12.dp))
            .background(if (hovered) cs.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .hoverable(src).clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (hovered) cs.onSecondaryContainer else cs.onSurface)
    }
}
