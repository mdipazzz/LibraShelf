import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Enlaces extra de cada juego (web oficial, wiki, foros…), por ejemplo los que trae Playnite. Se guardan en `game_links.json`. */
object GameLinks {
    private var tick by mutableIntStateOf(0)
    private val file by lazy { File(AppPaths.dataDir, "game_links.json") }
    private var cache: MutableMap<String, List<Pair<String, String>>>? = null

    @Synchronized
    private fun map(): MutableMap<String, List<Pair<String, String>>> {
        cache?.let { return it }
        val m = LinkedHashMap<String, List<Pair<String, String>>>()
        runCatching {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                for (k in o.keys()) {
                    val a = o.getJSONArray(k)
                    m[k] = (0 until a.length()).mapNotNull { i ->
                        val e = a.getJSONObject(i); val u = e.optString("u"); if (u.isBlank()) null else e.optString("n", u) to u
                    }
                }
            }
        }
        cache = m
        return m
    }

    fun get(gameId: String): List<Pair<String, String>> { tick; return map()[gameId].orEmpty() }

    /** Añade enlaces sin repetir (por dirección). No guarda en disco: llama a [save] al terminar. */
    @Synchronized
    fun add(gameId: String, links: List<Pair<String, String>>) {
        val cur = map()[gameId].orEmpty()
        val merged = (cur + links.filter { (_, u) -> u.startsWith("http", true) }).distinctBy { it.second.lowercase() }
        if (merged.isEmpty()) return
        map()[gameId] = merged
    }

    /** Sustituye los enlaces de un juego (los vacíos se descartan; sin esquema se asume https) y guarda. */
    @Synchronized
    fun set(gameId: String, links: List<Pair<String, String>>) {
        val clean = links.mapNotNull { (n, u) ->
            val url = u.trim().let { if (it.isEmpty()) "" else if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(it)) it else "https://$it" }
            if (url.isEmpty() || !url.startsWith("http", true)) null else (n.trim().ifEmpty { url }) to url
        }
        if (clean.isEmpty()) map().remove(gameId) else map()[gameId] = clean
        save()
    }

    @Synchronized
    fun remove(gameId: String) { if (map().remove(gameId) != null) save() }

    @Synchronized
    fun save() {
        runCatching {
            val o = JSONObject()
            map().forEach { (k, v) -> o.put(k, JSONArray().also { a -> v.forEach { (n, u) -> a.put(JSONObject().put("n", n).put("u", u)) } }) }
            file.parentFile?.mkdirs(); file.writeText(o.toString())
        }
        tick++
    }
}
