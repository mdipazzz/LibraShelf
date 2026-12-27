import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object LinkAddUi { var open by mutableStateOf(false) }

/**
 * Juegos web (Newgrounds, itch.io, cualquier página): no tienen ejecutable, así que se abren en una ventana de aplicación de
 * un navegador Chromium con un perfil propio por juego. Ese perfil guarda cookies, sesión y partidas (localStorage/IndexedDB),
 * y al ser un proceso aparte LibraShelf cuenta el tiempo de juego como con cualquier otro juego.
 * Si no hay navegador Chromium, se abre con el navegador predeterminado del sistema.
 */
object WebGames {
    class Info(val title: String, val image: String?, val site: String?)
    data class Browser(val name: String, val exe: String)

    private val http by lazy {
        java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
            .connectTimeout(java.time.Duration.ofSeconds(15)).build()
    }

    private fun candidates(): List<Browser> {
        val pf = System.getenv("ProgramFiles") ?: "C:\\Program Files"
        val pf86 = System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)"
        val local = System.getenv("LOCALAPPDATA") ?: ""
        val appData = System.getenv("APPDATA") ?: ""
        return listOf(
            Browser("Chrome", "$pf\\Google\\Chrome\\Application\\chrome.exe"),
            Browser("Chrome", "$pf86\\Google\\Chrome\\Application\\chrome.exe"),
            Browser("Chrome", "$local\\Google\\Chrome\\Application\\chrome.exe"),
            Browser("Edge", "$pf86\\Microsoft\\Edge\\Application\\msedge.exe"),
            Browser("Edge", "$pf\\Microsoft\\Edge\\Application\\msedge.exe"),
            Browser("Brave", "$pf\\BraveSoftware\\Brave-Browser\\Application\\brave.exe"),
            Browser("Brave", "$local\\BraveSoftware\\Brave-Browser\\Application\\brave.exe"),
            Browser("Vivaldi", "$local\\Vivaldi\\Application\\vivaldi.exe"),
            Browser("Vivaldi", "$pf\\Vivaldi\\Application\\vivaldi.exe"),
            Browser("Opera GX", "$local\\Programs\\Opera GX\\opera.exe"),
            Browser("Opera", "$local\\Programs\\Opera\\opera.exe"),
            Browser("Opera", "$pf\\Opera\\opera.exe"),
            Browser("Chromium", "$local\\Chromium\\Application\\chrome.exe"),
            Browser("Chromium", "$pf\\Chromium\\Application\\chrome.exe"),
            // Linux/mac common names (best effort)
            Browser("Chrome", "/usr/bin/google-chrome-stable"),
            Browser("Chrome", "/usr/bin/google-chrome"),
            Browser("Chromium", "/usr/bin/chromium-browser"),
            Browser("Chromium", "/usr/bin/chromium"),
            Browser("Brave", "/usr/bin/brave-browser"),
            Browser("Edge", "/usr/bin/microsoft-edge"),
        )
    }

    fun browser(): Browser? = candidates().firstOrNull { File(it.exe).isFile }

    fun browserName(exe: String): String = candidates().firstOrNull { it.exe.equals(exe, true) }?.name
        ?: File(exe).nameWithoutExtension.ifBlank { "Browser" }

    fun profileDir(id: String) = File(AppPaths.dataDir, "webgames/" + id.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    fun normalize(raw: String): String? {
        var t = raw.trim().trim('\'', '"', '<', '>', ' ')
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        // common paste: "nombre - https://..." or just the url inside text
        val urlMatch = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE).find(t)
        if (urlMatch != null && !Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t = urlMatch.value
        val u = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
        val clean = u.trimEnd('.', ',', ';', ')')
        return clean.takeIf { (it.startsWith("http://", true) || it.startsWith("https://", true)) && it.substringAfter("://").contains('.') }
    }

    private fun get(url: String): String? = runCatching {
        val r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(20))
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36 LibraShelf")
            .header("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
            .GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() in 200..299) r.body() else null
    }.getOrNull()

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").trim()

    private fun meta(html: String, prop: String): String? {
        val tag = Regex("<meta[^>]+(?:property|name)=[\"']$prop[\"'][^>]*>", RegexOption.IGNORE_CASE).find(html)?.value
            ?: Regex("<meta[^>]+content=[\"'][^\"']+[\"'][^>]+(?:property|name)=[\"']$prop[\"'][^>]*>", RegexOption.IGNORE_CASE).find(html)?.value
            ?: return null
        return Regex("content=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.let(::unescape)?.takeIf { it.isNotBlank() }
    }

    fun fetchInfo(url: String): Info? {
        val html = get(url) ?: return null
        val raw = meta(html, "og:title")
            ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.groupValues?.get(1)?.let(::unescape)
            ?: ""
        val site = meta(html, "og:site_name") ?: runCatching { java.net.URI(url).host.removePrefix("www.") }.getOrNull()
        val title = raw
            .replace(Regex("\\s*[-|·—]\\s*(Newgrounds\\.com|itch\\.io|Newgrounds)\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+on itch\\.io\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+by\\s+[^|·—]+$", RegexOption.IGNORE_CASE), "") // keep clean for itch pages with "Game by Author"
            .trim()
        val img = meta(html, "og:image")?.let { runCatching { java.net.URI(url).resolve(it).toString() }.getOrNull() }
        val fallback = runCatching { java.net.URI(url).host.removePrefix("www.") }.getOrDefault(url)
        return Info(title.ifBlank { fallback }, img, site)
    }

    private fun downloadCover(url: String, gameId: String): String? = runCatching {
        val r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(40))
            .header("User-Agent", "Mozilla/5.0 LibraShelf").GET().build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray())
        if (r.statusCode() !in 200..299 || r.body().isEmpty()) return null
        val type = r.headers().firstValue("content-type").orElse("").lowercase()
        val ext = when { "png" in type -> "png"; "webp" in type -> "webp"; "gif" in type -> "gif"; "jpeg" in type || "jpg" in type -> "jpg"; else -> "jpg" }
        val f = File(AppPaths.dataDir, "meta/${gameId.replace(Regex("[^A-Za-z0-9_-]"), "_")}/cover_${System.currentTimeMillis()}.$ext")
        f.parentFile.mkdirs(); f.writeBytes(r.body()); f.absolutePath
    }.getOrNull()

    /** Crea el juego y lo añade a la biblioteca. Devuelve un error legible o null. */
    fun add(lib: Library, url: String, name: String, info: Info?): String? {
        val b = browser()
        val id = UUID.randomUUID().toString()
        val ngId = Regex("newgrounds\\.com/portal/view/(\\d+)", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)
        val cover = info?.image?.let { downloadCover(it, id) }
        val exe: String
        val args: String
        val installDir: String
        if (b != null) {
            val profile = profileDir(id).also { it.mkdirs() }
            exe = b.exe
            args = "--app=$url \"--user-data-dir=${profile.absolutePath}\" --no-first-run --no-default-browser-check"
            installDir = profile.absolutePath
        } else {
            // Fallback: navegador predeterminado del sistema (sin perfil separado ni app mode).
            val win = System.getProperty("os.name").lowercase().contains("win")
            exe = if (win) {
                listOf("C:\\Windows\\explorer.exe", System.getenv("WINDIR")?.let { "$it\\explorer.exe" })
                    .filterNotNull().firstOrNull { File(it).isFile } ?: "explorer.exe"
            } else {
                listOf("/usr/bin/xdg-open", "/usr/bin/open").firstOrNull { File(it).isFile } ?: "xdg-open"
            }
            args = "\"$url\""
            installDir = ""
        }
        val game = Game(
            id = id, name = name.ifBlank { info?.title ?: url }, source = GameSource.manual, exePath = exe,
            launchArgs = args, installDir = installDir, installed = true, tags = listOf("Web"),
            coverPath = cover, heroPath = cover, newgroundsAppId = ngId ?: "",
        )
        lib.add(game)
        GameLinks.add(id, listOf("Página del juego" to url)); GameLinks.save()
        return null
    }
}

@Composable
fun LinkGameDialog(lib: Library, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var nameEdited by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<WebGames.Info?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val norm = WebGames.normalize(url)
    val browser = remember { runCatching { WebGames.browser() }.getOrNull() }

    LaunchedEffect(Unit) {
        runCatching { clip.getText()?.text?.let { WebGames.normalize(it) } }?.getOrNull()?.let { url = it }
    }

    LaunchedEffect(norm) {
        info = null
        if (norm == null) { status = if (url.isBlank()) "" else "El enlace no parece válido."; return@LaunchedEffect }
        status = "Buscando datos del juego…"
        delay(500)
        val r = withContext(Dispatchers.IO) { WebGames.fetchInfo(norm) }
        info = r
        status = when {
            r == null -> "No pude leer la página, pero puedes añadirla igualmente."
            r.image != null -> "Detectado: ${r.title} (con portada)"
            else -> "Detectado: ${r.title}"
        }
        if (r != null && !nameEdited) name = r.title
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        icon = { Icon(Icons.Rounded.Link, null) },
        title = { Text("Añadir juego por enlace") },
        text = {
            Column(Modifier.widthIn(min = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Para juegos web sin ejecutable (Newgrounds, itch.io…). Se abren en su propia ventana con un perfil aparte que guarda tu sesión y tus partidas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    url, { url = it; error = null }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Enlace del juego") },
                    placeholder = { Text("https://www.newgrounds.com/portal/view/…") },
                    isError = url.isNotBlank() && norm == null,
                    leadingIcon = { Icon(Icons.Rounded.Language, null) },
                    trailingIcon = {
                        IconButton(onClick = { clip.getText()?.text?.let { url = it.trim(); error = null } }) {
                            Icon(Icons.Rounded.ContentPaste, "Pegar")
                        }
                    },
                )
                OutlinedTextField(name, { name = it; nameEdited = true }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nombre") })

                if (info?.image != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GameImage(
                            src = info?.image,
                            name = name.ifBlank { info?.title ?: "" },
                            maxDim = 256,
                            modifier = Modifier.size(96.dp, 54.dp),
                            shape = RoundedCornerShape(8.dp),
                        )
                        Text(
                            info?.site ?: norm?.let { runCatching { java.net.URI(it).host.removePrefix("www.") }.getOrNull() }.orEmpty(),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Perfil y partidas", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Este juego web usa un perfil separado del navegador. Ahí se guardan tu sesión, cookies y partidas/localStorage.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Se guarda automáticamente al jugar.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                val browserNote = if (browser != null) "Se abrirá con ${browser.name}."
                else "Se usará tu navegador predeterminado (sin perfil separado)."
                Text(browserNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = norm != null && !busy, onClick = {
                val u = norm ?: return@Button
                busy = true; error = null
                scope.launch {
                    val err = withContext(Dispatchers.IO) { runCatching { WebGames.add(lib, u, name.trim(), info) }.getOrElse { it.message ?: "No se pudo añadir el juego." } }
                    busy = false
                    if (err == null) {
                        lib.message = "Juego añadido. Abre una vez y inicia sesión si quieres guardar tu progreso."
                        onClose()
                    } else error = err
                }
            }) { Text("Añadir") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancelar") } },
    )
}
