import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Juego de Steam detectado (instalado y/o de tu cuenta). */
data class SteamApp(
    val appId: Int,
    val name: String,
    val installDir: String? = null,
    val minutes: Int = 0,
    val lastPlayed: Long? = null,
)

data class StoreInfo(
    val description: String, val developer: String, val publisher: String,
    val genres: List<String>, val tags: List<String>, val releaseDate: Long?,
)

object SteamImport {
    private val ignoredIds = setOf(228980)
    private val ignoredNames = Regex("^(Proton|Steam Linux Runtime|Steamworks Common|Steam Controller)", RegexOption.IGNORE_CASE)

    private fun field(text: String, key: String): String? =
        Regex("\"$key\"\\s+\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)

    /** Juegos instalados leyendo los appmanifest de todas las bibliotecas de Steam. */
    suspend fun installed(): List<SteamApp> = withContext(Dispatchers.IO) {
        val root = SteamAccount.steamDir() ?: return@withContext emptyList()
        val libs = linkedSetOf(root.absolutePath)
        File(root, "steamapps/libraryfolders.vdf").takeIf { it.exists() }?.readText()?.let { t ->
            Regex("\"path\"\\s+\"([^\"]+)\"").findAll(t).forEach { libs += it.groupValues[1].replace("\\\\", "\\") }
        }
        val out = mutableListOf<SteamApp>()
        for (lib in libs) {
            val apps = File(lib, "steamapps")
            apps.listFiles { f -> f.name.startsWith("appmanifest_") && f.name.endsWith(".acf") }?.forEach { f ->
                runCatching {
                    val t = f.readText()
                    val id = field(t, "appid")?.toIntOrNull() ?: return@runCatching
                    val name = field(t, "name") ?: return@runCatching
                    if (id in ignoredIds || ignoredNames.containsMatchIn(name)) return@runCatching
                    val dir = field(t, "installdir")?.let { File(apps, "common/$it").absolutePath }
                    val last = field(t, "LastPlayed")?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1000 }
                    out += SteamApp(id, name, dir, 0, last)
                }
            }
        }
        out
    }

    /** Tus juegos y horas: Web API con key o, si no, el perfil público. Devuelve null si no se pudo. */
    suspend fun owned(steamId: String): Pair<List<SteamApp>, String?> {
        val key = SteamAccount.apiKey
        var note: String? = null
        if (key.isNotBlank()) {
            val body = Http.get("https://api.steampowered.com/IPlayerService/GetOwnedGames/v1/?key=$key&steamid=$steamId&include_appinfo=1&include_played_free_games=1")
            if (body != null) runCatching {
                val arr = JSONObject(body).getJSONObject("response").optJSONArray("games")
                if (arr != null) {
                    return List(arr.length()) { i ->
                        val g = arr.getJSONObject(i)
                        SteamApp(g.getInt("appid"), g.optString("name", "App ${g.getInt("appid")}"), null,
                            g.optInt("playtime_forever"), g.optLong("rtime_last_played").takeIf { it > 0 }?.let { it * 1000 })
                    } to null
                }
                note = "Tu perfil tiene los detalles de juego privados."
            }
            if (note == null) note = "La Web API no respondió."
        }
        val xml = Http.get("https://steamcommunity.com/profiles/$steamId/games?tab=all&xml=1")
        if (xml != null && xml.contains("<game>")) {
            val list = Regex("<game>(.*?)</game>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
                val b = m.groupValues[1]
                val id = Regex("<appID>(\\d+)</appID>").find(b)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                val name = Regex("<name><!\\[CDATA\\[(.*?)]]></name>").find(b)?.groupValues?.get(1) ?: "App $id"
                val hours = Regex("<hoursOnRecord>([\\d.,]+)</hoursOnRecord>").find(b)?.groupValues?.get(1)
                    ?.replace(",", "")?.toDoubleOrNull() ?: 0.0
                SteamApp(id, name, null, (hours * 60).toInt())
            }.toList()
            return list to null
        }
        return emptyList<SteamApp>() to (note ?: "Tu perfil es privado: pon los detalles de juego en público o añade una Web API key.")
    }

    /** Ficha de la tienda de Steam; null si no existe. */
    suspend fun store(appId: Int): StoreInfo? {
        val body = Http.get("https://store.steampowered.com/api/appdetails?appids=$appId&l=spanish") ?: return null
        return runCatching {
            val e = JSONObject(body).optJSONObject("$appId") ?: return null
            if (!e.optBoolean("success")) return null
            val d = e.getJSONObject("data")
            fun names(k: String, f: String) = d.optJSONArray(k)?.let { a -> List(a.length()) { a.getJSONObject(it).optString(f) }.filter { it.isNotBlank() } } ?: emptyList()
            fun strs(k: String) = d.optJSONArray(k)?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
            val year = Regex("(\\d{4})").find(d.optJSONObject("release_date")?.optString("date") ?: "")?.groupValues?.get(1)?.toIntOrNull()
            StoreInfo(
                description = d.optString("short_description").replace(Regex("<[^>]*>"), "").replace("&quot;", "\"").replace("&amp;", "&").trim(),
                developer = strs("developers").joinToString(", "), publisher = strs("publishers").joinToString(", "),
                genres = names("genres", "description"), tags = names("categories", "description").take(8),
                releaseDate = year?.let { java.time.LocalDate.of(it, 1, 1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() },
            )
        }.getOrNull()
    }
}

/** Sincroniza la biblioteca con Steam: juegos instalados + tuyos, horas y, para los nuevos, datos de la tienda. */
suspend fun Library.syncSteam(onStatus: (String) -> Unit): String {
    onStatus("Buscando juegos instalados…")
    val local = SteamImport.installed()
    var note: String? = null
    var owned: List<SteamApp> = emptyList()
    val sid = SteamAccount.id
    if (sid.isNotBlank()) {
        onStatus("Pidiendo tus juegos y horas a Steam…")
        val (list, n) = SteamImport.owned(sid); owned = list; note = n
    } else note = "Inicia sesión con Steam para importar tus horas y todos tus juegos."

    val merged = LinkedHashMap<Int, SteamApp>()
    owned.forEach { merged[it.appId] = it }
    local.forEach { l -> merged[l.appId] = merged[l.appId]?.copy(installDir = l.installDir, lastPlayed = l.lastPlayed ?: merged[l.appId]?.lastPlayed) ?: l }
    if (merged.isEmpty()) return note ?: "No se encontró ningún juego de Steam."

    val installedIds = local.map { it.appId }.toSet()
    val newIds = mutableListOf<Int>()
    var updated = 0
    var attachedSteam = 0
    val existing = games.filter { it.steamAppId != null }.associateBy { it.steamAppId!! }
    for ((id, a) in merged) {
        val g = existing[id]
        if (g == null) {
            val r = addOrAttach(Game(id = "steam-$id", name = a.name, source = GameSource.steam, steamAppId = id,
                installed = id in installedIds, installDir = a.installDir,
                playSeconds = a.minutes * 60L, lastPlayed = a.lastPlayed))
            if (r == 1) newIds += id else if (r == 2) attachedSteam++
        } else {
            val secs = if (a.minutes > 0) maxOf(g.playSeconds, a.minutes * 60L) else g.playSeconds
            val n = g.copy(installed = id in installedIds || (installedIds.isEmpty() && g.installed),
                installDir = a.installDir ?: g.installDir, playSeconds = secs,
                lastPlayed = maxOf(g.lastPlayed ?: 0L, a.lastPlayed ?: 0L).takeIf { it > 0 })
            if (n != g) { update(n); updated++ }
        }
    }
    // Datos de la tienda para los juegos nuevos (con pausa para no saturar Steam).
    var filled = 0
    for ((i, id) in newIds.withIndex()) {
        onStatus("Datos de la tienda ${i + 1}/${newIds.size}…")
        val info = SteamImport.store(id)
        if (info != null) {
            byId("steam-$id")?.let {
                update(it.copy(description = info.description, developer = info.developer, publisher = info.publisher,
                    genres = info.genres, tags = info.tags, releaseDate = info.releaseDate ?: it.releaseDate))
                filled++
            }
        }
        delay(350)
    }
    return buildString {
        append("${newIds.size} juegos nuevos, $updated actualizados")
        if (attachedSteam > 0) append(", $attachedSteam unidos a juegos de otros launchers")
        if (newIds.isNotEmpty()) append(", $filled con datos de la tienda")
        append(".")
        note?.let { append(" $it") }
    }
}
