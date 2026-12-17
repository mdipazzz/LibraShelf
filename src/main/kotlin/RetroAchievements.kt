@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Usuario y clave de la API de retroachievements.org (Perfil → Ajustes → Clave de API web). */
object RaPrefs {
    private var userS by mutableStateOf(Prefs.str("ra_user"))
    var user: String get() = userS; set(v) { userS = v.trim(); Prefs.put("ra_user", v.trim()) }
    private var keyS by mutableStateOf(Prefs.str("ra_key"))
    var key: String get() = keyS; set(v) { keyS = v.trim(); Prefs.put("ra_key", v.trim()) }
    val ready: Boolean get() = user.isNotBlank() && key.isNotBlank()
}

/** Qué juego de RetroAchievements corresponde a cada juego de la biblioteca. */
class RaLink(val raId: Int, val consoleId: Int, val title: String)

object RaLinks {
    private var tick by mutableIntStateOf(0)
    fun get(gameId: String): RaLink? {
        tick
        val p = Prefs.str("ra_link_$gameId").split('|', limit = 3)
        val id = p.getOrNull(0)?.toIntOrNull() ?: return null
        return RaLink(id, p.getOrNull(1)?.toIntOrNull() ?: 0, p.getOrNull(2) ?: "")
    }
    fun set(gameId: String, l: RaLink?) {
        if (l == null) Prefs.remove("ra_link_$gameId") else Prefs.put("ra_link_$gameId", "${l.raId}|${l.consoleId}|${l.title}")
        tick++
    }
}

class RaGame(val id: Int, val title: String, val numAch: Int)

object Ra {
    /** Consolas más comunes (IDs oficiales de RetroAchievements). */
    val consoles = listOf(
        7 to "NES", 3 to "SNES", 2 to "Nintendo 64", 16 to "GameCube", 19 to "Wii", 4 to "Game Boy", 6 to "Game Boy Color",
        5 to "Game Boy Advance", 18 to "Nintendo DS", 12 to "PlayStation", 21 to "PlayStation 2", 41 to "PSP",
        1 to "Mega Drive / Genesis", 11 to "Master System", 15 to "Game Gear", 9 to "Sega CD", 39 to "Saturn", 40 to "Dreamcast",
        8 to "PC Engine", 27 to "Arcade", 25 to "Atari 2600", 53 to "WonderSwan", 14 to "Neo Geo Pocket",
    )

    private const val BASE = "https://retroachievements.org/API"
    private fun auth() = "z=${enc(RaPrefs.user)}&y=${enc(RaPrefs.key)}&u=${enc(RaPrefs.user)}"
    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** Perfil del usuario: sirve para comprobar que la clave funciona. */
    suspend fun profile(): Result<String> {
        if (!RaPrefs.ready) return Result.failure(Exception("Escribe tu usuario y tu clave de API."))
        val r = Http.getWithStatus("$BASE/API_GetUserProfile.php?${auth()}") ?: return Result.failure(Exception("No se pudo contactar con RetroAchievements."))
        if (r.first == 401 || r.first == 403) return Result.failure(Exception("Usuario o clave incorrectos."))
        return runCatching {
            val o = JSONObject(r.second)
            if (!o.has("User")) throw Exception("Usuario o clave incorrectos.")
            "Conectado como ${o.getString("User")} · ${o.optInt("TotalPoints")} puntos"
        }
    }

    private fun gamesFile(console: Int) = File(AppPaths.dataDir, "ra/games_$console.json")

    /** Lista de juegos de una consola que tienen logros (se guarda una semana). */
    suspend fun games(console: Int): Result<List<RaGame>> = withContext(Dispatchers.IO) {
        val f = gamesFile(console)
        var text = if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7 * 86_400_000L) runCatching { f.readText() }.getOrNull() else null
        if (text == null) {
            if (!RaPrefs.ready) return@withContext Result.failure(Exception("Configura tu usuario y clave en Integraciones → RetroAchievements."))
            text = Http.get("$BASE/API_GetGameList.php?${auth()}&i=$console&f=1")
                ?: return@withContext Result.failure(Exception("No se pudo leer la lista de juegos (¿clave correcta?)."))
            val body: String = text
            runCatching { f.parentFile.mkdirs(); f.writeText(body) }
        }
        val txt: String = text ?: return@withContext Result.failure(Exception("Sin datos."))
        runCatching {
            val a = JSONArray(txt)
            List(a.length()) { a.getJSONObject(it).let { o -> RaGame(o.getInt("ID"), o.getString("Title"), o.optInt("NumAchievements")) } }
        }
    }

    private val dateFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private fun parseDate(s: String?): Long? = s?.takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { LocalDateTime.parse(it.take(19), dateFmt).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull() }

    /** Logros del juego con tu progreso. Se guardan en la misma caché que los de Steam. */
    suspend fun achievements(gameId: String, raId: Int): List<Achievement> = withContext(Dispatchers.IO) {
        if (!RaPrefs.ready) throw Exception("Configura tu usuario y clave en Integraciones → RetroAchievements.")
        val body = Http.get("$BASE/API_GetGameInfoAndUserProgress.php?${auth()}&g=$raId&a=1")
            ?: throw Exception("RetroAchievements no respondió (revisa tu clave).")
        val o = JSONObject(body)
        val ach = o.optJSONObject("Achievements") ?: throw Exception("Este juego no tiene logros en RetroAchievements.")
        val players = o.optInt("NumDistinctPlayers").coerceAtLeast(1)
        val out = ach.keys().asSequence().map { ach.getJSONObject(it) }.sortedBy { it.optInt("DisplayOrder") }.map { a ->
            val badge = a.optString("BadgeName")
            val earned = parseDate(a.optString("DateEarnedHardcore")) ?: parseDate(a.optString("DateEarned"))
            Achievement(
                apiName = a.optString("ID"), name = a.optString("Title"),
                description = a.optString("Description") + (a.optInt("Points").takeIf { it > 0 }?.let { "  ·  $it pts" } ?: ""),
                iconUnlocked = "https://media.retroachievements.org/Badge/$badge.png",
                iconLocked = "https://media.retroachievements.org/Badge/${badge}_lock.png",
                unlocked = earned != null, unlockedAt = earned,
                percent = a.optInt("NumAwardedHardcore") * 100.0 / players,
            )
        }.toList()
        Achievements.write(gameId, out)
        out
    }

    /** Ordena las coincidencias: título igual, que empiece igual, que lo contenga, y el resto por parecido. */
    fun search(list: List<RaGame>, q: String): List<RaGame> {
        val k = Duplicates.key(q)
        if (k.isEmpty()) return list.take(40)
        fun score(g: RaGame): Int {
            val t = Duplicates.key(g.title)
            return when { t == k -> 0; t.startsWith(k) -> 1; k in t -> 2; t in k -> 3; else -> 9 }
        }
        return list.map { it to score(it) }.filter { it.second < 9 }.sortedWith(compareBy({ it.second }, { it.first.title.length })).map { it.first }.take(40)
    }
}

@Composable
fun RetroAchievementsSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(RaPrefs.user) }
    var key by remember { mutableStateOf(RaPrefs.key) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var linking by remember { mutableStateOf<Game?>(null) }

    SettingsLabel("Cuenta")
    SettingsTile(
        "Usuario y clave de API",
        "Tu clave está en retroachievements.org → Perfil → Ajustes → «Clave de API web». Solo se usa para leer tus logros.",
        below = {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it; RaPrefs.user = it }, label = { Text("Usuario") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(key, { key = it; RaPrefs.key = it }, label = { Text("Clave de API web") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(enabled = !busy, onClick = {
                        busy = true; status = "Probando…"
                        scope.launch { status = Ra.profile().fold({ it }, { "Error: ${it.message}" }); busy = false }
                    }) { Text("Probar conexión") }
                    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) }
                }
            }
        },
    )

    SettingsLabel("Avisos en vivo")
    SettingsTile(
        "Logros mientras juegas", RaLive.status,
        trailing = { FilledTonalButton(onClick = { RaLive.test() }) { Text("Probar aviso") } },
    )

    SettingsLabel("Juegos emulados")
    val emulated = lib.games.filter { "Emulado" in it.tags }
    if (emulated.isEmpty()) SettingsTile("Sin juegos emulados", "Añade ROMs desde el botón «+» → Añadir juego emulado, y aparecerán aquí para vincularlos", null)
    emulated.forEach { g ->
        val link = RaLinks.get(g.id)
        SettingsTile(g.name, link?.let { "Vinculado: ${it.title}" + (if (g.achievementsTotal > 0) " · ${g.achievementsDone}/${g.achievementsTotal}" else "") } ?: "Sin vincular", trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (link != null) FilledTonalButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch { status = lib.fetchAchievements(g.id) ?: "Logros actualizados."; busy = false }
                }) { Text("Actualizar") }
                FilledTonalButton(onClick = { linking = g }) { Text(if (link == null) "Vincular" else "Cambiar") }
                if (link != null) IconButton(onClick = { RaLinks.set(g.id, null) }) { Icon(Icons.Rounded.Close, "Quitar vínculo") }
            }
        })
    }
    linking?.let { g -> RaLinkDialog(lib, g) { linking = null } }
}

@Composable
fun RaLinkDialog(lib: Library, game: Game, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var console by remember { mutableStateOf(RaLinks.get(game.id)?.consoleId?.takeIf { it > 0 } ?: Ra.consoles.first().first) }
    var query by remember { mutableStateOf(game.name) }
    var all by remember { mutableStateOf<List<RaGame>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(console) {
        all = null; error = null
        Ra.games(console).fold({ all = it }, { error = it.message; all = emptyList() })
    }
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(32.dp), modifier = Modifier.widthIn(min = 520.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("Vincular «${game.name}»") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Consola", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                Column(Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState())) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Ra.consoles.forEach { (id, name) -> FilterChip(selected = id == console, onClick = { console = id }, label = { Text(name) }) }
                    }
                }
                OutlinedTextField(query, { query = it }, label = { Text("Buscar juego") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val list = all
                when {
                    error != null -> Text(error!!, color = cs.error)
                    list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> {
                        val hits = Ra.search(list, query)
                        if (hits.isEmpty()) Text("Sin coincidencias. Prueba con otro nombre o cambia de consola.", color = cs.onSurfaceVariant)
                        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            hits.forEach { h ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                        RaLinks.set(game.id, RaLink(h.id, console, h.title))
                                        scope.launch { lib.fetchAchievements(game.id) }
                                        onDismiss()
                                    }.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(h.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${h.numAch} logros", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Consolas de RetroAchievements posibles para una ROM, según su extensión y el emulador. */
fun raConsolesFor(emu: Emulator?, rom: File): List<Int> {
    val ext = rom.extension.lowercase()
    val byExt = mapOf(
        "sfc" to 3, "smc" to 3, "swc" to 3, "fig" to 3, "nes" to 7, "fds" to 7, "unf" to 7, "gb" to 4, "gbc" to 6, "gba" to 5,
        "md" to 1, "gen" to 1, "smd" to 1, "sms" to 11, "gg" to 15, "n64" to 2, "z64" to 2, "v64" to 2, "nds" to 18, "pce" to 8,
        "gcm" to 16, "rvz" to 16, "gcz" to 16, "ciso" to 16, "wbfs" to 19, "wad" to 19, "pbp" to 41, "cso" to 41,
    )
    byExt[ext]?.let { return listOf(it) }
    val n = (emu?.name.orEmpty() + " " + File(emu?.exe ?: "").name).lowercase()
    return when {
        "dolphin" in n -> listOf(16, 19)
        "pcsx2" in n -> listOf(21)
        "duckstation" in n -> listOf(12)
        "ppsspp" in n -> listOf(41)
        "mgba" in n -> listOf(5, 6, 4)
        "melonds" in n -> listOf(18)
        else -> listOf(12, 21, 41, 39, 40, 9, 8)
    }
}

/** Busca el juego en RetroAchievements por su nombre y lo enlaza. Devuelve true si lo encontró. */
suspend fun Library.autoLinkRa(g: Game): Boolean {
    if (!RaPrefs.ready || RaLinks.get(g.id) != null) return RaLinks.get(g.id) != null
    val l = EmuLaunch.linkOf(g) ?: return false
    val emu = Emulators.list.firstOrNull { it.id == l.emuId }
    val name = cleanRomName(File(l.rom).nameWithoutExtension)
    for (c in raConsolesFor(emu, File(l.rom))) {
        val list = Ra.games(c).getOrNull() ?: continue
        val hit = Ra.search(list, name).firstOrNull() ?: continue
        RaLinks.set(g.id, RaLink(hit.id, c, hit.title))
        return true
    }
    return false
}
