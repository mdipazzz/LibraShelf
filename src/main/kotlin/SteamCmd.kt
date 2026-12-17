import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Descarga elementos del Steam Workshop con SteamCMD (sin abrir el cliente de Steam).
 * Si SteamCMD no está instalado, lo baja solo desde Valve. El resultado se empaqueta en un .zip para usar el instalador de mods de siempre.
 */
object SteamCmd {
    private const val INSTALLER = "https://steamcdn-a.akamaihd.net/client/installer/steamcmd.zip"
    private val home get() = File(AppPaths.dataDir, "steamcmd")

    /** Ruta de steamcmd.exe: la elegida por el usuario o la que instala la propia aplicación. */
    fun exe(): File? =
        listOfNotNull(Prefs.str("steamcmd_path").ifBlank { null }?.let { File(it) }, File(home, "steamcmd.exe")).firstOrNull { it.isFile }

    /** Cuenta de Steam para elementos que no se dejan bajar de forma anónima ("" = anónimo). Debe haber iniciado sesión antes en SteamCMD. */
    fun user(): String = Prefs.str("steamcmd_user")

    private fun install(): File {
        home.mkdirs()
        val req = HttpRequest.newBuilder(URI.create(INSTALLER)).header("User-Agent", Http.UA).timeout(Duration.ofMinutes(5)).GET().build()
        val r = Http.client.send(req, HttpResponse.BodyHandlers.ofInputStream())
        if (r.statusCode() !in 200..299) throw IOException("No se pudo descargar SteamCMD (respuesta ${r.statusCode()}).")
        val root = home.canonicalFile
        ZipInputStream(r.body().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val out = File(home, e.name).canonicalFile
                if (e.isDirectory || !out.path.startsWith(root.path + File.separator)) continue
                out.parentFile.mkdirs()
                out.outputStream().use { zin.copyTo(it) }
            }
        }
        return File(home, "steamcmd.exe").takeIf { it.isFile } ?: throw IOException("SteamCMD no se instaló bien.")
    }

    private val progress = Regex("""progress:\s*([\d.]+)\s*\((\d+)\s*/\s*(\d+)\)""")

    /** Descarga el elemento de [d] y deja el resultado comprimido en [out]. Lanza IOException con un mensaje claro si falla. */
    fun fetch(d: ModDl, out: File) {
        val (appId, itemId) = d.ws ?: throw IOException("Elemento de Workshop no válido.")
        val exe = exe() ?: install()
        val content = File(AppPaths.dataDir, "steamcmd_content")
        val item = File(content, "steamapps/workshop/content/$appId/$itemId")
        item.deleteRecursively()
        val login = user().ifBlank { "anonymous" }
        val pb = ProcessBuilder(
            exe.absolutePath, "+force_install_dir", content.absolutePath, "+login", login,
            "+workshop_download_item", "$appId", "$itemId", "+quit",
        ).directory(exe.parentFile).redirectErrorStream(true)
        val p = pb.start()
        d.proc = p
        val log = StringBuilder()
        try {
            // SteamCMD escribe el progreso con retornos de carro; se lee carácter a carácter.
            val line = StringBuilder()
            p.inputStream.bufferedReader().use { rd ->
                while (true) {
                    val c = rd.read()
                    if (c < 0) break
                    if (c == '\r'.code || c == '\n'.code) {
                        val s = line.toString(); line.clear()
                        if (s.isNotBlank()) { log.appendLine(s); if (log.length > 4000) log.delete(0, log.length - 4000) }
                        progress.find(s)?.let { m ->
                            d.total = m.groupValues[3].toLong().coerceAtLeast(1)
                            d.downloaded = m.groupValues[2].toLong()
                        }
                    } else line.append(c.toChar())
                }
            }
            p.waitFor()
        } finally {
            if (p.isAlive) p.destroyForcibly()
            d.proc = null
        }
        if (!item.isDirectory || item.walkTopDown().none { it.isFile }) {
            val why = log.lines().lastOrNull { it.contains("ERROR", true) || it.contains("fail", true) }?.trim()
                ?: log.lines().lastOrNull { it.isNotBlank() }?.trim() ?: "sin respuesta"
            throw IOException(
                "SteamCMD no pudo bajarlo: $why" +
                    if (login == "anonymous") "\nSi el juego exige cuenta, define tu usuario de Steam en la preferencia steamcmd_user (después de iniciar sesión una vez en SteamCMD)." else "",
            )
        }
        out.parentFile.mkdirs()
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            item.walkTopDown().filter { it.isFile }.forEach { f ->
                zip.putNextEntry(ZipEntry(f.relativeTo(item).path.replace('\\', '/')))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        d.downloaded = d.total.coerceAtLeast(out.length())
        item.deleteRecursively()
    }
}
