import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Importadores extra (Windows): Ubisoft Connect y EA App, leyendo las rutas de instalación del registro. */
object StoreImporters {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun regValues(key: String, value: String): List<String> = runCatching {
        val p = ProcessBuilder("reg", "query", key, "/s", "/v", value).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader(Charsets.UTF_8).readText(); p.waitFor()
        Regex("^\\s*" + Regex.escape(value) + "\\s+REG_SZ\\s+(.+?)\\s*$", RegexOption.MULTILINE).findAll(out).map { it.groupValues[1] }.toList()
    }.getOrDefault(emptyList())

    private fun dirs(keys: List<Pair<String, String>>): List<File> =
        keys.flatMap { (k, v) -> regValues(k, v) }.map { File(it.replace('/', '\\')) }.filter { it.isDirectory }.distinctBy { it.absolutePath.lowercase() }

    fun ubisoft() = dirs(listOf("HKLM\\SOFTWARE\\WOW6432Node\\Ubisoft\\Launcher\\Installs" to "InstallDir"))
    fun ea() = dirs(listOf("HKLM\\SOFTWARE\\WOW6432Node\\EA Games" to "Install Dir", "HKLM\\SOFTWARE\\EA Games" to "Install Dir"))

    /** Rutas (en minúsculas) de los ejecutables que ya se detectaron para una tienda: así sabemos cuáles son suyos. */
    fun known(which: String): Set<String> = Prefs.str("store_exes_$which", "").split('|').filter { it.isNotBlank() }.toSet()

    /** Busca los juegos instalados (de una tienda o de ambas) y añade los nuevos. Devuelve el mensaje con el resultado. */
    suspend fun import(lib: Library, which: String = "all"): String {
        if (!System.getProperty("os.name").lowercase().contains("win")) return "Este importador solo funciona en Windows."
        val (ub, e, pairs) = withContext(Dispatchers.IO) {
            val u = if (which == "all" || which == "ubisoft") ubisoft() else emptyList()
            val a = if (which == "all" || which == "ea") ea() else emptyList()
            Triple(u, a, (u.map { "ubisoft" to it } + a.map { "ea" to it }).mapNotNull { (st, d) -> FolderScanner.bestExe(d)?.let { Triple(st, d, it) } })
        }
        for (st in listOf("ubisoft", "ea")) {
            val mine = pairs.filter { it.first == st }.map { it.third.absolutePath.lowercase() }
            if (mine.isNotEmpty()) Prefs.put("store_exes_$st", (known(st) + mine).joinToString("|"))
        }
        val known = lib.games.mapNotNull { it.exePath?.lowercase() }.toSet()
        val fresh = pairs.filter { it.third.absolutePath.lowercase() !in known }.map { (_, d, x) -> FoundGame(FolderScanner.cleanName(d.name), d.absolutePath, x.absolutePath) }
        val n = if (fresh.isEmpty()) 0 else withContext(Dispatchers.Main) { lib.addFoundGames(fresh) }
        return when {
            ub.isEmpty() && e.isEmpty() -> when (which) { "ubisoft" -> "No se encontraron juegos de Ubisoft Connect."; "ea" -> "No se encontraron juegos de EA App."; else -> "No se encontró Ubisoft Connect ni EA App con juegos instalados." }
            which == "ubisoft" -> "Ubisoft: ${ub.size} encontrados. Se añadieron $n juegos nuevos."
            which == "ea" -> "EA: ${e.size} encontrados. Se añadieron $n juegos nuevos."
            else -> "Ubisoft: ${ub.size} · EA: ${e.size} encontrados. Se añadieron $n juegos nuevos."
        }
    }

    fun importAsync(lib: Library, which: String = "all") {
        lib.message = "Buscando juegos…"
        scope.launch { val m = import(lib, which); withContext(Dispatchers.Main) { lib.message = m } }
    }
}
