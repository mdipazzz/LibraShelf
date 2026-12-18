@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import java.awt.datatransfer.DataFlavor
import java.io.File
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay

enum class Tab { Home, Library, Mods }

fun main() = application {
    val lib = remember { Library().also { it.load() } }
    val windowState = rememberWindowState(width = 1360.dp, height = 840.dp)
    // El modo TV se recuerda: al volver a abrir la app (o recuperarla de la bandeja) sigue donde estaba.
    var fullscreen by remember { mutableStateOf(Prefs.bool("tv_mode", false)) }
    LaunchedEffect(fullscreen) {
        Prefs.put("tv_mode", fullscreen)
        windowState.placement = if (fullscreen) WindowPlacement.Fullscreen else WindowPlacement.Floating
    }
    var windowVisible by remember { mutableStateOf(true) }
    var focusTick by remember { mutableStateOf(0) }
    val showWindow: () -> Unit = { windowVisible = true; windowState.isMinimized = false; focusTick += 1 }
    LibraTray(lib, onShow = { showWindow() })
    val requestClose: () -> Unit = { if (TraySettings.hideOnClose) windowVisible = false else exitApplication() }
    androidx.compose.runtime.SideEffect { AppActions.close = requestClose }
    Window(
        visible = windowVisible,
        undecorated = true,
        onCloseRequest = requestClose,
        title = "LibraShelf",
        icon = remember { resourcePainter("icons/app.png") },
        state = windowState,
        onKeyEvent = { e ->
            if (e.type != KeyEventType.KeyDown) false
            else if (e.isCtrlPressed && e.isShiftPressed && e.key == Key.P) { lib.paletteOpen = !lib.paletteOpen; true }
            else if (e.isCtrlPressed && (e.key == Key.F || e.key == Key.K)) { lib.searchTick++; true }
            else if (!fullscreen) {
                if (e.key == Key.Escape && lib.query.isNotEmpty()) { lib.query = ""; true } else false
            }
            else when (e.key) {
                Key.Escape -> TvNav.handle(lib, PadKey.B) { fullscreen = false }
                Key.DirectionRight -> TvNav.handle(lib, PadKey.Right) { fullscreen = false }
                Key.DirectionLeft -> TvNav.handle(lib, PadKey.Left) { fullscreen = false }
                Key.DirectionUp -> TvNav.handle(lib, PadKey.Up) { fullscreen = false }
                Key.DirectionDown -> TvNav.handle(lib, PadKey.Down) { fullscreen = false }
                Key.Enter, Key.NumPadEnter -> TvNav.handle(lib, PadKey.A) { fullscreen = false }
                else -> false
            }
        },
    ) {
        // "Abrir LibraShelf" (bandeja): trae la ventana al frente y le da el foco, esté oculta, minimizada o detrás de otras.
        LaunchedEffect(focusTick) {
            if (focusTick > 0) {
                delay(60)
                window.isAlwaysOnTop = true
                window.toFront(); window.requestFocus()
                window.isAlwaysOnTop = false
            }
        }
        // Ventana sin marco: tamaño mínimo y límites de maximizado (que no tape la barra de tareas).
        LaunchedEffect(Unit) {
            window.minimumSize = java.awt.Dimension(900, 600)
            runCatching { Metadata.syncSgdbKey() }   // una sola clave de SteamGridDB (la de Ajustes y la de los metadatos)
            runCatching { window.maximizedBounds = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
        }
        Box(Modifier.fillMaxSize()) {
            App(lib, fullscreen, titleBar = { leading -> TitleBar(windowState, requestClose, leading) }) { fullscreen = it }
            WindowResizeHandles(window, enabled = !fullscreen && windowState.placement == WindowPlacement.Floating)
        }
    }
}

@Composable
fun App(lib: Library, fullscreen: Boolean, titleBar: @Composable (@Composable RowScope.() -> Unit) -> Unit = { content -> Row { content() } }, onFullscreen: (Boolean) -> Unit) {
    var tab by remember { mutableStateOf(Tab.Home) }
    var stats by remember { mutableStateOf(false) }
    // La pantalla que se abre queda encima: al abrir una, se cierran las demás; al cambiar de pestaña (Mods, Biblioteca…) se cierran todas.
    LaunchedEffect(stats) { if (stats) { lib.downloadsOpen = false; lib.settingsOpen = false; lib.hltbId = null; lib.achievementsId = null; lib.installedModsGame = null } }
    LaunchedEffect(lib.downloadsOpen) { if (lib.downloadsOpen) { stats = false; lib.settingsOpen = false; lib.hltbId = null; lib.achievementsId = null; lib.installedModsGame = null } }
    LaunchedEffect(lib.settingsOpen) { if (lib.settingsOpen) { stats = false; lib.downloadsOpen = false; lib.hltbId = null; lib.achievementsId = null; lib.installedModsGame = null } }
    LaunchedEffect(lib.hltbId) { if (lib.hltbId != null) { stats = false; lib.downloadsOpen = false; lib.settingsOpen = false; lib.achievementsId = null; lib.installedModsGame = null } }
    LaunchedEffect(lib.achievementsId) { if (lib.achievementsId != null) { stats = false; lib.downloadsOpen = false; lib.settingsOpen = false; lib.hltbId = null; lib.installedModsGame = null } }
    LaunchedEffect(lib.installedModsGame) { if (lib.installedModsGame != null) { stats = false; lib.downloadsOpen = false; lib.settingsOpen = false; lib.hltbId = null; lib.achievementsId = null } }
    LaunchedEffect(tab) { stats = false; lib.downloadsOpen = false; lib.settingsOpen = false; lib.hltbId = null; lib.achievementsId = null; lib.installedModsGame = null }
    val selected = lib.selected

    // El color de toda la interfaz sale del juego seleccionado (en la Biblioteca).
    val heroImg by rememberImage(selected?.heroSrc(), 1800)
    val cover by rememberImage(selected?.coverSrc(), 600)
    LaunchedEffect(selected?.id) { selected?.id?.let { Prefs.put("lastSelected", it) } }
    DiscordEffect(lib)
    RaLiveEffect(lib)
    DownloadsWatchEffect()
    androidx.compose.runtime.SideEffect { TitleExtras.content = { DownloadsChip(lib) } }
    PadEffect(lib, fullscreen) { onFullscreen(it) }
    val seed = if (tab == Tab.Mods && ModTheme.seed != null) ModTheme.seed!!
    else if (selected != null && UiSettings.coverColors)
        selected.manualSeed() ?: heroImg?.seed ?: cover?.seed ?: DEFAULT_SEED
    else DEFAULT_SEED
    androidx.compose.runtime.SideEffect { CurrentTheme.hue = com.materialkolor.hct.Hct.fromInt(seed).hue.toFloat() }

    // Arrastrar ejecutables a la ventana para añadirlos.
    var dropping by remember { mutableStateOf(false) }
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { dropping = true }
            override fun onExited(event: DragAndDropEvent) { dropping = false }
            override fun onEnded(event: DragAndDropEvent) { dropping = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                dropping = false
                val files = runCatching {
                    (event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>()
                }.getOrDefault(emptyList())
                val exts = setOf("exe", "lnk", "bat", "cmd", "jar", "sh")
                val games = files.filter { it.extension.lowercase() in exts }
                games.forEach { lib.addFromExe(it.absolutePath) }
                val dirs = files.filter { it.isDirectory }
                if (dirs.isNotEmpty()) kotlinx.coroutines.MainScope().launch {
                    val found = dirs.mapNotNull { d -> FolderScanner.bestExe(d)?.let { FoundGame(FolderScanner.cleanName(d.name), d.absolutePath, it.absolutePath) } }
                    val n = lib.addFoundGames(found)
                    lib.message = if (n == 0) "No se encontró un juego nuevo en esa carpeta." else "Se añadieron $n juegos."
                }
                if (dirs.isNotEmpty() && games.isEmpty()) { tab = Tab.Library; return true }
                lib.message = if (games.isEmpty()) "Suelta un ejecutable (.exe, .lnk, .bat…)."
                else if (games.size == 1) "Añadido «${games[0].nameWithoutExtension}»." else "Se añadieron ${games.size} juegos."
                if (games.isNotEmpty()) tab = Tab.Library
                return games.isNotEmpty()
            }
        }
    }
    val dropModifier = Modifier.dragAndDropTarget(
        shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
        target = dropTarget,
    )

    LibraTheme(seed) {
        val cs = MaterialTheme.colorScheme
        Surface(color = cs.surfaceContainer, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().padding(top = if (fullscreen) 0.dp else 56.dp).then(dropModifier)) {
                val blurDp by androidx.compose.animation.core.animateDpAsState(if (dropping) 10.dp else 0.dp, tween(220))
                Box(Modifier.fillMaxSize().blur(blurDp)) {
                if (fullscreen) {
                    FullscreenMode(lib, onExit = { onFullscreen(false) })
                } else
                Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            (fadeIn(tween(280)) + slideInVertically(tween(280)) { it / 30 }) togetherWith fadeOut(tween(140))
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        label = "tab",
                    ) { t ->
                        when (t) {
                            Tab.Home -> HomeScreen(
                                lib, onOpen = { lib.select(it); tab = Tab.Library },
                                onAdd = { addGame(lib); tab = Tab.Library },
                                modifier = Modifier.fillMaxSize(),
                            )
                            Tab.Library -> LibraryScreen(lib, Modifier.fillMaxSize())
                            Tab.Mods -> ModsHub(lib, Modifier.fillMaxSize())
                        }
                    }
                }
                AnimatedVisibility(
                    visible = stats && !fullscreen,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 12 },
                    exit = fadeOut(tween(180)),
                ) { StatsScreen(lib, onBack = { stats = false }) }
                lib.launchChoice?.let { LaunchChooserDialog(lib, it) }
                AnimatedVisibility(
                    visible = lib.downloadsOpen && !fullscreen,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 12 },
                    exit = fadeOut(tween(180)),
                ) { DownloadsScreen(lib, onBack = { lib.downloadsOpen = false }) }
                AnimatedVisibility(
                    visible = lib.settingsOpen && !fullscreen,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 12 },
                    exit = fadeOut(tween(180)),
                ) { SettingsScreen(lib, lib.settingsIntegrations, onBack = { lib.settingsOpen = false }) }
                AnimatedVisibility(
                    visible = lib.hltbId != null && !fullscreen,
                    enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 25 },
                    exit = fadeOut(tween(200)),
                ) {
                    val hid = remember { lib.hltbId }
                    (lib.hltbId ?: hid)?.let { HltbScreen(lib, it, onBack = { lib.hltbId = null }) }
                }
                AnimatedVisibility(
                    visible = lib.achievementsId != null && !fullscreen,
                    enter = fadeIn(tween(320)) + slideInVertically(tween(320)) { it / 25 },
                    exit = fadeOut(tween(200)),
                ) {
                    val aid = remember { lib.achievementsId }
                    (lib.achievementsId ?: aid)?.let { AchievementsScreen(lib, it, onBack = { lib.achievementsId = null }) }
                }
                AnimatedVisibility(
                    visible = lib.installedModsGame != null && !fullscreen,
                    enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 12 },
                    exit = fadeOut(tween(180)),
                ) {
                    val mid = remember { lib.installedModsGame }
                    lib.byId(lib.installedModsGame ?: mid)?.let { InstalledModsScreen(it, onBack = { lib.installedModsGame = null }) }
                }
                if (lib.collectionsOpen) CollectionsDialog(lib, onClose = { lib.collectionsOpen = false })
                if (lib.metadataOpen) MetadataDialog(lib, onClose = { lib.metadataOpen = false })
                UpdateHost()
                SetupHost(lib)
                lib.compatGameId?.let { id -> lib.byId(id)?.let { g -> CompatDialog(g, onClose = { lib.compatGameId = null }) } }
                lib.notesGameId?.let { id -> lib.byId(id)?.let { g -> GameNotesDialog(lib, g, onClose = { lib.notesGameId = null }) } }
                lib.backupGameId?.let { id -> lib.byId(id)?.let { g -> SaveBackupDialog(g, onClose = { lib.backupGameId = null }) } }
                lib.editGameId?.let { id -> lib.byId(id)?.let { g -> GameEditor(lib, g, onClose = { lib.editGameId = null }) } }
                lib.removeGameId?.let { id -> lib.byId(id)?.let { g ->
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { lib.removeGameId = null },
                        title = { Text("¿Quitar \"${g.name}\"?") },
                        text = { Text("Solo se quita de la biblioteca; los archivos del juego no se tocan.") },
                        confirmButton = { TextButton(onClick = { lib.removeGameId = null; lib.remove(g.id) }) { Text("Quitar") } },
                        dismissButton = { TextButton(onClick = { lib.removeGameId = null }) { Text("Cancelar") } },
                    )
                } }
                if (lib.paletteOpen) CommandPalette(lib, onClose = { lib.paletteOpen = false }, onTab = { tab = it }, onFullscreen = { onFullscreen(true) }, onStats = { stats = true })
                if (lib.addingGame) GameEditor(lib, null, onClose = { lib.addingGame = false })
                if (lib.addingEmu) EmulatedGamesDialog(lib) { lib.addingEmu = false }
                }
                if (dropping) Box(
                    Modifier.fillMaxSize().padding(8.dp).background(cs.primary.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
                        .border(3.dp, cs.primary, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(color = cs.primaryContainer, shape = CircleShape) {
                        Text("Suelta para añadir el juego", Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                            style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer)
                    }
                }
                MessageBar(lib, Modifier.align(Alignment.BottomCenter).padding(24.dp))
                RaToastHost(Modifier.align(Alignment.BottomEnd).padding(start = 24.dp, end = 24.dp, bottom = if (!fullscreen && tab != Tab.Mods) 104.dp else 24.dp))
                if (!fullscreen && tab != Tab.Mods) Column(Modifier.align(Alignment.BottomEnd).padding(24.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AddFab(lib)
                }
            }
            if (!fullscreen) Box(Modifier.align(Alignment.TopStart).fillMaxWidth()) {
                titleBar { TopBarItems(lib, tab, onTab = { tab = it }, onFullscreen = { onFullscreen(true) }, onStats = { stats = true }) }
            }
            }
        }
    }
}

fun addGame(lib: Library) {
    lib.addingGame = true
}

@Composable
private fun RowScope.TopBarItems(lib: Library, tab: Tab, onTab: (Tab) -> Unit, onFullscreen: () -> Unit, onStats: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(lib.searchTick) { if (lib.searchTick > 0) runCatching { searchFocus.requestFocus() } }
    run {
        Box {
            GroupButton(Icons.Rounded.Settings, false, first = true, last = true) { menu = true }
            MetroSettingsMenu(lib, menu, { menu = false }, onFullscreen, onStats)
        }
        NavPill("Inicio", Icons.Rounded.Home, tab == Tab.Home) { onTab(Tab.Home) }
        NavPill("Biblioteca", Icons.Rounded.SportsEsports, tab == Tab.Library) { onTab(Tab.Library) }
        NavPill("Mods", Icons.Rounded.Extension, tab == Tab.Mods) { onTab(Tab.Mods) }
        Spacer(Modifier.width(8.dp))
        MetroSearchField(
            value = lib.query,
            onValueChange = { lib.query = it; if (it.isNotEmpty()) onTab(Tab.Library) },
            placeholder = "Buscar en la biblioteca…",
            focusRequester = searchFocus,
        )
    }
}

/** Botón flotante para añadir juegos (manual, de tienda o emulado). */
@Composable
private fun AddFab(lib: Library, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        FloatingActionButton(onClick = { menu = true }, shape = RoundedCornerShape(20.dp), containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Rounded.Add, "Añadir juego") }
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(20.dp)) {
            DropdownMenuItem(
                text = { Text("Añadir juego manual") }, leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                onClick = { menu = false; addGame(lib) },
            )
            DropdownMenuItem(
                text = { Text("Añadir juego de tienda") }, leadingIcon = { Icon(Icons.Rounded.Store, null) },
                onClick = { menu = false; lib.settingsIntegrations = true; lib.settingsOpen = true },
            )
            DropdownMenuItem(
                text = { Text("Añadir juego emulado") }, leadingIcon = { Icon(Icons.Rounded.VideogameAsset, null) },
                onClick = { menu = false; lib.addingEmu = true },
            )
        }
    }
}

@Composable
private fun NavPill(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.secondaryContainer else cs.secondaryContainer.copy(alpha = 0f))
    Row(
        Modifier.height(40.dp).clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun MessageBar(lib: Library, modifier: Modifier = Modifier) {
    val msg = lib.message ?: return
    LaunchedEffect(msg) { delay(5000); if (lib.message == msg) lib.message = null }
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.inverseSurface, shape = RoundedCornerShape(16.dp), shadowElevation = 8.dp, modifier = modifier,
    ) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(msg, color = cs.inverseOnSurface, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(12.dp))
            TextButton(onClick = { lib.message = null }) { Text("OK", color = cs.inversePrimary) }
        }
    }
}

/** Modo pantalla completa: el detalle a toda la ventana (←/→ cambian de juego, Esc sale). */
@Composable
private fun FullscreenMode(lib: Library, onExit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val selected = lib.selected
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        if (selected != null) FullscreenHome(lib, selected, Modifier.fillMaxSize())
        Row(Modifier.align(Alignment.TopEnd).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalIconButton(onClick = onExit, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = cs.surfaceContainerHigh.copy(alpha = 0.85f))) {
                Icon(Icons.Rounded.FullscreenExit, "Salir de pantalla completa")
            }
            FilledTonalIconButton(onClick = { AppActions.close() }, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = cs.errorContainer, contentColor = cs.onErrorContainer)) {
                Icon(Icons.Rounded.PowerSettingsNew, "Cerrar LibraShelf")
            }
        }
    }
}
