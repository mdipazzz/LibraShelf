import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val statMonths = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

private fun dayOf(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

/** Días consecutivos jugados hasta hoy (o hasta ayer si hoy aún no se jugó). */
private fun streakDays(sessions: List<GameSession>): Int {
    val days = sessions.map { dayOf(it.start) }.toSet()
    var d = LocalDate.now()
    if (d !in days) d = d.minusDays(1)
    var n = 0
    while (d in days) { n++; d = d.minusDays(1) }
    return n
}


@Composable
fun StatsScreen(lib: Library, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    // Copias: las sesiones y los juegos cambian desde otros hilos (p. ej. al cerrar un juego) mientras se dibuja.
    val sessions = lib.sessions.toList()
    val games = lib.games.toList()
    val totalSeconds = games.sumOf { it.playSeconds.coerceAtLeast(0L) }
    val played = remember(games) { games.filter { it.playSeconds > 0L }.sortedByDescending { it.playSeconds } }
    val streak = remember(sessions) { streakDays(sessions) }
    val months = remember(sessions) {
        val now = YearMonth.now()
        (5 downTo 0).map { now.minusMonths(it.toLong()) }.map { ym ->
            ym to sessions.filter { YearMonth.from(dayOf(it.start)) == ym }.sumOf { it.seconds.coerceAtLeast(0L) }
        }
    }
    val maxMonth = (months.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val top = played.take(8)
    val topMax = (top.firstOrNull()?.playSeconds ?: 1L).coerceAtLeast(1L)
    val recent = sessions.take(8)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 1000.dp
    val monthsCard: @Composable () -> Unit = {
                    Reveal(Unit, 1 * 90) {
                        SectionCard("Horas por mes") {
                            Row(Modifier.fillMaxWidth().height(if (wide) 260.dp else 180.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                                months.forEachIndexed { i, (ym, secs) ->
                                    val frac by animateFloatAsState(if (shown) secs.toFloat() / maxMonth else 0f, tween(700 + i * 90, easing = FastOutSlowInEasing))
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            if (secs == 0L) "" else if (secs >= 3600) "%.1f h".format(secs / 3600.0).replace('.', ',') else "${secs / 60} min",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Box(
                                            Modifier.fillMaxWidth(0.7f).height((6f + (if (wide) 200f else 120f) * frac.coerceIn(0f, 1f)).dp)
                                                .background(if (i == months.lastIndex) cs.primary else cs.primaryContainer, RoundedCornerShape(14.dp))
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(statMonths[ym.monthValue - 1], style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                    }
                                }
                            }
                            if (sessions.isEmpty()) Text(
                                "El historial se empieza a guardar desde ahora: juega algo desde LibraShelf y aparecerá aquí.",
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                            )
                        }
                    }

    }
    val topCard: @Composable () -> Unit = {
                    Reveal(Unit, 2 * 90) {
                        SectionCard("Más jugados") {
                            if (top.isEmpty()) Text("Aún no hay horas registradas.", color = cs.onSurfaceVariant)
                            top.forEachIndexed { i, g ->
                                val frac by animateFloatAsState(if (shown) g.playSeconds.toFloat() / topMax else 0f, tween(700 + i * 70, easing = FastOutSlowInEasing))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(34.dp).clip(if (i == 0) ExpressiveShapes.Cookie9 else CircleShape)
                                        .background(if (i == 0) cs.primary else cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge,
                                            color = if (i == 0) cs.onPrimary else cs.onSurfaceVariant)
                                    }
                                    GameImage(statIconSrc(g), g.name, 128, Modifier.size(34.dp), RoundedCornerShape(10.dp))
                                    Text(g.name, Modifier.weight(0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Box(Modifier.weight(1.2f).height(12.dp).background(cs.surfaceContainerHighest, CircleShape)) {
                                        Box(Modifier.fillMaxWidth(if (frac.isNaN()) 0.02f else frac.coerceIn(0.02f, 1f)).fillMaxHeight().background(cs.primary, CircleShape))
                                    }
                                    Text(formatHoursMinutes(g.playSeconds), style = MaterialTheme.typography.labelLarge,
                                        color = cs.onSurfaceVariant, modifier = Modifier.widthIn(min = 80.dp))
                                }
                            }
                        }
                    }

    }
    val achCard: @Composable () -> Unit = { Reveal(Unit, 3 * 90) { AchStatsSection(lib) } }
    val recentCard: @Composable () -> Unit = {
                    Reveal(Unit, 4 * 90) {
                        SectionCard("Sesiones recientes") {
                            if (recent.isEmpty()) Text("Todavía no hay sesiones guardadas.", color = cs.onSurfaceVariant)
                            recent.forEach { s ->
                                val g = lib.byId(s.gameId)
                                Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(18.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Box(Modifier.size(40.dp).clip(ExpressiveShapes.Pebble5).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                                            if (g != null) GameImage(statIconSrc(g), g.name, 128, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                                            else Icon(Icons.Rounded.SportsEsports, null, tint = cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(g?.name ?: "Juego eliminado", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(formatDayMonth(s.start), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                        }
                                        Pill(formatHoursMinutes(s.seconds))
                                    }
                                }
                            }
                            if (sessions.isNotEmpty()) {
                                val avg = sessions.sumOf { it.seconds.coerceAtLeast(0L) } / sessions.size
                                Text("Sesión media: ${formatHoursMinutes(avg)} · ${sessions.size} sesiones",
                                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
    }
    val statsRow: @Composable () -> Unit = {
                    Reveal(Unit, 0 * 90) {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            BigStat(Icons.Rounded.Timer, formatHoursMinutes(totalSeconds), "Tiempo total",
                                ExpressiveShapes.Cookie9, cs.primaryContainer, cs.onPrimaryContainer, Modifier.weight(1.3f).fillMaxHeight())
                            BigStat(Icons.Rounded.SportsEsports, "${played.size}/${games.size}", "Juegos jugados",
                                ExpressiveShapes.Flower, cs.tertiaryContainer, cs.onTertiaryContainer, Modifier.weight(1f).fillMaxHeight())
                            BigStat(Icons.Rounded.LocalFireDepartment, "$streak", "Racha (días)",
                                ExpressiveShapes.Clover4, cs.secondaryContainer, cs.onSecondaryContainer, Modifier.weight(1f).fillMaxHeight())
                            BigStat(Icons.Rounded.Timer, formatHoursMinutes(if (sessions.isEmpty()) 0L else sessions.sumOf { it.seconds.coerceAtLeast(0L) } / sessions.size), "Sesión media",
                                ExpressiveShapes.Pebble5, cs.surfaceContainerHighest, cs.onSurface, Modifier.weight(1f).fillMaxHeight())
                        }
                    }

    }
    Surface(color = cs.surface, modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onBack, shape = CircleShape) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                Spacer(Modifier.width(14.dp))
                Text("Estadísticas", style = MaterialTheme.typography.headlineMedium)
            }
            Column(
                Modifier.fillMaxSize().smoothVScroll().padding(start = 24.dp, end = 24.dp, bottom = 32.dp, top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                statsRow()
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(16.dp)) { monthsCard(); achCard() }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { topCard(); recentCard() }
                    }
                } else {
                    monthsCard(); topCard(); achCard(); recentCard()
                }
            }
        }
    }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = cs.primary)
            content()
        }
    }
}

@Composable
private fun BigStat(icon: ImageVector, value: String, label: String, badge: Shape, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(52.dp).clip(badge).background(bg), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(26.dp))
            }
            Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}

/** Icono del juego para las estadísticas; si es un .ico (que no se dibuja) usa la portada. */
private fun statIconSrc(g: Game): String? {
    val ic = g.iconSrc()
    return if (ic != null && !ic.endsWith(".ico", ignoreCase = true)) ic else g.coverSrc() ?: g.heroSrc() ?: ic
}
