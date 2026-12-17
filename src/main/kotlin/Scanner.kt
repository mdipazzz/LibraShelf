import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Un juego encontrado en disco. */
data class FoundGame(val name: String, val dir: String, val exe: String, val args: String = "")

/** Cada subcarpeta de una carpeta raíz es un juego; se elige su ejecutable más probable. */
object FolderScanner {
    private val skip = Regex(
        "(unins|uninstall|setup|redist|vcredist|vc_redist|dxsetup|dotnet|crash|report|updater|update|prereq|installer|helper|" +
            "cefsharp|benchmark|easyanticheat|battleye|eac_|notification|7z|zip)", RegexOption.IGNORE_CASE,
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "")

    fun cleanName(raw: String): String {
        val n = raw.replace(Regex("\\.[^.\\\\/]+$"), "").replace(Regex("_+"), " ").trim()
        return n.ifEmpty { raw }
    }

    /** Mejor ejecutable dentro de [dir] (hasta 3 niveles): el que se parece a la carpeta y, si no, el más grande. */
    suspend fun bestExe(dir: File): File? = withContext(Dispatchers.IO) {
        val folder = norm(dir.name)
        val found = mutableListOf<File>()
        var seen = 0
        fun walk(d: File, depth: Int) {
            if (depth > 3 || seen > 3000) return
            d.listFiles()?.forEach { e ->
                seen++
                if (e.isFile && e.name.lowercase().endsWith(".exe")) {
                    if (!skip.containsMatchIn(e.name)) found += e
                } else if (e.isDirectory) {
                    val n = e.name.lowercase()
                    if (n == "_commonredist" || n == "redist" || n.startsWith(".")) return@forEach
                    walk(e, depth + 1)
                }
            }
        }
        runCatching { walk(dir, 0) }
        fun score(f: File): Long {
            val base = norm(f.nameWithoutExtension)
            val depth = f.absolutePath.split('\\', '/').size
            var s = 0L
            if (folder.isNotEmpty() && (base == folder || base.contains(folder) || folder.contains(base))) s += 1_000_000_000L
            return s + f.length() / 1024 - depth
        }
        found.maxByOrNull { score(it) }
    }

    suspend fun scanRoot(root: String): List<FoundGame> = withContext(Dispatchers.IO) {
        val out = mutableListOf<FoundGame>()
        File(root).listFiles { f -> f.isDirectory && !f.name.startsWith(".") && !f.name.startsWith("$") }?.forEach { d ->
            bestExe(d)?.let { out += FoundGame(cleanName(d.name), d.absolutePath, it.absolutePath) }
        }
        out
    }
}

/** Carpetas a escanear (mismas claves que la versión Flutter). */
object ScanSettings {
    private var dirsS by mutableStateOf(Prefs.strList("scan_dirs"))
    var dirs: List<String> get() = dirsS; set(v) { dirsS = v; Prefs.put("scan_dirs", v) }
    private var startS by mutableStateOf(Prefs.bool("scan_on_start", true))
    var onStart: Boolean get() = startS; set(v) { startS = v; Prefs.put("scan_on_start", v) }
}

private fun same(a: String?, b: String?) = !a.isNullOrBlank() && !b.isNullOrBlank() && a.equals(b, ignoreCase = true)

/** Crea juegos manuales con lo encontrado; ignora los que ya están. Devuelve cuántos añadió. */
fun Library.addFoundGames(found: List<FoundGame>): Int {
    var n = 0
    for (f in found) {
        val key = f.name.lowercase().replace(Regex("[^a-z0-9]+"), "")
        // Ya está si coincide la ruta, o el nombre dentro de los juegos manuales; si el nombre coincide con uno
        // de un launcher oficial, se une a él (se podrá elegir desde dónde abrirlo).
        val have = games.any { g ->
            same(g.exePath, f.exe) || same(g.installDir, f.dir) ||
                LaunchAlts.of(g.id).any { o -> same(o.exePath, f.exe) || same(o.installDir, f.dir) } ||
                (g.source == GameSource.manual && g.name.lowercase().replace(Regex("[^a-z0-9]+"), "") == key)
        }
        if (have) continue
        if (addOrAttach(Game(id = "manual-" + UUID.randomUUID(), name = f.name, source = GameSource.manual, exePath = f.exe, launchArgs = f.args, installDir = f.dir)) != 0) n++
    }
    return n
}

suspend fun Library.scanFolders(roots: List<String> = ScanSettings.dirs): Int {
    val all = roots.flatMap { FolderScanner.scanRoot(it) }
    return withContext(Dispatchers.Main) { addFoundGames(all) }
}

/** Selector de carpeta del sistema (diálogo nativo de Windows). */
fun pickFolder(title: String): String? = nativePickFolder(title)

@Composable
fun ScanFoldersSettings(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    SettingsLabel("Carpetas de juegos")
    ScanSettings.dirs.forEach { dir ->
        SettingsTile(dir, "Cada subcarpeta se trata como un juego", trailing = {
            IconButton(onClick = { ScanSettings.dirs = ScanSettings.dirs - dir }) { Icon(Icons.Rounded.Close, "Quitar carpeta") }
        })
    }
    SettingsTile(
        "Añadir carpeta",
        if (ScanSettings.dirs.isEmpty()) "Elige, por ejemplo, D:\\Juegos para detectar los juegos instalados ahí" else null,
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    pickFolder("Carpeta con tus juegos")?.let { d -> if (d !in ScanSettings.dirs) ScanSettings.dirs = ScanSettings.dirs + d }
                }) { Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Elegir") }
                Button(enabled = ScanSettings.dirs.isNotEmpty() && !busy, onClick = {
                    busy = true; msg = "Escaneando…"
                    scope.launch {
                        val n = runCatching { lib.scanFolders() }.getOrElse { -1 }
                        msg = when { n < 0 -> "Error al escanear."; n == 0 -> "No se encontraron juegos nuevos."; else -> "Se añadieron $n juegos." }
                        busy = false
                    }
                }) { Icon(Icons.Rounded.Radar, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Escaneando…" else "Escanear ahora") }
            }
        },
        below = { msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } },
    )
    SwitchTile("Escanear al abrir", "Busca juegos nuevos en estas carpetas cada vez que inicias la app", ScanSettings.onStart) { ScanSettings.onStart = it }
}
