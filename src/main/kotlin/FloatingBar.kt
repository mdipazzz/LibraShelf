@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Barra flotante inferior: añadir juego, descargas y juego aleatorio. */
@Composable
fun FloatingBar(lib: Library, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surfaceContainerHigh, shape = CircleShape, shadowElevation = 12.dp,
        modifier = modifier.shadow(12.dp, CircleShape, clip = false),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                var menu by remember { mutableStateOf(false) }
                var linkOpen by remember { mutableStateOf(false) }
                BarButton(Icons.Rounded.Add) { menu = true }
                AddGameMenu(
                    menu, { menu = false },
                    onManual = { menu = false; addGame(lib) },
                    onStore = { menu = false; StoreImportUi.open = true },
                    onEmu = { menu = false; lib.addingEmu = true },
                    onLink = { menu = false; linkOpen = true },
                )
                if (linkOpen) LinkGameDialog(lib) { linkOpen = false }
            }
            BarButton(Icons.Rounded.Download) { lib.downloadsOpen = true }
            BarButton(Icons.Rounded.Casino) { lib.randomGame() }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { pressed -> 0.88f; hovered -> 1.1f; else -> 1f },
        spring(dampingRatio = 0.5f, stiffness = 500f),
    )
    val bg by animateFloatAsState(if (hovered) 0.14f else 0f)
    Box(
        Modifier.size(width = 48.dp, height = 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(cs.onSurface.copy(alpha = bg))
            .hoverable(src)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = cs.onSurface, modifier = Modifier.size(24.dp)) }
}
