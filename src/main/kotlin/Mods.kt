@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

/** Los fangames y los mods en sí no admiten mods: se ocultan de las listas de «Tus juegos». */
fun Game.isModOrFangame(): Boolean =
    tags.any { t -> t.trim().lowercase().let { it == "fangame" || it == "fan game" || it == "fan-game" || it == "mod" } }

/** Tono de color de la página de mod/ítem abierta; la app lo usa para teñir toda la interfaz. */
object ModTheme { var seed by mutableStateOf<Int?>(null) }

/** La licencia llega como HTML (a veces escapado): se reduce a algo corto como "CC BY-NC-ND 4.0". */
fun cleanLicense(raw: String): String {
    val t = raw.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
    Regex("creativecommons\\.org/licenses/([a-z\\-]+)/([0-9.]+)", RegexOption.IGNORE_CASE).find(t)?.let { return "CC " + it.groupValues[1].uppercase() + " " + it.groupValues[2] }
    return t.replace(Regex("<[^>]*>"), "").trim().take(60)
}

data class GbGame(val id: Long, val name: String, val icon: String?)
data class GbMod(val id: Long, val model: String, val name: String, val author: String, val thumb: String?, val likes: Int, val views: Int, val category: String, val url: String, val added: Long = 0L)
data class GbCat(val id: Long, val name: String, val count: Int)
data class GbFile(val id: Long, val name: String, val size: Long, val url: String, val downloads: Int = 0, val date: Long = 0L)
data class GbCredit(val group: String, val people: List<String>)
data class GbDetail(
    val text: String, val images: List<String>, val thumbs: List<String>, val files: List<GbFile>,
    val likes: Int, val views: Int, val downloads: Int, val version: String, val added: Long, val modified: Long,
    val credits: List<GbCredit>, val tags: List<String>, val submitter: String, val avatar: String?, val category: String, val license: String,
)

/** Cliente de la API pública de GameBanana (apiv11). Todo devuelve null si falla la red o la respuesta no es la esperada. */
object GameBanana {
    private const val API = "https://gamebanana.com/apiv11"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun image(o: JSONObject?, size: String = "_sFile530"): String? {
        val imgs = o?.optJSONObject("_aPreviewMedia")?.optJSONArray("_aImages") ?: return null
        val first = imgs.optJSONObject(0) ?: return null
        val base = first.optString("_sBaseUrl")
        val file = first.optString(size).ifBlank { first.optString("_sFile") }
        return if (base.isBlank() || file.isBlank()) null else "$base/$file"
    }

    private fun records(json: String?): JSONArray? = runCatching { JSONObject(json!!).optJSONArray("_aRecords") }.getOrNull()

    suspend fun searchGames(q: String): List<GbGame>? {
        val arr = records(Http.get("$API/Util/Search/Results?_sModelName=Game&_sOrder=best_match&_sSearchString=${enc(q)}&_nPage=1&_nPerpage=15")) ?: return null
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optLong("_idRow"); val name = o.optString("_sName")
            if (id == 0L || name.isBlank()) null else GbGame(id, name, o.optString("_sIconUrl").ifBlank { image(o, "_sFile100") })
        }
    }

    private val ALIASES = mapOf("fridaynightfunkin" to 8694L)
    fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** Busca el juego de la biblioteca en GameBanana probando variantes del nombre (sin apóstrofes, sin subtítulo…). */
    suspend fun findGame(name: String): GbGame? {
        val clean = name.replace("™", "").replace("®", "").trim()
        // Vínculo guardado a mano o juego conocido (su ID de GameBanana).
        val nn = norm(clean)
        val known = Prefs.str("mods_gbid_$nn").toLongOrNull() ?: ALIASES[nn]
        if (known != null) return GbGame(known, clean.substringBefore(":").trim(), null)
        val queries = listOf(
            clean,
            clean.replace("'", "").replace("’", ""),
            clean.replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim(),
            clean.substringBefore(":").trim(),
            clean.substringBefore(" - ").trim(),
            clean.split(" ").take(3).joinToString(" "),
        ).filter { it.length >= 2 }.distinct()
        for (q in queries) {
            val res = searchGames(q) ?: continue
            val nq = norm(q)
            res.firstOrNull { norm(it.name) == nq }?.let { return it }
            res.firstOrNull { norm(it.name).startsWith(nq) || nq.startsWith(norm(it.name)) }?.let { return it }
        }
        return null
    }

    /** Nombre de un juego por su ID. */
    suspend fun gameName(id: Long): String? =
        runCatching { JSONObject(Http.get("$API/Game/$id/ProfilePage")!!).optString("_sName").ifBlank { null } }.getOrNull()

    /** Categorías de un tipo (Mod, Sound…) dentro de un juego. */
    suspend fun categories(gameId: Long, model: String): List<GbCat> {
        val txt = Http.get("$API/$model/Categories?_idGameRow=$gameId&_sSort=a_to_z&_bShowEmpty=false") ?: return emptyList()
        val arr = runCatching { JSONArray(txt) }.getOrNull() ?: runCatching { JSONObject(txt).optJSONArray("_aRecords") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optLong("_idRow"); val n = o.optString("_sName")
            if (id == 0L || n.isBlank()) null else GbCat(id, n, o.optInt("_nItemCount"))
        }
    }

    /** Elementos de un juego. [model]: Mod, Sound, Tool, Wip. [sort]: Generic_MostDownloaded, Generic_MostLiked, Generic_Newest… */
    suspend fun mods(gameId: Long, model: String, query: String, sort: String, page: Int, cat: Long? = null, perPage: Int = 24): List<GbMod>? {
        val url = if (query.isBlank())
            "$API/$model/Index?_nPage=$page&_nPerpage=$perPage&_aFilters%5BGeneric_Game%5D=$gameId" +
                (if (cat != null) "&_aFilters%5BGeneric_Category%5D=$cat" else "") + "&_sSort=$sort"
        else
            "$API/Util/Search/Results?_sModelName=$model&_sOrder=best_match&_idGameRow=$gameId&_sSearchString=${enc(query)}&_nPage=$page&_nPerpage=$perPage"
        val arr = records(Http.get(url)) ?: return null
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optLong("_idRow"); if (id == 0L) return@mapNotNull null
            GbMod(
                id, o.optString("_sModelName", model), o.optString("_sName", "Sin nombre"),
                o.optJSONObject("_aSubmitter")?.optString("_sName").orEmpty(), image(o),
                o.optInt("_nLikeCount"), o.optInt("_nViewCount"),
                o.optJSONObject("_aRootCategory")?.optString("_sName").orEmpty(),
                o.optString("_sProfileUrl").ifBlank { "https://gamebanana.com/mods/$id" },
                o.optLong("_tsDateAdded"),
            )
        }
    }

    suspend fun detail(m: GbMod): GbDetail? {
        val o = runCatching { JSONObject(Http.get("$API/${m.model}/${m.id}/ProfilePage")!!) }.getOrNull() ?: return null
        val files = o.optJSONArray("_aFiles")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { f ->
                val id = f.optLong("_idRow")
                GbFile(id, f.optString("_sFile", "archivo"), f.optLong("_nFilesize"), f.optString("_sDownloadUrl").ifBlank { "https://gamebanana.com/dl/$id" },
                    f.optInt("_nDownloadCount"), f.optLong("_tsDateAdded"))
            }
        } ?: emptyList()
        val imgArr = o.optJSONObject("_aPreviewMedia")?.optJSONArray("_aImages")
        val imgs = ArrayList<String>(); val thumbs = ArrayList<String>()
        if (imgArr != null) for (i in 0 until imgArr.length()) {
            val im = imgArr.optJSONObject(i) ?: continue
            val b = im.optString("_sBaseUrl"); val f = im.optString("_sFile"); if (b.isBlank() || f.isBlank()) continue
            imgs += "$b/$f"; thumbs += "$b/" + im.optString("_sFile220").ifBlank { f }
        }
        val html = o.optString("_sText")
        // GameBanana a veces manda el HTML escapado (&lt;a …&gt;): se decodifica y se limpia dos veces.
        fun unescape(s: String) = s.replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&nbsp;", " ").replace("&amp;", "&")
        fun clean(s: String) = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "\n• ")
            .replace(Regex("</(p|div|h\\d|ul|ol)>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]*>"), "")
        var text = clean(html)
        if (html.contains("&lt;")) text = clean(unescape(text))
        text = unescape(text).replace(Regex("\n{3,}"), "\n\n").trim()
        val credits = o.optJSONArray("_aCredits")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { g ->
                val ppl = g.optJSONArray("_aAuthors")?.let { p ->
                    (0 until p.length()).mapNotNull { p.optJSONObject(it) }.map { x ->
                        x.optString("_sName") + x.optString("_sRole").let { r -> if (r.isBlank()) "" else " · $r" }
                    }
                } ?: emptyList()
                if (ppl.isEmpty()) null else GbCredit(g.optString("_sGroupName"), ppl)
            }
        } ?: emptyList()
        val tags = o.optJSONArray("_aTags")?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.optString("_sValue")?.ifBlank { null } ?: a.optString(i).ifBlank { null } }
        } ?: emptyList()
        val sub = o.optJSONObject("_aSubmitter")
        return GbDetail(
            text, imgs, thumbs, files, o.optInt("_nLikeCount"), o.optInt("_nViewCount"), o.optInt("_nDownloadCount"),
            o.optString("_sVersion"), o.optLong("_tsDateAdded"), o.optLong("_tsDateModified"), credits, tags,
            sub?.optString("_sName").orEmpty(), sub?.optString("_sAvatarUrl")?.ifBlank { null },
            o.optJSONObject("_aCategory")?.optString("_sName").orEmpty(), cleanLicense(o.optString("_sLicense")),
        )
    }
}

fun fmtSize(b: Long) = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / 1073741824.0)
    b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0)
    b >= 1L shl 10 -> "%d KB".format(b shr 10)
    else -> "$b B"
}

fun fmtCount(n: Int) = if (n >= 1000) "%.1fk".format(n / 1000.0) else "$n"

private val SORTS = listOf("Más descargados" to "Generic_MostDownloaded", "Más gustados" to "Generic_MostLiked", "Recientes" to "Generic_Newest")
private val TABS = listOf("Mod" to "Mods", "Sound" to "Sonidos", "Tool" to "Herramientas", "Wip" to "WIPs")

fun ago(ts: Long): String {
    if (ts <= 0) return ""
    val d = (System.currentTimeMillis() / 1000 - ts) / 86400
    return when { d < 1 -> "hoy"; d < 30 -> "hace ${d} d"; d < 365 -> "hace ${d / 30} m"; else -> "hace ${d / 365} a" }
}

@Composable
fun ModsScreen(lib: Library, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var game by remember {
        mutableStateOf(Prefs.str("mods_game_id").toLongOrNull()?.let { GbGame(it, Prefs.str("mods_game_name"), null) }
            ?: GbGame(8694L, "Friday Night Funkin'", null))   // por defecto, Friday Night Funkin'
    }
    var gameQuery by remember { mutableStateOf("") }
    var gameResults by remember { mutableStateOf<List<GbGame>>(emptyList()) }
    var gameLoading by remember { mutableStateOf(false) }
    var pendingLib by remember { mutableStateOf<Game?>(null) }      // juego de la biblioteca que no se encontró solo
    var model by remember { mutableStateOf("Mod") }
    var modQuery by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(SORTS[0].second) }
    var cats by remember { mutableStateOf<List<GbCat>>(emptyList()) }
    var cat by remember { mutableStateOf<GbCat?>(null) }
    var showAll by remember { mutableStateOf(false) }
    var overview by remember { mutableStateOf<Map<String, List<GbMod>>>(emptyMap()) }
    var page by remember { mutableStateOf(1) }
    var mods by remember { mutableStateOf<List<GbMod>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var more by remember { mutableStateOf(true) }
    var open by remember { mutableStateOf<GbMod?>(null) }
    val gridMode = modQuery.isNotBlank() || cat != null || showAll

    fun pick(g: GbGame) {
        game = g; gameQuery = ""; gameResults = emptyList(); modQuery = ""; cat = null; showAll = false; model = "Mod"
        Prefs.put("mods_game_id", g.id.toString()); Prefs.put("mods_game_name", g.name)
        // Si venía de «Tus juegos» y no se encontró solo, se recuerda el vínculo.
        pendingLib?.let { Prefs.put("mods_gbid_" + GameBanana.norm(it.name), g.id.toString()) }
        pendingLib = null
        if (g.name.isBlank() || g.name.startsWith("Juego ")) scope.launch {
            GameBanana.gameName(g.id)?.let { n -> game = g.copy(name = n); Prefs.put("mods_game_name", n) }
        }
    }

    LaunchedEffect(gameQuery) {
        if (gameQuery.isBlank()) { gameResults = emptyList(); return@LaunchedEffect }
        delay(350); gameLoading = true
        gameResults = GameBanana.searchGames(gameQuery.trim()) ?: emptyList()
        gameLoading = false
    }
    // Categorías y portada de secciones al cambiar de juego o de tipo.
    LaunchedEffect(game?.id, model) {
        val g = game ?: return@LaunchedEffect
        cat = null; showAll = false; cats = emptyList(); overview = emptyMap()
        cats = GameBanana.categories(g.id, model)
        loading = true; error = null
        val out = mutableMapOf<String, List<GbMod>>()
        for ((_, key) in SORTS) {
            val r = GameBanana.mods(g.id, model, "", key, 1, null, 10)
            if (r == null) { error = "No se pudo conectar con GameBanana."; break }
            out[key] = r
        }
        overview = out; loading = false
    }
    // Lista completa (búsqueda, categoría o «Ver todo»).
    LaunchedEffect(game?.id, model, modQuery, sort, cat, showAll) {
        val g = game ?: return@LaunchedEffect
        if (!gridMode) return@LaunchedEffect
        if (modQuery.isNotBlank()) delay(400)
        loading = true; error = null; page = 1
        val r = GameBanana.mods(g.id, model, modQuery.trim(), sort, 1, cat?.id)
        if (r == null) { error = "No se pudo conectar con GameBanana."; mods = emptyList() } else { mods = r; more = r.size >= 24 }
        loading = false
    }

    Box(modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // Panel de juegos
        Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.width(310.dp).fillMaxHeight()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Juego", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                game?.let {
                    Surface(color = cs.primaryContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.SportsEsports, null, tint = cs.onPrimaryContainer)
                            Text(it.name, style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                TextField(
                    value = gameQuery, onValueChange = { gameQuery = it }, singleLine = true, shape = CircleShape,
                    placeholder = { Text("Nombre o ID de GameBanana") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (gameLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val idQ = gameQuery.trim().takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } }?.toLongOrNull()
                    if (idQ != null) item { GameRow("Usar el ID $idQ de GameBanana", null) { pick(GbGame(idQ, "Juego $idQ", null)) } }
                    if (gameResults.isNotEmpty()) {
                        items(gameResults) { g -> GameRow(g.name, g.icon) { pick(g) } }
                    } else if (gameQuery.isBlank()) {
                        item { Text("Tus juegos", style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.padding(start = 8.dp, top = 4.dp)) }
                        items(lib.games.filterNot { it.isModOrFangame() }.sortedBy { it.name.lowercase() }.take(60)) { g ->
                            GameRow(g.name, g.iconSrc() ?: g.coverSrc()) {
                                scope.launch {
                                    gameLoading = true
                                    val hit = GameBanana.findGame(g.name)
                                    gameLoading = false
                                    if (hit != null) { pendingLib = null; pick(hit) } else {
                                        pendingLib = g
                                        gameQuery = g.name.substringBefore(":").replace("'", "").trim()
                                        lib.message = "No encontré «${g.name}». Elígelo en los resultados o escribe su ID de GameBanana."
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Contenido del juego
        Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
            val g = game
            if (g == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(96.dp).clip(RoundedCornerShape(34.dp)).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Extension, null, Modifier.size(48.dp), tint = cs.onSecondaryContainer)
                        }
                        Text("Mods de GameBanana", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                        Text("Elige uno de tus juegos o busca otro a la izquierda.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                }
            } else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Cabecera del juego, como su página en GameBanana.
                Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        GameImage(g.icon ?: lib.games.firstOrNull { GameBanana.norm(it.name) == GameBanana.norm(g.name) }?.let { it.iconSrc() ?: it.coverSrc() },
                            g.name, 160, Modifier.size(64.dp), shape = RoundedCornerShape(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("GameBanana · ID ${g.id}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://gamebanana.com/games/${g.id}")) } }) {
                            Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir en GameBanana")
                        }
                    }
                }
                // Tipos de contenido.
                ConnectedButtonGroup(TABS, TABS.first { it.first == model }, { it.second }, { model = it.first })
                // Buscar, categoría y orden.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextField(
                        value = modQuery, onValueChange = { modQuery = it }, singleLine = true, shape = CircleShape,
                        placeholder = { Text("Buscar en ${g.name}") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (cats.isNotEmpty()) {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            FilterChip(selected = cat != null, onClick = { menu = true }, shape = CircleShape,
                                label = { Text(cat?.name ?: "Categoría") }, trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) })
                            SelectMenu(menu, { menu = false }, listOf<Pair<Int, String>>(-1 to "Todas") + cats.mapIndexed { i, c -> i to "${c.name} (${c.count})" }, cats.indexOfFirst { it == cat },
                                { i -> if (i < 0) cat = null else { cat = cats[i]; showAll = true } })
                        }
                    }
                    if (gridMode && modQuery.isBlank()) SORTS.forEach { (label, key) ->
                        FilterChip(selected = sort == key, onClick = { sort = key }, label = { Text(label) }, shape = CircleShape)
                    }
                    if (gridMode) IconButton(onClick = { modQuery = ""; cat = null; showAll = false }) { Icon(Icons.Rounded.Close, "Volver a secciones") }
                }
                when {
                    loading && (if (gridMode) mods.isEmpty() else overview.isEmpty()) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingShapes(64.dp) }
                    error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error!!, color = cs.error) }
                    !gridMode -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        SORTS.forEach { (label, key) ->
                            val list = overview[key].orEmpty()
                            if (list.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(label, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                                    Spacer(Modifier.width(12.dp))
                                    HorizontalDivider(Modifier.weight(1f))
                                    TextButton(onClick = { sort = key; showAll = true }) { Text("Ver todo") }
                                }
                                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)) {
                                    items(list) { m -> ModCard(m, Modifier.width(230.dp)) { open = m } }
                                }
                            }
                        }
                        if (overview.values.all { it.isEmpty() }) Text("No hay contenido de este tipo para el juego.", color = cs.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                    }
                    mods.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No hay resultados.", color = cs.onSurfaceVariant) }
                    else -> LazyVerticalGrid(
                        GridCells.Adaptive(220.dp), Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(mods) { m -> ModCard(m, Modifier.fillMaxWidth()) { open = m } }
                        if (more) item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                FilledTonalButton(enabled = !loading, onClick = {
                                    scope.launch {
                                        loading = true
                                        val r = GameBanana.mods(g.id, model, modQuery.trim(), sort, page + 1, cat?.id)
                                        if (r != null) { page += 1; mods = mods + r.filter { n -> mods.none { it.id == n.id } }; more = r.size >= 24 } else more = false
                                        loading = false
                                    }
                                }) { Text(if (loading) "Cargando…" else "Cargar más") }
                            }
                        }
                    }
                }
            }
        }
    }
    open?.let { ModPage(it, game?.name ?: "", game?.id ?: 0L, lib, { open = null }, Modifier.fillMaxSize()) }
    }
}

@Composable
fun GameRow(name: String, icon: String?, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GameImage(icon, name, 96, Modifier.size(34.dp), shape = RoundedCornerShape(10.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ModCard(m: GbMod, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)) {
        Column {
            GameImage(m.thumb, m.name, 520, Modifier.fillMaxWidth().height(130.dp), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(m.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(m.author, m.category).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Favorite, null, Modifier.size(14.dp), tint = cs.primary)
                    Text(fmtCount(m.likes), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    Icon(Icons.Rounded.Visibility, null, Modifier.size(14.dp), tint = cs.primary)
                    Text(fmtCount(m.views), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    if (m.added > 0) Text(ago(m.added), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

fun fmtDate(ts: Long): String =
    if (ts <= 0) "" else java.time.Instant.ofEpochSecond(ts).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale("es")))

/** Página completa de un mod, como en GameBanana: galería, estadísticas, descripción, créditos y archivos. */
@Composable
private fun ModPage(m: GbMod, gameName: String, gameId: Long, lib: Library, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var detail by remember { mutableStateOf<GbDetail?>(null) }
    var failed by remember { mutableStateOf(false) }
    var shot by remember { mutableStateOf(0) }
    var folder by remember { mutableStateOf(ModInstaller.folderFor(gameId)) }
    var exeFolder by remember { mutableStateOf(ModInstaller.exeBase()) }
    LaunchedEffect(m.id) { detail = GameBanana.detail(m); failed = detail == null }
    val coverSeed = rememberImage(m.thumb, 600).value?.seed
    LaunchedEffect(coverSeed) { ModTheme.seed = coverSeed }
    DisposableEffect(Unit) { onDispose { ModTheme.seed = null } }
    val d = detail
    val type = TABS.firstOrNull { it.first == m.model }?.second ?: m.model
    val cat = d?.category?.ifBlank { null } ?: m.category.ifBlank { null }

    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.fillMaxSize()) {
            // Barra superior con ruta de navegación.
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(onClick = onClose, shape = CircleShape) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                Text(listOfNotNull(gameName.ifBlank { null }, type, cat, m.name).joinToString("  ›  "), style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(m.url)) } }) {
                    Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir en GameBanana")
                }
            }
            if (d == null && !failed) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            Row(Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Columna principal
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Galería
                    val imgs = d?.images?.takeIf { it.isNotEmpty() } ?: listOfNotNull(m.thumb)
                    GameImage(imgs.getOrNull(shot.coerceIn(0, (imgs.size - 1).coerceAtLeast(0))), m.name, 1400, Modifier.fillMaxWidth().height(340.dp), shape = RoundedCornerShape(28.dp))
                    if (imgs.size > 1) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(d?.thumbs ?: emptyList()) { i, t ->
                            Box(Modifier.clip(RoundedCornerShape(if (i == shot) 14.dp else 20.dp)).clickable { shot = i }) {
                                GameImage(t, m.name, 300, Modifier.size(110.dp, 66.dp), shape = RoundedCornerShape(if (i == shot) 14.dp else 20.dp))
                                if (i != shot) Box(Modifier.matchParentSize().background(cs.surface.copy(alpha = 0.45f)))
                            }
                        }
                    }
                    // Título y autor
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(m.name, style = MaterialTheme.typography.headlineMedium, color = cs.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (d?.avatar != null) GameImage(d.avatar, d.submitter, 96, Modifier.size(32.dp), shape = CircleShape)
                            Text("por ${d?.submitter?.ifBlank { null } ?: m.author}", style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(onClick = {}, label = { Text(type) }, shape = CircleShape)
                            cat?.let { AssistChip(onClick = {}, label = { Text(it) }, shape = CircleShape) }
                            d?.version?.takeIf { it.isNotBlank() }?.let { AssistChip(onClick = {}, label = { Text("v$it") }, shape = CircleShape) }
                            d?.license?.takeIf { it.isNotBlank() }?.let { AssistChip(onClick = {}, label = { Text(it) }, shape = CircleShape) }
                        }
                    }
                    // Estadísticas
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatTile("Descargas", fmtCount(d?.downloads ?: 0), Icons.Rounded.Download, cs.primaryContainer, cs.onPrimaryContainer, Modifier.weight(1f))
                        StatTile("Me gusta", fmtCount(d?.likes ?: m.likes), Icons.Rounded.Favorite, cs.tertiaryContainer, cs.onTertiaryContainer, Modifier.weight(1f))
                        StatTile("Vistas", fmtCount(d?.views ?: m.views), Icons.Rounded.Visibility, cs.secondaryContainer, cs.onSecondaryContainer, Modifier.weight(1f))
                        StatTile("Subido", fmtDate(d?.added ?: m.added).ifBlank { "—" }, Icons.Rounded.Event, cs.surfaceContainerHighest, cs.onSurface, Modifier.weight(1f))
                    }
                    if ((d?.modified ?: 0L) > (d?.added ?: 0L) + 86400) Text("Actualizado el ${fmtDate(d!!.modified)}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    // Descripción
                    PageCard("Descripción", Icons.Rounded.Notes) {
                        when {
                            d != null -> Text(d.text.ifBlank { "Sin descripción." }.take(6000), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                            failed -> Text("No se pudieron leer los detalles. Puedes abrirlo en GameBanana.", color = cs.onSurfaceVariant)
                            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    // Créditos
                    if (d != null && d.credits.isNotEmpty()) PageCard("Créditos", Icons.Rounded.Groups) {
                        d.credits.forEach { c ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (c.group.isNotBlank()) Text(c.group, style = MaterialTheme.typography.labelLarge, color = cs.primary)
                                c.people.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface) }
                            }
                        }
                    }
                    // Etiquetas
                    if (d != null && d.tags.isNotEmpty()) PageCard("Etiquetas", Icons.Rounded.Sell) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            d.tags.forEach { AssistChip(onClick = {}, label = { Text(it) }, shape = CircleShape) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                // Columna lateral: archivos e instalación
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PageCard("Archivos", Icons.Rounded.Download) {
                        when {
                            d == null -> if (failed) Text("Sin datos.", color = cs.onSurfaceVariant) else LinearProgressIndicator(Modifier.fillMaxWidth())
                            d.files.isEmpty() -> Text("Este elemento no tiene archivos descargables aquí; ábrelo en GameBanana.", color = cs.onSurfaceVariant)
                            else -> d.files.forEach { f ->
                                Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(f.name, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(listOfNotNull(fmtSize(f.size), if (f.downloads > 0) "${fmtCount(f.downloads)} descargas" else null, fmtDate(f.date).ifBlank { null }).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                        Button(onClick = {
                                            ModDownloads.start(m.copy(category = cat.orEmpty()), gameName, gameId, f)
                                            lib.message = "«${f.name}» añadido a Descargas → Mods."
                                        }, modifier = Modifier.fillMaxWidth()) {
                                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Descargar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    PageCard("Instalación", Icons.Rounded.Folder) {
                        if (ModInstaller.isExe(cat.orEmpty())) {
                            Text("Carpeta para ejecutables", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                            Text(exeFolder?.let { "$it\\${m.name}" } ?: "Sin elegir: elige dónde guardar este juego (por ejemplo en F:\\ o C:\\). Cada mod va en su propia subcarpeta.",
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            FilledTonalButton(onClick = { nativePickFolder("Carpeta para mods ejecutables")?.let { ModInstaller.setExeBase(it); exeFolder = it } }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (exeFolder == null) "Elegir carpeta" else "Cambiar carpeta")
                            }
                        } else {
                            Text("Carpeta de mods de $gameName", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                            Text(folder ?: "Sin elegir: los mods solo se descargan.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            FilledTonalButton(onClick = { nativePickFolder("Carpeta de mods de $gameName")?.let { ModInstaller.setFolder(gameId, it); folder = it } }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (folder == null) "Elegir carpeta" else "Cambiar carpeta")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PageCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, null, tint = cs.primary, modifier = Modifier.size(22.dp))
                Text(title, style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
            }
            content()
        }
    }
}

@Composable
fun StatTile(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(24.dp), modifier = modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, null, Modifier.size(22.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
