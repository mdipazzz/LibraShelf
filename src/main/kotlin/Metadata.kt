import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/** Metadatos automáticos: imágenes desde SteamGridDB y datos (descripción, desarrollador, editor, géneros) desde IGDB. */
enum class MetaPart(val label: String) { cover("Portada"), hero("Banner"), logo("Logo"), icon("Icono"), info("Datos (IGDB)") }

object Metadata {
    /** Lo que se descarga al completar la biblioteca (se recuerda). */
    var parts by mutableStateOf(Prefs.strList("meta_parts").mapNotNull { n -> MetaPart.entries.firstOrNull { it.name == n } }.toSet().ifEmpty { MetaPart.entries.toSet() })
    fun setParts(v: Set<MetaPart>) { parts = v; Prefs.put("meta_parts", v.map { it.name }) }
    val sgdbReady get() = sgdbKey.isNotBlank()
    val igdbReady get() = igdbId.isNotBlank() && igdbSecret.isNotBlank()

    var status by mutableStateOf("")
    var running by mutableStateOf(false)
    private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(java.time.Duration.ofSeconds(15)).build()

    /** Una sola clave de SteamGridDB para toda la app: se guarda en ambos sitios y se lee de cualquiera de los dos. */
    var sgdbKey: String
        get() = Prefs.str("sgdb_key").ifBlank { Sgdb.apiKey }
        set(v) { Prefs.put("sgdb_key", v.trim()); Sgdb.apiKey = v.trim() }
    fun syncSgdbKey() { val k = sgdbKey; if (k.isNotBlank() && Sgdb.apiKey != k) Sgdb.apiKey = k }
    var igdbId: String get() = Prefs.str("igdb_client_id"); set(v) { Prefs.put("igdb_client_id", v.trim()) }
    var igdbSecret: String get() = Prefs.str("igdb_client_secret"); set(v) { Prefs.put("igdb_client_secret", v.trim()) }

    private fun send(req: HttpRequest): String {
        val r = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() !in 200..299) error("HTTP ${r.statusCode()}")
        return r.body()
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    // ---------------------------------------------------------------- SteamGridDB
    private fun sgdb(path: String): JSONObject = JSONObject(send(
        HttpRequest.newBuilder(URI("https://www.steamgriddb.com/api/v2/$path")).header("Authorization", "Bearer $sgdbKey").timeout(java.time.Duration.ofSeconds(25)).GET().build()))

    private fun sgdbId(g: Game): Int? {
        g.steamAppId?.let { id -> runCatching { sgdb("games/steam/$id").optJSONObject("data")?.optInt("id")?.takeIf { it > 0 } }.getOrNull()?.let { return it } }
        return sgdb("search/autocomplete/${enc(g.name)}").optJSONArray("data")?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }
    }

    private fun firstUrl(path: String): String? =
        runCatching { sgdb(path).optJSONArray("data")?.optJSONObject(0)?.optString("url")?.ifBlank { null } }.getOrNull()

    private fun download(url: String, dest: File): String? = runCatching {
        dest.parentFile.mkdirs()
        val r = http.send(HttpRequest.newBuilder(URI(url)).timeout(java.time.Duration.ofSeconds(60)).GET().build(), HttpResponse.BodyHandlers.ofFile(dest.toPath()))
        if (r.statusCode() in 200..299) {
            // Se recuerda la dirección original: Discord puede cargarla directamente sin subir la imagen a ningún servidor.
            runCatching { File(dest.absolutePath + ".url").writeText(url) }
            dest.absolutePath
        } else { dest.delete(); null }
    }.getOrNull()

    private fun imgFile(g: Game, kind: String, url: String): File {
        val ext = url.substringBefore('?').substringAfterLast('.', "png").take(4).ifBlank { "png" }
        return File(AppPaths.dataDir, "meta/${g.id.replace(Regex("[^A-Za-z0-9_-]"), "_")}/$kind.$ext")
    }

    // ---------------------------------------------------------------- IGDB
    private var token: Pair<String, Long>? = null
    private fun igdbToken(): String {
        token?.takeIf { it.second > System.currentTimeMillis() + 60_000 }?.let { return it.first }
        val b = JSONObject(send(HttpRequest.newBuilder(URI("https://id.twitch.tv/oauth2/token?client_id=${enc(igdbId)}&client_secret=${enc(igdbSecret)}&grant_type=client_credentials"))
            .POST(HttpRequest.BodyPublishers.noBody()).build()))
        val t = b.getString("access_token"); token = t to System.currentTimeMillis() + b.optLong("expires_in", 3600) * 1000
        return t
    }

    class IgdbData(val summary: String, val developer: String, val publisher: String, val genres: List<String>)

    private fun igdb(name: String): IgdbData? {
        val q = "search \"${name.replace("\"", "")}\"; fields name,summary,genres.name,involved_companies.developer,involved_companies.publisher,involved_companies.company.name; limit 1;"
        val a = JSONArray(send(HttpRequest.newBuilder(URI("https://api.igdb.com/v4/games")).header("Client-ID", igdbId).header("Authorization", "Bearer ${igdbToken()}")
            .timeout(java.time.Duration.ofSeconds(25)).POST(HttpRequest.BodyPublishers.ofString(q)).build()))
        val o = a.optJSONObject(0) ?: return null
        val ic = o.optJSONArray("involved_companies")
        fun comp(flag: String) = (0 until (ic?.length() ?: 0)).mapNotNull { ic!!.getJSONObject(it) }
            .filter { it.optBoolean(flag) }.mapNotNull { it.optJSONObject("company")?.optString("name")?.ifBlank { null } }.joinToString(", ")
        val gen = o.optJSONArray("genres")
        return IgdbData(o.optString("summary"), comp("developer"), comp("publisher"), (0 until (gen?.length() ?: 0)).map { gen!!.getJSONObject(it).optString("name") }.filter { it.isNotBlank() })
    }

    /** Completa lo que falte de un juego (o todo si [overwrite]). Devuelve un resumen. */
    suspend fun fill(lib: Library, id: String, overwrite: Boolean = false, what: Set<MetaPart> = MetaPart.entries.toSet()): String = withContext(Dispatchers.IO) {
        var g = lib.byId(id) ?: return@withContext "Juego no encontrado."
        val done = mutableListOf<String>(); val errs = mutableListOf<String>()
        if (sgdbKey.isNotBlank() && what.any { it != MetaPart.info }) {
            runCatching {
                val sid = sgdbId(g)
                if (sid == null) errs += "SteamGridDB no encontró «${g.name}»"
                else {
                    fun need(cur: String?) = overwrite || cur.isNullOrBlank() || !File(cur).exists() && !cur.startsWith("http")
                    if (MetaPart.cover in what && need(g.coverPath)) (firstUrl("grids/game/$sid?dimensions=600x900,342x482,660x930&types=static&nsfw=false") ?: firstUrl("grids/game/$sid?types=static&nsfw=false"))?.let { u -> download(u, imgFile(g, "cover", u))?.let { g = g.copy(coverPath = it); done += "carátula" } }
                    if (MetaPart.hero in what && need(g.heroPath)) firstUrl("heroes/game/$sid?types=static&nsfw=false")?.let { u -> download(u, imgFile(g, "hero", u))?.let { g = g.copy(heroPath = it); done += "fondo" } }
                    if (MetaPart.logo in what && need(g.logoPath)) firstUrl("logos/game/$sid?types=static&nsfw=false")?.let { u -> download(u, imgFile(g, "logo", u))?.let { g = g.copy(logoPath = it); done += "logo" } }
                    if (MetaPart.icon in what && need(g.iconPath)) firstUrl("icons/game/$sid?types=static&nsfw=false")?.let { u -> download(u, imgFile(g, "icon", u))?.let { g = g.copy(iconPath = it); done += "icono" } }
                }
            }.onFailure { errs += "SteamGridDB: ${it.message}" }
        }
        if (MetaPart.info in what && igdbId.isNotBlank() && igdbSecret.isNotBlank()) {
            runCatching {
                val d = igdb(g.name)
                if (d == null) errs += "IGDB no encontró «${g.name}»"
                else {
                    if ((overwrite || g.description.isBlank()) && d.summary.isNotBlank()) { g = g.copy(description = d.summary); done += "descripción" }
                    if ((overwrite || g.developer.isBlank()) && d.developer.isNotBlank()) { g = g.copy(developer = d.developer); done += "desarrollador" }
                    if ((overwrite || g.publisher.isBlank()) && d.publisher.isNotBlank()) { g = g.copy(publisher = d.publisher); done += "editor" }
                    if ((overwrite || g.genres.isEmpty()) && d.genres.isNotEmpty()) { g = g.copy(genres = d.genres); done += "géneros" }
                }
            }.onFailure { errs += "IGDB: ${it.message}" }
        }
        if (sgdbKey.isBlank() && igdbId.isBlank()) return@withContext "Configura al menos una clave (SteamGridDB o IGDB)."
        if (done.isNotEmpty()) withContext(Dispatchers.Main) { lib.update(g) }
        (if (done.isNotEmpty()) "${g.name}: ${done.joinToString(", ")}" else "${g.name}: nada nuevo") + (if (errs.isNotEmpty()) " (${errs.joinToString("; ")})" else "")
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    fun fillAsync(lib: Library, id: String) { scope.launch { val m = runCatching { fill(lib, id) }.getOrElse { "Error: ${it.message}" }; withContext(Dispatchers.Main) { lib.message = m } } }

    suspend fun fillAll(lib: Library, overwrite: Boolean, what: Set<MetaPart> = MetaPart.entries.toSet()) {
        if (running) return
        running = true
        try {
            val ids = lib.games.map { it.id }
            ids.forEachIndexed { i, id ->
                status = "(${i + 1}/${ids.size}) " + lib.byId(id)?.name.orEmpty()
                runCatching { fill(lib, id, overwrite, what) }
                delay(250)
            }
            status = "Listo: ${ids.size} juegos revisados."
        } finally { running = false }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetadataDialog(lib: Library, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var overwrite by remember { mutableStateOf(false) }
    val parts = Metadata.parts
    val needSgdb = parts.any { it != MetaPart.info } && !Metadata.sgdbReady
    val needIgdb = MetaPart.info in parts && !Metadata.igdbReady
    Dialog(onDismissRequest = onClose) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Metadatos automáticos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Text("¿Qué quieres descargar?", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetaPart.entries.forEach { p ->
                        FilterChip(
                            selected = p in parts, shape = androidx.compose.foundation.shape.CircleShape, label = { Text(p.label) },
                            leadingIcon = if (p in parts) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
                            onClick = { Metadata.setParts(if (p in parts) parts - p else parts + p) },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(overwrite, { overwrite = it })
                    Spacer(Modifier.width(12.dp))
                    Text("Reemplazar también lo que ya tienen", style = MaterialTheme.typography.bodyMedium)
                }
                if (needSgdb || needIgdb) {
                    Surface(color = cs.errorContainer, shape = RoundedCornerShape(16.dp)) {
                        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (if (needSgdb) "Falta la clave de SteamGridDB. " else "") + (if (needIgdb) "Faltan las claves de IGDB. " else "") + "Se configuran una sola vez en Integraciones.",
                                style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer, modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onClose(); lib.settingsIntegrations = true; lib.settingsOpen = true }) { Text("Abrir") }
                        }
                    }
                }
                if (Metadata.status.isNotBlank()) Text(Metadata.status, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Button(
                    onClick = { scope.launch { Metadata.fillAll(lib, overwrite, parts) } },
                    enabled = !Metadata.running && parts.isNotEmpty() && !(needSgdb && parts.all { it != MetaPart.info }) && !(needIgdb && parts == setOf(MetaPart.info)),
                    modifier = Modifier.align(Alignment.End),
                ) {
                    if (Metadata.running) LoadingShapes(22.dp) else Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text("Descargar")
                }
            }
        }
    }
}
