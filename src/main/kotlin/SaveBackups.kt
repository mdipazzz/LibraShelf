import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Copias de seguridad de partidas guardadas: carpeta (o archivo) de guardado por juego → zips con fecha, y restauración. */
object SaveBackups {
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    fun saveDir(gameId: String): String? = Prefs.str("save_dir_$gameId").ifBlank { null }
    fun setSaveDir(gameId: String, path: String) = Prefs.put("save_dir_$gameId", path)

    fun root(): File = File(Prefs.str("save_backup_root").ifBlank { File(System.getProperty("user.home"), "LibraShelf/Copias de guardado").path })
    private fun dirOf(gameId: String) = File(root(), gameId.replace(Regex("[\\\\/:*?\"<>|]"), "_"))

    fun auto(gameId: String) = Prefs.bool("save_auto_$gameId")
    fun setAuto(gameId: String, v: Boolean) = Prefs.put("save_auto_$gameId", v)

    private const val KEEP_AUTO = 10
    private fun bare(name: String) = name.removePrefix("pre_").removePrefix("auto_")

    /** Copia automática al cerrar el juego; conserva solo las últimas [KEEP_AUTO] automáticas. */
    fun autoBackup(gameId: String) {
        if (create(gameId, "auto_") == null) return
        dirOf(gameId).listFiles { f -> f.name.startsWith("auto_") && f.extension == "zip" }
            ?.sortedByDescending { it.name }?.drop(KEEP_AUTO)?.forEach { it.delete() }
    }

    class Backup(val file: File) {
        val pre get() = file.name.startsWith("pre_")
        val auto get() = file.name.startsWith("auto_")
        val whenText: String get() = runCatching {
            LocalDateTime.parse(bare(file.nameWithoutExtension), stamp).format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm"))
        }.getOrDefault(file.nameWithoutExtension)
        val sizeText: String get() = file.length().let { if (it >= 1_048_576) "%.1f MB".format(it / 1_048_576.0) else "${(it / 1024).coerceAtLeast(1)} KB" }
    }

    fun list(gameId: String): List<Backup> =
        dirOf(gameId).listFiles { f -> f.extension == "zip" }?.sortedByDescending { bare(it.name) }?.map { Backup(it) }.orEmpty()

    /** Crea una copia con la fecha actual; devuelve null si no hay carpeta de guardado válida. */
    fun create(gameId: String, prefix: String = ""): File? {
        val src = saveDir(gameId)?.let { File(it) }?.takeIf { it.exists() } ?: return null
        val out = File(dirOf(gameId).also { it.mkdirs() }, "$prefix${LocalDateTime.now().format(stamp)}.zip")
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            if (src.isDirectory) src.walkTopDown().filter { it.isFile }.forEach { f ->
                zip.putNextEntry(ZipEntry(f.relativeTo(src).path.replace('\\', '/')))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            } else {
                zip.putNextEntry(ZipEntry(src.name)); src.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
        return out
    }

    /** Restaura una copia sobre la carpeta de guardado; antes guarda una copia "pre_" del estado actual por si acaso. */
    fun restore(gameId: String, b: Backup): Boolean {
        val src = saveDir(gameId)?.let { File(it) } ?: return false
        create(gameId, "pre_")
        val target = if (src.isDirectory || !src.exists() && src.extension.isEmpty()) src.also { it.mkdirs() } else src.parentFile
        val base = target.canonicalFile
        ZipInputStream(b.file.inputStream().buffered()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val out = File(base, e.name).canonicalFile
                if (out.path.startsWith(base.path) && !e.isDirectory) {
                    out.parentFile.mkdirs()
                    out.outputStream().use { zin.copyTo(it) }
                }
                e = zin.nextEntry
            }
        }
        return true
    }
}

@Composable
fun SaveBackupDialog(game: Game, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var dir by remember { mutableStateOf(SaveBackups.saveDir(game.id)) }
    var backups by remember { mutableStateOf(SaveBackups.list(game.id)) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<SaveBackups.Backup?>(null) }

    fun run(ok: String, work: () -> Boolean) {
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching(work).getOrDefault(false) }
            backups = SaveBackups.list(game.id)
            msg = if (r) ok else "No se pudo completar. Revisa la carpeta de guardado."
            busy = false
        }
    }

    Dialog(onDismissRequest = onClose) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.width(520.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Text("Copias de guardado", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                    Text(game.name, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHighest).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Folder, null, tint = cs.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Carpeta de guardado", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        Text(dir ?: "Sin elegir", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { nativePickFolder("Carpeta de guardado de ${game.name}")?.let { SaveBackups.setSaveDir(game.id, it); dir = it } }) { Text("Elegir") }
                }
                var autoOn by remember { mutableStateOf(SaveBackups.auto(game.id)) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Copia automática al cerrar el juego", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                        Text("Conserva las últimas 10", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    Switch(checked = autoOn, onCheckedChange = { autoOn = it; SaveBackups.setAuto(game.id, it) }, enabled = dir != null)
                }
                Button(
                    onClick = { run("Copia creada.") { SaveBackups.create(game.id) != null } },
                    enabled = dir != null && !busy, modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Icon(Icons.Rounded.Save, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Hacer copia ahora") }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.primary) }
                if (backups.isEmpty()) {
                    Text("Todavía no hay copias.", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                } else LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(backups, key = { it.file.name }) { b ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHighest).padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(b.whenText, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                Text(b.sizeText + if (b.pre) " · antes de restaurar" else if (b.auto) " · automática" else "", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            IconButton(onClick = { confirm = b }, enabled = !busy) { Icon(Icons.Rounded.Restore, "Restaurar") }
                            IconButton(onClick = { b.file.delete(); backups = SaveBackups.list(game.id) }, enabled = !busy) { Icon(Icons.Rounded.Delete, "Eliminar") }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onClose) { Text("Cerrar") } }
            }
        }
    }

    confirm?.let { b ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("¿Restaurar esta copia?") },
            text = { Text("Se sobrescribirán los archivos de guardado actuales con los del ${b.whenText}. Antes se guardará una copia del estado actual.") },
            confirmButton = { TextButton(onClick = { confirm = null; run("Copia restaurada.") { SaveBackups.restore(game.id, b) } }) { Text("Restaurar") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}
