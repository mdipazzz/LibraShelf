import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.*
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Menú del engranaje con el estilo del menú de ajustes de Metrolist: cabecera, grupos de opciones con descripción y pie. */
@Composable
fun MetroSettingsMenu(lib: Library, expanded: Boolean, onDismiss: () -> Unit, onFullscreen: () -> Unit, onStats: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    fun act(f: () -> Unit): () -> Unit = { onDismiss(); f() }
    val total = lib.games.size
    val secs = lib.games.sumOf { it.playSeconds }

    val view = listOf(
        MenuEntry(Icons.Rounded.Fullscreen, "Pantalla completa", null, act { onFullscreen() }),
        MenuEntry(Icons.Rounded.BarChart, "Estadísticas", null, act { onStats() }),
        MenuEntry(Icons.Rounded.Download, "Descargas", null, act { lib.downloadsOpen = true }),
    )
    val library = listOf(
        MenuEntry(Icons.Rounded.CollectionsBookmark, "Colecciones y filtros", null, act { lib.collectionsOpen = true }),
        MenuEntry(Icons.Rounded.AutoAwesome, "Metadatos automáticos", null, act { lib.metadataOpen = true }),
    )
    val settings = listOf(
        MenuEntry(Icons.Rounded.Extension, "Integraciones", null, act { lib.settingsIntegrations = true; lib.settingsOpen = true }),
        MenuEntry(Icons.Rounded.Settings, "Configuración", null, act { lib.settingsIntegrations = false; lib.settingsOpen = true }),
    )

    DropdownMenu(
        expanded, onDismiss, shape = RoundedCornerShape(28.dp),
        containerColor = cs.surfaceContainerLow, tonalElevation = 0.dp,
    ) {
        Column(Modifier.width(260.dp).padding(horizontal = 8.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MenuGroup(view)
            MenuGroup(library)
            MenuGroup(settings)
        }
    }
}

@Composable
private fun MenuLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp, top = 2.dp))
}

/** Sección desplegable: se abre y cierra con un clic, dentro del mismo menú (sin ventanas flotantes que se cierren solas). */
@Composable
internal fun HoverSection(index: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, openIdx: Int, setOpen: (Int) -> Unit, items: List<MenuEntry>, openLeft: Boolean = false, blurb: String? = null) {
    val cs = MaterialTheme.colorScheme
    val open = openIdx == index
    val bg by animateColorAsState(if (open) cs.surfaceContainerHighest else cs.surfaceContainerHighest.copy(alpha = 0f), tween(140))
    val rot by androidx.compose.animation.core.animateFloatAsState(if (open) 90f else 0f, tween(160))
    Column {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
                .clickable { setOpen(if (open) -1 else index) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                blurb?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
            }
            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp).graphicsLayer { rotationZ = rot }, tint = cs.onSurfaceVariant)
        }
        androidx.compose.animation.AnimatedVisibility(open) {
            Column(Modifier.padding(start = 12.dp, top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { MenuRows(items) }
        }
    }
}
