import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Ajustes persistentes. Lee primero `compose_settings.json` y, si no hay valor, el
 * `shared_preferences.json` de la versión Flutter (claves con prefijo "flutter."),
 * así las claves de API y los ajustes se conservan.
 */
object Prefs {
    private val own = File(AppPaths.dataDir, "compose_settings.json")
    private val flutter = File(AppPaths.dataDir, "shared_preferences.json")
    private var ownJson: JSONObject = load(own)
    private val flutterJson: JSONObject = load(flutter)

    private fun load(f: File): JSONObject =
        runCatching { if (f.exists()) JSONObject(f.readText()) else JSONObject() }.getOrDefault(JSONObject())

    private fun raw(key: String): Any? = when {
        ownJson.has(key) -> ownJson.get(key)
        flutterJson.has("flutter.$key") -> flutterJson.get("flutter.$key")
        else -> null
    }

    @Synchronized
    private fun save() {
        runCatching { own.parentFile?.mkdirs(); own.writeText(ownJson.toString(2)) }
    }

    fun str(key: String, def: String = ""): String = raw(key)?.toString() ?: def
    fun bool(key: String, def: Boolean = false): Boolean = when (val v = raw(key)) {
        is Boolean -> v; is String -> v.toBooleanStrictOrNull() ?: def; else -> def
    }
    fun int(key: String, def: Int = 0): Int = (raw(key) as? Number)?.toInt() ?: def
    fun double(key: String, def: Double = 0.0): Double = (raw(key) as? Number)?.toDouble() ?: def
    fun strList(key: String): List<String> {
        val v = raw(key)
        return when (v) {
            is JSONArray -> List(v.length()) { v.getString(it) }
            else -> emptyList()
        }
    }

    @Synchronized fun put(key: String, value: String) { ownJson.put(key, value); save() }
    @Synchronized fun put(key: String, value: Boolean) { ownJson.put(key, value); save() }
    @Synchronized fun put(key: String, value: Int) { ownJson.put(key, value); save() }
    @Synchronized fun put(key: String, value: Double) { ownJson.put(key, value); save() }
    @Synchronized fun put(key: String, value: List<String>) { ownJson.put(key, JSONArray(value)); save() }
    @Synchronized fun remove(key: String) { ownJson.remove(key); save() }
}
