import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private class HubGame(val game: Game, val items: List<Achievement>) {
    val done get() = items.count { it.unlocked }
    val total get() = items.size
}
private class HubItem(val game: Game, val ach: Achievement)

/** Logros para la pantalla de Estadísticas: resumen de todos los juegos, últimos desbloqueados y más raros. */
@Composable
fun AchStatsSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    var data by remember { mutableStateOf<List<HubGame>?>(null) }
    // Se recarga cuando cambian los contadores de algún juego (el vigilante actualiza `achievementsDone`).
    val sig = lib.games.sumOf { it.achievementsDone * 1000L + it.achievementsTotal }
    LaunchedEffect(sig, lib.games.size) {
        data = withContext(Dispatchers.IO) {
            lib.games.toList().mapNotNull { g ->
                val l = Achievements.readCache(g.id)
                if (l.isNullOrEmpty()) null else HubGame(g, l)
            }
        }
    }
    val fmt = remember { DateTimeFormatter.ofPattern("d/M/yyyy") }
    fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(fmt)
    val list = data ?: return
    if (list.isEmpty()) { HubCard("Logros") { Text("Aún no hay logros guardados.", color = cs.onSurfaceVariant) }; return }

    val all = list.flatMap { hg -> hg.items.map { HubItem(hg.game, it) } }
    val unlocked = all.filter { it.ach.unlocked }
    val perfect = list.count { it.total > 0 && it.done == it.total }
    val recent = unlocked.filter { it.ach.unlockedAt != null }.sortedByDescending { it.ach.unlockedAt }.take(8)
    val rarest = unlocked.filter { it.ach.percent != null }.sortedBy { it.ach.percent }.take(5)
    val pct = if (all.isEmpty()) 0 else unlocked.size * 100 / all.size

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HubStat("${unlocked.size} / ${all.size}", "Logros conseguidos", "$pct %", cs.primaryContainer, cs.onPrimaryContainer, Modifier.weight(1.3f))
            HubStat("${list.size}", "Juegos con logros", null, cs.secondaryContainer, cs.onSecondaryContainer, Modifier.weight(1f))
            HubStat("$perfect", "Completados al 100 %", null, cs.tertiaryContainer, cs.onTertiaryContainer, Modifier.weight(1f))
        }
        if (recent.isNotEmpty()) HubCard("Logros recientes") {
            recent.forEach { HubRow(it, lib, sub = "${it.game.name} · ${date(it.ach.unlockedAt!!)}") }
        }
        if (rarest.isNotEmpty()) HubCard("Tus logros más raros") {
            rarest.forEach { HubRow(it, lib, sub = it.game.name, chip = "%.1f %%".format(it.ach.percent)) }
        }
        HubCard("Progreso por juego") {
            list.sortedWith(compareByDescending<HubGame> { it.done.toFloat() / it.total.coerceAtLeast(1) }.thenBy { it.game.name.lowercase() }).take(10).forEach { hg ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { lib.achievementsId = hg.game.id }
                        .background(cs.surfaceContainer).padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GameImage(hg.game.coverSrc() ?: hg.game.heroSrc(), hg.game.name, 128, Modifier.size(44.dp), RoundedCornerShape(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(hg.game.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = tp.titleSmall)
                        LinearProgressIndicator(
                            progress = { hg.done.toFloat() / hg.total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                            color = if (hg.done == hg.total) cs.tertiary else cs.primary, trackColor = cs.surfaceContainerHighest,
                        )
                    }
                    Text("${hg.done}/${hg.total}", style = tp.labelLarge, color = cs.onSurfaceVariant, modifier = Modifier.widthIn(min = 64.dp))
                }
            }
        }
    }
}

@Composable
private fun HubCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = cs.primary, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun HubStat(value: String, label: String, badge: String?, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(color = bg, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(value, style = MaterialTheme.typography.headlineMedium, color = fg, maxLines = 1)
                if (badge != null) Box(Modifier.clip(CircleShape).background(fg.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text(badge, style = MaterialTheme.typography.labelLarge, color = fg)
                }
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = fg.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun HubRow(it: HubItem, lib: Library, sub: String, chip: String? = null) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { lib.achievementsId = it.game.id }
            .background(cs.surfaceContainer).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AchIcon(it.ach, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(it.ach.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (chip != null) Box(Modifier.clip(CircleShape).background(cs.tertiaryContainer).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text(chip, style = MaterialTheme.typography.labelMedium, color = cs.onTertiaryContainer)
        }
    }
}
