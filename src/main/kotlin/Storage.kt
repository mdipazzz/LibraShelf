import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
    SettingsTile(
        "Almacenamiento",
        usage?.let { "${fmtBytes(it.total)} utilizados • ${fmtBytes(it.free)} libres" } ?: "Calculando…",
        onClick = { open = true },
        trailing = { Icon(Icons.Rounded.ChevronRight, null) },
    )
    if (open) StorageDialog { open = false }
}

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

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(36.dp), modifier = Modifier.width(720.dp).fillMaxHeight(0.88f)) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Almacenamiento", style = tp.headlineSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                val u = usage
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (u == null) { Spacer(Modifier.height(40.dp)); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingShapes() } }
                    else {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            val (num, unit) = fmtBytes(u.total).split(" ").let { it[0] to it[1] }
                            Text(num, fontSize = 52.sp, fontWeight = FontWeight.Normal, color = cs.onSurface)
                            Spacer(Modifier.width(6.dp))
                            Text("$unit usado", style = tp.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                            Spacer(Modifier.weight(1f))
                            Text("${fmtBytes(u.free)} libres en el disco", style = tp.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                        }
                        // Barra con un tramo por categoría.
                        val parts = (u.perCat + u.other)
                        val tint = listOf(cs.primary, cs.secondary, cs.tertiary, cs.primaryContainer, cs.secondaryContainer, cs.tertiaryContainer, cs.outline)
                        Row(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(17.dp)).background(cs.surfaceContainerHighest), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (u.total > 0) parts.forEachIndexed { i, p ->
                                if (p > 0) Box(Modifier.weight(p.toFloat()).fillMaxHeight().background(tint[i % tint.size]))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        CATS.forEachIndexed { i, c ->
                            val sz = u.perCat[i]
                            Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(c.icon, null, tint = cs.onSurfaceVariant)
                                        Spacer(Modifier.width(16.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(c.title, style = tp.titleMedium)
                                            Text("${fmtBytes(sz)} · ${c.sub}", style = tp.bodySmall, color = cs.onSurfaceVariant)
                                        }
                                        if (c.warn != null) {
                                            if (confirm == i) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                TextButton(onClick = { confirm = null }) { Text("Cancelar") }
                                                Button(enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError), onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        withContext(Dispatchers.IO) { dataFolder().listFiles()?.filter { c.match(it.name) }?.forEach { runCatching { it.deleteRecursively() } } }
                                                        confirm = null; busy = false; rev++
                                                    }
                                                }) { Text("Vaciar") }
                                            } else IconButton(enabled = sz > 0, onClick = { confirm = i }) { Icon(Icons.Rounded.Delete, "Vaciar") }
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        progress = { if (u.total > 0) sz.toFloat() / u.total else 0f },
                                        modifier = Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
                                    )
                                    if (confirm == i && c.warn != null) Text(c.warn, style = tp.bodySmall, color = cs.error, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                        }
                        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Storage, null, tint = cs.onSurfaceVariant)
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Biblioteca y ajustes", style = tp.titleMedium)
                                    Text("${fmtBytes(u.other)} · Base de datos, preferencias y otros. No se puede vaciar desde aquí.", style = tp.bodySmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                        Text("Carpeta de datos: ${dataFolder().absolutePath}", style = tp.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}
