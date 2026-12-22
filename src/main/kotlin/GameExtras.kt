import org.json.JSONObject
import java.io.File

/** Datos extra de cada juego que no están en la tabla principal (versión, manual, fecha en que se añadió). Se guardan en `game_extras.json`. */
object GameExtras {
    data class Extra(val version: String = "", val manual: String = "", val added: Long? = null) {
        fun isEmpty() = version.isBlank() && manual.isBlank() && added == null
    }

    private val file by lazy { File(AppPaths.dataDir, "game_extras.json") }
    private var cache: MutableMap<String, Extra>? = null

    @Synchronized
    private fun map(): MutableMap<String, Extra> {
        cache?.let { return it }
        val m = LinkedHashMap<String, Extra>()
        runCatching {
            if (file.isFile) {
                val o = JSONObject(file.readText())
                for (k in o.keys()) {
                    val e = o.getJSONObject(k)
                    m[k] = Extra(e.optString("v"), e.optString("m"), if (e.has("a") && !e.isNull("a")) e.getLong("a") else null)
                }
            }
        }
        cache = m
        return m
    }

    fun get(id: String): Extra = synchronized(this) { map()[id] ?: Extra() }

    /** Guarda (o borra, si queda vacío) y escribe en disco. */
    fun set(id: String, e: Extra) = synchronized(this) {
        if (e.isEmpty()) map().remove(id) else map()[id] = e
        save()
    }

    /** Como [set] pero sin pisar lo que ya había: solo rellena lo que falte. Sin escribir en disco hasta [save]. */
    fun fill(id: String, e: Extra) = synchronized(this) {
        val c = map()[id] ?: Extra()
        val n = Extra(c.version.ifBlank { e.version }, c.manual.ifBlank { e.manual }, c.added ?: e.added)
        if (!n.isEmpty()) map()[id] = n
    }

    @Synchronized
    fun save() {
        runCatching {
            val o = JSONObject()
            map().forEach { (k, v) -> o.put(k, JSONObject().put("v", v.version).put("m", v.manual).also { j -> v.added?.let { j.put("a", it) } }) }
            file.parentFile?.mkdirs(); file.writeText(o.toString())
        }
    }
}
