import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Lo que LibraShelf guarda en tu carpeta de datos, agrupado, con el tamaño de cada parte y qué se puede vaciar sin riesgo. */
private class StoreCat(
    val title: String, val sub: String, val icon: ImageVector,
    val match: (String) -> Boolean,
    /** null = no se puede vaciar desde aquí (son tus datos); si no, el aviso que se muestra antes de borrar. */
    val warn: String?,
)

private val CATS = listOf(
    StoreCat("Imágenes y metadatos", "Portadas, fondos, logos e iconos descargados o importados", Icons.Rounded.Image, { it == "meta" },
        "Se borrarán las imágenes guardadas. Las de Steam y SteamGridDB se pueden volver a descargar con Metadatos; las importadas de Playnite habrá que importarlas de nuevo."),
    StoreCat("Capturas de pantalla", "Las que guardas en las notas de cada juego", Icons.Rounded.PhotoLibrary, { it == "screenshots" }, null),
    StoreCat("Caché de logros", "Logros descargados de cada juego", Icons.Rounded.EmojiEvents, { it == "achievements" || it == "ra" },
        "Se borrarán los logros guardados; se vuelven a descargar al abrir cada juego."),
    StoreCat("Descargas y mods", "Archivos temporales de descargas y de SteamCMD", Icons.Rounded.Download,
        { it.startsWith("mod_tmp") || it == "steamcmd_content" },
        "Se borrarán los archivos temporales de descargas. Los mods ya instalados no se tocan."),
    StoreCat("Copias de mods", "Copias de seguridad que se hacen al instalar mods", Icons.Rounded.History, { it == "mod_backups" || it == "mod_disabled" },
        "Se borrarán las copias de seguridad de mods y los mods desactivados."),
    StoreCat("Registros", "Salida de los juegos al lanzarlos", Icons.Rounded.Description, { it == "launch_logs" },
        "Se borrarán los registros de lanzamiento."),
)

private fun sizeOf(f: File): Long = when {
    f.isFile -> f.length()
    f.isDirectory -> f.listFiles()?.sumOf { sizeOf(it) } ?: 0L
    else -> 0L
}

private fun fmtBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1024.0 * 1024 * 1024))
    b >= 1L shl 20 -> "%.1f MB".format(b / (1024.0 * 1024))
    b >= 1L shl 10 -> "%.0f KB".format(b / 1024.0)
    else -> "$b B"
}

private fun dataFolder() = File(AppPaths.dataDir.toString())

private class Usage(val total: Long, val perCat: List<Long>, val other: Long, val free: Long)

private suspend fun measure(): Usage = withContext(Dispatchers.IO) {
    val root = dataFolder()
    val kids = root.listFiles()?.toList().orEmpty()
    val per = CATS.map { c -> kids.filter { c.match(it.name) }.sumOf { sizeOf(it) } }
    val total = kids.sumOf { sizeOf(it) }
    Usage(total, per, (total - per.sum()).coerceAtLeast(0), root.usableSpace)
}

/** Fila "Almacenamiento" de Ajustes → Almacenamiento y datos: muestra lo usado y lo libre, y abre el detalle. */
@Composable
fun StorageTile() {
    var open by remember { mutableStateOf(false) }
    var usage by remember { mutableStateOf<Usage?>(null) }
    LaunchedEffect(open) { usage = runCatching { measure() }.getOrNull() }
    IconTile(Icons.Rounded.Storage, "Almacenamiento",
        usage?.let { "${fmtBytes(it.total)} utilizados • ${fmtBytes(it.free)} libres" } ?: "Calculando…") { open = true }
    if (open) StorageDialog { open = false }
}

/** Página "Almacenamiento y datos": un grupo con dos filas con icono; cada una abre su propia ventana. */
@Composable
fun StorageAndData(lib: Library) {
    var backup by remember { mutableStateOf(false) }
    SettingsLabel("Almacenamiento y datos")
    StorageTile()
    IconTile(Icons.Rounded.SettingsBackupRestore, "Copia de seguridad e importación",
        "Haz una copia de seguridad de tu biblioteca o impórtala desde otras aplicaciones") { backup = true }
    if (backup) Dialog(onDismissRequest = { backup = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val cs = MaterialTheme.colorScheme
        Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(36.dp), modifier = Modifier.width(720.dp).fillMaxHeight(0.88f)) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Copia de seguridad e importación", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = { backup = false }) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    SegmentedColumn(Modifier.fillMaxWidth()) { DataSection(lib) }
                }
            }
        }
    }
}

/** Fila con icono a la izquierda, título, subtítulo y flecha, como en Metrolist. */
@Composable
private fun IconTile(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(6.dp), onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun StorageDialog(onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    var usage by remember { mutableStateOf<Usage?>(null) }
    var rev by remember { mutableStateOf(0) }
    var confirm by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(rev) { usage = runCatching { measure() }.getOrNull() }
    val scope = rememberCoroutineScope()
    // Cada categoría tiene su pareja de colores y su forma.
    val pairs = listOf(cs.primaryContainer to cs.onPrimaryContainer, cs.tertiaryContainer to cs.onTertiaryContainer, cs.secondaryContainer to cs.onSecondaryContainer,
        cs.primaryContainer to cs.onPrimaryContainer, cs.tertiaryContainer to cs.onTertiaryContainer, cs.secondaryContainer to cs.onSecondaryContainer)
    val solid = listOf(cs.primary, cs.tertiary, cs.secondary, cs.primary.copy(alpha = 0.6f), cs.tertiary.copy(alpha = 0.6f), cs.secondary.copy(alpha = 0.6f))
    val shapes = listOf(ExpressiveShapes.Cookie9, CircleShape, ExpressiveShapes.Cookie9, CircleShape, ExpressiveShapes.Cookie9, CircleShape)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = cs.surface, shape = RoundedCornerShape(44.dp), modifier = Modifier.width(760.dp).fillMaxHeight(0.9f)) {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Almacenamiento", style = tp.headlineMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                    FilledTonalIconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Spacer(Modifier.height(14.dp))
                val u = usage
                if (u == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingShapes() }
                else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Tarjeta principal
                    Surface(color = cs.primaryContainer, shape = RoundedCornerShape(40.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(26.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(72.dp).clip(ExpressiveShapes.Cookie9).background(cs.primary), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Storage, null, Modifier.size(34.dp), tint = cs.onPrimary)
                                }
                                Spacer(Modifier.width(20.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(fmtBytes(u.total), style = tp.displaySmall, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer)
                                    Text("usados por LibraShelf", style = tp.bodyLarge, color = cs.onPrimaryContainer.copy(alpha = 0.75f))
                                }
                                Surface(color = cs.primary, shape = RoundedCornerShape(50)) {
                                    Text("${fmtBytes(u.free)} libres", style = tp.labelLarge, color = cs.onPrimary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
                                }
                            }
                            // Barra gruesa en tramos redondeados
                            val parts = u.perCat + u.other
                            Row(Modifier.fillMaxWidth().height(40.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (u.total <= 0) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(cs.onPrimaryContainer.copy(alpha = 0.12f)))
                                else parts.forEachIndexed { i, p ->
                                    if (p > 0) Box(Modifier.weight(p.toFloat().coerceAtLeast(u.total * 0.02f)).fillMaxHeight().clip(RoundedCornerShape(50))
                                        .background(if (i < CATS.size) solid[i] else cs.onPrimaryContainer.copy(alpha = 0.35f)))
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                CATS.forEachIndexed { i, c ->
                                    if (u.perCat[i] > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(solid[i])); Spacer(Modifier.width(6.dp))
                                        Text(c.title, style = tp.labelMedium, color = cs.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                    // Categorías en dos columnas
                    CATS.indices.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max)) {
                            row.forEach { i ->
                                val c = CATS[i]; val sz = u.perCat[i]
                                val (bg, fg) = pairs[i]
                                Surface(color = bg, shape = RoundedCornerShape(32.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(48.dp).clip(shapes[i]).background(solid[i].copy(alpha = 1f)), contentAlignment = Alignment.Center) {
                                                Icon(c.icon, null, Modifier.size(24.dp), tint = bg)
                                            }
                                            Spacer(Modifier.weight(1f))
                                            Text(if (u.total > 0) "${(sz * 100 / u.total)} %" else "0 %", style = tp.labelLarge, color = fg.copy(alpha = 0.75f))
                                        }
                                        Text(fmtBytes(sz), style = tp.headlineSmall, fontWeight = FontWeight.Bold, color = fg)
                                        Column(Modifier.weight(1f)) {
                                            Text(c.title, style = tp.titleSmall, color = fg)
                                            Text(c.sub, style = tp.bodySmall, color = fg.copy(alpha = 0.7f))
                                        }
                                        if (c.warn == null) Text("Tus datos", style = tp.labelMedium, color = fg.copy(alpha = 0.6f))
                                        else if (confirm == i) {
                                            Text(c.warn, style = tp.bodySmall, color = cs.error)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedButton(onClick = { confirm = null }) { Text("Cancelar") }
                                                Button(enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError), onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        withContext(Dispatchers.IO) { dataFolder().listFiles()?.filter { c.match(it.name) }?.forEach { runCatching { it.deleteRecursively() } } }
                                                        confirm = null; busy = false; rev++
                                                    }
                                                }) { Text("Vaciar") }
                                            }
                                        } else FilledTonalButton(enabled = sz > 0, onClick = { confirm = i }) {
                                            Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Vaciar")
                                        }
                                    }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Folder, null, tint = cs.onSurfaceVariant)
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Biblioteca y ajustes · ${fmtBytes(u.other)}", style = tp.titleSmall)
                                Text(dataFolder().absolutePath, style = tp.labelSmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
