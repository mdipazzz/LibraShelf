@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalTime

// ------------------------------------------------------------------ Biblioteca

@Composable
fun LibraryScreen(lib: Library, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val selected = lib.selected
    var sideW by remember { mutableStateOf(Prefs.double("sidebarWidth", 310.0).toFloat().dp) }
    var panelId by remember { mutableStateOf<String?>(null) }
    var lastPanelId by remember { mutableStateOf<String?>(null) }
    if (panelId != null) lastPanelId = panelId
    if (panelId != null && lib.byId(panelId) == null) panelId = null
    if (lib.gridView && lib.games.isNotEmpty()) {
        Box(modifier) {
            Row(Modifier.fillMaxSize()) {
                LibraryGrid(lib, Modifier.weight(1f).fillMaxHeight(), onOpen = { lib.select(it); panelId = it })
                AnimatedVisibility(
                    visible = panelId != null,
                    enter = slideInHorizontally(tween(320)) { it / 3 } + fadeIn(tween(260)),
                    exit = slideOutHorizontally(tween(220)) { it / 3 } + fadeOut(tween(160)),
                ) {
                    val g = lib.byId(panelId ?: lastPanelId)
                    if (g != null) Row(Modifier.fillMaxHeight()) {
                        Spacer(Modifier.width(12.dp))
                        DetailPanel(lib, g, onClose = { panelId = null }, modifier = Modifier.width(440.dp).fillMaxHeight())
                    }
                }
            }
            if (UiSettings.floatingBar) FloatingBar(lib, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp))
        }
        return
    }
    Row(modifier) {
        Sidebar(lib, Modifier.width(sideW).fillMaxHeight())
        ResizeHandle(
            Modifier.fillMaxHeight(),
            onDelta = { sideW = (sideW + it).coerceIn(220.dp, 520.dp) },
            onDone = { Prefs.put("sidebarWidth", sideW.value.toDouble()) },
            onReset = { sideW = 310.dp; Prefs.put("sidebarWidth", 310.0) },
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
            AnimatedContent(
                targetState = selected?.id,
                transitionSpec = {
                    (fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 40 }) togetherWith fadeOut(tween(160))
                },
                label = "detail",
            ) { id ->
                val g = lib.byId(id)
                if (g != null) {
                    Detail(lib, g, Modifier.fillMaxSize())
                } else {
                    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    if (lib.games.isEmpty()) "Tu biblioteca está vacía" else "Ningún juego coincide",
                                    style = MaterialTheme.typography.headlineSmall, color = cs.onSurface,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    if (lib.games.isEmpty()) "Añade un juego con el botón +." else "Prueba otro filtro o búsqueda.",
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            if (UiSettings.floatingBar) FloatingBar(lib, Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp))
        }
    }
}

/** Botón alargado de la barra de la biblioteca: icono, texto y, opcionalmente, un contador y una flecha. */
@Composable
private fun ToolbarChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier,
    active: Boolean = false, count: Int? = null, chevron: Boolean = false, onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val bg by animateColorAsState(
        when { active -> cs.primary; hover -> cs.secondaryContainer.copy(alpha = 0.85f); else -> cs.secondaryContainer }, tween(140),
    )
    val fg = if (active) cs.onPrimary else cs.onSecondaryContainer
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(bg).hoverable(src)
            .clickable(interactionSource = src, indication = null, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = fg)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(RoundedCornerShape(50)).background(fg.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("$count", style = MaterialTheme.typography.labelMedium, color = fg)
            }
        }
        if (chevron) { Spacer(Modifier.width(4.dp)); Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.size(18.dp), tint = fg) }
    }
}

/**
 * Barra de la biblioteca. En la lista lateral va en dos filas (filtro + vista arriba; orden y filtros avanzados abajo);
 * en la cuadrícula (`oneRow`) todo cabe en una sola fila, con el contador a la derecha.
 */
@Composable
fun LibraryToolbar(lib: Library, modifier: Modifier = Modifier, oneRow: Boolean = false, trailing: @Composable RowScope.() -> Unit = {}) {
    var filterMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    if (showFilters) FiltersDialog(lib, onDismiss = { showFilters = false })

    val filterChip: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            ToolbarChip(Icons.Rounded.FilterList, lib.filter.label, Modifier.fillMaxWidth(), count = lib.visible.size, chevron = true) { filterMenu = true }
            SelectMenu(filterMenu, { filterMenu = false }, LibraryFilter.values().map { it to it.label }, lib.filter, { lib.filter = it })
        }
    }
    val sortChip: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            ToolbarChip(Icons.Rounded.SwapVert, lib.sortExtra?.label ?: lib.sort.label, Modifier.fillMaxWidth(), chevron = true) { sortMenu = true }
            SelectMenu<Any>(sortMenu, { sortMenu = false },
                LibrarySort.values().map { it as Any to it.label } + DateSort.values().map { it as Any to it.label },
                lib.sortExtra ?: lib.sort,
                { if (it is DateSort) lib.sortExtra = it else { lib.sortExtra = null; lib.sort = it as LibrarySort } })
        }
    }
    val filtersChip: @Composable (Modifier) -> Unit = { m ->
        ToolbarChip(Icons.Rounded.Tune, if (lib.hasExtraFilters) "Filtros activos" else "Filtros", m, active = lib.hasExtraFilters) { showFilters = true }
    }
    val viewToggle: @Composable () -> Unit = {
        GroupButton(if (lib.gridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, false, first = true, last = true) { lib.gridView = !lib.gridView }
    }

    if (oneRow) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filterChip(Modifier.width(200.dp))
            sortChip(Modifier.width(190.dp))
            filtersChip(Modifier.width(150.dp))
            viewToggle()
            Spacer(Modifier.weight(1f))
            trailing()
        }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filterChip(Modifier.weight(1f))
            viewToggle()
            trailing()
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sortChip(Modifier.weight(1f))
            filtersChip(Modifier.weight(1f))
        }
    }
}

@Composable
fun Sidebar(lib: Library, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val groups = lib.groups
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            LibraryToolbar(lib)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                groups.forEach { g ->
                    item(key = "h-${g.title}") { SectionLabel("${tr(g.title)} (${g.games.size})") }
                    items(g.games, key = { "${g.title}-${it.id}" }) { game ->
                        GameContextArea(lib, game, Modifier.fillMaxWidth()) {
                            GameRow(game, game.id == lib.selected?.id, lib.isRunning(game.id), onDouble = { lib.select(game.id); if (!lib.isRunning(game.id)) lib.launch(game.id) }) { lib.select(game.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameRow(game: Game, selected: Boolean, running: Boolean, onDouble: () -> Unit = {}, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val bg by animateColorAsState(
        when { selected -> cs.secondaryContainer; hovered -> cs.surfaceContainerHigh; else -> cs.surfaceContainerHigh.copy(alpha = 0f) },
        tween(180),
    )
    val shift by animateDpAsState(if (hovered && !selected) 4.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 500f))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg)
            .hoverable(src)
            .combinedClickable(interactionSource = src, indication = null, onDoubleClick = onDouble, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .offset(x = shift),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GameImage(game.iconSrc(), game.name, 96, Modifier.size(34.dp), RoundedCornerShape(10.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            game.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) cs.onSecondaryContainer else cs.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (running) ShapeBadge(Icons.Rounded.PlayArrow, ExpressiveShapes.Flower, size = 26.dp, container = cs.primary, content = cs.onPrimary, spin = true)
    }
}

// ------------------------------------------------------------------ Inicio

@Composable
fun HomeScreen(lib: Library, onOpen: (String) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val games = lib.games
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.fillMaxSize().smoothVScroll().padding(32.dp)) {
            val h = LocalTime.now().hour
            val greeting = when {
                h < 6 -> "Buenas noches"; h < 12 -> "Buenos días"; h < 19 -> "Buenas tardes"; else -> "Buenas noches"
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(if (h in 6..18) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay, ExpressiveShapes.Sunny,
                    size = 64.dp, container = cs.tertiaryContainer, content = cs.onTertiaryContainer, spin = true)
                Spacer(Modifier.width(16.dp))
                Text(greeting, style = MaterialTheme.typography.displaySmall, color = cs.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    games.isEmpty() -> "Tu biblioteca está lista para llenarse."
                    else -> "${games.size} juegos · ${formatHours(games.sumOf { it.playSeconds })} jugadas"
                },
                style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))

            if (games.isEmpty()) {
                Button(onClick = onAdd) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Añadir juego")
                }
                return@Column
            }

            val last = games.filter { it.lastPlayed != null }.maxByOrNull { it.lastPlayed!! }
            if (last != null) {
                ContinueCard(lib, last, onOpen)
                Spacer(Modifier.height(28.dp))
            }
            RecentShelf(lib, games, onOpen)

            Shelf(lib, "Favoritos", "Los que más quieres", games.filter { it.favorite }.sortedBy { it.name.lowercase() }, onOpen, Icons.Rounded.Favorite, ExpressiveShapes.Cookie9, 0)
            Shelf(lib, "Jugando ahora", "Lo que tienes entre manos", games.filter { it.status == PlayStatus.playing }, onOpen, Icons.Rounded.SportsEsports, ExpressiveShapes.Flower, 1)
            Shelf(lib, "Más jugados", "Los que más horas llevan",
                games.filter { it.playSeconds > 0 }.sortedByDescending { it.playSeconds }.take(15), onOpen,
                Icons.Rounded.Schedule, ExpressiveShapes.Clover4, 2)
            Shelf(lib, "Pendientes", "Lo que marcaste para más adelante", games.filter { it.status == PlayStatus.backlog }, onOpen, Icons.Rounded.Bookmark, ExpressiveShapes.Burst6, 0)
            Shelf(lib, "Sin estrenar", "Siguen esperando su primera partida",
                games.filter { it.playSeconds == 0L && it.lastPlayed == null }.take(20), onOpen,
                Icons.Rounded.NewReleases, ExpressiveShapes.Sunny, 1)
            Shelf(lib, "Completados", "Misión cumplida", games.filter { it.status == PlayStatus.completed }, onOpen, Icons.Rounded.EmojiEvents, ExpressiveShapes.Pebble5, 2)
        }
    }
}

@Composable
private fun ContinueCard(lib: Library, game: Game, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().clickable { onOpen(game.id) },
    ) {
        Box(Modifier.height(224.dp)) {
            GameImage(game.heroSrc() ?: game.coverSrc(), game.name, 1200, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.78f), 0.7f to Color.Transparent)
                )
            )
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 28.dp, vertical = 16.dp)) {
                Text("Continúa justo donde lo dejaste", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                Spacer(Modifier.height(6.dp))
                val logo = rememberImage(game.logoSrc(), 600).value
                if (logo != null) {
                    val lh = 56.dp
                    val lw = minOf(lh * (logo.image.width.toFloat() / logo.image.height.toFloat()), 300.dp)
                    androidx.compose.foundation.Image(
                        logo.image, game.name, Modifier.size(lw, lh), alignment = Alignment.CenterStart,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    )
                } else Text(game.name, style = MaterialTheme.typography.headlineLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${formatHours(game.playSeconds)} · ${tr(formatAgo(game.lastPlayed))}",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f),
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = { lib.launch(game.id) }, modifier = Modifier.defaultMinSize(minWidth = 120.dp)) {
                    Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text("Jugar")
                }
            }
        }
    }
}

@Composable
private fun Shelf(
    lib: Library, title: String, subtitle: String, items: List<Game>, onOpen: (String) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector, shape: androidx.compose.ui.graphics.Shape, tone: Int,
) {
    if (items.isEmpty()) return
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        0 -> cs.primaryContainer to cs.onPrimaryContainer
        1 -> cs.secondaryContainer to cs.onSecondaryContainer
        else -> cs.tertiaryContainer to cs.onTertiaryContainer
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ShapeBadge(icon, shape, size = 48.dp, container = bg, content = fg)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(50)) {
            Text("${items.size}", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }
    Spacer(Modifier.height(12.dp))
    HRow(padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)) {
        items(items, key = { it.id }) { g -> GameContextArea(lib, g) { PortraitCard(g, onClick = { onOpen(g.id) }) } }
    }
    Spacer(Modifier.height(28.dp))
}

/** Vista cuadrícula: portadas; al tocar una se abre su detalle en la vista de lista. */
@Composable
fun LibraryGrid(lib: Library, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val games = lib.visible
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            LibraryToolbar(lib, Modifier.fillMaxWidth(), oneRow = true) { Pill("${games.size} juegos") }
            Spacer(Modifier.height(14.dp))
            if (games.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Ningún juego coincide con tu búsqueda.", color = cs.onSurfaceVariant)
            } else androidx.compose.foundation.lazy.grid.rememberLazyGridState().let { gridState -> androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                androidx.compose.foundation.lazy.grid.GridCells.Adaptive(UiSettings.coverSize.dp),
                modifier = Modifier.smoothWheel(gridState),
                state = gridState,
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 90.dp, top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                items(games.size, key = { games[it].id }) { i ->
                    val g = games[i]
                    GameContextArea(lib, g) { PortraitCard(g, onClick = { onOpen(g.id) }, fill = true, showFavorite = true) }
                }
            } }
        }
    }
}
