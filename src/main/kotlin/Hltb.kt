import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Un resultado de HowLongToBeat (tiempos en segundos; 0 = sin dato). */
data class HltbGame(
    val id: Int, val name: String, val main: Int, val plus: Int, val complete: Int,
    val platforms: String, val developer: String, val year: Int, val rating: Int,
    val all: Int = 0, val playing: Int = 0, val backlogs: Int = 0, val replays: Int = 0,
    val retired: Int = 0, val beat: Int = 0,
) {
    val hasData get() = main + plus + complete > 0
}

/** Cliente NO oficial de howlongtobeat.com (imita lo que hace su web; puede dejar de funcionar si cambia). */
object Hltb {
    private var knownBase: String? = null
    private val headers = mapOf(
        "Referer" to "https://howlongtobeat.com/",
        "Origin" to "https://howlongtobeat.com",
        "Accept" to "*/*",
    )

    private suspend fun discoverBase(): String? {
        val page = Http.get("https://howlongtobeat.com/", headers) ?: return null
        val scripts = Regex("/_next/static/chunks/[^\"\\s]+?\\.js").findAll(page).map { it.value }.toSet()
        val re = Regex("/api/([A-Za-z0-9_/]+?)/init\\?t=")
        for (src in scripts) {
            val js = Http.get("https://howlongtobeat.com$src", headers) ?: continue
            re.find(js)?.let { return "/api/${it.groupValues[1]}" }
        }
        return null
    }

    private suspend fun init(): Pair<String, JSONObject>? {
        suspend fun tryBase(b: String): Pair<String, JSONObject>? {
            val txt = Http.get("https://howlongtobeat.com$b/init?t=${System.currentTimeMillis()}", headers) ?: return null
            val j = runCatching { JSONObject(txt) }.getOrNull() ?: return null
            knownBase = b
            return b to j
        }
        val list = listOfNotNull(knownBase, "/api/search/site", "/api/bleed", "/api/search", "/api/find", "/api/s").distinct()
        for (b in list) tryBase(b)?.let { return it }
        return discoverBase()?.let { tryBase(it) }
    }

    /** null = la web no respondió; lista vacía = sin resultados. */
    suspend fun search(term: String): List<HltbGame>? {
        val clean = term.replace(Regex("[™®©]"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        val (base, init) = init() ?: return null
        val token = init.optString("token")
        val hpKey = init.optString("hpKey")
        val hpVal = init.optString("hpVal")
        val body = JSONObject().apply {
            put("searchType", "games")
            put("searchTerms", JSONArray(clean.split(Regex("\\s+"))))
            put("searchPage", 1)
            put("size", 20)
            put("searchOptions", JSONObject().apply {
                put("games", JSONObject().apply {
                    put("userId", 0); put("platform", ""); put("sortCategory", "popular"); put("rangeCategory", "main")
                    put("rangeTime", JSONObject().put("min", 0).put("max", 0))
                    put("gameplay", JSONObject().put("perspective", "").put("flow", "").put("genre", ""))
                    put("rangeYear", JSONObject().put("max", "").put("min", ""))
                    put("modifier", "")
                })
                put("users", JSONObject().put("sortCategory", "postcount"))
                put("lists", JSONObject().put("sortCategory", "follows"))
                put("filter", ""); put("sort", 0); put("randomizer", 0)
            })
            put("useCache", true)
            if (hpKey.isNotEmpty()) put(hpKey, hpVal)
        }
        val h = headers.toMutableMap()
        if (token.isNotEmpty()) h["x-auth-token"] = token
        if (hpKey.isNotEmpty()) h["x-hp-key"] = hpKey
        if (hpVal.isNotEmpty()) h["x-hp-val"] = hpVal
        val res = Http.postJson("https://howlongtobeat.com$base", body.toString(), h) ?: return null
        val data = runCatching { JSONObject(res).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until data.length()).map { data.getJSONObject(it) }.map { m ->
            HltbGame(
                id = m.optInt("game_id"), name = m.optString("game_name"),
                main = m.optInt("comp_main"), plus = m.optInt("comp_plus"), complete = m.optInt("comp_100"),
                platforms = m.optString("profile_platform"), developer = m.optString("profile_dev"),
                year = m.optInt("release_world"), rating = m.optInt("review_score"),
                all = m.optInt("comp_all"), playing = m.optInt("count_playing"), backlogs = m.optInt("count_backlog"),
                replays = m.optInt("count_replay"), retired = m.optInt("count_retired"), beat = m.optInt("count_comp"),
            )
        }
    }
}


/** Caché local de los datos de HowLongToBeat de cada juego (para verlos sin conexión). */
object HltbCache {
    private fun file(gameId: String) =
        java.io.File(AppPaths.dataDir, "hltb/" + gameId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    suspend fun read(gameId: String): HltbGame? = withContext(Dispatchers.IO) {
        runCatching {
            val m = JSONObject(file(gameId).readText())
            HltbGame(
                m.optInt("id"), m.optString("name"), m.optInt("main"), m.optInt("plus"), m.optInt("complete"),
                m.optString("platforms"), m.optString("developer"), m.optInt("year"), m.optInt("rating"),
                m.optInt("all"), m.optInt("playing"), m.optInt("backlogs"), m.optInt("replays"),
                m.optInt("retired"), m.optInt("beat"),
            )
        }.getOrNull()
    }

    suspend fun write(gameId: String, g: HltbGame) = withContext(Dispatchers.IO) {
        runCatching {
            val f = file(gameId); f.parentFile?.mkdirs()
            f.writeText(JSONObject().apply {
                put("id", g.id); put("name", g.name); put("main", g.main); put("plus", g.plus); put("complete", g.complete)
                put("platforms", g.platforms); put("developer", g.developer); put("year", g.year); put("rating", g.rating)
                put("all", g.all); put("playing", g.playing); put("backlogs", g.backlogs); put("replays", g.replays)
                put("retired", g.retired); put("beat", g.beat)
            }.toString())
        }
    }
}

private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

/** Trae los tiempos del juego desde HowLongToBeat y los aplica. Devuelve un mensaje. */
suspend fun Library.fetchHltb(id: String): String {
    val g = byId(id) ?: return "Juego no encontrado."
    val res = Hltb.search(g.name) ?: return "HowLongToBeat no respondió. Prueba de nuevo más tarde."
    val withData = res.filter { it.hasData }
    val best = withData.firstOrNull { norm(it.name) == norm(g.name) } ?: withData.firstOrNull()
        ?: return "HowLongToBeat no tiene tiempos de «${g.name}»."
    update(g.copy(ttbHastily = best.main, ttbNormally = if (best.plus > 0) best.plus else best.main, ttbCompletely = best.complete))
    HltbCache.write(id, best)
    return "HowLongToBeat: «${best.name}» aplicado."
}
