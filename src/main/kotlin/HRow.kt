import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Fila horizontal fácil de recorrer con el ratón: se arrastra con el botón izquierdo y, al pasar el cursor,
 * aparecen flechas a los lados para avanzar por páginas.
 */
@Composable
fun HRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 14.dp,
    padding: PaddingValues = PaddingValues(0.dp),
    content: LazyListScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    Box(modifier.hoverable(src)) {
        LazyRow(
            Modifier.draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { d -> scope.launch { state.scrollBy(-d) } },
            ),
            state = state,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = padding,
            content = content,
        )
        @Composable
        fun Arrow(icon: androidx.compose.ui.graphics.vector.ImageVector, visible: Boolean, align: Alignment, dir: Float) {
            AnimatedVisibility(visible && hovered, Modifier.align(align).padding(horizontal = 6.dp), enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(cs.surfaceContainerHighest.copy(alpha = 0.92f))
                        .clickable { scope.launch { state.animateScrollBy(dir * 720f) } },
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, tint = cs.onSurface) }
            }
        }
        Arrow(Icons.Rounded.ChevronLeft, state.canScrollBackward, Alignment.CenterStart, -1f)
        Arrow(Icons.Rounded.ChevronRight, state.canScrollForward, Alignment.CenterEnd, 1f)
    }
}
