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
    private data class Unlock(val unlocked: Boolean, val at: Long?)

    private fun roots(): List<File> {
        val appData = System.getenv("APPDATA")?.let { File(it) }
        val pub = File(System.getenv("PUBLIC") ?: "C:\\Users\\Public")
        return listOfNotNull(appData, File(pub, "Documents"))
    }

    private fun candidates(appId: Int): Pair<List<File>, List<File>> {
        val id = appId.toString()
        val appData = System.getenv("APPDATA")?.let { File(it) }
        val docs = File(System.getenv("PUBLIC") ?: "C:\\Users\\Public", "Documents")
        val json = listOfNotNull(
            appData?.let { File(it, "Goldberg SteamEmu Saves/$id/achievements.json") },
            appData?.let { File(it, "GSE Saves/$id/achievements.json") },
        )
        val ini = listOfNotNull(
            File(docs, "Steam/CODEX/$id/achievements.ini"), File(docs, "Steam/RUNE/$id/achievements.ini"),
            File(docs, "Steam/DARKSiDERS/$id/achievements.ini"), File(docs, "OnlineFix/$id/Stats/Achievements.ini"),
            appData?.let { File(it, "Steam/CODEX/$id/achievements.ini") }, appData?.let { File(it, "Steam/RUNE/$id/achievements.ini") },
        )
        return json to ini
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
        val (jsons, inis) = candidates(appId)
        val state = LinkedHashMap<String, Unlock>(); var found = false
        for (f in jsons.filter { it.exists() }) runCatching { state.putAll(readJson(f)); found = true }
        for (f in inis.filter { it.exists() }) runCatching { state.putAll(readIni(f)); found = true }
        if (!found) return@withContext null
        val schema = synchronized(schemaMem) { if (schemaMem.containsKey(appId)) schemaMem[appId] else null }
            ?: (schemaNearExe(exePath) ?: schemaWeb(appId)).also { sc -> if (sc != null) synchronized(schemaMem) { schemaMem[appId] = sc } }
        val base = schema ?: state.keys.map { Achievement(it, it) }
        base.map { a -> state[a.apiName]?.let { a.copy(unlocked = it.unlocked, unlockedAt = it.at) } ?: a }
    }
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
