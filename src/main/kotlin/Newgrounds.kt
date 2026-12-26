import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import javax.imageio.ImageIO

/** Tu usuario de Newgrounds (sus medallas salen de la página pública `usuario.newgrounds.com/stats/medals`). */
object NgPrefs {
    private var userS by mutableStateOf(Prefs.str("newgrounds_user"))
    var user: String get() = userS; set(v) { userS = v; Prefs.put("newgrounds_user", v) }
}

object Ng {
    private val headers = mapOf(
        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9",
    )
    private val savedHtml get() = File(AppPaths.dataDir, "achievements/ng/medals.html")

    /** Número del juego a partir de `newgrounds.com/portal/view/123456` o de un número suelto. */
    fun gameId(input: String): String {
        val t = input.trim()
        Regex("portal/view/(\\d+)").find(t)?.let { return it.groupValues[1] }
        return if (t.matches(Regex("\\d+"))) t else ""
    }

    /** Acepta `nombre`, `@nombre` o `nombre.newgrounds.com`. */
    fun userName(input: String): String {
        var t = input.trim().replace(Regex("^https?://"), "")
        if (t.startsWith("@")) t = t.substring(1)
        val i = t.indexOf(".newgrounds.com")
        if (i > 0) t = t.substring(0, i)
        return t.substringBefore('/').trim().lowercase()
    }

    private fun unescape(s: String): String {
        var r = s.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&apos;", "'").replace("&nbsp;", " ")
        r = Regex("&#(\\d+);").replace(r) { it.groupValues[1].toInt().toChar().toString() }
        r = Regex("&#x([0-9a-fA-F]+);").replace(r) { it.groupValues[1].toInt(16).toChar().toString() }
        return r.trim()
    }

    /** HTML de la página de medallas: en vivo, o el que pegaste desde el portapapeles si Newgrounds bloquea la petición. */
    suspend fun html(user: String): String {
        val r = Http.getWithStatus("https://$user.newgrounds.com/stats/medals", headers)
        if (r != null && r.first == 404) throw Exception("No existe el usuario «$user» en Newgrounds.")
        if (r != null && r.first == 200 && r.second.contains("medal-game-meta")) return r.second
        val saved = withContext(Dispatchers.IO) { runCatching { savedHtml.takeIf { it.exists() }?.readText() }.getOrNull() }
        if (saved != null) return saved
        if (r != null && r.first == 200) return r.second // perfil sin medallas todavía
        throw Exception(
            if (r == null) "No se pudo contactar con Newgrounds."
            else "Newgrounds respondió ${r.first} (puede estar pidiendo verificación). Usa «Pegar HTML del portapapeles» en Integraciones → Newgrounds.")
    }

    /** Guarda el código fuente de la página de medallas copiado del navegador. */
    suspend fun saveClipboardHtml(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val text = Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as String
            if (!text.contains("medal-game-meta")) throw Exception("El portapapeles no tiene la página de medallas. Abre tu página de medallas, pulsa Ctrl+U, Ctrl+A y Ctrl+C.")
            savedHtml.parentFile.mkdirs(); savedHtml.writeText(text)
            "Página guardada (${text.length / 1024} KB)."
        }
    }

    fun clearSaved() { runCatching { savedHtml.delete() } }

    /** Fecha en que el usuario consiguió la medalla y número total de usuarios que la tienen. */
    private data class Detail(val at: Long? = null, val count: Int? = null, val fetched: Long = 0L)

    private const val DETAIL_TTL = 7L * 86_400_000L
    private val detailCache = HashMap<String, Detail>()
    private val detailLoading = java.util.Collections.synchronizedSet(HashSet<String>())
    private var detailsLoaded = false
    private val detailFile get() = File(AppPaths.dataDir, "achievements/ng/details.json")
    private val detailMarkers = Regex("(unlocked\\s+by|unlocked\\s+this\\s+medal)", RegexOption.IGNORE_CASE)

    private fun loadDetails() = synchronized(detailCache) {
        if (detailsLoaded) return@synchronized
        detailsLoaded = true
        runCatching {
            val o = JSONObject(detailFile.readText())
            for (k in o.keys()) {
                val d = o.getJSONObject(k)
                detailCache[k] = Detail(
                    d.optLong("at").takeIf { it > 0 }, d.optInt("count").takeIf { it > 0 }, d.optLong("fetched"),
                )
            }
        }
    }

    private fun saveDetails() = runCatching {
        synchronized(detailCache) {
            detailFile.parentFile.mkdirs()
            val o = JSONObject()
            for ((k, d) in detailCache) {
                o.put(k, JSONObject().put("at", d.at ?: 0L).put("count", d.count ?: 0).put("fetched", d.fetched))
            }
            detailFile.writeText(o.toString())
        }
    }

    /** Detalle de la medalla (fecha de desbloqueo y «Unlocked by N users»); si NG Guard bloquea la petición directa, usa el lector de texto. */
    private suspend fun detailHtml(id: String, user: String): String? {
        val url = "https://www.newgrounds.com/ngio/medal/$id?detail=full&user=$user"
        val direct = Http.get(url, headers)
        if (direct != null && detailMarkers.containsMatchIn(direct)) return direct
        return Http.get("https://r.jina.ai/$url")?.takeIf { detailMarkers.containsMatchIn(it) }
    }

    private fun parseDetail(html: String, user: String): Detail {
        val at = Regex("([\\w.-]+)\\s+unlocked\\s+this\\s+medal\\s+(\\d{1,2})/(\\d{1,2})/(\\d{2,4})", RegexOption.IGNORE_CASE)
            .find(html)?.takeIf { it.groupValues[1].equals(user, ignoreCase = true) }?.let { m ->
                runCatching {
                    var y = m.groupValues[4].toInt()
                    if (y < 100) y += if (y >= 70) 1900 else 2000
                    LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[3].toInt())
                        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                }.getOrNull()
            }
        val count = Regex("Unlocked\\s+by\\s+([\\d,]+)\\s+users?", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
        return Detail(at, count, System.currentTimeMillis())
    }

    /** Rellena en segundo plano los detalles que faltan o caducaron (máximo 4 peticiones a la vez). */
    private suspend fun fetchMissingDetails(ids: List<String>, user: String) {
        val now = System.currentTimeMillis()
        val todo = synchronized(detailCache) {
            ids.distinct().filter { id ->
                val d = detailCache[id]
                d == null || now - d.fetched > DETAIL_TTL
            }
        }
        if (todo.isEmpty()) return
        coroutineScope {
            for (group in todo.chunked(4)) {
                for (id in group) launch(Dispatchers.IO) {
                    val html = detailHtml(id, user) ?: return@launch
                    val d = parseDetail(html, user)
                    if (d.at != null || d.count != null) synchronized(detailCache) { detailCache[id] = d }
                }
            }
        }
        saveDetails()
    }

    private fun refreshDetailsAsync(ids: List<String>, user: String) {
        if (!detailLoading.add(user)) return
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            runCatching { fetchMissingDetails(ids, user) }
            detailLoading.remove(user)
        }
    }

    suspend fun medals(gameId: String, gameInput: String): List<Achievement> {
        val game = gameId(gameInput).ifEmpty { throw Exception("Escribe la URL del juego en Newgrounds (newgrounds.com/portal/view/123456).") }
        val user = userName(NgPrefs.user).ifEmpty { throw Exception("Pon tu usuario de Newgrounds en Integraciones → Newgrounds.") }
        val html = html(user)
        val items = withContext(Dispatchers.Default) { parse(html, game) }
            ?: throw Exception("Ese juego no aparece en tu perfil: aún no tienes ninguna medalla de él.")
        val withIcons = withContext(Dispatchers.IO) { runCatching { withIcons(html, game, items) }.getOrDefault(items) }
        loadDetails()
        // Detalles (fecha y rareza) al instante desde el caché; lo que falte se descarga en segundo plano y aparece en el próximo sondeo.
        refreshDetailsAsync(withIcons.map { it.apiName }, user)
        val prior = Achievements.readCache(gameId)
        // La medalla más conseguida del juego sirve de referencia para el % de jugadores.
        val denom = synchronized(detailCache) { withIcons.mapNotNull { detailCache[it.apiName]?.count }.maxOrNull() } ?: 0
        val out = withIcons.map { a ->
            val d = synchronized(detailCache) { detailCache[a.apiName] }
            val prev = prior?.firstOrNull { it.apiName == a.apiName }
            val unlocked = a.unlocked || prev?.unlocked == true
            a.copy(
                unlocked = unlocked,
                unlockedAt = if (unlocked) d?.at ?: prev?.unlockedAt else null,
                percent = d?.count?.let { (it * 100.0 / denom).coerceAtMost(100.0) } ?: prev?.percent,
            )
        }
        Achievements.write(gameId, out)
        return out
    }

    private fun parse(html: String, game: String): List<Achievement>? {
        val parts = html.split("medal-game-meta")
        val section = (1 until parts.size).map { parts[it] }.firstOrNull { p ->
            Regex("portal/view/(\\d+)").find(p)?.groupValues?.get(1) == game
        } ?: return null
        val hover = HashMap<String, Pair<String, String>>()
        val hv = Regex("id=\"hov-for-(medal-[\\w]+)\"[^>]*>\\s*<div class=\"hover-text-inner\">\\s*<h4>(.*?)</h4>\\s*<p>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
        for (m in hv.findAll(html)) {
            val head = m.groupValues[2].replace(Regex("<span>.*?</span>", RegexOption.DOT_MATCHES_ALL), "")
            hover[m.groupValues[1]] = unescape(head) to unescape(m.groupValues[3])
        }
        val item = Regex("<div class=\"item-ngio-medal\" id=\"(medal-[\\w]+)\">\\s*<a class=\"medal-link\" href=\"[^\"]*/ngio/medal/(\\d+)[^\"]*\">\\s*<div class=\"medal-icon (\\w+)\">", RegexOption.DOT_MATCHES_ALL)
        return item.findAll(section).map { m ->
            val h = hover[m.groupValues[1]]
            Achievement(
                apiName = m.groupValues[2], name = h?.first?.takeIf { it.isNotEmpty() } ?: "Medalla secreta",
                description = h?.second ?: "", unlocked = m.groupValues[3] == "unlocked",
            )
        }.toList()
    }

    /** Newgrounds sirve todos los iconos en una sola imagen; se recorta cada medalla. */
    private suspend fun withIcons(html: String, game: String, items: List<Achievement>): List<Achievement> {
        val section = html.split("medal-game-meta").drop(1).firstOrNull { Regex("portal/view/$game\\b").containsMatchIn(it) } ?: return items
        val url = Regex("url\\('([^']*sheet_small[^']*)'\\)").find(section)?.groupValues?.get(1) ?: return items
        val version = Regex("\\?(\\d+)").find(url)?.groupValues?.get(1) ?: "0"
        val idx = HashMap<String, Int>()
        val re = Regex("/ngio/medal/(\\d+)[^\"]*\">\\s*<div class=\"medal-icon \\w+\">\\s*<div class=\"medal-sheet-small i-(\\d+)\">", RegexOption.DOT_MATCHES_ALL)
        for (m in re.findAll(section)) idx[m.groupValues[1]] = m.groupValues[2].toInt()
        if (idx.isEmpty()) return items
        val dir = File(AppPaths.dataDir, "achievements/ng").also { it.mkdirs() }
        fun path(i: Int) = File(dir, "${game}_${version}_$i.png")
        if (idx.values.any { !path(it).exists() }) {
            val bytes = Http.getBytes(url, headers + ("Referer" to "https://www.newgrounds.com/")) ?: return items
            val img = ImageIO.read(bytes.inputStream()) ?: return items
            val w = img.width; val h = img.height
            val maxIdx = idx.values.max()
            val cell = (256 downTo 16).firstOrNull { w % it == 0 && h % it == 0 && (w / it) * (h / it) > maxIdx } ?: return items
            val cols = w / cell
            for (i in idx.values.toSet()) ImageIO.write(img.getSubimage((i % cols) * cell, (i / cols) * cell, cell, cell), "png", path(i))
        }
        return items.map { a -> idx[a.apiName]?.let { a.copy(iconUnlocked = path(it).absolutePath, iconLocked = path(it).absolutePath) } ?: a }
    }
}

@Composable
fun NewgroundsSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(NgPrefs.user) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val linked = lib.games.filter { it.newgroundsAppId.isNotBlank() }

    SettingsLabel("Cuenta")
    SettingsTile(
        "Tu usuario de Newgrounds", "Las medallas se leen de tu página pública de medallas; no hace falta clave ni iniciar sesión.",
        below = {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(user, { user = it; NgPrefs.user = it }, label = { Text("Usuario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        },
    )
    SettingsTile(
        "Si Newgrounds bloquea la petición",
        "Abre tu página de medallas en el navegador, pulsa Ctrl+U, Ctrl+A, Ctrl+C y usa el botón. Se usará esa copia.",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = {
                    val u = Ng.userName(user)
                    if (u.isNotEmpty()) runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://$u.newgrounds.com/stats/medals")) }
                    else msg = "Escribe primero tu usuario."
                }) { Text("Abrir mi página") }
                FilledTonalButton(onClick = { scope.launch { msg = Ng.saveClipboardHtml().fold({ it }, { it.message }) } }) { Text("Pegar HTML") }
            }
        },
        below = { msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } },
    )

    SettingsLabel("Juegos con medallas")
    if (linked.isEmpty()) SettingsTile("Sin juegos vinculados", "En el editor de un juego, pestaña Usuario, pega la URL de Newgrounds (newgrounds.com/portal/view/123456)", null)
    linked.forEach { g ->
        SettingsTile(g.name, "portal/view/${Ng.gameId(g.newgroundsAppId).ifEmpty { g.newgroundsAppId }}" + if (g.achievementsTotal > 0) " · ${g.achievementsDone}/${g.achievementsTotal}" else "", trailing = {
            FilledTonalButton(enabled = !busy, onClick = {
                busy = true; msg = "Leyendo medallas de ${g.name}…"
                scope.launch { msg = lib.fetchAchievements(g.id) ?: "Medallas actualizadas."; busy = false }
            }) { Text("Actualizar") }
        })
    }
}
