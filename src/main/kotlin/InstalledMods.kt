import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Mods instalados que corresponden a este juego (por el ID de GameBanana recordado o por el nombre). */
fun Game.installedMods(): List<ModInstaller.Installed> {
    val n = GameBanana.norm(name)
    val gb = Prefs.str("mods_gbid_$n").toLongOrNull() ?: if (n == "fridaynightfunkin") 8694L else null
    return ModInstaller.all().filter { GameBanana.norm(it.game) == n || (gb != null && it.gameId == gb) }
}

/** Pantalla de mods instalados de un juego, con el artwork que tienen en GameBanana. */
@Composable
fun InstalledModsScreen(game: Game, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var list by remember { mutableStateOf<List<ModInstaller.Installed>>(emptyList()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<ModInstaller.Installed?>(null) }
    LaunchedEffect(tick, game.id) { list = withContext(Dispatchers.IO) { game.installedMods() } }

    Surface(color = cs.surface, modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            // Banner de la pantalla
            Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = RoundedCornerShape(36.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = onBack, shape = CircleShape) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                    Spacer(Modifier.width(14.dp))
                    ShapeBadge(Icons.Rounded.Extension, ExpressiveShapes.Flower, size = 52.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Mods instalados", style = MaterialTheme.typography.titleLarge)
                        Text(game.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val on = list.count { !it.disabled }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModCountPill("$on activos", cs.primary, cs.onPrimary)
                        if (list.size - on > 0) ModCountPill("${list.size - on} desactivados", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ShapeBadge(Icons.Rounded.Extension, ExpressiveShapes.Cookie9, size = 72.dp)
                        Text("No hay mods instalados para este juego.", color = cs.onSurfaceVariant)
                    }
                }
            } else LazyVerticalGrid(
                GridCells.Adaptive(300.dp), Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                itemsIndexed(list, key = { _, m -> m.key }) { idx, m ->
                    val dim = if (m.disabled) 0.4f else 1f
                    val inner = RoundedCornerShape(28.dp)
                    Reveal(m.key, idx * 70) {
                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(36.dp)) {
                        Column(Modifier.padding(8.dp)) {
                            Box(Modifier.fillMaxWidth().height(168.dp)) {
                                if (m.thumb != null) GameImage(m.thumb, m.mod, 700, Modifier.fillMaxSize().alpha(dim), shape = inner)
                                else Box(Modifier.fillMaxSize().clip(inner).background(cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Extension, null, Modifier.size(40.dp), tint = cs.onSurfaceVariant)
                                }
                                // Insignia con forma M3E, apoyada en la esquina de la imagen
                                Box(Modifier.align(Alignment.BottomEnd).padding(10.dp)) { ShapeBadge(
                                    if (m.disabled) Icons.Rounded.PauseCircle else Icons.Rounded.Check,
                                    if (m.disabled) ExpressiveShapes.Clover4 else ExpressiveShapes.Cookie9, size = 52.dp,
                                    container = if (m.disabled) cs.surfaceContainerHighest else cs.primary,
                                    content = if (m.disabled) cs.onSurfaceVariant else cs.onPrimary,
                                ) }
                            }
                            Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(m.mod.ifBlank { m.file }, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ModMetaChip(Icons.Rounded.Description, "${m.files} archivos", cs.tertiaryContainer, cs.onTertiaryContainer)
                                    ModMetaChip(Icons.Rounded.Archive, m.file.substringAfterLast('.', "zip").uppercase(), cs.secondaryContainer, cs.onSecondaryContainer)
                                }
                                Text(m.dest, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                // Interruptor dentro de una píldora grande
                                Row(
                                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp))
                                        .background(if (m.disabled) cs.surfaceContainerHighest else cs.primaryContainer).padding(start = 18.dp, end = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (m.disabled) "Desactivado" else "Activo", style = MaterialTheme.typography.titleSmall,
                                        color = if (m.disabled) cs.onSurfaceVariant else cs.onPrimaryContainer, modifier = Modifier.weight(1f))
                                    if (busy == m.key) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                                    else Switch(!m.disabled, { on ->
                                        busy = m.key
                                        scope.launch { withContext(Dispatchers.IO) { ModInstaller.setEnabled(m.key, on) }; busy = null; tick++ }
                                    })
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (m.exes.isNotEmpty() && !m.disabled) {
                                        var pick by remember { mutableStateOf(false) }
                                        fun run(rel: String) {
                                            val f = File(m.dest, rel)
                                            // Se lanza con su propia carpeta como directorio de trabajo (muchos juegos lo necesitan); si Windows pide permisos de administrador, se abre por el shell.
                                            runCatching { ProcessBuilder(f.absolutePath).directory(f.parentFile).start() }
                                                .onFailure { runCatching { java.awt.Desktop.getDesktop().open(f) } }
                                        }
                                        Box(Modifier.weight(1f)) {
                                            Button(
                                                onClick = { if (m.exes.size == 1) run(m.exes[0]) else pick = true },
                                                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp),
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp)); Spacer(Modifier.width(8.dp))
                                                Text(if (m.exes.size == 1) "Ejecutar" else "Ejecutar…", style = MaterialTheme.typography.titleSmall)
                                            }
                                            SelectMenu(pick, { pick = false }, m.exes.map { it to it.substringAfterLast('/').substringAfterLast('\\') }, "", { pick = false; run(it) })
                                        }
                                    } else Spacer(Modifier.weight(1f))
                                    FilledTonalIconButton(onClick = { runCatching { java.awt.Desktop.getDesktop().open(File(m.dest)) } }, modifier = Modifier.size(52.dp)) {
                                        Icon(Icons.Rounded.FolderOpen, "Abrir carpeta")
                                    }
                                    FilledTonalIconButton(
                                        onClick = { confirm = m }, modifier = Modifier.size(52.dp),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = cs.errorContainer, contentColor = cs.onErrorContainer),
                                    ) { Icon(Icons.Rounded.Delete, "Quitar") }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    confirm?.let { m ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("¿Desinstalar «${m.mod.ifBlank { m.file }}»?") },
            text = { Text("Se borrarán los ${m.files} archivos que puso este mod en la carpeta del juego.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null; busy = m.key
                    scope.launch { withContext(Dispatchers.IO) { ModInstaller.uninstallKey(m.key) }; busy = null; tick++ }
                }) { Text("Desinstalar") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ModCountPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 5.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
    }
}

@Composable
private fun ModMetaChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, bg: Color, fg: Color) {
    Row(Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = fg)
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}
