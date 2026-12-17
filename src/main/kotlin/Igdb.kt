import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Un resultado de IGDB ya aplanado. */
data class IgdbGame(
    val id: Int, val name: String, val summary: String = "", val releaseMs: Long? = null,
    val genres: List<String> = emptyList(), val themes: List<String> = emptyList(),
    val developers: List<String> = emptyList(), val publishers: List<String> = emptyList(),
    val coverId: String? = null, val artworkId: String? = null, val screenshotId: String? = null,
) {
    private val img = "https://images.igdb.com/igdb/image/upload"
    val coverThumb get() = coverId?.let { "$img/t_cover_big/$it.jpg" }
    val coverUrl get() = coverId?.let { "$img/t_cover_big_2x/$it.jpg" }
    val heroUrl get() = (artworkId ?: screenshotId)?.let { "$img/t_1080p/$it.jpg" }
    val year get() = releaseMs?.let { java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).year }
}

/** Cliente de IGDB (Twitch): token con Client ID + Client Secret y búsqueda por nombre. */
object Igdb {
    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()
    private var token: String? = null
    private var tokenFor: String? = null
    private var expiry = 0L

    val clientId get() = Prefs.str("igdb_client_id").trim()
    val clientSecret get() = Prefs.str("igdb_client_secret").trim()
    val configured get() = clientId.isNotEmpty() && clientSecret.isNotEmpty()

    private fun auth(): String {
        val key = "$clientId:$clientSecret"
        token?.let { if (tokenFor == key && System.currentTimeMillis() < expiry) return it }
        val req = HttpRequest.newBuilder(URI("https://id.twitch.tv/oauth2/token?client_id=$clientId&client_secret=$clientSecret&grant_type=client_credentials"))
            .timeout(Duration.ofSeconds(25)).POST(HttpRequest.BodyPublishers.noBody()).build()
        val r = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() == 400 || r.statusCode() == 403) throw Exception("Client ID o Client Secret de IGDB inválidos (${r.statusCode()}).")
        if (r.statusCode() != 200) throw Exception("Twitch respondió ${r.statusCode()}.")
        val o = JSONObject(r.body())
        token = o.optString("access_token").ifEmpty { throw Exception("Twitch no devolvió un token.") }
        tokenFor = key
        expiry = System.currentTimeMillis() + (o.optLong("expires_in", 3600) - 120) * 1000
        return token!!
    }

    private val fields = "name,summary,first_release_date,genres.name,themes.name,cover.image_id,artworks.image_id," +
        "screenshots.image_id,involved_companies.developer,involved_companies.publisher,involved_companies.company.name"

    suspend fun search(term: String, limit: Int = 12): List<IgdbGame> = withContext(Dispatchers.IO) {
        val clean = term.replace("\"", " ").trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val req = HttpRequest.newBuilder(URI("https://api.igdb.com/v4/games")).timeout(Duration.ofSeconds(25))
            .header("Client-ID", clientId).header("Authorization", "Bearer ${auth()}").header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("search \"$clean\"; fields $fields; limit $limit;")).build()
        val r = http.send(req, HttpResponse.BodyHandlers.ofString())
        when (r.statusCode()) {
            200 -> {}
            401 -> { token = null; throw Exception("IGDB rechazó las credenciales (401).") }
            429 -> throw Exception("IGDB limitó las peticiones (429). Reintenta en un momento.")
            else -> throw Exception("IGDB respondió ${r.statusCode()}.")
        }
        val a = JSONArray(r.body())
        List(a.length()) { parse(a.getJSONObject(it)) }
    }

    private fun names(o: JSONObject, key: String): List<String> =
        o.optJSONArray(key)?.let { a -> List(a.length()) { a.getJSONObject(it).optString("name") }.filter { it.isNotBlank() } } ?: emptyList()

    private fun imageId(o: JSONObject, key: String): String? =
        o.optJSONArray(key)?.takeIf { it.length() > 0 }?.getJSONObject(0)?.optString("image_id")?.ifEmpty { null }

    private fun parse(o: JSONObject): IgdbGame {
        val devs = mutableListOf<String>(); val pubs = mutableListOf<String>()
        o.optJSONArray("involved_companies")?.let { a ->
            for (i in 0 until a.length()) {
                val c = a.getJSONObject(i); val n = c.optJSONObject("company")?.optString("name").orEmpty()
                if (n.isBlank()) continue
                if (c.optBoolean("developer")) devs += n
                if (c.optBoolean("publisher")) pubs += n
            }
        }
        return IgdbGame(
            o.getInt("id"), o.optString("name"), o.optString("summary"),
            o.optLong("first_release_date").takeIf { it > 0 }?.let { it * 1000 },
            names(o, "genres"), names(o, "themes"), devs.distinct(), pubs.distinct(),
            o.optJSONObject("cover")?.optString("image_id")?.ifEmpty { null }, imageId(o, "artworks"), imageId(o, "screenshots"),
        )
    }

    suspend fun test(): Result<String> = runCatching { search("Doom", 1); "Conexión con IGDB correcta." }
}

/** Descarga la portada/banner de IGDB y los asigna al juego. */
suspend fun Library.applyIgdbArt(game: Game, g: IgdbGame, cover: Boolean, hero: Boolean) {
    val base = File(AppPaths.dataDir, "art/${game.id.replace(Regex("[^A-Za-z0-9_-]"), "_")}")
    if (cover) g.coverUrl?.let { u ->
        val f = File(base, "cover-igdb-${g.id}.jpg")
        if (Http.download(u, f)) byId(game.id)?.let { update(it.copy(coverPath = f.absolutePath)) }
    }
    if (hero) g.heroUrl?.let { u ->
        val f = File(base, "hero-igdb-${g.id}.jpg")
        if (Http.download(u, f)) byId(game.id)?.let { update(it.copy(heroPath = f.absolutePath)) }
    }
}

/** Buscador de IGDB: elige un resultado y devuelve sus datos (y si traer portada/banner). */
@Composable
fun IgdbDialog(initial: String, allowArt: Boolean, onDismiss: () -> Unit, onPick: (IgdbGame, Boolean, Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initial) }
    var results by remember { mutableStateOf<List<IgdbGame>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cover by remember { mutableStateOf(true) }
    var hero by remember { mutableStateOf(false) }

    fun run() {
        if (!Igdb.configured) { error = "Pon tu Client ID y Client Secret de IGDB en Configuración → Cuentas."; return }
        busy = true; error = null
        scope.launch {
            runCatching { Igdb.search(query) }.onSuccess { results = it }.onFailure { error = it.message }
            busy = false
        }
    }
    LaunchedEffect(Unit) { if (initial.isNotBlank()) run() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(32.dp), color = cs.surfaceContainer, modifier = Modifier.width(680.dp).heightIn(max = 640.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Buscar en IGDB", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                OutlinedTextField(
                    query, { query = it }, singleLine = true, label = { Text("Nombre del juego") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { TextButton(enabled = !busy && query.isNotBlank(), onClick = { run() }) { Text(if (busy) "Buscando…" else "Buscar") } },
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                )
                if (allowArt) Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Switch(cover, { cover = it }); Spacer(Modifier.width(8.dp)); Text("Traer portada") }
                    Row(verticalAlignment = Alignment.CenterVertically) { Switch(hero, { hero = it }); Spacer(Modifier.width(8.dp)); Text("Traer banner") }
                }
                error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodyMedium) }
                results?.let { list ->
                    if (list.isEmpty()) Text("Sin resultados.", color = cs.onSurfaceVariant)
                    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(list, key = { it.id }) { g ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh)
                                    .clickable { onPick(g, allowArt && cover, allowArt && hero) }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GameImage(g.coverThumb, g.name, 160, Modifier.size(56.dp, 74.dp), RoundedCornerShape(12.dp))
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(g.name + (g.year?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(g.developers.joinToString(", ").ifBlank { "Desarrollador desconocido" }, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (g.genres.isNotEmpty()) Text(g.genres.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
