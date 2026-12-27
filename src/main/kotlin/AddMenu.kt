@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private class AddOpt(val icon: ImageVector, val shape: androidx.compose.ui.graphics.Shape, val title: String, val sub: String, val onClick: () -> Unit)

/** Menú «Añadir juego» estilo M3 Expressive: filas con forma, título + descripción, entrada escalonada y resorte. */
@Composable
fun AddGameMenu(open: Boolean, onDismiss: () -> Unit, onManual: () -> Unit, onStore: () -> Unit, onEmu: () -> Unit, onLink: () -> Unit = {}) {
    val cs = MaterialTheme.colorScheme
    val opts = listOf(
        AddOpt(Icons.Rounded.Folder, ExpressiveShapes.Cookie9, "Juego manual", "Elige un ejecutable o carpeta", onManual),
        AddOpt(Icons.Rounded.Store, ExpressiveShapes.Flower, "Importar de tienda", "Steam, Epic, GOG, Playnite…", onStore),
        AddOpt(Icons.Rounded.VideogameAsset, ExpressiveShapes.Clover4, "Juego emulado", "ROMs y emuladores", onEmu),
        AddOpt(Icons.Rounded.Link, ExpressiveShapes.Pebble5, "Juego por enlace", "Juegos web: Newgrounds, itch.io…", onLink),
    )
    val tones = listOf(cs.primaryContainer to cs.onPrimaryContainer, cs.tertiaryContainer to cs.onTertiaryContainer, cs.secondaryContainer to cs.onSecondaryContainer, cs.errorContainer to cs.onErrorContainer)
    DropdownMenu(
        open, onDismiss, shape = RoundedCornerShape(28.dp),
        containerColor = cs.surfaceContainerHigh, tonalElevation = 6.dp, shadowElevation = 10.dp,
    ) {
        Column(Modifier.width(300.dp).padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Añadir juego", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp),
            )
            opts.forEachIndexed { i, o ->
                val a = remember { Animatable(0f) }
                LaunchedEffect(open) {
                    a.snapTo(0f)
                    kotlinx.coroutines.delay(40L * i)
                    a.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
                }
                val src = remember { MutableInteractionSource() }
                val hover by src.collectIsHoveredAsState()
                Row(
                    Modifier.fillMaxWidth()
                        .scale(0.9f + 0.1f * a.value).alpha(a.value.coerceIn(0f, 1f))
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (hover) cs.onSurface.copy(alpha = 0.08f) else cs.surfaceContainerHigh)
                        .hoverable(src)
                        .clickable { o.onClick() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShapeBadge(o.icon, o.shape, size = 44.dp, container = tones[i].first, content = tones[i].second)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(o.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Text(o.sub, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
