@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.URLEncoder

data class WsItem(
    val id: Long, val title: String, val thumb: String?, val images: List<String>, val subs: Int, val favs: Int, val views: Int,
    val up: Int, val down: Int, val created: Long, val updated: Long, val desc: String, val tags: List<String>, val creatorId: String, val size: Long,
) {
    val rating: Int? get() = if (up + down >= 3) (up * 100 / (up + down)) else null
}

data class WsCreator(val name: String, val avatar: String?)

/** Steam Workshop a través de la Web API de Steam (necesita tu API key, la misma de Configuración → Cuenta → Steam). */
object SteamWorkshop {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    val SORTS = listOf("Tendencia" to 3, "Más valorados" to 0, "Más suscritos" to 9, "Recientes" to 1)

    private fun parse(o: JSONObject): WsItem? {
        val id = o.optString("publishedfileid").toLongOrNull() ?: return null
        val prev = o.optJSONArray("previews")
        val imgs = ArrayList<String>()
        if (prev != null) for (i in 0 until prev.length()) prev.optJSONObject(i)?.optString("url")?.takeIf { it.isNotBlank() }?.let { imgs += it }
        val thumb = o.optString("preview_url").ifBlank { null }
        if (thumb != null && thumb !in imgs) imgs.add(0, thumb)
        val tags = o.optJSONArray("tags")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("display_name")?.ifBlank { null } ?: a.optJSONObject(it)?.optString("tag")?.ifBlank { null } } } ?: emptyList()
        val vote = o.optJSONObject("vote_data")
        val desc = o.optString("file_description").ifBlank { o.optString("short_description") }
            .replace(Regex("\\[\\*\\]"), "\n• ").replace(Regex("\\[/?(h\\d|b|i|u|strike|spoiler|noparse|list|olist|quote|code|p)[^\\]]*]", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("\\[img[^\\]]*][^\\[]*\\[/img]", RegexOption.IGNORE_CASE), "").replace(Regex("\\[/?url[^\\]]*]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\n{3,}"), "\n\n").trim()
        return WsItem(
            id, o.optString("title", "Sin título"), thumb, imgs,
            maxOf(o.optInt("subscriptions"), o.optInt("lifetime_subscriptions")), maxOf(o.optInt("favorited"), o.optInt("lifetime_favorited")), o.optInt("views"),
            vote?.optInt("votes_up") ?: 0, vote?.optInt("votes_down") ?: 0, o.optLong("time_created"), o.optLong("time_updated"),
            desc, tags, o.optString("creator"), o.optString("file_size").toLongOrNull() ?: 0L,
        )
    }

    /** Elementos del Workshop de un juego. Con [text] busca por texto. */
    suspend fun query(appId: Long, sort: Int, text: String, page: Int): Pair<List<WsItem>, Int>? {
        val key = SteamAccount.apiKey
        if (key.isBlank()) return null
        val qt = if (text.isBlank()) sort else 12
        val url = "https://api.steampowered.com/IPublishedFileService/QueryFiles/v1/?key=${enc(key)}&appid=$appId&query_type=$qt&page=$page&numperpage=24" +
            "&search_text=${enc(text)}&return_previews=true&return_tags=true&return_vote_data=true&return_details=true&strip_description_bbcode=true&filetype=0"
        val resp = runCatching { JSONObject(Http.get(url)!!).optJSONObject("response") }.getOrNull() ?: return null
        val arr = resp.optJSONArray("publishedfiledetails") ?: return emptyList<WsItem>() to resp.optInt("total")
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { parse(it) } to resp.optInt("total")
    }

    suspend fun creator(steamId: String): WsCreator? {
        if (steamId.isBlank() || SteamAccount.apiKey.isBlank()) return null
        val j = Http.get("https://api.steampowered.com/ISteamUser/GetPlayerSummaries/v2/?key=${enc(SteamAccount.apiKey)}&steamids=$steamId") ?: return null
        val p = runCatching { JSONObject(j).getJSONObject("response").getJSONArray("players").getJSONObject(0) }.getOrNull() ?: return null
        return WsCreator(p.optString("personaname"), p.optString("avatarmedium").ifBlank { null })
    }
}

/** Pestaña Mods: elige la fuente (GameBanana o Steam Workshop). */
@Composable
fun ModsHub(lib: Library, modifier: Modifier = Modifier) {
    var source by remember { mutableStateOf(Prefs.str("mods_source", "gb")) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ConnectedButtonGroup(listOf("gb", "ws"), source, { if (it == "gb") "GameBanana" else "Steam Workshop" }, { source = it; Prefs.put("mods_source", it) })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (source == "gb") ModsScreen(lib, Modifier.fillMaxSize()) else WorkshopScreen(lib, Modifier.fillMaxSize())
        }
    }
}

@Composable
fun WorkshopScreen(lib: Library, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var appId by remember { mutableStateOf(Prefs.str("ws_app_id").toLongOrNull()) }
    var appName by remember { mutableStateOf(Prefs.str("ws_app_name")) }
    var idText by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(SteamWorkshop.SORTS[0].second) }
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<WsItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var page by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<WsItem?>(null) }
    val hasKey = SteamAccount.apiKey.isNotBlank()

    fun pick(id: Long, name: String) {
        appId = id; appName = name; idText = ""; query = ""
        Prefs.put("ws_app_id", id.toString()); Prefs.put("ws_app_name", name)
    }

    LaunchedEffect(appId, sort, query, hasKey) {
        val id = appId ?: return@LaunchedEffect
        if (!hasKey) return@LaunchedEffect
        if (query.isNotBlank()) delay(400)
        loading = true; error = null; page = 1
        val r = SteamWorkshop.query(id, sort, query.trim(), 1)
        if (r == null) { error = "No se pudo leer el Workshop. Revisa tu API key de Steam."; rows = emptyList() } else { rows = r.first; total = r.second }
        loading = false
    }

    Box(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // Juegos de Steam
            Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.width(310.dp).fillMaxHeight()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Juego de Steam", style = MaterialTheme.typography.titleLarge, color = cs.onSurface)
                    if (appId != null) Surface(color = cs.primaryContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.SportsEsports, null, tint = cs.onPrimaryContainer)
                            Text(appName.ifBlank { "AppID $appId" }, style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextField(
                        value = idText, onValueChange = { v -> idText = v.filter { it.isDigit() } }, singleLine = true, shape = CircleShape,
                        placeholder = { Text("AppID de Steam") }, leadingIcon = { Icon(Icons.Rounded.Tag, null) },
                        trailingIcon = { if (idText.isNotBlank()) IconButton(onClick = { idText.toLongOrNull()?.let { pick(it, "") } }) { Icon(Icons.Rounded.Check, "Usar") } },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("Tus juegos de Steam", style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.padding(start = 8.dp))
                    val mine = lib.games.filter { it.steamAppId != null && !it.isModOrFangame() }.sortedBy { it.name.lowercase() }
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (mine.isEmpty()) item { Text("Aún no tienes juegos de Steam en la biblioteca. Escribe un AppID arriba.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
                        items(mine) { g -> GameRow(g.name, g.iconSrc() ?: g.coverSrc()) { pick(g.steamAppId!!.toLong(), g.name) } }
                    }
                }
            }
            // Contenido
            Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                when {
                    !hasKey -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(32.dp)) {
                            Box(Modifier.size(96.dp).clip(RoundedCornerShape(34.dp)).background(cs.tertiaryContainer), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Key, null, Modifier.size(48.dp), tint = cs.onTertiaryContainer)
                            }
                            Text("Falta tu API key de Steam", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                            Text("El Workshop se lee con la Web API de Steam. Consigue tu clave gratis en steamcommunity.com/dev/apikey y pégala en Configuración → Cuenta → Steam.",
                                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Button(onClick = { lib.settingsIntegrations = true; lib.settingsOpen = true }) { Text("Abrir integraciones") }
                        }
                    }
                    appId == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(96.dp).clip(RoundedCornerShape(34.dp)).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Extension, null, Modifier.size(48.dp), tint = cs.onSecondaryContainer)
                            }
                            Text("Steam Workshop", style = MaterialTheme.typography.headlineSmall, color = cs.onSurface)
                            Text("Elige un juego de Steam a la izquierda.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                    else -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                val g = lib.games.firstOrNull { it.steamAppId?.toLong() == appId }
                                GameImage(g?.let { it.iconSrc() ?: it.coverSrc() }, appName, 160, Modifier.size(64.dp), shape = RoundedCornerShape(18.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(appName.ifBlank { "AppID $appId" }, style = MaterialTheme.typography.headlineSmall, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Steam Workshop · AppID $appId" + if (total > 0) " · ${fmtCount(total)} elementos" else "", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                                }
                                OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://steamcommunity.com/app/$appId/workshop/")) } }) {
                                    Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir en Steam")
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TextField(
                                value = query, onValueChange = { query = it }, singleLine = true, shape = CircleShape,
                                placeholder = { Text("Buscar en el Workshop") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            if (query.isBlank()) SteamWorkshop.SORTS.forEach { (label, key) ->
                                FilterChip(selected = sort == key, onClick = { sort = key }, label = { Text(label) }, shape = CircleShape)
                            }
                        }
                        when {
                            loading && rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error!!, color = cs.error) }
                            rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Este juego no tiene elementos en el Workshop (o no hay resultados).", color = cs.onSurfaceVariant) }
                            else -> LazyVerticalGrid(
                                GridCells.Adaptive(220.dp), Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(rows) { w -> WsCard(w) { open = w } }
                                if (rows.size < total) item(span = { GridItemSpan(maxLineSpan) }) {
                                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                        FilledTonalButton(enabled = !loading, onClick = {
                                            scope.launch {
                                                loading = true
                                                val r = SteamWorkshop.query(appId!!, sort, query.trim(), page + 1)
                                                if (r != null) { page += 1; rows = rows + r.first.filter { n -> rows.none { it.id == n.id } } }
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
        }
        open?.let { WsPage(it, appName, appId ?: 0L, { open = null }, Modifier.fillMaxSize()) }
    }
}

@Composable
private fun WsCard(w: WsItem, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick)) {
        Column {
            GameImage(w.thumb, w.title, 520, Modifier.fillMaxWidth().height(130.dp), shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(w.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(w.tags.take(2).joinToString(" · ").ifBlank { " " }, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Person, null, Modifier.size(14.dp), tint = cs.primary)
                    Text(fmtCount(w.subs), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    w.rating?.let {
                        Icon(Icons.Rounded.ThumbUp, null, Modifier.size(14.dp), tint = cs.primary)
                        Text("$it%", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                    }
                    if (w.updated > 0) Text(ago(w.updated), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                }
            }
        }
    }
}

/** Página de un elemento del Workshop: galería, estadísticas, descripción y acciones. */
@Composable
private fun WsPage(w: WsItem, appName: String, appId: Long, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var creator by remember { mutableStateOf<WsCreator?>(null) }
    var shot by remember { mutableStateOf(0) }
    LaunchedEffect(w.id) { creator = SteamWorkshop.creator(w.creatorId) }
    val coverSeed = rememberImage(w.thumb, 600).value?.seed
    LaunchedEffect(coverSeed) { ModTheme.seed = coverSeed }
    DisposableEffect(Unit) { onDispose { ModTheme.seed = null } }
    // Abre la página del elemento dentro del cliente de Steam (protocolo steam://), sin pasar por el navegador. Solo si Steam no está instalado se usa la web.
    val subscribe = {
        val ok = runCatching { ProcessBuilder("cmd", "/c", "start", "", "steam://url/CommunityFilePage/${w.id}").start(); true }.getOrDefault(false)
        if (!ok) runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://steamcommunity.com/sharedfiles/filedetails/?id=${w.id}")) }
    }
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(onClick = onClose, shape = CircleShape) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                Text(listOf(appName.ifBlank { "AppID $appId" }, "Workshop", w.title).joinToString("  ›  "), style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://steamcommunity.com/sharedfiles/filedetails/?id=${w.id}")) } }) {
                    Icon(Icons.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir en el navegador")
                }
            }
            Row(Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    val imgs = w.images.ifEmpty { listOfNotNull(w.thumb) }
                    GameImage(imgs.getOrNull(shot.coerceIn(0, (imgs.size - 1).coerceAtLeast(0))), w.title, 1400, Modifier.fillMaxWidth().height(340.dp), shape = RoundedCornerShape(28.dp))
                    if (imgs.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(imgs) { i, u ->
                            Box(Modifier.clip(RoundedCornerShape(if (i == shot) 14.dp else 20.dp)).clickable { shot = i }) {
                                GameImage(u, w.title, 300, Modifier.size(110.dp, 66.dp), shape = RoundedCornerShape(if (i == shot) 14.dp else 20.dp))
                                if (i != shot) Box(Modifier.matchParentSize().background(cs.surface.copy(alpha = 0.45f)))
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(w.title, style = MaterialTheme.typography.headlineMedium, color = cs.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            creator?.avatar?.let { GameImage(it, "", 96, Modifier.size(32.dp), shape = CircleShape) }
                            Text("por ${creator?.name ?: "…"}", style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
                        }
                        if (w.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            w.tags.forEach { AssistChip(onClick = {}, label = { Text(it) }, shape = CircleShape) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        StatTile("Suscriptores", fmtCount(w.subs), Icons.Rounded.Person, cs.primaryContainer, cs.onPrimaryContainer, Modifier.weight(1f))
                        StatTile("Valoración", w.rating?.let { "$it%" } ?: "—", Icons.Rounded.ThumbUp, cs.tertiaryContainer, cs.onTertiaryContainer, Modifier.weight(1f))
                        StatTile("Vistas", fmtCount(w.views), Icons.Rounded.Visibility, cs.secondaryContainer, cs.onSecondaryContainer, Modifier.weight(1f))
                        StatTile("Subido", fmtDate(w.created).ifBlank { "—" }, Icons.Rounded.Event, cs.surfaceContainerHighest, cs.onSurface, Modifier.weight(1f))
                    }
                    if (w.updated > w.created + 86400) Text("Actualizado el ${fmtDate(w.updated)}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    PageCard("Descripción", Icons.Rounded.Notes) {
                        Text(w.desc.ifBlank { "Sin descripción." }.take(6000), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Column(Modifier.width(360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    PageCard("Obtener", Icons.Rounded.Download) {
                        Text("Con SteamCMD se baja sin abrir Steam (la primera vez se instala solo) y se instala desde Descargas en la carpeta de mods del juego. O suscríbete desde tu cliente de Steam.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        var queued by remember(w.id) { mutableStateOf(false) }
                        Button(
                            onClick = { ModDownloads.startWorkshop(w, appName, appId); queued = true }, enabled = !queued,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(if (queued) "Añadido a Descargas" else "Descargar con SteamCMD")
                        }
                        OutlinedButton(onClick = { subscribe() }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Suscribirse en Steam")
                        }
                        if (w.size > 0) Text("Tamaño: ${fmtSize(w.size)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    PageCard("Datos", Icons.Rounded.Info) {
                        Text("ID del elemento: ${w.id}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                        Text("Favoritos: ${fmtCount(w.favs)}", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                        if (w.up + w.down > 0) Text("Votos: ${w.up} a favor · ${w.down} en contra", style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    }
                }
            }
        }
    }
}
