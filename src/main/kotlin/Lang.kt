import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Idioma de la interfaz. Los textos del código están en español y se traducen con el diccionario
 * `resources/lang/en.json` (clave = español, valor = inglés; `{}` marca un dato variable).
 * Si un texto no está en el diccionario, se muestra tal cual.
 */
object Lang {
    private var englishS by mutableStateOf(Prefs.str("language", "es") == "en")
    var english: Boolean
        get() = englishS
        set(v) { englishS = v; Prefs.put("language", if (v) "en" else "es"); cache.clear() }

    private val exact = HashMap<String, String>()
    private class Template(val regex: Regex, val out: String)
    private val templates = ArrayList<Template>()
    private val cache = ConcurrentHashMap<String, String>()

    init {
        runCatching {
            val text = Lang::class.java.classLoader.getResourceAsStream("lang/en.json")?.bufferedReader(Charsets.UTF_8)?.readText() ?: "{}"
            val o = JSONObject(text)
            for (k in o.keys()) {
                val v = o.getString(k)
                if ("{}" in k) {
                    val parts = k.split("{}")
                    // Plantillas muy genéricas ("{} juegos") solo aceptan números, para no tocar nombres de juegos.
                    val generic = k.startsWith("{}") && parts.sumOf { it.length } < 14
                    val rx = parts.joinToString(if (generic) "(\\d[\\d.,]*)" else "(.+?)") { if (it.isEmpty()) "" else Regex.escape(it) }
                    templates += Template(Regex("^$rx$", RegexOption.DOT_MATCHES_ALL), v)
                } else exact[k] = v
            }
            templates.sortByDescending { it.regex.pattern.length }
        }
    }

    private fun translate(es: String): String {
        exact[es]?.let { return it }
        val t = es.trim()
        if (t != es) exact[t]?.let { return es.substringBefore(t) + it + es.substringAfterLast(t) }
        if (es.length < 4) return es
        for (tp in templates) {
            val m = tp.regex.matchEntire(es) ?: continue
            val args = m.groupValues.drop(1)
            val parts = tp.out.split("{}")
            return buildString { parts.forEachIndexed { i, p -> append(p); if (i < parts.size - 1) append(args.getOrElse(i) { "" }) } }
        }
        return es
    }

    fun tr(es: String): String {
        if (!english || es.isEmpty()) return es
        return cache.getOrPut(es) { translate(es) }
    }
}

/** Traduce un texto escrito en español (si el idioma es inglés). */
fun tr(es: String): String = Lang.tr(es)
