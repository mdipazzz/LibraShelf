@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
/** Vista de detalle a pantalla completa (la primera versión Compose). Pensada para el modo fullscreen. */
fun FullscreenDetail(lib: Library, game: Game, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val hero by rememberImage(game.heroSrc(), 1600)
    val logo by rememberImage(game.logoSrc(), 700)
    val running = lib.isRunning(game.id)
    var editing by remember(game.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var confirmRemove by remember(game.id) { mutableStateOf(false) }
    val gameSessions = lib.sessions.filter { it.gameId == game.id }

    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(400.dp)) {
                hero?.let {
                    Image(
                        it.image, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur(14.dp).alpha(0.9f),
                    )
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to cs.surface.copy(alpha = 0.35f),
                            1f to cs.surface,
                        )
                    )
                )
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp)) {
                Spacer(Modifier.height(140.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    GameImage(
                        game.coverSrc(), game.name, 600,
                        Modifier.width(170.dp).height(255.dp), RoundedCornerShape(20.dp), spinner = true,
                    )
                    Spacer(Modifier.width(28.dp))
                    Column(Modifier.weight(1f)) {
                        val lg = logo
                        if (lg != null) {
                            Image(lg.image, null, modifier = Modifier.height(90.dp).widthIn(max = 380.dp),
                                contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
                        } else {
                            Text(game.name, style = MaterialTheme.typography.displayMedium, color = cs.onSurface)
                        }
                        Spacer(Modifier.height(8.dp))
                        val sub = listOf(game.developer, game.publisher).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (running) {
                        FilledTonalButton(
                            onClick = { lib.stop(game.id) },
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            modifier = Modifier.height(52.dp).widthIn(min = 150.dp),
                        ) {
                            Icon(Icons.Rounded.Stop, null, Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Detener", style = MaterialTheme.typography.titleMedium)
                        }
                    } else {
                        Button(
                            onClick = { lib.launch(game.id) },
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            modifier = Modifier.height(52.dp).widthIn(min = 150.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Jugar", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    Spacer(Modifier.width(24.dp))
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FsStat(Icons.Rounded.Schedule, "Tiempo jugado", formatHours(game.playSeconds))
                        FsStat(Icons.Rounded.History, "Última vez", formatAgo(game.lastPlayed))
                        if (game.status != PlayStatus.none) FsStat(Icons.Rounded.Flag, "Estado", game.status.label)
                        if (game.achievementsTotal > 0)
                            FsStat(Icons.Rounded.EmojiEvents, "Logros", "${game.achievementsDone}/${game.achievementsTotal}")
                    }
                    Spacer(Modifier.width(12.dp))
                    GroupButton(Icons.Rounded.Favorite, game.favorite, first = true, last = false) { lib.toggleFavorite(game.id) }
                    Spacer(Modifier.width(2.dp))
                    GroupButton(Icons.Rounded.Edit, false, first = false, last = false) { editing = true }
                    Spacer(Modifier.width(2.dp))
                    Box {
                        GroupButton(Icons.Rounded.MoreVert, false, first = false, last = true) { menu = true }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp)) {
                            DropdownMenuItem(text = { Text("Abrir carpeta") }, onClick = {
                                menu = false
                                fsOpenFolder(game)
                            })
                            DropdownMenuItem(text = { Text("Quitar de la biblioteca") }, onClick = {
                                menu = false
                                confirmRemove = true
                            })
                        }
                    }
                }

                if (game.genres.isNotEmpty() || game.tags.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        (game.genres + game.tags).forEach { Pill(it) }
                    }
                }
                if (game.description.isNotBlank()) {
                    Spacer(Modifier.height(20.dp))
                    InfoCard("Acerca de") {
                        Text(game.description, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    }
                }
                if (game.notes.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    InfoCard("Mis notas") {
                        Text(game.notes, style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(16.dp))
                InfoCard("Información") {
                    FsInfoLine("Origen", game.source.label)
                    FsInfoLine("Sesiones", "${gameSessions.size}")
                    if (gameSessions.isNotEmpty()) {
                        FsInfoLine("Sesión más larga", formatHours(gameSessions.maxOf { it.seconds }))
                    }
                    game.exePath?.takeIf { it.isNotBlank() }?.let { FsInfoLine("Ejecutable", it) }
                    game.installDir?.takeIf { it.isNotBlank() }?.let { FsInfoLine("Carpeta", it) }
                    if (game.collections.isNotEmpty()) FsInfoLine("Colecciones", game.collections.joinToString(", "))
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (editing) {
        GameEditor(lib, game, onClose = { editing = false })
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("¿Quitar \"${game.name}\"?") },
            text = { Text("Solo se quita de la biblioteca; los archivos del juego no se tocan.") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; lib.remove(game.id) }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
        )
    }
}

private fun fsOpenFolder(game: Game) {
    val dir = game.installDir?.takeIf { it.isNotBlank() }?.let { File(it) }
        ?: game.exePath?.takeIf { it.isNotBlank() && !it.startsWith("shell:") }?.let { File(it).parentFile }
    if (dir != null && dir.exists()) runCatching { java.awt.Desktop.getDesktop().open(dir) }
}

@Composable
private fun FsStat(icon: ImageVector, label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = cs.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        }
    }
}

@Composable
private fun FsInfoLine(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.width(140.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
    }
}

