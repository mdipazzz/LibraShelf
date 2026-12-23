import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch

/** Como en HowLongToBeat: "7 Horas", "11½ Horas", "45 Min". */
fun hltbHours(seconds: Int): String {
    if (seconds <= 0) return "—"
    val minutes = seconds / 60.0
    if (minutes < 60) return "${Math.round(minutes)} Min"
    val half = Math.round(seconds / 1800.0) / 2.0
    val whole = half.toInt()
    val frac = if (half - whole >= 0.5) "½" else ""
    val n = if (whole == 0 && frac.isNotEmpty()) "" else "$whole"
    return "$n$frac Horas"
}

private fun compact(n: Int): String = when {
    n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0)
    n >= 1000 -> (if (n >= 100_000) "%.0fK" else "%.1fK").format(n / 1000.0)
    else -> "$n"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HltbScreen(lib: Library, gameId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val game = lib.byId(gameId)
    if (game == null) { LaunchedEffect(Unit) { onBack() }; return }
    val scope = rememberCoroutineScope()
    var data by remember(gameId) { mutableStateOf<HltbGame?>(null) }
    var loading by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val hero by rememberImage(game.heroSrc(), 1800)

    fun refresh() {
        loading = true; msg = null
        scope.launch {
            msg = lib.fetchHltb(gameId)
            data = HltbCache.read(gameId)
            loading = false
        }
    }
    LaunchedEffect(gameId) {
        data = HltbCache.read(gameId)
        if (data == null && (game.ttbNormally > 0 || game.ttbHastily > 0)) refresh()
    }

    val d = data
    val main = d?.main ?: game.ttbHastily
    val plus = d?.plus ?: game.ttbNormally
    val complete = d?.complete ?: game.ttbCompletely
    val all = d?.all ?: 0
    val hasData = main + plus + complete > 0
    val played = game.playSeconds
    val developer = game.developer.ifEmpty { d?.developer ?: "" }
    val year = game.releaseDate?.let {
        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).year
    } ?: d?.year?.takeIf { it > 0 }

    val stats = listOfNotNull(
        d?.playing?.takeIf { it > 0 }?.let { compact(it) to "Jugando" },
        d?.backlogs?.takeIf { it > 0 }?.let { compact(it) to "Pendientes" },
        d?.replays?.takeIf { it > 0 }?.let { compact(it) to "Rejugados" },
        d?.retired?.takeIf { it > 0 }?.let { compact(it) to "Abandonado" },
        d?.rating?.takeIf { it > 0 }?.let { "$it%" to "Valoración" },
        d?.beat?.takeIf { it > 0 }?.let { compact(it) to "Terminado" },
    )
    val boxes = listOfNotNull(
        if (all > 0) Triple("HowLongToBeat", all, true) else null,
        Triple("Historia principal", main, false),
        Triple("Historia + extras", plus, false),
        Triple("Completista", complete, false),
    ).filter { it.second > 0 }

    Surface(color = cs.surface, modifier = modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize()) {
        if (Backdrop.mode != BackdropMode.blur) Box(Modifier.fillMaxWidth().height(320.dp)) {
            ScreenBackdrop(game.heroSrc(), Modifier.fillMaxSize())
            // Se corta con un degradado hacia el fondo, igual que el desenfoque.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Transparent, 0.95f to cs.surface, 1f to cs.surface)))
        }
        Column(Modifier.fillMaxSize()) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp))
            Column(Modifier.weight(1f).smoothVScroll().padding(bottom = 32.dp)) {
                // ── Cabecera con el hero difuminado que se funde con la pantalla ──
                Box(Modifier.fillMaxWidth().height(290.dp).background(if (Backdrop.mode == BackdropMode.blur) cs.surface else Color.Transparent)) {
                    if (Backdrop.mode == BackdropMode.blur) {
                        hero?.let {
                            Image(it.image, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize().blur(UiSettings.heroBlur.dp))
                        }
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Color.Transparent, 0.4f to Color.Transparent, 0.92f to cs.surface, 1f to cs.surface)))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.4f), 0.4f to Color.Transparent)))
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                        Spacer(Modifier.weight(1f))
                        FilledTonalButton(onClick = {
                            val url = if (d != null && d.id > 0) "https://howlongtobeat.com/game/${d.id}"
                            else "https://howlongtobeat.com/?q=" + java.net.URLEncoder.encode(game.name, "UTF-8")
                            runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("HowLongToBeat")
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = { refresh() }, enabled = !loading) {
                            Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Actualizar")
                        }
                    }
                }

                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    val availW = maxWidth
                    val wide = availW >= 760.dp
                    val content: @Composable ColumnScope.() -> Unit = {
                        msg?.let { Text(it, style = tp.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp)) }
                        Text(game.name, style = tp.headlineMedium)
                        val sub = listOfNotNull(developer.takeIf { it.isNotEmpty() }, year?.toString()).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = tp.bodyMedium, color = cs.onSurfaceVariant)
                        if (stats.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                stats.forEach { (v, label) ->
                                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(14.dp)) {
                                        Text(buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$v ") }
                                            append(label)
                                        }, style = tp.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        if (!hasData) {
                            HCard { Text("Sin datos todavía. Pulsa «Actualizar» para traerlos de HowLongToBeat.", style = tp.bodyLarge, color = cs.onSurfaceVariant) }
                        } else {
                            val cols = if (availW - (if (wide) 234.dp else 0.dp) >= 620.dp) boxes.size else 2
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), maxItemsInEachRow = cols) {
                                boxes.forEach { (label, secs, isAll) ->
                                    TimeBox(label, secs, played, isAll, Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        HCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Box(Modifier.size(48.dp).clip(ExpressiveShapes.Cookie9).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Timer, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(26.dp))
                                }
                                Column {
                                    Text("Tu tiempo de juego", style = tp.labelLarge, color = cs.onSurfaceVariant)
                                    Text(if (played <= 0) "Sin jugar" else hltbHours(played.toInt()), style = tp.headlineSmall)
                                }
                            }
                        }
                        if (game.description.isNotEmpty()) { Spacer(Modifier.height(14.dp)); HCard { Text(game.description, style = tp.bodyLarge) } }
                        if (hasData) { Spacer(Modifier.height(14.dp)); HCard { HowLong(game.name, main, plus, complete) } }
                    }
                    val cover: @Composable () -> Unit = {
                        GameImage(game.coverSrc(), game.name, 600, Modifier.width(210.dp).height(315.dp), RoundedCornerShape(16.dp), spinner = true)
                    }
                    if (wide) Row {
                        Box(Modifier.offset(y = (-70).dp)) { cover() }
                        Spacer(Modifier.width(24.dp))
                        Column(Modifier.weight(1f), content = content)
                    } else Column(content = content)
                }
            }
        }
      }
    }
}

@Composable
private fun HCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable
private fun TimeBox(label: String, seconds: Int, played: Long, highlight: Boolean, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bg = if (highlight) cs.primary else cs.primaryContainer
    val fg = if (highlight) cs.onPrimary else cs.onPrimaryContainer
    val pct = played * 100.0 / seconds
    Surface(color = bg, shape = RoundedCornerShape(24.dp), modifier = modifier) {
        Column(Modifier.padding(16.dp, 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = fg, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(hltbHours(seconds), style = MaterialTheme.typography.headlineSmall, color = fg, fontWeight = FontWeight.Bold)
            if (!highlight) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (pct / 100).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = fg, trackColor = fg.copy(alpha = 0.2f),
                    strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (pct >= 100) "${Math.round(pct)} % · Ya superaste el tiempo estimado" else "${Math.round(pct)} %",
                    style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.85f), textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun HowLong(name: String, main: Int, plus: Int, complete: Int) {
    val tp = MaterialTheme.typography
    val bold = SpanStyle(fontWeight = FontWeight.Bold)
    val days = if (plus > 0) Math.ceil(plus / 3600.0 / 1.5).toInt() else 0
    Text("¿Cuánto dura $name?", style = tp.titleMedium)
    Spacer(Modifier.height(8.dp))
    Text(buildAnnotatedString {
        append("Centrándote en los objetivos principales, ")
        withStyle(bold) { append(name) }
        append(" dura unas ")
        withStyle(bold) { append(hltbHours(main)) }
        if (complete > 0) {
            append(". Si quieres ver todo lo que ofrece, lo normal es dedicarle ")
            withStyle(bold) { append(hltbHours(complete)) }
            append(" para conseguir el 100 %.")
        }
    }, style = tp.bodyLarge)
    if (days > 0) {
        Spacer(Modifier.height(10.dp))
        Text(buildAnnotatedString {
            withStyle(bold) { append(name) }
            append(" te llevará aproximadamente ")
            withStyle(bold) { append("$days días") }
            append(" si juegas ")
            withStyle(bold) { append("1,5 h") }
            append(" al día centrándote en algo de contenido extra.")
        }, style = tp.bodyLarge)
    }
}
