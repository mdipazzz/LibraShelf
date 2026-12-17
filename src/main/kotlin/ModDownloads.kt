import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Una descarga de mod: estado observable para que la pantalla Descargas se actualice sola. */
class ModDl(val modName: String, val game: String, val gameId: Long, val file: String, val url: String, val dir: File, val pageUrl: String, size: Long, val exe: Boolean = false, val thumb: String? = null, val ws: Pair<Long, Long>? = null) {
    var state by mutableStateOf("queued")      // queued | downloading | done | failed | cancelled
    var downloaded by mutableLongStateOf(0L)
    var total by mutableLongStateOf(size)
    var speed by mutableDoubleStateOf(0.0)
    var error by mutableStateOf<String?>(null)
    var installed by mutableStateOf(false)
    var installing by mutableStateOf(false)
    var job: Job? = null
    @Volatile var proc: Process? = null
    val key get() = "$pageUrl|$file"
    val target get() = File(dir, file)
}

object ModDownloads {
    val list = mutableStateListOf<ModDl>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)

    val active get() = list.count { it.state == "downloading" || it.state == "queued" }

    fun baseDir() = File(System.getProperty("user.home"), "Downloads/LibraShelf Mods")

    fun start(mod: GbMod, game: String, gameId: Long, f: GbFile) {
        val dir = File(baseDir(), game.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        val d = ModDl(mod.name, game, gameId, f.name, f.url, dir, mod.url, f.size, ModInstaller.isExe(mod.category), mod.thumb)
        d.installed = ModInstaller.isInstalled(d)
        list.add(0, d)
        run(d)
    }

    /** Descarga un elemento del Steam Workshop con SteamCMD; queda en Descargas como un mod más. */
    fun startWorkshop(w: WsItem, appName: String, appId: Long) {
        val dir = File(baseDir(), appName.ifBlank { "Steam $appId" }.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
        val d = ModDl(w.title, appName.ifBlank { "Steam $appId" }, appId, "workshop_${w.id}.zip", "", dir, "https://steamcommunity.com/sharedfiles/filedetails/?id=${w.id}", w.size, false, w.thumb, appId to w.id)
        d.installed = ModInstaller.isInstalled(d)
        list.add(0, d)
        run(d)
    }

    fun retry(d: ModDl) = run(d)
    fun remove(d: ModDl) { cancel(d); list.remove(d) }
    fun clearFinished() { list.removeAll { it.state == "done" || it.state == "failed" || it.state == "cancelled" } }

    fun cancel(d: ModDl) {
        if (d.state == "downloading" || d.state == "queued") { d.job?.cancel(); d.proc?.destroyForcibly(); d.state = "cancelled"; d.speed = 0.0 }
    }

    private fun run(d: ModDl) {
        d.error = null; d.downloaded = 0; d.state = "queued"
        d.job = scope.launch {
            gate.withPermit {
                d.state = "downloading"
                val part = File(d.dir, d.file + ".part")
                try {
                    d.dir.mkdirs()
                    if (d.ws != null) SteamCmd.fetch(d, part) else {
                        val req = HttpRequest.newBuilder(URI.create(d.url)).header("User-Agent", Http.UA).timeout(Duration.ofMinutes(30)).GET().build()
                        val r = Http.client.send(req, HttpResponse.BodyHandlers.ofInputStream())
                        if (r.statusCode() !in 200..299) throw IOException("Respuesta ${r.statusCode()} de GameBanana")
                        r.headers().firstValueAsLong("content-length").let { if (it.isPresent && it.asLong > 0) d.total = it.asLong }
                        r.body().use { input ->
                            part.outputStream().use { out ->
                                val buf = ByteArray(65536)
                                var lastT = System.nanoTime(); var lastB = 0L
                                while (true) {
                                    ensureActive()
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    d.downloaded += n
                                    val now = System.nanoTime()
                                    if (now - lastT > 500_000_000L) {
                                        d.speed = (d.downloaded - lastB) * 1e9 / (now - lastT)
                                        lastT = now; lastB = d.downloaded
                                    }
                                }
                            }
                        }
                    }
                    d.target.delete()
                    if (!part.renameTo(d.target)) throw IOException("No se pudo guardar el archivo")
                    d.state = "done"; d.speed = 0.0
                    if (Prefs.bool("mods_autoinstall") && ModInstaller.ready(d)) ModInstaller.install(d)
                } catch (e: CancellationException) {
                    part.delete(); d.state = "cancelled"; d.speed = 0.0; throw e
                } catch (e: Exception) {
                    part.delete(); d.state = "failed"; d.speed = 0.0; d.error = e.message
                }
            }
        }
    }
}

/** Instala mods descomprimiéndolos en la carpeta de mods del juego y recuerda qué archivos puso, para poder desinstalarlos. */
object ModInstaller {
    private val store get() = File(AppPaths.dataDir, "mods_installed.json")
    private val lock = Any()

    /** Los mods de categoría "Executables" son juegos completos: van a una carpeta propia, no a la de mods de un juego. */
    fun isExe(category: String) = category.lowercase().let { it.contains("executable") || it.contains("ejecutable") || it.contains("standalone") }
    fun exeBase(): String? = Prefs.str("mods_exe_dir").ifBlank { null }
    fun setExeBase(path: String) = Prefs.put("mods_exe_dir", path)
    fun destFor(d: ModDl): File? =
        if (d.exe) exeBase()?.let { File(it, d.modName.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "Mod" }) }
        else folderFor(d.gameId)?.let { File(it) }
    fun ready(d: ModDl) = destFor(d) != null

    fun folderFor(gbGameId: Long): String? = Prefs.str("mods_dir_$gbGameId").ifBlank { null }
    fun setFolder(gbGameId: Long, path: String) = Prefs.put("mods_dir_$gbGameId", path)

    private fun read(): JSONObject = runCatching { JSONObject(store.readText()) }.getOrDefault(JSONObject())
    fun isInstalled(d: ModDl) = synchronized(lock) { read().has(d.key) }

    private fun listFiles(dir: File): Set<String> =
        dir.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).path }.toSet()

    /** Instala [d]. Devuelve null si salió bien, o el mensaje de error. */
    fun install(d: ModDl): String? {
        val dest = destFor(d) ?: return if (d.exe) "Elige primero la carpeta para ejecutables." else "Elige primero la carpeta de mods del juego."
        if (!d.target.exists()) return "El archivo descargado ya no existe."
        d.installing = true
        return try {
            dest.mkdirs()
            val written = mutableListOf<String>()
            // Copia de seguridad: lo que ya había en la carpeta y este mod va a sobrescribir se guarda aparte para devolverlo al desinstalar.
            val prev = synchronized(lock) { read().optJSONObject(d.key) }
            val prevFiles = prev?.optJSONArray("files")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
            val bdir = File(AppPaths.dataDir, "mod_backups/" + Integer.toHexString(d.key.hashCode()))
            val backed = mutableListOf<String>()
            prev?.optJSONArray("backups")?.let { a -> for (i in 0 until a.length()) backed += a.getString(i) }
            fun saveOriginal(out: File, root: File) {
                val rel = out.relativeTo(root).path
                if (out.isFile && rel !in prevFiles && rel !in backed) {
                    val b = File(bdir, rel); b.parentFile.mkdirs(); out.copyTo(b, overwrite = true); backed += rel
                }
            }
            val name = d.file.lowercase()
            if (name.endsWith(".zip")) {
                val root = dest.canonicalFile
                java.util.zip.ZipInputStream(d.target.inputStream().buffered()).use { zin ->
                    while (true) {
                        val e = zin.nextEntry ?: break
                        val out = File(dest, e.name).canonicalFile
                        if (!out.path.startsWith(root.path + File.separator)) continue   // evita rutas fuera de la carpeta
                        if (e.isDirectory) { out.mkdirs(); continue }
                        out.parentFile.mkdirs()
                        saveOriginal(out, root)
                        out.outputStream().use { zin.copyTo(it) }
                        written += out.relativeTo(root).path
                    }
                }
            } else if (name.endsWith(".7z") || name.endsWith(".rar") || name.endsWith(".tar") || name.endsWith(".gz")) {
                // tar.exe de Windows 10/11 (libarchive) abre 7z y rar.
                // Se extrae a una carpeta temporal y se copia con la misma copia de seguridad que los zip.
                val tmp = File(AppPaths.dataDir, "mod_tmp_" + System.nanoTime()).also { it.mkdirs() }
                try {
                    val p = ProcessBuilder("tar", "-xf", d.target.absolutePath, "-C", tmp.absolutePath).redirectErrorStream(true).start()
                    val out = p.inputStream.bufferedReader().readText()
                    if (p.waitFor() != 0) return "No se pudo descomprimir ${d.file}: ${out.lines().firstOrNull { it.isNotBlank() } ?: "formato no soportado"}. Extráelo a mano."
                    val root = dest.canonicalFile
                    tmp.walkTopDown().filter { it.isFile }.forEach { f ->
                        val rel = f.relativeTo(tmp).path
                        val out2 = File(dest, rel).canonicalFile
                        if (!out2.path.startsWith(root.path + File.separator)) return@forEach
                        out2.parentFile.mkdirs()
                        saveOriginal(out2, root)
                        f.copyTo(out2, overwrite = true)
                        written += rel
                    }
                } finally { tmp.deleteRecursively() }
            } else {
                File(dest, d.file).also { saveOriginal(it, dest.canonicalFile); d.target.copyTo(it, overwrite = true) }
                written += d.file
            }
            synchronized(lock) {
                val o = read()
                o.put(d.key, JSONObject().put("dest", dest.absolutePath).put("mod", d.modName).put("game", d.game).put("gameId", d.gameId)
                    .put("thumb", d.thumb ?: "").put("file", d.file).put("pageUrl", d.pageUrl).put("at", System.currentTimeMillis()).put("files", JSONArray(written)).put("backups", JSONArray(backed)).put("bdir", bdir.absolutePath))
                store.writeText(o.toString())
            }
            d.installed = true
            null
        } catch (e: Exception) {
            "No se pudo instalar: ${e.message}"
        } finally { d.installing = false }
    }

    fun uninstall(d: ModDl): String? { val r = uninstallKey(d.key); d.installed = false; return r }

    /** Un mod instalado, tal como queda registrado. */
    class Installed(val key: String, val mod: String, val game: String, val gameId: Long, val file: String, val pageUrl: String, val dest: String, val files: Int, val at: Long, val thumb: String? = null, val disabled: Boolean = false, val exes: List<String> = emptyList())

    /** Ejecutables (.exe) entre los archivos que puso el mod, sin desinstaladores ni utilidades. */
    private fun exesOf(a: JSONArray?): List<String> {
        if (a == null) return emptyList()
        val skip = Regex("(unins|uninstall|setup|crash|redist|vcredist|dxsetup|updater)", RegexOption.IGNORE_CASE)
        return (0 until a.length()).map { a.getString(it) }
            .filter { it.lowercase().endsWith(".exe") && !skip.containsMatchIn(it.substringAfterLast('/').substringAfterLast('\\')) }
            .sortedWith(compareBy({ it.count { c -> c == '/' || c == '\\' } }, { it.lowercase() })).take(8)
    }

    /** Si el registro no trae ningún .exe (p. ej. se extrajo a mano o es un instalador), busca en la propia carpeta del mod. */
    private fun scanExes(dest: String): List<String> {
        val root = File(dest)
        if (!root.isDirectory) return emptyList()
        val skip = Regex("(unins|uninstall|crash|redist|vcredist|dxsetup|updater)", RegexOption.IGNORE_CASE)
        val found = root.walkTopDown().maxDepth(5).filter { it.isFile && it.extension.equals("exe", true) }
            .map { it.relativeTo(root).path }.toList()
        return found.filter { !skip.containsMatchIn(it.substringAfterLast('/').substringAfterLast('\\')) }
            .sortedWith(compareBy({ it.count { c -> c == '/' || c == '\\' } }, { it.lowercase() })).take(8)
    }

    fun all(): List<Installed> = synchronized(lock) {
        val o = read()
        o.keys().asSequence().mapNotNull { k ->
            val e = o.optJSONObject(k) ?: return@mapNotNull null
            Installed(k, e.optString("mod"), e.optString("game").ifBlank { "Sin juego" }, e.optLong("gameId"), e.optString("file"),
                e.optString("pageUrl").ifBlank { k.substringBefore('|') }, e.optString("dest"), e.optJSONArray("files")?.length() ?: 0, e.optLong("at"), e.optString("thumb").ifBlank { null }, e.optBoolean("disabled"),
                if (e.optBoolean("disabled")) emptyList() else exesOf(e.optJSONArray("files")).ifEmpty { scanExes(e.optString("dest")) })
        }.sortedWith(compareBy({ it.game.lowercase() }, { -it.at })).toList()
    }

    private fun stash(key: String) = File(AppPaths.dataDir, "mod_disabled/" + Integer.toHexString(key.hashCode()))

    /** Desactiva (mueve los archivos del mod a un almacén y devuelve los originales) o reactiva un mod sin desinstalarlo. */
    fun setEnabled(key: String, enable: Boolean): String? {
        val entry = synchronized(lock) { read().optJSONObject(key) } ?: return "Mod no encontrado."
        if (entry.optBoolean("disabled") == !enable) return null
        val dest = File(entry.optString("dest"))
        val files = entry.optJSONArray("files") ?: JSONArray()
        val st = stash(key)
        val bdir = File(entry.optString("bdir"))
        val backed = mutableListOf<String>()
        entry.optJSONArray("backups")?.let { a -> for (i in 0 until a.length()) backed += a.getString(i) }
        try {
            if (!enable) {
                for (i in 0 until files.length()) {
                    val rel = files.getString(i); val f = File(dest, rel)
                    if (!f.isFile) continue
                    val t = File(st, rel); t.parentFile.mkdirs(); f.copyTo(t, overwrite = true); f.delete()
                    var p = f.parentFile
                    while (p != null && p != dest && p.isDirectory && p.list()?.isEmpty() == true) { p.delete(); p = p.parentFile }
                }
                for (rel in backed) { val b = File(bdir, rel); if (b.isFile) File(dest, rel).also { it.parentFile.mkdirs() }.let { b.copyTo(it, overwrite = true) } }
            } else {
                // Al reactivar, lo que haya ahora en esas rutas se guarda de nuevo como original.
                for (i in 0 until files.length()) {
                    val rel = files.getString(i); val s = File(st, rel)
                    if (!s.isFile) continue
                    val out = File(dest, rel); out.parentFile.mkdirs()
                    if (out.isFile && rel !in backed) { val b = File(bdir, rel); b.parentFile.mkdirs(); out.copyTo(b, overwrite = true); backed += rel }
                    s.copyTo(out, overwrite = true)
                }
                st.deleteRecursively()
            }
            synchronized(lock) {
                val o = read(); val e = o.optJSONObject(key) ?: return null
                e.put("disabled", !enable).put("backups", JSONArray(backed)); store.writeText(o.toString())
            }
            return null
        } catch (e: Exception) { return "No se pudo ${if (enable) "activar" else "desactivar"}: ${e.message}" }
    }

    fun uninstallKey(key: String): String? {
        val entry = synchronized(lock) { read().optJSONObject(key) } ?: return null
        val dest = File(entry.optString("dest"))
        val files = if (entry.optBoolean("disabled")) JSONArray() else (entry.optJSONArray("files") ?: JSONArray())
        runCatching { stash(key).deleteRecursively() }
        for (i in 0 until files.length()) {
            val f = File(dest, files.getString(i))
            f.delete()
            var p = f.parentFile
            while (p != null && p != dest && p.isDirectory && p.list()?.isEmpty() == true) { p.delete(); p = p.parentFile }
        }
        // Devuelve los archivos originales que el mod había sobrescrito.
        if (!entry.optBoolean("disabled")) entry.optJSONArray("backups")?.let { a ->
            val bdir = File(entry.optString("bdir"))
            for (i in 0 until a.length()) {
                val rel = a.getString(i)
                val b = File(bdir, rel)
                if (b.isFile) runCatching { File(dest, rel).also { it.parentFile.mkdirs() }.let { b.copyTo(it, overwrite = true) } }
            }
            runCatching { bdir.deleteRecursively() }
        } else runCatching { File(entry.optString("bdir")).deleteRecursively() }
        synchronized(lock) { val o = read(); o.remove(key); store.writeText(o.toString()) }
        ModDownloads.list.filter { it.key == key }.forEach { it.installed = false }
        return null
    }
}
