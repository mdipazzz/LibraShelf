import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.animateFloatAsState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.TextStyle as DateStyle
import java.util.Locale

private enum class RecentMode(val label: String) { recent("Jugados recientemente"), most("Más jugados") }

/** "Esta semana", "hace 1 semana", "noviembre"… para agrupar por fecha de la última partida. */
private fun bucketOf(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val days = ChronoUnit.DAYS.between(d, LocalDate.now())
    return when {
        days < 7 -> "Esta semana"
        days < 28 -> { val w = (days / 7).toInt(); if (w == 1) "hace 1 semana" else "hace $w semanas" }
        else -> {
            val m = d.month.getDisplayName(DateStyle.FULL, Locale("es"))
            if (d.year == LocalDate.now().year) m else "$m ${d.year}"
        }
    }
}

/** Fila "Jugados recientemente": el último juego en una tarjeta grande con su tiempo jugado y el resto como portadas, agrupadas por fecha. */
@Composable
fun RecentShelf(lib: Library, games: List<Game>, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var mode by remember { mutableStateOf(RecentMode.recent) }
    var menu by remember { mutableStateOf(false) }
    val items = remember(games, mode) {
        when (mode) {
            RecentMode.recent -> games.filter { it.lastPlayed != null }.sortedByDescending { it.lastPlayed }
            RecentMode.most -> games.filter { it.playSeconds > 0 }.sortedByDescending { it.playSeconds }
        }.take(15)
    }
    if (items.isEmpty()) return

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { menu = true }.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(mode.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, color = cs.onSurface)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(22.dp), tint = cs.onSurface)
            }
            SelectMenu(menu, { menu = false }, RecentMode.values().map { it to it.label }, mode, { mode = it })
        }
        Spacer(Modifier.width(12.dp))
        HorizontalDivider(Modifier.weight(1f), color = cs.outlineVariant.copy(alpha = 0.6f))
    }
    Spacer(Modifier.height(8.dp))

    fun label(g: Game): String = when (mode) {
        RecentMode.recent -> g.lastPlayed?.let { bucketOf(it) }.orEmpty()
        RecentMode.most -> formatHours(g.playSeconds)
    }
    HRow(padding = PaddingValues(vertical = 6.dp)) {
        itemsIndexed(items, key = { _, g -> g.id }) { i, g ->
            val l = label(g)
            val showLabel = i == 0 || l != label(items[i - 1])
            Column {
                Text(
                    if (showLabel) l else "", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                    maxLines = 1, modifier = Modifier.height(22.dp).wrapContentWidth(Alignment.Start, unbounded = true),
                )
                if (i == 0) RecentBigCard(lib, g, onOpen) else RecentCover(lib, g, onOpen)
            }
        }
    }
    Spacer(Modifier.height(28.dp))
}

private val CARD_H = 260.dp

@Composable
private fun RecentCover(lib: Library, game: Game, onOpen: (String) -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.04f else 1f, spring(dampingRatio = 0.55f, stiffness = 450f))
    GameContextArea(lib, game) {
        GameImage(
            game.coverSrc(), game.name, 420,
            Modifier.width(CARD_H * 2 / 3).height(CARD_H).graphicsLayer { scaleX = scale; scaleY = scale }
                .hoverable(src).clickable(interactionSource = src, indication = null) { onOpen(game.id) },
            RoundedCornerShape(16.dp),
        )
    }
}

@Composable
private fun RecentBigCard(lib: Library, game: Game, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val running = lib.isRunning(game.id)
    GameContextArea(lib, game) {
        Column(Modifier.width(340.dp).height(CARD_H).clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh).clickable { onOpen(game.id) }) {
            GameImage(game.heroSrc() ?: game.coverSrc(), game.name, 900, Modifier.fillMaxWidth().weight(1f), RoundedCornerShape(0.dp))
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayTile(running) { if (running) lib.stop(game.id) else lib.launch(game.id) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("TIEMPO JUGADO", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.5.sp), fontWeight = FontWeight.Bold, color = cs.onSurface)
                    Text("Última sesión: ${tr(formatAgo(game.lastPlayed))}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Total: ${formatHours(game.playSeconds)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

/** Botón de jugar de la tarjeta: se ilumina solo él al pasar el ratón; al presionarlo (o mientras se juega) se vuelve círculo y se invierten claro y oscuro. */
@Composable
private fun PlayTile(running: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val pressed by src.collectIsPressedAsState()
    val inv = pressed || running
    val r by androidx.compose.animation.core.animateDpAsState(if (inv) 28.dp else 14.dp, spring(dampingRatio = 0.6f, stiffness = 500f))
    val bg by animateColorAsState(
        when { inv -> cs.onPrimaryContainer; hover -> cs.primary; else -> cs.primaryContainer }, tween(140),
    )
    val fg by animateColorAsState(
        when { inv -> cs.primaryContainer; hover -> cs.onPrimary; else -> cs.onPrimaryContainer }, tween(140),
    )
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(r)).background(bg).hoverable(src)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(28.dp), tint = fg)
    }
}
