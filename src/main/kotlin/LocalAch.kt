import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Logros de juegos que no vienen de Steam (juegos manuales con emuladores de Steam): se lee el progreso que guardan
 * Goldberg / GSE, CODEX, RUNE, DARKSiDERS u OnlineFix, y los nombres, descripciones e iconos del esquema del juego.
 */
object LocalEmuAch {
    private val schemaMem = HashMap<Int, List<Achievement>>()
    private val pctMem = HashMap<Int, Map<String, Double>>()
    private data class Unlock(val unlocked: Boolean, val at: Long?)

    private val SKIP = setOf("packages", "microsoft", "google", "mozilla", "npm", "code", "discord", "jetbrains", "temp", "pip", "nvidia", "nvidia corporation",
        "chrome", "edge", "slack", "spotify", "teams", "zoom", "obs-studio", "librashelf", "steam", "epic", "gradle", "kotlin")
    private val found = java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, List<File>>>()

    private fun scanRoots(): List<File> = listOfNotNull(
        System.getenv("APPDATA"), System.getenv("PROGRAMDATA"), System.getenv("LOCALAPPDATA"),
        (System.getenv("PUBLIC") ?: "C:\\Users\\Public") + "\\Documents",
        System.getenv("USERPROFILE")?.let { "$it\\Documents" }, System.getenv("USERPROFILE")?.let { "$it\\Documents\\My Games" },
    ).map { File(it) }.filter { it.isDirectory }

    private fun findDirs(root: File, id: String, depth: Int, out: MutableList<File>) {
        if (depth < 0) return
        val kids = root.listFiles { f -> f.isDirectory } ?: return
        for (k in kids) {
            if (k.name == id) { out.add(k); continue }
            if (depth > 0 && k.name.lowercase() !in SKIP) findDirs(k, id, depth - 1, out)
        }
    }

    private fun achFilesIn(dir: File, depth: Int = 3): List<File> {
        val out = ArrayList<File>()
        fun walk(d: File, left: Int) {
            for (f in d.listFiles() ?: return) {
                if (f.isDirectory) { if (left > 0) walk(f, left - 1) }
                else if (f.name.equals("achievements.ini", true) || f.name.equals("achievements.json", true)) out.add(f)
            }
        }
        walk(dir, depth); return out
    }

    /** Archivos de progreso de logros de este AppID en el equipo (se busca una vez y se recuerda; si no hay, se reintenta cada minuto). */
    fun files(appId: Int): List<File> {
        val now = System.currentTimeMillis()
        found[appId]?.let { (at, list) -> if (list.isNotEmpty() && list.all { it.exists() } || now - at < 60_000) return list }
        val dirs = ArrayList<File>()
        for (r in scanRoots()) findDirs(r, appId.toString(), 3, dirs)
        val list = dirs.flatMap { achFilesIn(it) }.distinct()
        found[appId] = now to list
        return list
    }

    private fun readJson(f: File): Map<String, Unlock> {
        val o = JSONObject(f.readText())
        return o.keys().asSequence().associateWith { k ->
            val a = o.optJSONObject(k)
            Unlock(a?.optBoolean("earned") == true, a?.optLong("earned_time")?.takeIf { it > 0 }?.let { it * 1000 })
        }
    }

    private fun readIni(f: File): Map<String, Unlock> {
        val out = LinkedHashMap<String, Unlock>()
        var sec: String? = null; var done = false; var at: Long? = null
        fun flush() { sec?.let { s -> if (!s.equals("SteamAchievements", true) && !s.equals("Stats", true) && !s.equals("Steam", true)) out[s] = Unlock(done, at) } }
        for (raw in f.readLines()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) { flush(); sec = line.substring(1, line.length - 1); done = false; at = null; continue }
            val i = line.indexOf('='); if (i <= 0) continue
            val k = line.substring(0, i).trim().lowercase(); val v = line.substring(i + 1).trim()
            when (k) {
                "achieved" -> done = v == "1" || v.equals("true", true)
                "unlocktime", "timestamp", "time" -> at = v.toLongOrNull()?.takeIf { it > 0 }?.let { if (it < 100_000_000_000L) it * 1000 else it }
            }
        }
        flush()
        return out
    }

    /** Busca `steam_settings/achievements.json` (esquema de Goldberg) junto al juego, subiendo hasta 4 carpetas. */
    private fun schemaNearExe(exePath: String?): List<Achievement>? {
        var dir = exePath?.let { File(it).parentFile } ?: return null
        repeat(5) {
            val f = File(dir, "steam_settings/achievements.json")
            if (f.exists()) return runCatching {
                val a = JSONArray(f.readText())
                List(a.length()) { i ->
                    val o = a.getJSONObject(i)
                    fun icon(n: String) = o.optString(n).takeIf { it.isNotBlank() }?.let { p -> File(dir, "steam_settings/$p").takeIf { it.exists() }?.absolutePath ?: p }
                    val api = o.getString("name")
                    val dn = o.opt("displayName").let { if (it is JSONObject) (it.optString("spanish").ifBlank { it.optString("english") }) else it?.toString() }
                    val ds = o.opt("description").let { if (it is JSONObject) (it.optString("spanish").ifBlank { it.optString("english") }) else it?.toString() }
                    Achievement(api, dn?.ifBlank { null } ?: api, ds ?: "", icon("icon"), icon("icongray"))
                }
            }.getOrNull()
            dir = dir.parentFile ?: return null
        }
        return null
    }

    private suspend fun schemaWeb(appId: Int): List<Achievement>? {
        val key = SteamAccount.apiKey.takeIf { it.isNotBlank() } ?: return null
        val s = Http.get("https://api.steampowered.com/ISteamUserStats/GetSchemaForGame/v2/?key=$key&appid=$appId&l=spanish") ?: return null
        return runCatching {
            val a = JSONObject(s).getJSONObject("game").getJSONObject("availableGameStats").getJSONArray("achievements")
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Achievement(o.getString("name"), o.optString("displayName").ifBlank { o.getString("name") }, o.optString("description"),
                    o.optString("icon").ifBlank { null }, o.optString("icongray").ifBlank { null })
            }
        }.getOrNull()
    }

    /** Null si no hay ningún archivo de progreso de un emulador de Steam para este AppID. */
    suspend fun read(appId: Int, exePath: String?): List<Achievement>? = withContext(Dispatchers.IO) {
        val fs = files(appId)
        if (fs.isEmpty()) return@withContext null
        val state = LinkedHashMap<String, Unlock>()
        for (f in fs) runCatching { state.putAll(if (f.extension.equals("json", true)) readJson(f) else readIni(f)) }
        if (state.isEmpty()) return@withContext null
        val schema = synchronized(schemaMem) { if (schemaMem.containsKey(appId)) schemaMem[appId] else null }
            ?: (schemaNearExe(exePath) ?: schemaWeb(appId)).also { sc -> if (sc != null) synchronized(schemaMem) { schemaMem[appId] = sc } }
        val pct = synchronized(pctMem) { pctMem[appId] } ?: runCatching { Achievements.percentages(appId) }.getOrDefault(emptyMap())
            .also { if (it.isNotEmpty()) synchronized(pctMem) { pctMem[appId] = it } }
        val base = schema ?: (if (pct.isNotEmpty()) pct.keys.filter { it in state || true }.map { Achievement(it, it) } else state.keys.map { Achievement(it, it) })
        base.map { a ->
            val u = state[a.apiName]
            a.copy(unlocked = u?.unlocked ?: false, unlockedAt = u?.at, percent = pct[a.apiName] ?: a.percent)
        }
    }

    /** Archivos que hay que vigilar para detectar logros nuevos (fecha de modificación). */
    fun stamp(appId: Int): Long = files(appId).sumOf { it.lastModified() + it.length() }
}

/** Vincula un juego manual a un AppID de Steam para poder ver sus logros. */
@Composable
fun SteamLinkDialog(lib: Library, game: Game, onDismiss: () -> Unit, onLinked: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var term by remember { mutableStateOf(game.name) }
    var results by remember { mutableStateOf<List<Pair<Int, String>>>(emptyList()) }
    var manual by remember { mutableStateOf(game.steamAppId?.toString() ?: "") }
    var busy by remember { mutableStateOf(false) }

    fun link(id: Int) { lib.update(game.copy(steamAppId = id)); onLinked(); onDismiss() }

    LaunchedEffect(term) {
        if (term.isBlank()) { results = emptyList(); return@LaunchedEffect }
        delay(450); busy = true
        results = withContext(Dispatchers.IO) {
            runCatching {
                val body = Http.get("https://store.steampowered.com/api/storesearch/?term=" + java.net.URLEncoder.encode(term, "UTF-8") + "&l=spanish&cc=us") ?: return@runCatching emptyList()
                val a = JSONObject(body).optJSONArray("items") ?: return@runCatching emptyList()
                List(a.length()) { a.getJSONObject(it).let { o -> o.getInt("id") to o.getString("name") } }
            }.getOrDefault(emptyList())
        }
        busy = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vincular con Steam") },
        text = {
            Column(Modifier.widthIn(min = 380.dp).heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Elige el juego de Steam para leer sus logros. Si usas un emulador de Steam (Goldberg, CODEX, RUNE, OnlineFix…), se leen los logros que guarda en este equipo.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                OutlinedTextField(term, { term = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Buscar en Steam") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) })
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(results, key = { it.first }) { (id, name) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { link(id) }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), maxLines = 1)
                            Text("$id", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(manual, { manual = it.filter(Char::isDigit) }, Modifier.weight(1f), singleLine = true, label = { Text("o escribe el AppID") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
                    FilledTonalButton(enabled = manual.toIntOrNull() != null, onClick = { manual.toIntOrNull()?.let { link(it) } }) { Text("Vincular") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}


private val autoTried = java.util.Collections.synchronizedSet(HashSet<String>())
private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

/**
 * Para un juego que no es de Steam y no tiene ninguna fuente de logros: busca su nombre en Steam y, solo si hay progreso
 * de un emulador de Steam en este equipo, lo vincula solo. Si no encuentra nada, no cambia nada y la tarjeta no aparece.
 */
suspend fun Library.autoLinkSteamAch(gameId: String) {
    val g = byId(gameId) ?: return
    if (g.source == GameSource.steam || g.steamAppId != null || g.newgroundsAppId.isNotBlank()) return
    if (RaLinks.get(g.id) != null || EmuLaunch.linkOf(g) != null) return
    if (!autoTried.add(g.id)) return
    runCatching {
        val body = Http.get("https://store.steampowered.com/api/storesearch/?term=" + java.net.URLEncoder.encode(g.name, "UTF-8") + "&l=spanish&cc=us") ?: return
        val a = JSONObject(body).optJSONArray("items") ?: return
        val cands = List(a.length()) { a.getJSONObject(it).let { o -> o.getInt("id") to o.getString("name") } }.take(5)
        val n = norm(g.name)
        val ordered = cands.filter { norm(it.second) == n } + cands.filter { norm(it.second) != n && (norm(it.second).contains(n) || n.contains(norm(it.second))) }
        for ((id, _) in ordered) {
            if (LocalEmuAch.read(id, g.exePath) != null) {
                byId(gameId)?.let { update(it.copy(steamAppId = id)) }
                fetchAchievements(gameId)
                return
            }
        }
    }
}
