@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Estado compartido de un grupo de botones: al pulsar uno, ese se ensancha y los demás del grupo se estrechan lo mismo. */
class ButtonGroupState {
    var count by mutableStateOf(0)
    var pressedId by mutableStateOf(-1)
    var nextId = 0
}

private val LocalButtonGroup = androidx.compose.runtime.compositionLocalOf<ButtonGroupState?> { null }

/** Fila de [GroupButton]s cuyo ancho total no cambia: el botón pulsado toma el espacio de sus vecinos del grupo. */
@Composable
fun ButtonGroup(content: @Composable () -> Unit) {
    val st = remember { ButtonGroupState() }
    androidx.compose.runtime.CompositionLocalProvider(LocalButtonGroup provides st) {
        Row(verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/**
 * Botón de un grupo conectado M3E: esquinas exteriores redondas, interiores
 * suaves; el seleccionado es un círculo perfecto. Al presionarlo (si no está
 * seleccionado) se ensancha a costa de los demás botones de su grupo.
 */
@Composable
fun GroupButton(
    icon: ImageVector,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val group = LocalButtonGroup.current
    val id = remember { group?.let { it.nextId++ } ?: -1 }
    androidx.compose.runtime.DisposableEffect(group) {
        group?.let { it.count++ }
        onDispose { group?.let { it.count--; if (it.pressedId == id) it.pressedId = -1 } }
    }
    val press = pressed && !selected // el seleccionado (círculo) no cambia al pulsarlo
    LaunchedEffect(press) {
        if (group != null) { if (press) group.pressedId = id else if (group.pressedId == id) group.pressedId = -1 }
    }
    val full = 20.dp
    val soft = 8.dp
    fun target(outer: Boolean) = if (selected || outer) full else soft
    val left by animateDpAsState(target(first), spring(dampingRatio = 0.6f, stiffness = 500f))
    val right by animateDpAsState(target(last), spring(dampingRatio = 0.6f, stiffness = 500f))
    val bg by animateColorAsState(if (selected) cs.primary else cs.secondaryContainer)
    val fg = if (selected) cs.onPrimary else cs.onSecondaryContainer
    val extra = 16.dp
    val goal = when {
        group == null || group.count < 2 -> 40.dp
        press -> 40.dp + extra
        group.pressedId != -1 && group.pressedId != id -> 40.dp - extra / (group.count - 1)
        else -> 40.dp
    }
    val w by animateDpAsState(goal, spring(dampingRatio = 0.6f, stiffness = 500f))
    Box(
        Modifier
            .size(w, 40.dp)
            .clip(RoundedCornerShape(topStart = left, bottomStart = left, topEnd = right, bottomEnd = right))
            .background(bg)
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.requiredSize(20.dp))
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** Imagen de un juego con cargador y, si no hay imagen, la inicial del nombre. */
@Composable
fun GameImage(
    src: String?,
    name: String,
    maxDim: Int,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(12.dp),
    spinner: Boolean = false,
) {
    val cs = MaterialTheme.colorScheme
    val img by rememberImage(src, maxDim)
    Box(modifier.clip(shape).background(cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
        val l = img
        when {
            l != null -> Image(l.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            src != null && spinner -> LoadingShapes(40.dp)
            else -> Text(
                name.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun RatingStars(value: Int, size: Dp = 20.dp, onChange: ((Int) -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Row {
        for (i in 1..5) {
            val m = if (onChange != null) Modifier.clickable { onChange(if (value == i) 0 else i) } else Modifier
            Icon(
                if (i <= value) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                null,
                tint = if (i <= value) cs.primary else cs.outline,
                modifier = m.size(size),
            )
        }
    }
}

/** Tarjeta vertical con portada y nombre (pantalla de inicio). Crece al pasar el ratón. */
@Composable
fun PortraitCard(game: Game, onClick: () -> Unit, width: Dp = 150.dp, fill: Boolean = false, showFavorite: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { pressed -> 0.97f; hovered -> 1.05f; else -> 1f },
        spring(dampingRatio = 0.55f, stiffness = 450f),
    )
    Column(
        (if (fill) Modifier.fillMaxWidth() else Modifier.width(width))
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(UiSettings.coverCorner.dp))
            .hoverable(source)
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .padding(bottom = 6.dp),
    ) {
        Box {
            GameImage(
                game.coverSrc(), game.name, 360,
                (if (fill) Modifier.fillMaxWidth().aspectRatio(2f / 3f) else Modifier.width(width).height(width * 1.5f)),
                RoundedCornerShape(UiSettings.coverCorner.dp),
            )
            if (showFavorite && game.favorite)
                ShapeBadge(Icons.Rounded.Favorite, ExpressiveShapes.Cookie9, Modifier.align(Alignment.TopEnd).padding(8.dp), size = 34.dp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            game.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall, color = cs.onSurface,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            formatHours(game.playSeconds), maxLines = 1,
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Aparece con fundido y un pequeño desplazamiento; `key` reinicia la animación. */
@Composable
fun Reveal(key: Any, delayMs: Int = 0, content: @Composable () -> Unit) {
    var shown by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { delay(delayMs.toLong()); shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(450, easing = FastOutSlowInEasing))
    Box(Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 28f }) { content() }
}

@Composable
fun InfoCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.primary)
            content()
        }
    }
}


@Composable
fun Pill(text: String) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.secondaryContainer, shape = CircleShape) {
        Text(
            text, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}


/**
 * Asa para redimensionar paneles arrastrando en horizontal. `onDelta` recibe el
 * desplazamiento en dp (positivo = hacia la derecha); doble clic restablece.
 */
@Composable
fun ResizeHandle(
    modifier: Modifier = Modifier,
    onDelta: (Dp) -> Unit,
    onDone: () -> Unit = {},
    onReset: () -> Unit = {},
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val dragged by src.collectIsDraggedAsState()
    val active = hovered || dragged
    val h by animateDpAsState(if (active) 64.dp else 36.dp, spring(dampingRatio = 0.55f, stiffness = 450f))
    val w by animateDpAsState(if (active) 6.dp else 4.dp, spring(dampingRatio = 0.55f, stiffness = 450f))
    val a by animateFloatAsState(if (active) 0.9f else 0.35f, tween(150))
    Box(
        modifier
            .width(12.dp)
            .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
            .hoverable(src)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onReset() }) }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { d -> onDelta(with(density) { d.toDp() }) },
                interactionSource = src,
                onDragStopped = { onDone() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(w).height(h).clip(CircleShape).background(cs.onSurfaceVariant.copy(alpha = a)))
    }
}

/** Grupo de botones conectados con texto (M3E): el seleccionado se vuelve una píldora completa. */
@Composable
fun <T> ConnectedButtonGroup(
    options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { i, o ->
            val sel = o == selected
            val outerStart = if (sel || i == 0) 20.dp else 8.dp
            val outerEnd = if (sel || i == options.lastIndex) 20.dp else 8.dp
            val spec = spring<Dp>(dampingRatio = 0.6f, stiffness = 500f)
            val cs1 by animateDpAsState(outerStart, spec)
            val cs2 by animateDpAsState(outerEnd, spec)
            val bg by animateColorAsState(if (sel) cs.primary else cs.secondaryContainer, tween(200))
            val fg by animateColorAsState(if (sel) cs.onPrimary else cs.onSecondaryContainer, tween(200))
            Box(
                Modifier.height(40.dp)
                    .clip(RoundedCornerShape(topStart = cs1, bottomStart = cs1, topEnd = cs2, bottomEnd = cs2))
                    .background(bg).clickable { onSelect(o) }.padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
            }
        }
    }
}
