import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

private class Cmd(val icon: ImageVector, val game: Game?, val title: String, val sub: String, val run: () -> Unit)

private fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/** Paleta de comandos (Ctrl+Shift+P): escribe para saltar a un juego, lanzarlo o ejecutar una acción de la aplicación. */
@Composable
fun CommandPalette(
    lib: Library, onClose: () -> Unit, onTab: (Tab) -> Unit, onFullscreen: () -> Unit, onStats: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var q by remember { mutableStateOf("") }
    var sel by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun go(f: () -> Unit): () -> Unit = { onClose(); f() }
    val actions = remember {
        listOf(
            Cmd(Icons.Rounded.Home, null, "Ir a Inicio", "Navegación", go { onTab(Tab.Home) }),
            Cmd(Icons.Rounded.SportsEsports, null, "Ir a Biblioteca", "Navegación", go { onTab(Tab.Library) }),
            Cmd(Icons.Rounded.Extension, null, "Ir a Mods", "Navegación", go { onTab(Tab.Mods) }),
            Cmd(Icons.Rounded.Add, null, "Añadir juego", "Acción", go { addGame(lib); onTab(Tab.Library) }),
            Cmd(Icons.Rounded.VideogameAsset, null, "Añadir juego emulado", "Acción", go { lib.addingEmu = true }),
            Cmd(Icons.Rounded.Fullscreen, null, "Pantalla completa", "Acción", go { onFullscreen() }),
            Cmd(Icons.Rounded.BarChart, null, "Estadísticas", "Acción", go { onStats() }),
            Cmd(Icons.Rounded.Download, null, "Descargas", "Acción", go { lib.downloadsOpen = true }),
            Cmd(Icons.Rounded.Extension, null, "Integraciones", "Ajustes", go { lib.settingsIntegrations = true; lib.settingsOpen = true }),
            Cmd(Icons.Rounded.Settings, null, "Configuración", "Ajustes", go { lib.settingsIntegrations = false; lib.settingsOpen = true }),
        )
    }
    val results = remember(q, lib.games) {
        val words = fold(q).split(' ').filter { it.isNotBlank() }
        fun ok(s: String) = words.all { fold(s).contains(it) }
        val acts = actions.filter { words.isEmpty() || ok(it.title) }
        val games = if (words.isEmpty()) emptyList() else lib.games.filter { ok(it.name) }.take(8).flatMap { g ->
            val running = lib.isRunning(g.id)
            listOf(
                Cmd(Icons.Rounded.SportsEsports, g, g.name, "Abrir en la biblioteca", go { lib.select(g.id); onTab(Tab.Library) }),
                Cmd(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, g, (if (running) "Detener " else "Jugar ") + g.name, "Acción",
                    go { if (running) lib.stop(g.id) else lib.launch(g.id) }),
            )
        }
        (games + acts).take(12)
    }
    LaunchedEffect(q) { sel = 0 }
    LaunchedEffect(sel) { if (results.isNotEmpty()) runCatching { listState.animateScrollToItem((sel - 3).coerceAtLeast(0)) } }

    Dialog(onDismissRequest = onClose) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.width(560.dp)) {
            Column(Modifier.padding(12.dp)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHighest).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) {
                        if (q.isEmpty()) Text("Escribe un juego o una acción…", color = cs.onSurfaceVariant.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyLarge)
                        BasicTextField(
                            q, { q = it }, singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                            cursorBrush = SolidColor(cs.primary),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (e.key) {
                                    Key.DirectionDown -> { if (results.isNotEmpty()) sel = (sel + 1) % results.size; true }
                                    Key.DirectionUp -> { if (results.isNotEmpty()) sel = (sel - 1 + results.size) % results.size; true }
                                    Key.Enter, Key.NumPadEnter -> { results.getOrNull(sel)?.run?.invoke(); true }
                                    else -> false
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (results.isEmpty()) {
                    Text("Sin resultados", color = cs.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                } else LazyColumn(Modifier.heightIn(max = 380.dp), state = listState, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(results) { i, c ->
                        val on = i == sel
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) cs.primaryContainer else cs.surfaceContainerHigh)
                                .clickable { c.run() }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val fg = if (on) cs.onPrimaryContainer else cs.onSurface
                            if (c.game != null && c.icon == Icons.Rounded.SportsEsports)
                                GameImage(c.game.iconSrc(), c.game.name, 96, Modifier.size(32.dp), RoundedCornerShape(8.dp))
                            else Icon(c.icon, null, Modifier.size(24.dp).padding(2.dp), tint = fg)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.title, style = MaterialTheme.typography.bodyLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.sub, style = MaterialTheme.typography.bodySmall, color = if (on) fg.copy(alpha = 0.75f) else cs.onSurfaceVariant)
                            }
                        }
                    }
                }
                Text(
                    "↑↓ navegar · Enter ejecutar · Esc cerrar", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                )
            }
        }
    }
}
