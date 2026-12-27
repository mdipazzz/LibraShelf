import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
 * Chrome/Edge/Brave con un perfil propio por juego. Ese perfil guarda cookies, sesión y partidas (localStorage/IndexedDB),
 * y al ser un proceso aparte LibraShelf cuenta el tiempo de juego como con cualquier otro juego.
 */
object WebGames {
    class Info(val title: String, val image: String?)

    private val http by lazy {
        java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
            .connectTimeout(java.time.Duration.ofSeconds(15)).build()
    }

    fun browser(): String? {
        val pf = System.getenv("ProgramFiles") ?: "C:\\Program Files"
        val pf86 = System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)"
        val local = System.getenv("LOCALAPPDATA") ?: ""
        return listOf(
            "$pf\\Google\\Chrome\\Application\\chrome.exe", "$pf86\\Google\\Chrome\\Application\\chrome.exe", "$local\\Google\\Chrome\\Application\\chrome.exe",
            "$pf86\\Microsoft\\Edge\\Application\\msedge.exe", "$pf\\Microsoft\\Edge\\Application\\msedge.exe",
            "$pf\\BraveSoftware\\Brave-Browser\\Application\\brave.exe", "$local\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
        ).firstOrNull { File(it).isFile }
    }

    fun profileDir(id: String) = File(AppPaths.dataDir, "webgames/" + id.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    fun normalize(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty() || t.any { it.isWhitespace() }) return null
        val u = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(t)) t else "https://$t"
        return u.takeIf { (it.startsWith("http://", true) || it.startsWith("https://", true)) && it.substringAfter("://").contains('.') }
    }

    private fun get(url: String): String? = runCatching {
        val r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(20))
            .header("User-Agent", "Mozilla/5.0 LibraShelf").GET().build(), java.net.http.HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() in 200..299) r.body() else null
    }.getOrNull()

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").trim()

    private fun meta(html: String, prop: String): String? {
        val tag = Regex("<meta[^>]+(?:property|name)=[\"']$prop[\"'][^>]*>", RegexOption.IGNORE_CASE).find(html)?.value ?: return null
        return Regex("content=[\"']([^\"']*)[\"']", RegexOption.IGNORE_CASE).find(tag)?.groupValues?.get(1)?.let(::unescape)?.takeIf { it.isNotBlank() }
    }

    fun fetchInfo(url: String): Info? {
        val html = get(url) ?: return null
        val raw = meta(html, "og:title") ?: Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.groupValues?.get(1)?.let(::unescape) ?: ""
        val title = raw.replace(Regex("\\s*[-|·—]\\s*(Newgrounds\\.com|itch\\.io|Newgrounds)\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+on itch\\.io\\s*$", RegexOption.IGNORE_CASE), "").trim()
        val img = meta(html, "og:image")?.let { runCatching { java.net.URI(url).resolve(it).toString() }.getOrNull() }
        return Info(title.ifBlank { java.net.URI(url).host.removePrefix("www.") }, img)
    }

    private fun downloadCover(url: String, gameId: String): String? = runCatching {
        val r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(40))
            .header("User-Agent", "Mozilla/5.0 LibraShelf").GET().build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray())
        if (r.statusCode() !in 200..299 || r.body().isEmpty()) return null
        val type = r.headers().firstValue("content-type").orElse("").lowercase()
        val ext = when { "png" in type -> "png"; "webp" in type -> "webp"; "gif" in type -> "gif"; else -> "jpg" }
        val f = File(AppPaths.dataDir, "meta/${gameId.replace(Regex("[^A-Za-z0-9_-]"), "_")}/cover_${System.currentTimeMillis()}.$ext")
        f.parentFile.mkdirs(); f.writeBytes(r.body()); f.absolutePath
    }.getOrNull()

    /** Crea el juego y lo añade a la biblioteca. Devuelve un error legible o null. */
    fun add(lib: Library, url: String, name: String, info: Info?): String? {
        val exe = browser() ?: return "No encontré Chrome, Edge ni Brave para abrir el juego."
        val id = UUID.randomUUID().toString()
        val profile = profileDir(id).also { it.mkdirs() }
        val ngId = Regex("newgrounds\\.com/portal/view/(\\d+)", RegexOption.IGNORE_CASE).find(url)?.let { url }
        val cover = info?.image?.let { downloadCover(it, id) }
        val game = Game(
            id = id, name = name.ifBlank { info?.title ?: url }, source = GameSource.manual, exePath = exe,
            launchArgs = "--app=$url \"--user-data-dir=${profile.absolutePath}\" --no-first-run --no-default-browser-check",
            installDir = profile.absolutePath, installed = true, tags = listOf("Web"),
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

    LaunchedEffect(norm) {
        info = null
        if (norm == null) { status = ""; return@LaunchedEffect }
        status = "Buscando datos del juego…"
        delay(600)
        val r = withContext(Dispatchers.IO) { WebGames.fetchInfo(norm) }
        info = r
        status = if (r == null) "No pude leer la página, pero puedes añadirla igualmente." else "Detectado: ${r.title}" + if (r.image != null) " (con portada)" else ""
        if (r != null && !nameEdited) name = r.title
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Añadir juego por enlace") },
        text = {
            Column(Modifier.widthIn(min = 440.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Para juegos web sin ejecutable (Newgrounds, itch.io…). Se abren en su propia ventana con un perfil aparte que guarda tu sesión y tus partidas.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    url, { url = it; error = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Enlace del juego") },
                    placeholder = { Text("https://www.newgrounds.com/portal/view/…") },
                    trailingIcon = { IconButton(onClick = { clip.getText()?.text?.let { url = it.trim(); error = null } }) { Icon(Icons.Rounded.ContentPaste, "Pegar") } },
                )
                OutlinedTextField(name, { name = it; nameEdited = true }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nombre") })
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
                    if (err == null) { lib.message = "Juego añadido. Abre una vez y inicia sesión si quieres guardar tu progreso."; onClose() } else error = err
                }
            }) { Text("Añadir") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Cancelar") } },
    )
}
