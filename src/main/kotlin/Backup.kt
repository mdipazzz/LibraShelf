import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.sql.DriverManager
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Copias de seguridad de la base de datos (carpeta `backups` junto a la biblioteca). */
object Backups {
    val dir: File get() = File(AppPaths.dataDir, "backups").also { it.mkdirs() }

    fun list(): List<File> =
        dir.listFiles { f -> f.isFile && f.name.startsWith("librashelf-") && f.name.endsWith(".db") }
            ?.sortedByDescending { it.name } ?: emptyList()

    /** Crea una copia consistente de la base (VACUUM INTO) y deja solo las últimas [keep]. */
    suspend fun write(keep: Int = 8): String = withContext(Dispatchers.IO) {
        val name = "librashelf-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".db"
        val out = File(dir, name)
        val ok = runCatching {
            DriverManager.getConnection("jdbc:sqlite:${AppPaths.dbFile.absolutePath}").use { c ->
                c.createStatement().use { it.execute("VACUUM INTO '${out.absolutePath.replace("'", "''")}'") }
            }
        }.isSuccess
        if (!ok) { out.delete(); AppPaths.dbFile.copyTo(out, overwrite = true) }
        list().drop(keep).forEach { runCatching { it.delete() } }
        Prefs.put("last_backup_ms", System.currentTimeMillis().toDouble())
        out.absolutePath
    }

    /** Restaura la biblioteca desde [file]. Antes guarda una copia del estado actual por si te arrepientes. */
    suspend fun restore(file: File): Int {
        write()
        return withContext(Dispatchers.IO) { Db.restoreFrom(file) }
    }

    /** Hace una copia al abrir la app si pasaron más de [days] desde la última. */
    suspend fun autoIfDue(days: Int) {
        val last = Prefs.double("last_backup_ms", 0.0).toLong()
        if (System.currentTimeMillis() - last < days * 86_400_000L) return
        runCatching { write() }
    }
}

/** Qué ocupa LibraShelf en disco y qué se puede limpiar. */
object StorageInfo {
    class Entry(val id: String, val label: String, val note: String, val bytes: Long, val files: Int, val clearable: Boolean)

    private val items = listOf(
        Triple("db", "Biblioteca", "Tus juegos, sesiones y ajustes"),
        Triple("artwork", "Imágenes", "Portadas, heroes, logos e iconos"),
        Triple("screenshots", "Capturas", "Capturas de pantalla guardadas"),
        Triple("backups", "Copias de seguridad", "Se conservan las 2 más recientes al limpiar"),
        Triple("achievements", "Logros", "Caché de logros; se vuelve a descargar"),
        Triple("hltb", "HowLongToBeat", "Caché de tiempos; se vuelve a descargar"),
        Triple("hooks", "Scripts", "Archivos temporales de scripts"),
    )

    private fun size(f: File): Pair<Long, Int> {
        if (!f.exists()) return 0L to 0
        if (f.isFile) return f.length() to 1
        var b = 0L; var n = 0
        f.walkTopDown().forEach { if (it.isFile) { b += it.length(); n++ } }
        return b to n
    }

    suspend fun scan(): List<Entry> = withContext(Dispatchers.IO) {
        items.map { (id, label, note) ->
            val (b, n) = size(if (id == "db") AppPaths.dbFile else File(AppPaths.dataDir, id))
            Entry(id, label, note, b, n, id in setOf("achievements", "hltb", "hooks", "backups"))
        }
    }

    suspend fun clear(id: String) = withContext(Dispatchers.IO) {
        val d = File(AppPaths.dataDir, id)
        if (id == "backups") {
            d.listFiles { f -> f.isFile }?.sortedByDescending { it.name }?.drop(2)?.forEach { runCatching { it.delete() } }
        } else d.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
    }

    fun format(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1048576.0)
        else -> "%.2f GB".format(bytes / 1073741824.0)
    }
}

@Composable
fun DataSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf<List<StorageInfo.Entry>?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(Prefs.bool("auto_backup", true)) }
    var days by remember { mutableIntStateOf(Prefs.int("backup_days", 7)) }
    LaunchedEffect(tick) { entries = StorageInfo.scan() }

    SettingsLabel("Copias de seguridad")
    SwitchTile("Copias automáticas", "Guarda una copia de la biblioteca al abrir la app (se conservan las últimas 8)", auto) {
        auto = it; Prefs.put("auto_backup", it)
    }
    if (auto) SettingsTile("Frecuencia de la copia", null, trailing = {
        ConnectedButtonGroup(listOf(1, 7, 30), days, { when (it) { 1 -> "Cada día"; 7 -> "Cada semana"; else -> "Cada mes" } },
            onSelect = { days = it; Prefs.put("backup_days", it) })
    })
    SettingsTile(
        "Hacer copia ahora", "Se guarda en la carpeta de datos de LibraShelf (backups)",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { runCatching { java.awt.Desktop.getDesktop().open(Backups.dir) } }) {
                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir carpeta")
                }
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        msg = runCatching { "Copia guardada: " + Backups.write() }.getOrElse { "Error: ${it.message}" }
                        busy = false; tick++
                    }
                }) { Icon(Icons.Rounded.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Copiando…" else "Copiar") }
            }
        },
        below = { msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) } },
    )

    SettingsLabel("Restaurar")
    var toRestore by remember { mutableStateOf<File?>(null) }
    var restoreMsg by remember { mutableStateOf<String?>(null) }
    val backups = remember(tick) { Backups.list() }
    fun fmtDate(f: File) = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(f.lastModified()), java.time.ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm"))
    SettingsTile(
        "Restaurar desde un archivo", "Elige un archivo .db de copia de seguridad de tu disco",
        trailing = {
            FilledTonalButton(enabled = !busy, onClick = {
                pickFile("Restaurar copia de seguridad", listOf("db"))?.let { toRestore = File(it) }
            }) { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Elegir archivo") }
        },
        below = { restoreMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } },
    )
    if (backups.isEmpty()) SettingsTile("Sin copias guardadas", "Haz una copia ahora y aparecerá aquí", null)
    else backups.forEach { f ->
        SettingsTile(fmtDate(f), "${f.name} · ${StorageInfo.format(f.length())}", trailing = {
            FilledTonalButton(enabled = !busy, onClick = { toRestore = f }) {
                Icon(Icons.Rounded.Restore, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Restaurar")
            }
        })
    }
    toRestore?.let { f ->
        AlertDialog(
            onDismissRequest = { toRestore = null }, shape = RoundedCornerShape(32.dp),
            title = { Text("¿Restaurar esta copia?") },
            text = { Text("Se reemplazarán tus juegos, sesiones y ajustes guardados en la biblioteca por los de «${f.name}». Antes se guarda una copia del estado actual, así que puedes deshacerlo restaurándola.") },
            confirmButton = {
                Button(onClick = {
                    toRestore = null; busy = true
                    scope.launch {
                        restoreMsg = runCatching { "Restaurada: ${Backups.restore(f)} juegos" }.getOrElse { "No se pudo restaurar: ${it.message}" }
                        lib.load(); busy = false; tick++
                    }
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { toRestore = null }) { Text("Cancelar") } },
        )
    }

    SettingsLabel("Exportar e importar")
    var ioMsg by remember { mutableStateOf<String?>(null) }
    SettingsTile(
        "Biblioteca en archivo", "Exporta todo en JSON o importa uno (también CSV de Playnite). Los repetidos se completan, no se duplican.",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    ioMsg = runCatching { lib.exportToFile()?.let { "Exportado en $it" } }.getOrElse { "Error: ${it.message}" }
                }) { Icon(Icons.Rounded.Upload, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Exportar") }
                FilledTonalButton(onClick = {
                    val p = pickFile("Importar biblioteca", listOf("json", "csv"))
                    if (p != null) ioMsg = runCatching { lib.importFile(File(p)) }.getOrElse { "No se pudo importar: ${it.message}" }
                }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Importar") }
            }
        },
        below = { ioMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } },
    )

    SettingsLabel("Almacenamiento")
    val list = entries
    if (list == null) SettingsTile("Calculando…", null)
    else {
        SettingsTile("Carpeta de datos", AppPaths.dataDir.absolutePath, trailing = {
            Text(StorageInfo.format(list.sumOf { it.bytes }), style = MaterialTheme.typography.titleMedium, color = cs.primary)
        })
        list.forEach { e ->
            SettingsTile(e.label, "${e.note} · ${e.files} archivos", trailing = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(StorageInfo.format(e.bytes), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    if (e.clearable) FilledTonalButton(enabled = e.bytes > 0, onClick = {
                        scope.launch { StorageInfo.clear(e.id); tick++ }
                    }) { Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Limpiar") }
                }
            })
        }
    }
}
