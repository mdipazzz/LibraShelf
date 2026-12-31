import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.Event
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Achievement(
    val apiName: String,
    val name: String,
    val description: String = "",
    val iconUnlocked: String? = null,
    val iconLocked: String? = null,
    val unlocked: Boolean = false,
    val unlockedAt: Long? = null,
    val percent: Double? = null,
) {
    val icon: String? get() = if (unlocked) iconUnlocked ?: iconLocked else iconLocked ?: iconUnlocked
}

object Achievements {
    private fun cacheFile(gameId: String) =
        File(AppPaths.dataDir, "achievements/" + gameId.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun readCache(gameId: String): List<Achievement>? = runCatching {
        val f = cacheFile(gameId); if (!f.exists()) return null
        val a = JSONArray(f.readText())
        List(a.length()) {
            val o = a.getJSONObject(it)
            Achievement(o.getString("apiName"), o.getString("name"), o.optString("description"),
                o.optString("iconUnlocked").ifEmpty { null }, o.optString("iconLocked").ifEmpty { null },
                o.optBoolean("unlocked"), o.optLong("unlockedAt").takeIf { t -> t > 0 },
                if (o.has("percent")) o.getDouble("percent") else null)
        }
    }.getOrNull()

    fun write(gameId: String, list: List<Achievement>) { writeCache(gameId, list) }

    private fun writeCache(gameId: String, list: List<Achievement>) = runCatching {
        val f = cacheFile(gameId); f.parentFile.mkdirs()
        f.writeText(JSONArray(list.map {
            JSONObject().put("apiName", it.apiName).put("name", it.name).put("description", it.description)
                .put("iconUnlocked", it.iconUnlocked ?: "").put("iconLocked", it.iconLocked ?: "")
                .put("unlocked", it.unlocked).put("unlockedAt", it.unlockedAt ?: 0L)
                .also { o -> it.percent?.let { p -> o.put("percent", p) } }
        }).toString())
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")

    private fun tag(b: String, t: String) =
        Regex("<$t>(?:<!\\[CDATA\\[)?(.*?)(?:]]>)?</$t>", RegexOption.DOT_MATCHES_ALL).find(b)?.groupValues?.get(1)?.trim()

    private val pctMem = HashMap<Int, Pair<Long, Map<String, Double>>>()
    private const val PCT_TTL = 86_400_000L   // 24 h

    private fun pctFile(appId: Int) = File(AppPaths.dataDir, "achievements/pct_$appId.json")

    private fun readPctDisk(appId: Int, maxAge: Long): Map<String, Double>? = runCatching {
        val f = pctFile(appId)
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() > maxAge) return null
        val o = JSONObject(f.readText())
        o.keys().asSequence().associateWith { o.getDouble(it) }
    }.getOrNull().takeIf { !it.isNullOrEmpty() }

    private fun writePctDisk(appId: Int, pct: Map<String, Double>) = runCatching {
        val f = pctFile(appId); f.parentFile.mkdirs()
        f.writeText(JSONObject(pct).toString())
    }

    /** Porcentajes ya cacheados (memoria o disco), sin esperar a la red. */
    fun cachedPercentages(appId: Int): Map<String, Double> {
        val now = System.currentTimeMillis()
        synchronized(pctMem) {
            pctMem[appId]?.let { (at, m) -> if (m.isNotEmpty() && now - at < PCT_TTL) return m }
        }
        return readPctDisk(appId, Long.MAX_VALUE) ?: emptyMap()
    }

    /** Los AppID de Steam usan MAYÚSCULAS; los emuladores y Steam Community a veces minúsculas. */
    fun pctFor(pct: Map<String, Double>, apiName: String): Double? =
        pct[apiName] ?: pct[apiName.uppercase()] ?: pct[apiName.lowercase()]

    /** Une logros desbloqueados de varias fuentes (sin distinguir mayúsculas) sin perder progreso ya conseguido. */
    fun mergeUnlocks(base: List<Achievement>, vararg extras: List<Achievement>?): List<Achievement> {
        val by = HashMap<String, Achievement>()
        for (list in extras) for (a in list ?: emptyList()) {
            val k = a.apiName.uppercase()
            val prev = by[k]
            by[k] = if (prev == null || (!prev.unlocked && a.unlocked)) a else prev
        }
        return base.map { a ->
            val e = by[a.apiName.uppercase()]
            if (e == null) a
            else a.copy(
                unlocked = a.unlocked || e.unlocked,
                unlockedAt = a.unlockedAt ?: e.unlockedAt.takeIf { e.unlocked },
                percent = a.percent ?: e.percent,
            )
        }
    }

    /** Porcentajes globales de Steam; se guardan en disco para calcular rareza también sin conexión. */
    suspend fun percentages(appId: Int): Map<String, Double> {
        val now = System.currentTimeMillis()
        synchronized(pctMem) {
            pctMem[appId]?.let { (at, m) -> if (m.isNotEmpty() && now - at < PCT_TTL) return m }
        }
        readPctDisk(appId, PCT_TTL)?.let { m ->
            synchronized(pctMem) { pctMem[appId] = now to m }
            return m
        }
        val body = Http.get("https://api.steampowered.com/ISteamUserStats/GetGlobalAchievementPercentagesForApp/v2/?gameid=$appId")
            ?: return readPctDisk(appId, Long.MAX_VALUE) ?: emptyMap()
        val pct = runCatching {
            val a = JSONObject(body).getJSONObject("achievementpercentages").getJSONArray("achievements")
            (0 until a.length()).associate { a.getJSONObject(it).getString("name") to a.getJSONObject(it).optString("percent").toDouble() }
        }.getOrDefault(emptyMap())
        if (pct.isEmpty()) return readPctDisk(appId, Long.MAX_VALUE) ?: emptyMap()
        synchronized(pctMem) { pctMem[appId] = now to pct }
        writePctDisk(appId, pct)
        return pct
    }

    /** Perfil público (sin API key). */
    private suspend fun fromCommunity(steamId: String, appId: Int): List<Achievement> {
        val xml = Http.get("https://steamcommunity.com/profiles/$steamId/stats/$appId/?xml=1&l=spanish")
            ?: throw Exception("No se pudo contactar con Steam Community.")
        if (xml.contains("<error>")) throw Exception((tag(xml, "error") ?: "Steam no devolvió los logros.") + " (revisa que tu perfil y los detalles de juego sean públicos).")
        val out = Regex("<achievement\\b([^>]*)>(.*?)</achievement>", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { m ->
            val b = m.groupValues[2]
            val name = tag(b, "name")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Achievement(tag(b, "apiname") ?: name, unescape(name), unescape(tag(b, "description") ?: ""),
                tag(b, "iconClosed"), tag(b, "iconOpen"), m.groupValues[1].contains("closed=\"1\""),
                tag(b, "unlockTimestamp")?.toLongOrNull()?.takeIf { it > 0 }?.let { it * 1000 })
        }.toList()
        if (out.isEmpty()) throw Exception("Steam no devolvió logros para este juego (AppID $appId).")
        return out
    }

    /** Web API con tu key (sirve con el perfil privado). */
    private suspend fun fromWeb(steamId: String, appId: Int, key: String): List<Achievement> {
        val body = Http.get("https://api.steampowered.com/ISteamUserStats/GetPlayerAchievements/v1/?key=$key&steamid=$steamId&appid=$appId&l=spanish")
            ?: throw Exception("La Web API rechazó la petición (key inválida o estadísticas privadas).")
        val list = JSONObject(body).optJSONObject("playerstats")?.optJSONArray("achievements")
            ?: throw Exception("La Web API no devolvió logros.")
        val icons = HashMap<String, Pair<String?, String?>>()
        Http.get("https://api.steampowered.com/ISteamUserStats/GetSchemaForGame/v2/?key=$key&appid=$appId&l=spanish")?.let { s ->
            runCatching {
                val a = JSONObject(s).getJSONObject("game").getJSONObject("availableGameStats").getJSONArray("achievements")
                for (i in 0 until a.length()) a.getJSONObject(i).let { icons[it.getString("name")] = it.optString("icon") to it.optString("icongray") }
            }
        }
        return List(list.length()) {
            val a = list.getJSONObject(it); val api = a.getString("apiname")
            Achievement(api, a.optString("name").ifEmpty { api }, a.optString("description"),
                icons[api]?.first, icons[api]?.second, a.optInt("achieved") == 1,
                a.optLong("unlocktime").takeIf { t -> t > 0 }?.let { t -> t * 1000 })
        }
    }

    /** Progreso online de Steam sin pedir porcentajes (para vigilar en tiempo real); fusiona con caché y local. */
    suspend fun online(gameId: String, appId: Int, exePath: String? = null): List<Achievement>? = withContext(Dispatchers.IO) {
        val sid = SteamAccount.id.takeIf { it.isNotBlank() } ?: return@withContext null
        val fromNet = runCatching { fromCommunity(sid, appId) }.getOrElse {
            if (SteamAccount.apiKey.isNotBlank()) runCatching { fromWeb(sid, appId, SteamAccount.apiKey) }.getOrNull() else null
        } ?: return@withContext null
        val local = LocalEmuAch.read(appId, exePath) ?: SteamLocalAch.read(appId)
        val pct = cachedPercentages(appId)
        val items = mergeUnlocks(fromNet, readCache(gameId), local)
        val out = if (pct.isEmpty()) items else items.map { it.copy(percent = pctFor(pct, it.apiName) ?: it.percent) }
        writeCache(gameId, out)
        out
    }

    suspend fun fetch(gameId: String, appId: Int, exePath: String? = null): List<Achievement> = withContext(Dispatchers.IO) {
        val id = SteamAccount.id.takeIf { it.isNotBlank() }
        val errors = mutableListOf<String>()
        var items: List<Achievement>? = null
        if (id != null) {
            items = runCatching { fromCommunity(id, appId) }.getOrElse { errors += it.message ?: ""; null }
            if (items == null && SteamAccount.apiKey.isNotBlank())
                items = runCatching { fromWeb(id, appId, SteamAccount.apiKey) }.getOrElse { errors += it.message ?: ""; null }
        }
        val local = LocalEmuAch.read(appId, exePath) ?: SteamLocalAch.read(appId)
        // Último recurso: los archivos que el cliente de Steam guarda en este equipo (sirve con perfil privado).
        if (items == null) items = local?.also { errors.clear() }
        if (items == null) throw Exception(
            (if (id == null) listOf("Inicia sesión con Steam en Configuración → Cuenta → Steam.") else errors.filter { it.isNotBlank() } +
                "Tampoco hay datos locales de Steam para este juego (ábrelo una vez en Steam).").joinToString("\n"))
        // Nunca borres desbloqueos locales al sincronizar con Steam (y los AppID no distinguen mayúsculas en las claves).
        items = mergeUnlocks(items, readCache(gameId), local)
        val pct = percentages(appId)
        if (pct.isNotEmpty()) items = items.map { it.copy(percent = pctFor(pct, it.apiName) ?: it.percent) }
        writeCache(gameId, items)
        items
    }
}

/** Descarga los logros de un juego, los guarda y actualiza el contador del juego. Devuelve un error o null. */
suspend fun Library.fetchAchievements(gameId: String): String? {
    val g = byId(gameId) ?: return null
    if (g.newgroundsAppId.isNotBlank()) return try {
        val list = Ng.medals(gameId, g.newgroundsAppId)
        update(g.copy(achievementsDone = list.count { it.unlocked }, achievementsTotal = list.size))
        null
    } catch (e: Exception) { e.message ?: "Error al leer las medallas." }
    if (RaLinks.get(gameId) == null) autoLinkRa(g)
    RaLinks.get(gameId)?.let { ra ->
        return try {
            val list = Ra.achievements(gameId, ra.raId)
            update(g.copy(achievementsDone = list.count { it.unlocked }, achievementsTotal = list.size))
            null
        } catch (e: Exception) { e.message ?: "Error al leer los logros." }
    }
    if (EmuLaunch.linkOf(g) != null && g.steamAppId == null) return if (!RaPrefs.ready)
        "Configura tu usuario y clave en Integraciones → RetroAchievements."
    else "No encontré «${g.name}» en RetroAchievements (o no tiene logros). Puedes enlazarlo a mano desde Editar."
    val appId = g.steamAppId ?: return "Este juego no es de Steam."
    return try {
        val list = Achievements.fetch(gameId, appId, g.exePath)
        update(g.copy(achievementsDone = list.count { it.unlocked }, achievementsTotal = list.size))
        null
    } catch (e: Exception) { e.message ?: "Error al leer los logros." }
}

enum class AchShape(val label: String) {
    circle("Círculo"), squircle("Squircle"), rounded("Redondeado"), cookie("Galleta"),
    flower("Flor"), hexagon("Hexágono"), diamond("Diamante")
}

private fun polarShape(radius: (Float, Float) -> Float): Shape = GenericShape { size, _ ->
    val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
    val r = minOf(size.width, size.height) / 2
    for (i in 0..240) {
        val t = i / 240f * 2f * Math.PI.toFloat()
        val rr = radius(t, r)
        val x = c.x + kotlin.math.cos(t) * rr; val y = c.y + kotlin.math.sin(t) * rr
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun polygonShape(sides: Int): Shape = GenericShape { size, _ ->
    val c = androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2)
    val r = minOf(size.width, size.height) / 2
    for (i in 0 until sides) {
        val t = (-Math.PI / 2 + i * 2 * Math.PI / sides).toFloat()
        val x = c.x + kotlin.math.cos(t) * r; val y = c.y + kotlin.math.sin(t) * r
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private val squircleShape = polarShape { t, r ->
    val cx = kotlin.math.abs(kotlin.math.cos(t)); val sy = kotlin.math.abs(kotlin.math.sin(t))
    r / Math.pow((Math.pow(cx.toDouble(), 4.0) + Math.pow(sy.toDouble(), 4.0)), 0.25).toFloat()
}

fun AchShape.toShape(): Shape = when (this) {
    AchShape.circle -> CircleShape
    AchShape.rounded -> RoundedCornerShape(percent = 28)
    AchShape.squircle -> squircleShape
    AchShape.cookie -> wavyShape(9, 0.07f)
    AchShape.flower -> wavyShape(6, 0.16f)
    AchShape.hexagon -> polygonShape(6)
    AchShape.diamond -> polygonShape(4)
}

/** Ajustes de la pantalla de logros (se guardan en Prefs). */
object AchPrefs {
    private var shapeS by mutableStateOf(runCatching { AchShape.valueOf(Prefs.str("achShape", "cookie")) }.getOrDefault(AchShape.cookie))
    var shape: AchShape get() = shapeS; set(v) { shapeS = v; Prefs.put("achShape", v.name) }
    private var sizeS by mutableFloatStateOf(Prefs.double("achIconSize", 64.0).toFloat())
    var iconSize: Float get() = sizeS; set(v) { sizeS = v; Prefs.put("achIconSize", v.toDouble()) }
    private var gridS by mutableStateOf(Prefs.bool("achGrid", false))
    var grid: Boolean get() = gridS; set(v) { gridS = v; Prefs.put("achGrid", v) }
    private var descS by mutableStateOf(Prefs.bool("achDesc", true))
    var descriptions: Boolean get() = descS; set(v) { descS = v; Prefs.put("achDesc", v) }
    private var dateS by mutableStateOf(Prefs.bool("achDates", true))
    var dates: Boolean get() = dateS; set(v) { dateS = v; Prefs.put("achDates", v) }
    private var rarS by mutableStateOf(Prefs.bool("achRarity", true))
    var rarity: Boolean get() = rarS; set(v) { rarS = v; Prefs.put("achRarity", v) }
    private var dimS by mutableStateOf(Prefs.bool("achDim", true))
    var dimLocked: Boolean get() = dimS; set(v) { dimS = v; Prefs.put("achDim", v) }
    private var ringS by mutableStateOf(Prefs.bool("achRing", true))
    var ring: Boolean get() = ringS; set(v) { ringS = v; Prefs.put("achRing", v) }
}

@Composable
fun AchIcon(a: Achievement, size: Dp, shapeOverride: Shape? = null) {
    val cs = MaterialTheme.colorScheme
    val shape = shapeOverride ?: AchPrefs.shape.toShape()
    val img by rememberImage(a.icon, (size.value * 2).toInt().coerceAtLeast(64))
    val dim = !a.unlocked && AchPrefs.dimLocked
    Box(
        Modifier.size(size).let { if (AchPrefs.ring && a.unlocked) it.border(maxOf(2f, size.value * 0.045f).dp, cs.primary, shape) else it }
            .clip(shape).background(if (a.unlocked) cs.primaryContainer else cs.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val l = img
        if (l != null) Image(
            l.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().alpha(if (dim) 0.55f else 1f),
            colorFilter = if (dim) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null,
        ) else Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(size * 0.5f), tint = if (a.unlocked) cs.onPrimaryContainer else cs.onSurfaceVariant)
    }
}

@Composable
private fun RarityChip(p: Double) {
    val cs = MaterialTheme.colorScheme
    val (label, bg, fg) = when {
        p < 5 -> Triple("Ultra raro", cs.tertiary, cs.onTertiary)
        p < 15 -> Triple("Muy raro", cs.tertiaryContainer, cs.onTertiaryContainer)
        p < 40 -> Triple("Poco común", cs.secondaryContainer, cs.onSecondaryContainer)
        else -> Triple("Común", cs.surfaceContainerHighest, cs.onSurfaceVariant)
    }
    Box(Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text("%.1f %% · %s".format(p, label), style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

private enum class AchFilter(val label: String) { all("Todos"), done("Conseguidos"), locked("Pendientes") }
private enum class AchSort(val label: String) { steam("Orden de Steam"), rarest("Más raros primero"), recent("Más recientes"), byName("Nombre") }

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun AchievementsScreen(lib: Library, gameId: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val game = lib.byId(gameId)
    if (game == null) { LaunchedEffect(Unit) { onBack() }; return }
    val scope = rememberCoroutineScope()
    var items by remember(gameId) { mutableStateOf(Achievements.readCache(gameId) ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(AchFilter.all) }
    var sort by remember { mutableStateOf(AchSort.steam) }
    var sortMenu by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    var linkOpen by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true; error = null
        scope.launch {
            error = lib.fetchAchievements(gameId)
            Achievements.readCache(gameId)?.let { items = it }
            loading = false
        }
    }
    LaunchedEffect(gameId) { if (items.isEmpty() && (game.steamAppId != null || (RaLinks.get(game.id) != null || EmuLaunch.linkOf(game) != null) || game.newgroundsAppId.isNotBlank())) refresh() }

    val done = items.count { it.unlocked }
    val isSteam = game.steamAppId != null || game.source == GameSource.steam
    fun sortLabel(s: AchSort) = if (s == AchSort.steam && !isSteam) "Orden original" else s.label
    val rarest = items.filter { it.unlocked && it.percent != null }.minByOrNull { it.percent!! }
    val shown = remember(items, filter, sort) {
        items.filter { when (filter) { AchFilter.all -> true; AchFilter.done -> it.unlocked; AchFilter.locked -> !it.unlocked } }
            .let { l ->
                when (sort) {
                    AchSort.steam -> l
                    AchSort.rarest -> l.sortedBy { it.percent ?: 101.0 }
                    AchSort.recent -> l.sortedByDescending { it.unlockedAt ?: -1L }
                    AchSort.byName -> l.sortedBy { it.name.lowercase() }
                }
            }
    }
    val fmt = remember { DateTimeFormatter.ofPattern("d/M/yyyy") }
    fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(fmt)

    val hero by rememberImage(game.heroSrc(), 1800)
    Surface(color = cs.surface, modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
        if (Backdrop.mode != BackdropMode.blur) Box(Modifier.fillMaxWidth().height(320.dp)) {
            ScreenBackdrop(game.heroSrc(), Modifier.fillMaxSize())
            // Se corta con un degradado hacia el fondo, igual que el desenfoque.
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Transparent, 0.95f to cs.surface, 1f to cs.surface)))
        }
        else Box(Modifier.fillMaxWidth().height(320.dp)) {
            hero?.let { Image(it.image, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize().blur(UiSettings.heroBlur.dp)) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.45f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color.Transparent, 0.95f to cs.surface, 1f to cs.surface)))
        }
        Column(Modifier.fillMaxSize().padding(24.dp, 16.dp, 24.dp, 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Logros", style = tp.headlineSmall, color = cs.onSurface)
                    Text(game.name, style = tp.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(enabled = !loading && (game.steamAppId != null || (RaLinks.get(game.id) != null || EmuLaunch.linkOf(game) != null) || game.newgroundsAppId.isNotBlank()), onClick = { refresh() }) {
                    Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Actualizar")
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { custom = !custom }) {
                    Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Personalizar")
                }
            }
            Spacer(Modifier.height(16.dp))
            if (loading) { LinearWavyProgressIndicator(Modifier.fillMaxWidth()); Spacer(Modifier.height(12.dp)) }

            AnimatedVisibility(custom) {
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Forma del icono", style = tp.titleSmall, color = cs.onSurface)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AchShape.entries.forEach { s ->
                            val sel = s == AchPrefs.shape
                            Column(
                                Modifier.clip(RoundedCornerShape(20.dp)).background(if (sel) cs.secondaryContainer else cs.surfaceContainerHighest)
                                    .clickable { AchPrefs.shape = s }.padding(12.dp, 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.size(40.dp).clip(s.toShape()).background(if (sel) cs.primary else cs.outline))
                                Spacer(Modifier.height(4.dp))
                                Text(s.label, style = tp.labelMedium, color = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tamaño del icono: ${AchPrefs.iconSize.toInt()}", style = tp.bodyMedium, color = cs.onSurface, modifier = Modifier.width(170.dp))
                        Slider(AchPrefs.iconSize, { AchPrefs.iconSize = it }, valueRange = 40f..120f, modifier = Modifier.widthIn(max = 360.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        @Composable fun opt(label: String, v: Boolean, set: (Boolean) -> Unit) =
                            Row(verticalAlignment = Alignment.CenterVertically) { Switch(v, set); Spacer(Modifier.width(8.dp)); Text(label, style = tp.bodyMedium, color = cs.onSurface) }
                        opt("Descripciones", AchPrefs.descriptions) { AchPrefs.descriptions = it }
                        opt("Fechas", AchPrefs.dates) { AchPrefs.dates = it }
                        opt("Rareza", AchPrefs.rarity) { AchPrefs.rarity = it }
                        opt("Atenuar pendientes", AchPrefs.dimLocked) { AchPrefs.dimLocked = it }
                        opt("Anillo en conseguidos", AchPrefs.ring) { AchPrefs.ring = it }
                    }
                }
            }

            error?.let { Text(it, color = cs.error, style = tp.bodyMedium, modifier = Modifier.padding(vertical = 8.dp)) }
            if (error != null && game.source != GameSource.steam) TextButton(onClick = { linkOpen = true }) { Text("Vincular con otro juego de Steam") }
            if (linkOpen) SteamLinkDialog(lib, game, { linkOpen = false }) { refresh() }
            if (items.isEmpty() && !loading && error == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(88.dp).clip(ExpressiveShapes.Cookie9).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(40.dp), tint = cs.onPrimaryContainer)
                        }
                        Spacer(Modifier.height(12.dp))
                        val noSource = game.steamAppId == null && RaLinks.get(game.id) == null && EmuLaunch.linkOf(game) == null && game.newgroundsAppId.isBlank()
                        Text(if (noSource) "Solo los juegos de Steam, RetroAchievements o Newgrounds tienen logros." else "Sin logros todavía.", color = cs.onSurfaceVariant)
                        if (game.source != GameSource.steam) {
                            Spacer(Modifier.height(10.dp))
                            FilledTonalButton(onClick = { linkOpen = true }) { Text("Vincular con Steam") }
                        }
                    }
                }
            }
            if (items.isNotEmpty()) {
                // Resumen
                val lastUnlock = items.mapNotNull { it.unlockedAt }.maxOrNull()
                val pct = done * 100 / items.size
                val allDone = done == items.size
                val prog by animateFloatAsState(done.toFloat() / items.size, tween(700))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh.copy(alpha = 0.92f)).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(60.dp).clip(ExpressiveShapes.Cookie9).background(if (allDone) cs.tertiary else cs.primaryContainer), contentAlignment = Alignment.Center) {
                            Text("$pct%", style = tp.titleMedium, color = if (allDone) cs.onTertiary else cs.onPrimaryContainer)
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text("$done", style = tp.headlineMedium, color = cs.onSurface)
                                Text(" / ${items.size} logros", style = tp.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 3.dp))
                            }
                            androidx.compose.material3.LinearProgressIndicator(
                                progress = { prog }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(8.dp).clip(CircleShape),
                                color = if (allDone) cs.tertiary else cs.primary, trackColor = cs.surfaceContainerHighest,
                            )
                            Text(if (allDone) "¡Lo conseguiste todo!" else "${items.size - done} pendientes" + (lastUnlock?.let { " · último ${date(it)}" } ?: ""),
                                style = tp.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                    if (rarest != null) Row(
                        Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(28.dp)).background(cs.tertiaryContainer).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AchIcon(rarest, 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f, fill = false)) {
                            Text("TU LOGRO MÁS RARO", style = tp.labelSmall, color = cs.onTertiaryContainer)
                            Text(rarest.name, style = tp.titleSmall, color = cs.onTertiaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Solo el ${"%.1f".format(rarest.percent)} % de los jugadores", style = tp.bodySmall, color = cs.onTertiaryContainer.copy(alpha = 0.8f), maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ConnectedButtonGroup(AchFilter.entries, filter, { it.label }, { filter = it })
                    Spacer(Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Rounded.Sort, null, Modifier.size(20.dp)); Spacer(Modifier.width(6.dp)); Text(sortLabel(sort))
                        }
                        SelectMenu(sortMenu, { sortMenu = false }, AchSort.entries.map { it to sortLabel(it) }, sort, { sort = it; sortMenu = false })
                    }
                    IconButton(onClick = { AchPrefs.grid = !AchPrefs.grid }) {
                        Icon(if (AchPrefs.grid) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView, if (AchPrefs.grid) "Ver en lista" else "Ver en cuadrícula")
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (shown.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No hay logros en este filtro.", color = cs.onSurfaceVariant) }
                } else if (!AchPrefs.grid) {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        itemsIndexed(shown, key = { _, x -> x.apiName }) { idx, a ->
                            val outer = 28.dp; val inner = 6.dp
                            val top = if (idx == 0) outer else inner
                            val bottom = if (idx == shown.lastIndex) outer else inner
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)).background(if (a.unlocked) cs.surfaceContainerHigh else cs.surfaceContainer).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AchIcon(a, AchPrefs.iconSize.dp)
                                Spacer(Modifier.width(16.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(a.name, style = tp.titleMedium, color = if (a.unlocked) cs.onSurface else cs.onSurfaceVariant)
                                    if (AchPrefs.descriptions && a.description.isNotBlank())
                                        Text(a.description, style = tp.bodyMedium, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (AchPrefs.dates && a.unlockedAt != null)
                                        Text("Desbloqueado el ${date(a.unlockedAt)}", style = tp.labelMedium, color = cs.primary)
                                }
                                if (AchPrefs.rarity && a.percent != null) { Spacer(Modifier.width(12.dp)); RarityChip(a.percent) }
                            }
                        }
                    }
                } else {
                    val sz = AchPrefs.iconSize
                    LazyVerticalGrid(
                        GridCells.Adaptive((sz + 150).dp), Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        gridItems(shown, key = { it.apiName }) { a ->
                            Column(
                                Modifier.height((sz + if (AchPrefs.descriptions) 128 else 92).dp).clip(RoundedCornerShape(28.dp))
                                    .background(if (a.unlocked) cs.surfaceContainerHigh else cs.surfaceContainer).padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AchIcon(a, sz.dp)
                                Spacer(Modifier.height(10.dp))
                                Text(a.name, style = tp.titleSmall, color = if (a.unlocked) cs.onSurface else cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                if (AchPrefs.descriptions && a.description.isNotBlank())
                                    Text(a.description, style = tp.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                Spacer(Modifier.weight(1f))
                                if (AchPrefs.rarity && a.percent != null) RarityChip(a.percent)
                                else if (AchPrefs.dates && a.unlockedAt != null) Text(date(a.unlockedAt), style = tp.labelMedium, color = cs.primary)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun AchStat(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = cs.primary)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 1)
        }
    }
}
