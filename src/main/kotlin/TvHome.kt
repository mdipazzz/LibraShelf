import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp


/**
 * Estado y reglas de navegación del modo TV, compartidas por teclado y mando.
 * Zonas: acciones (Jugar, favorito, notas, opciones), panel de logros y estante de juegos.
 */
object TvNav {
    const val ACTIONS = 0; const val ACH = 1; const val SHELF = 2
    var zone by mutableStateOf(SHELF)
    var actIdx by mutableStateOf(0)
    var achOpen by mutableStateOf(false)
    var achIdx by mutableStateOf(0)
    var achFilter by mutableStateOf(0)   // 0 todos, 1 desbloqueados, 2 bloqueados
    private const val ACT_COUNT = 4

    fun achList(g: Game): List<Achievement> =
        Achievements.readCache(g.id).orEmpty().sortedWith(compareByDescending<Achievement> { it.unlocked }.thenByDescending { it.unlockedAt ?: 0L }.thenBy { it.name })

    fun achFiltered(g: Game): List<Achievement> = achList(g).let { l ->
        when (achFilter) { 1 -> l.filter { it.unlocked }; 2 -> l.filter { !it.unlocked }; else -> l }
    }

    /** Devuelve true si la pulsación se usó. [exit] sale de la pantalla completa. */
    fun handle(lib: Library, k: PadKey, exit: () -> Unit): Boolean {
        val g = lib.selected ?: return false
        if (achOpen) {
            val n = achFiltered(g).size
            fun setFilter(d: Int) { achFilter = (achFilter + d + 3) % 3; achIdx = 0 }
            when (k) {
                PadKey.Down -> achIdx = (achIdx + 1).coerceAtMost((n - 1).coerceAtLeast(0))
                PadKey.Up -> achIdx = (achIdx - 1).coerceAtLeast(0)
                PadKey.Right -> achIdx = (achIdx + 6).coerceAtMost((n - 1).coerceAtLeast(0))
                PadKey.Left -> achIdx = (achIdx - 6).coerceAtLeast(0)
                PadKey.LB, PadKey.LT -> setFilter(-1)
                PadKey.RB, PadKey.RT -> setFilter(1)
                PadKey.B, PadKey.Y -> achOpen = false
                else -> {}
            }
            return true
        }
        val hasAch = g.achievementsTotal > 0 || achList(g).isNotEmpty()
        when (k) {
            PadKey.LT, PadKey.LB -> lib.step(-1)
            PadKey.RT, PadKey.RB -> lib.step(1)
            PadKey.X -> lib.toggleFavorite(g.id)
            PadKey.Y -> lib.notesGameId = g.id
            PadKey.B -> if (zone != SHELF) zone = SHELF else exit()
            else -> when (zone) {
                SHELF -> when (k) {
                    PadKey.Left -> lib.step(-1)
                    PadKey.Right -> lib.step(1)
                    PadKey.Up -> { zone = ACTIONS; actIdx = 0 }
                    PadKey.A -> if (lib.isRunning(g.id)) lib.stop(g.id) else lib.launch(g.id)
                    else -> {}
                }
                ACTIONS -> when (k) {
                    PadKey.Left -> actIdx = (actIdx - 1).coerceAtLeast(0)
                    PadKey.Right -> if (actIdx < ACT_COUNT - 1) actIdx++ else if (hasAch) zone = ACH
                    PadKey.Down -> zone = SHELF
                    PadKey.A -> when (actIdx) {
                        0 -> if (lib.isRunning(g.id)) lib.stop(g.id) else lib.launch(g.id)
                        1 -> lib.toggleFavorite(g.id)
                        2 -> lib.notesGameId = g.id
                        else -> lib.editGameId = g.id
                    }
                    else -> {}
                }
                else -> when (k) {   // ACH
                    PadKey.Left -> { zone = ACTIONS; actIdx = ACT_COUNT - 1 }
                    PadKey.Down -> zone = SHELF
                    PadKey.A -> { achIdx = 0; achFilter = 0; achOpen = true }
                    else -> {}
                }
            }
        }
        return true
    }
}

private val Smooth = CubicBezierEasing(0.2f, 0f, 0f, 1f)   // easing "emphasized decelerate" de M3

/**
 * Pantalla completa estilo TV (Google TV / HomeNX) en versión M3E: arte a sangre, información y acciones a la izquierda
 * y un estante flotante de carátulas abajo. Todo cambia con transiciones suaves al cambiar de juego.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FullscreenHome(lib: Library, game: Game, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val list = lib.groups.flatMap { it.games }

    Box(modifier.clip(RoundedCornerShape(36.dp)).background(cs.surface)) {
        // Fondo M3E: Kawarp con los colores de la carátula y el tema detrás de toda la pantalla
        KawarpBackground(game.coverSrc() ?: game.heroSrc(), Modifier.fillMaxSize())
        // Difuminado oscuro suave para que el texto blanco se lea sobre cualquier carátula (también las claras)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.30f), 0.55f to Color.Black.copy(alpha = 0.45f), 1f to Color.Black.copy(alpha = 0.60f))))
        Column(Modifier.fillMaxSize()) {
            // Banner (héroe) a todo el ancho arriba, con el logo encima, como en Steam Big Picture.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // El banner se desvanece hacia abajo (máscara de alfa) y deja ver el Kawarp, sin borde duro.
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.verticalGradient(0f to Color.Black, 0.30f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.80f), 0.62f to Color.Black.copy(alpha = 0.45f), 0.80f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                        },
                ) {
                    Crossfade(game.id, Modifier.fillMaxSize(), animationSpec = tween(700, easing = Smooth), label = "tv-bg") { id ->
                        val g = lib.byId(id) ?: game
                        GameImage(g.heroSrc() ?: g.coverSrc(), g.name, 1920, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                    }
                }
                AnimatedContent(
                    targetState = game, contentKey = { it.id }, label = "tv-logo", modifier = Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 18.dp),
                    transitionSpec = { fadeIn(tween(480, delayMillis = 120, easing = Smooth)) togetherWith fadeOut(tween(160)) },
                ) { g -> TvHeroLogo(lib.byId(g.id) ?: g) }
            }
            // La zona de información y el estante tienen alto propio; el banner ocupa lo que sobra (nunca aplasta los botones).
            Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 24.dp, top = 14.dp, bottom = 24.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    AnimatedContent(
                        targetState = game, contentKey = { it.id }, label = "tv-ach", modifier = Modifier.align(Alignment.TopEnd),
                        transitionSpec = { fadeIn(tween(480, delayMillis = 220, easing = Smooth)) togetherWith fadeOut(tween(160)) },
                    ) { g -> TvAchievements(lib.byId(g.id) ?: g) }
                    AnimatedContent(
                        targetState = game, contentKey = { it.id }, label = "tv-info",
                        transitionSpec = {
                            (fadeIn(tween(480, delayMillis = 140, easing = Smooth)) + slideInVertically(tween(520, delayMillis = 140, easing = Smooth)) { it / 14 }) togetherWith
                                fadeOut(tween(180))
                        },
                    ) { g -> TvInfo(lib, lib.byId(g.id) ?: g) }
                }
                Spacer(Modifier.height(12.dp))
                TvShelf(lib, list, game)
            }
        }
        AnimatedVisibility(TvNav.achOpen, enter = fadeIn(tween(250, easing = Smooth)), exit = fadeOut(tween(180))) { TvAchOverlay(game) }
    }
}

/**
 * Pantalla de logros del modo TV (ocupa toda la ventana, no es un diálogo): a la izquierda el juego y su progreso,
 * a la derecha la lista. ↑/↓ recorren, ←/→ saltan de 6 en 6, LB/RB cambian el filtro y B vuelve.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TvAchOverlay(game: Game) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val all = remember(game.id) { TvNav.achList(game) }
    val rows = TvNav.achFiltered(game)
    val done = all.count { it.unlocked }
    val total = all.size
    val frac = if (total > 0) done.toFloat() / total else 0f
    val rarest = all.filter { it.unlocked && it.percent != null }.minByOrNull { it.percent!! }
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(TvNav.achIdx, TvNav.achFilter) { if (rows.isNotEmpty()) state.animateScrollToItem((TvNav.achIdx - 2).coerceAtLeast(0)) }
    val white = Color.White
    Box(Modifier.fillMaxSize().background(cs.surface)) {
        KawarpBackground(game.coverSrc() ?: game.heroSrc(), Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 36.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
            // ── Izquierda: juego y progreso
            Column(Modifier.width(340.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    GameImage(game.coverSrc(), game.name, 400, Modifier.width(96.dp).height(136.dp), RoundedCornerShape(24.dp))
                    Column {
                        Text("Logros", style = tp.labelLarge, color = white.copy(alpha = 0.7f))
                        Text(game.name, style = tp.headlineSmall, color = white, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                Surface(color = cs.surfaceContainer.copy(alpha = 0.9f), shape = RoundedCornerShape(36.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { 1f }, modifier = Modifier.size(150.dp), strokeWidth = 14.dp, color = cs.surfaceContainerHighest, trackColor = Color.Transparent, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                            CircularProgressIndicator(progress = { frac }, modifier = Modifier.size(150.dp), strokeWidth = 14.dp, color = cs.primary, trackColor = Color.Transparent, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${(frac * 100).toInt()} %", style = tp.headlineMedium)
                                Text("$done / $total", style = tp.bodyMedium, color = cs.onSurfaceVariant)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("$done", style = tp.titleLarge, color = cs.primary); Text("Desbloqueados", style = tp.labelSmall, color = cs.onSurfaceVariant) }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${total - done}", style = tp.titleLarge); Text("Por conseguir", style = tp.labelSmall, color = cs.onSurfaceVariant) }
                        }
                        rarest?.let { Text("Más raro: ${it.name} (${"%.1f".format(it.percent)} %)", style = tp.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
                // Filtros
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Todos" to all.size, "Desbloqueados" to done, "Bloqueados" to (total - done)).forEachIndexed { i, (label, n) ->
                        val sel = TvNav.achFilter == i
                        val shape = RoundedCornerShape(22.dp)
                        Row(
                            Modifier.fillMaxWidth().clip(shape).background(if (sel) cs.primaryContainer else cs.surfaceContainer.copy(alpha = 0.7f)).padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, style = tp.titleSmall, color = if (sel) cs.onPrimaryContainer else cs.onSurface, modifier = Modifier.weight(1f))
                            Text("$n", style = tp.titleSmall, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("↑ ↓ mover   ← → saltar   LB / RB filtro   B volver", style = tp.labelMedium, color = white.copy(alpha = 0.75f))
            }
            // ── Derecha: lista
            if (rows.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text(if (all.isEmpty()) "Aún no hay logros descargados para este juego." else "No hay logros en este filtro.", style = tp.titleMedium, color = white.copy(alpha = 0.8f))
                }
            } else LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                items(rows.size) { i ->
                    val a = rows[i]
                    val sel = i == TvNav.achIdx
                    val shape = RoundedCornerShape(28.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(if (sel) cs.secondaryContainer else cs.surfaceContainer.copy(alpha = 0.88f))
                            .border(3.dp, if (sel) cs.primary else Color.Transparent, shape).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GameImage(a.icon, a.name, 160, Modifier.size(68.dp).alpha(if (a.unlocked) 1f else 0.5f), RoundedCornerShape(20.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = tp.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (a.description.isNotBlank()) Text(a.description, style = tp.bodyMedium, color = cs.onSurfaceVariant, maxLines = if (sel) 3 else 2, overflow = TextOverflow.Ellipsis)
                            val extra = listOfNotNull(
                                if (a.unlocked && a.unlockedAt != null) "Desbloqueado el ${java.time.Instant.ofEpochMilli(a.unlockedAt.let { if (it < 100_000_000_000L) it * 1000 else it }).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}" else null,
                                a.percent?.let { "${"%.1f".format(it)} % de jugadores" },
                            ).joinToString(" · ")
                            if (extra.isNotBlank()) Text(extra, style = tp.labelMedium, color = if (a.unlocked) cs.primary else cs.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(10.dp))
                        if (a.unlocked) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(30.dp), tint = cs.primary)
                        else Icon(Icons.Rounded.Lock, null, Modifier.size(26.dp), tint = cs.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TvInfo(lib: Library, game: Game) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val running = lib.isRunning(game.id)
    Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (running) InfoPill(Icons.Rounded.PlayArrow, "Jugando", true)
            if (game.favorite) InfoPill(Icons.Rounded.Favorite, "Favorito", false)
            if (game.playSeconds > 0) InfoPill(Icons.Rounded.Timer, formatHours(game.playSeconds), false)
            if (game.lastPlayed != null) InfoPill(Icons.Rounded.History, tr(formatAgo(game.lastPlayed)), false)
            if (game.achievementsTotal > 0) InfoPill(Icons.Rounded.EmojiEvents, "${game.achievementsDone}/${game.achievementsTotal}", false)
        }
        val sub = listOf(game.developer, game.genres.take(3).joinToString(" · ")).filter { it.isNotBlank() }.joinToString("  •  ")
        if (sub.isNotBlank()) Text(sub, style = tp.titleMedium, color = Color.White.copy(alpha = 0.92f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (game.description.isNotBlank()) Text(game.description, style = tp.bodyMedium, color = Color.White.copy(alpha = 0.80f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val corner by animateDpAsState(if (running) 28.dp else 18.dp, spring(dampingRatio = 0.65f, stiffness = 300f), label = "corner")
            val bg by animateColorAsState(if (running) cs.primaryContainer else cs.primary, tween(300), label = "bg")
            val fg by animateColorAsState(if (running) cs.onPrimaryContainer else cs.onPrimary, tween(300), label = "fg")
            Button(
                onClick = { if (running) lib.stop(game.id) else lib.launch(game.id) },
                modifier = Modifier.height(56.dp).defaultMinSize(minWidth = 168.dp)
                    .border(3.dp, if (TvNav.zone == TvNav.ACTIONS && TvNav.actIdx == 0) cs.onSurface else Color.Transparent, RoundedCornerShape(corner)),
                shape = RoundedCornerShape(corner),
                colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
            ) {
                Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (running) "Detener" else "Jugar", style = tp.titleMedium)
            }
            TvRoundButton(if (game.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Favorito", game.favorite, TvNav.zone == TvNav.ACTIONS && TvNav.actIdx == 1) { lib.toggleFavorite(game.id) }
            TvRoundButton(Icons.Rounded.EditNote, "Notas", false, TvNav.zone == TvNav.ACTIONS && TvNav.actIdx == 2) { lib.notesGameId = game.id }
            TvRoundButton(Icons.Rounded.Tune, "Opciones", false, TvNav.zone == TvNav.ACTIONS && TvNav.actIdx == 3) { lib.editGameId = game.id }
        }
    }
}

/** Logo del juego sobre el banner; sin logo, el título en grande. */
@Composable
private fun TvHeroLogo(game: Game) {
    val logo by rememberImage(game.logoSrc(), 800)
    val lg = logo
    if (lg != null) Image(lg.image, null, Modifier.height(110.dp).widthIn(max = 460.dp), contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
    else Text(game.name, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 640.dp))
}

/** Botón redondo que pasa a cuadrado suave al activarse o pulsarse (M3E). */
@Composable
private fun TvRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, on: Boolean, focused: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed || on) 18.dp else 28.dp, spring(dampingRatio = 0.6f, stiffness = 400f), label = "rb")
    val bg by animateColorAsState(if (on) cs.primaryContainer else cs.surfaceContainerHigh.copy(alpha = 0.9f), tween(250), label = "rbbg")
    Box(
        Modifier.size(56.dp).border(3.dp, if (focused) cs.onSurface else Color.Transparent, RoundedCornerShape(corner)).clip(RoundedCornerShape(corner)).background(bg).clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = if (on) cs.onPrimaryContainer else cs.onSurface) }
}

/** Panel de logros del juego (progreso y los últimos desbloqueados). Sin logros no se muestra. */
@Composable
private fun TvAchievements(game: Game) {
    val focused = TvNav.zone == TvNav.ACH
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val list = remember(game.id, game.achievementsDone) { Achievements.readCache(game.id).orEmpty() }
    val total = if (list.isNotEmpty()) list.size else game.achievementsTotal
    val done = if (list.isNotEmpty()) list.count { it.unlocked } else game.achievementsDone
    if (total <= 0) return
    val latest = list.filter { it.unlocked }.sortedByDescending { it.unlockedAt ?: 0L }.take(6)
    Surface(color = cs.surfaceContainer.copy(alpha = 0.88f), shape = RoundedCornerShape(32.dp),
        modifier = Modifier.width(300.dp).border(3.dp, if (focused) cs.primary else Color.Transparent, RoundedCornerShape(32.dp))) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(22.dp), tint = cs.onTertiaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Logros", style = tp.titleMedium)
                    Text("$done de $total · ${if (total > 0) done * 100 / total else 0} %", style = tp.bodySmall, color = cs.onSurfaceVariant)
                }
            }
            LinearProgressIndicator(
                progress = { if (total > 0) done.toFloat() / total else 0f },
                modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            if (latest.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                latest.forEach { a -> GameImage(a.iconUnlocked, a.name, 96, Modifier.size(40.dp), RoundedCornerShape(12.dp)) }
            }
        }
    }
}

/** Acciones de la aplicación para las pantallas que no tienen acceso a la ventana (cerrar o enviar a la bandeja). */
object AppActions { var close: () -> Unit = {} }

@Composable
private fun TvShelf(lib: Library, list: List<Game>, game: Game) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val state = rememberLazyListState()
    val idx = list.indexOfFirst { it.id == game.id }
    val density = LocalDensity.current
    // Centra la carátula seleccionada con un desplazamiento suave.
    LaunchedEffect(game.id) {
        if (idx < 0) return@LaunchedEffect
        val vw = state.layoutInfo.viewportSize.width
        val half = with(density) { 67.dp.toPx() }
        state.animateScrollToItem(idx, -((vw / 2f) - half).toInt().coerceAtLeast(0))
    }
    Surface(color = cs.surfaceContainer.copy(alpha = 0.88f), shape = RoundedCornerShape(36.dp), modifier = Modifier.fillMaxWidth()) {
      Box {
        var tune by remember { mutableStateOf(false) }
        if (tune) KawarpTuner { tune = false }
        IconButton({ tune = true }, Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp)) {
            Icon(Icons.Rounded.Tune, "Ajustar fondo", Modifier.size(18.dp), tint = cs.onSurface.copy(alpha = 0.7f))
        }
        Column(Modifier.padding(vertical = 12.dp)) {
            LazyRow(
                state = state, contentPadding = PaddingValues(horizontal = 28.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(196.dp),
            ) {
                itemsIndexed(list, key = { _, g -> g.id }) { _, g ->
                    val sel = g.id == game.id
                    val sp = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)
                    val w by animateDpAsState(if (sel) 134.dp else 102.dp, sp, label = "w")
                    val h by animateDpAsState(if (sel) 190.dp else 146.dp, sp, label = "h")
                    val r by animateDpAsState(if (sel) 32.dp else 22.dp, sp, label = "r")
                    val a by animateFloatAsState(if (sel) 1f else 0.72f, tween(350), label = "a")
                    val shape = RoundedCornerShape(r)
                    Box(
                        Modifier.size(w, h).alpha(a).clip(shape)
                            .then(if (sel) Modifier.border(3.dp, cs.primary, shape) else Modifier)
                            .clickable { lib.select(g.id) },
                    ) { GameImage(g.coverSrc() ?: g.heroSrc(), g.name, 400, Modifier.fillMaxSize(), shape) }
                }
            }
        }
      }
    }
}

/** Ajustes del fondo Kawarp (se guardan solos). Valores por defecto = los del ejemplo. */
object Kawarp {
    private fun f(k: String, d: Float) = Prefs.str(k, d.toString()).toFloatOrNull() ?: d
    var warp by mutableStateOf(f("kw_warp", 1f))
    var blur by mutableStateOf(f("kw_blur", 8f))
    var speed by mutableStateOf(f("kw_speed", 1f))
    var transition by mutableStateOf(f("kw_transition", 1f))
    var saturation by mutableStateOf(f("kw_saturation", 1.5f))
    var tint by mutableStateOf(f("kw_tint", 15f))
    var dither by mutableStateOf(f("kw_dither", 8f))
    var scale by mutableStateOf(f("kw_scale", 1f))
    fun save() {
        Prefs.put("kw_warp", warp.toString()); Prefs.put("kw_blur", blur.toString()); Prefs.put("kw_speed", speed.toString())
        Prefs.put("kw_transition", transition.toString()); Prefs.put("kw_saturation", saturation.toString()); Prefs.put("kw_tint", tint.toString())
        Prefs.put("kw_dither", dither.toString()); Prefs.put("kw_scale", scale.toString())
    }
    fun reset() { warp = 1f; blur = 8f; speed = 1f; transition = 1f; saturation = 1.5f; tint = 15f; dither = 8f; scale = 1f; save() }
}

private val noiseTile: androidx.compose.ui.graphics.ImageBitmap by lazy {
    val bmp = androidx.compose.ui.graphics.ImageBitmap(64, 64)
    val c = androidx.compose.ui.graphics.Canvas(bmp)
    val paint = androidx.compose.ui.graphics.Paint()
    val rnd = java.util.Random(7)
    for (y in 0 until 64) for (x in 0 until 64) {
        val v = rnd.nextFloat(); paint.color = Color(v, v, v, 1f)
        c.drawRect(x.toFloat(), y.toFloat(), x + 1f, y + 1f, paint)
    }
    bmp
}

/**
 * Fondo "kawarp": la carátula emborronada, saturada y deformada con giros lentos, como un degradado fluido vivo,
 * teñido con el color Material del tema (más tinte automático si la imagen es clara).
 */
@Composable
fun KawarpBackground(src: String?, modifier: Modifier, speedScale: Float = 1f) {
    val cs = MaterialTheme.colorScheme
    val speed by rememberUpdatedState(Kawarp.speed * speedScale)
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { n -> if (last != 0L) t += (n - last) / 1e9f * speed; last = n }
    }
    val spin = t * 360f / 70f
    val drift = (kotlin.math.sin(t * 2f * Math.PI.toFloat() / 32f) + 1f) / 2f
    Crossfade(src, modifier, animationSpec = tween((Kawarp.transition * 1000).toInt().coerceAtLeast(50), easing = Smooth), label = "kawarp-fade") { s ->
        val img by rememberImage(s, 256)
        val bmp = img?.image
        // Luminosidad media de la imagen: las claras (héroes blancos) reciben más tinte.
        val lum = remember(bmp) {
            bmp?.let {
                val w = it.width; val h = it.height
                val px = IntArray(w * h); it.readPixels(px, 0, 0, w, h)
                var sum = 0.0; var n = 0
                for (i in px.indices step 7) { val c = px[i]; sum += 0.2126 * (c shr 16 and 255) + 0.7152 * (c shr 8 and 255) + 0.0722 * (c and 255); n++ }
                if (n == 0) 0.0 else sum / n / 255.0
            } ?: 0.0
        }
        val extra = (0.30f * ((lum.toFloat() - 0.45f) / 0.55f).coerceIn(0f, 1f))
        Box(Modifier.fillMaxSize().clipToBounds()) {
            Box(Modifier.fillMaxSize().blur((Kawarp.blur * 6f).dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    if (bmp == null) return@Canvas
                    val cf = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(Kawarp.saturation) })
                    val w = size.width; val h = size.height; val big = maxOf(w, h) * 1.6f * Kawarp.scale
                    val wp = Kawarp.warp
                    for (i in 0..2) {
                        val dir = if (i % 2 == 0) 1f else -1f
                        val ox = (drift - 0.5f) * w * 0.35f * (i - 1) * wp
                        val oy = (0.5f - drift) * h * 0.6f * (if (i == 1) 1f else -1f) * wp
                        translate(ox, oy) { rotate((spin * dir * (1f + i * 0.6f) + i * 120f) * wp, androidx.compose.ui.geometry.Offset(w / 2f, h / 2f)) { drawImage(
                            bmp, dstOffset = androidx.compose.ui.unit.IntOffset(((w - big) / 2f).toInt(), ((h - big) / 2f).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(big.toInt(), big.toInt()), alpha = if (i == 0) 1f else 0.6f, colorFilter = cf,
                        ) } }
                    }
                }
            }
            // Tinte con el color Material del tema
            Box(Modifier.fillMaxSize().background(cs.primaryContainer.copy(alpha = (Kawarp.tint / 100f + extra).coerceIn(0f, 0.85f))))
            // Dither: grano fino que evita las bandas del degradado
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                drawRect(
                    androidx.compose.ui.graphics.ShaderBrush(androidx.compose.ui.graphics.ImageShader(noiseTile, androidx.compose.ui.graphics.TileMode.Repeated, androidx.compose.ui.graphics.TileMode.Repeated)),
                    alpha = (Kawarp.dither * 0.004f).coerceIn(0f, 0.5f),
                )
            }
        }
    }
}

@Composable
private fun KawarpTuner(onClose: () -> Unit) {
    @Composable
    fun row(label: String, text: String, v: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) {
        Column {
            Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge); Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            Slider(v, { set(it); Kawarp.save() }, valueRange = range)
        }
    }
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Fondo Kawarp") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                row("Warp", "%.2f".format(Kawarp.warp), Kawarp.warp, 0f..1f) { Kawarp.warp = it }
                row("Blur", "%.0f".format(Kawarp.blur), Kawarp.blur, 0f..16f) { Kawarp.blur = it }
                row("Speed", "%.1f×".format(Kawarp.speed), Kawarp.speed, 0.1f..4f) { Kawarp.speed = it }
                row("Transition", "%.1fs".format(Kawarp.transition), Kawarp.transition, 0f..3f) { Kawarp.transition = it }
                row("Saturation", "%.2f".format(Kawarp.saturation), Kawarp.saturation, 0f..3f) { Kawarp.saturation = it }
                row("Tint", "%.0f%%".format(Kawarp.tint), Kawarp.tint, 0f..60f) { Kawarp.tint = it }
                row("Dither", "%.1f".format(Kawarp.dither), Kawarp.dither, 0f..30f) { Kawarp.dither = it }
                row("Scale", "%.2f".format(Kawarp.scale), Kawarp.scale, 0.5f..2f) { Kawarp.scale = it }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Listo") } },
        dismissButton = { TextButton({ Kawarp.reset() }) { Text("Restablecer") } },
    )
}

@Composable
private fun InfoPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, strong: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(CircleShape).background(if (strong) cs.primary else cs.surfaceContainerHigh.copy(alpha = 0.9f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = if (strong) cs.onPrimary else cs.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (strong) cs.onPrimary else cs.onSurface)
    }
}
