@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SgdbImage(val id: Int, val url: String, val thumb: String, val score: Int, val width: Int, val height: Int)

enum class ArtKind(val label: String, val path: String, val query: String, val thumbW: Int, val thumbH: Int) {
    cover("Portadas", "grids", "dimensions=600x900,342x482,660x930&types=static&nsfw=false", 190, 285),
    hero("Banners", "heroes", "types=static&nsfw=false", 340, 170),
    logo("Logos", "logos", "types=static&nsfw=false", 260, 130),
    icon("Iconos", "icons", "types=static&nsfw=false", 150, 150),
}

/** Opciones de SteamGridDB (se guardan como sgdb_*). */
object SgdbPrefs {
    private var nameS by mutableStateOf(Prefs.bool("sgdb_name_fallback", true))
    var nameFallback: Boolean get() = nameS; set(v) { nameS = v; Prefs.put("sgdb_name_fallback", v) }
    private var replaceS by mutableStateOf(Prefs.bool("sgdb_replace_custom", false))
    var replaceCustom: Boolean get() = replaceS; set(v) { replaceS = v; Prefs.put("sgdb_replace_custom", v) }
    private var nsfwS by mutableStateOf(Prefs.bool("sgdb_nsfw", false))
    var nsfw: Boolean get() = nsfwS; set(v) { nsfwS = v; Prefs.put("sgdb_nsfw", v) }
    private var kindsS by mutableStateOf(
        Prefs.strList("sgdb_kinds").mapNotNull { n -> ArtKind.entries.firstOrNull { it.name == n } }.toSet().ifEmpty { ArtKind.entries.toSet() })
    var kinds: Set<ArtKind> get() = kindsS; set(v) { kindsS = v; Prefs.put("sgdb_kinds", v.map { it.name }) }
}

/** Cliente mínimo de SteamGridDB v2. */
object Sgdb {
    private const val BASE = "https://www.steamgriddb.com/api/v2"
    var apiKey: String
        get() = Prefs.str("steamgriddb_api_key").ifBlank { Prefs.str("sgdbKey") }
        set(v) = Prefs.put("steamgriddb_api_key", v.trim())

    private suspend fun get(path: String): Result<Any?> {
        if (apiKey.isBlank()) return Result.failure(Exception("Falta la API key de SteamGridDB."))
        val (code, body) = Http.getWithStatus("$BASE$path", mapOf("Authorization" to "Bearer $apiKey"))
            ?: return Result.failure(Exception("Sin conexión con SteamGridDB."))
        return when (code) {
            401 -> Result.failure(Exception("API key de SteamGridDB inválida (401)."))
            404 -> Result.success(JSONArray())
            429 -> Result.failure(Exception("SteamGridDB limitó las peticiones. Reintenta en un momento."))
            200 -> runCatching { JSONObject(body).opt("data") }
            else -> Result.failure(Exception("SteamGridDB respondió $code."))
        }
    }

    private suspend fun searchId(name: String): Int? {
        val r = get("/search/autocomplete/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")).getOrNull() as? JSONArray
        return r?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }
    }

    suspend fun images(game: Game, kind: ArtKind): Result<List<SgdbImage>> {
        val query = kind.query.replace("nsfw=false", "nsfw=" + if (SgdbPrefs.nsfw) "any" else "false")
        suspend fun load(scope: String): Result<List<SgdbImage>> = get("/${kind.path}/$scope?$query").mapCatching { data ->
            val arr = data as? JSONArray ?: return@mapCatching emptyList()
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map {
                SgdbImage(it.optInt("id"), it.optString("url"), it.optString("thumb", it.optString("url")),
                    it.optInt("score"), it.optInt("width"), it.optInt("height"))
            }.sortedByDescending { it.score }
        }
        val byName = suspend {
            val id = searchId(game.name)
            if (id == null) Result.success(emptyList()) else load("game/$id")
        }
        if (game.steamAppId == null) return byName()
        val r = load("steam/${game.steamAppId}")
        // Si Steam no tiene nada (o falla algo menor), prueba por nombre.
        return if (SgdbPrefs.nameFallback && (r.getOrNull()?.isEmpty() == true)) byName() else r
    }

    /** Comprueba la clave. */
    suspend fun test(): Result<String> = get("/search/autocomplete/portal").map { "La clave de SteamGridDB funciona." }
}

/** Descarga artwork de todos los juegos. Las imágenes puestas a mano solo se reemplazan si la opción lo permite. */
suspend fun Library.fetchAllArtwork(onlyMissing: Boolean) {
    if (artworkBusy) return
    withContext(Dispatchers.Main) { artworkBusy = true; artworkProgress = 0f; artworkStatus = "Preparando…" }
    val kinds = ArtKind.entries.filter { it in SgdbPrefs.kinds }
    val targets = games.toList()
    var got = 0; var error: String? = null
    loop@ for ((i, g) in targets.withIndex()) {
        withContext(Dispatchers.Main) { artworkStatus = "Descargando ${i + 1}/${targets.size}: ${g.name}…"; artworkProgress = i.toFloat() / targets.size }
        for (k in kinds) {
            val cur = byId(g.id) ?: break
            val path = when (k) { ArtKind.cover -> cur.coverPath; ArtKind.hero -> cur.heroPath; ArtKind.logo -> cur.logoPath; ArtKind.icon -> cur.iconPath }
            val has = path != null && File(path).exists()
            if (has && onlyMissing) continue
            if (has && !SgdbPrefs.replaceCustom && !File(path!!).name.startsWith("auto-")) continue
            val imgs = Sgdb.images(cur, k)
            imgs.exceptionOrNull()?.let { error = it.message; break@loop }
            val best = imgs.getOrNull()?.firstOrNull() ?: continue
            if (applyArtwork(cur, k, best, auto = true)) got++
            kotlinx.coroutines.delay(250)
        }
    }
    withContext(Dispatchers.Main) {
        artworkBusy = false; artworkProgress = 1f
        artworkStatus = error ?: if (got == 0) "No había nada que descargar." else "Listo: $got imágenes descargadas."
    }
}

/** Descarga la imagen elegida y la asigna al juego. */
suspend fun Library.applyArtwork(game: Game, kind: ArtKind, img: SgdbImage, auto: Boolean = false): Boolean {
    val ext = img.url.substringBefore('?').substringAfterLast('.', "png").lowercase().take(4)
    val f = File(AppPaths.dataDir, "art/${game.id.replace(Regex("[^A-Za-z0-9_-]"), "_")}/${if (auto) "auto-" else ""}${kind.name}-${img.id}.$ext")
    if (!Http.download(img.url, f)) return false
    val cur = byId(game.id) ?: return false
    update(when (kind) {
        ArtKind.cover -> cur.copy(coverPath = f.absolutePath)
        ArtKind.hero -> cur.copy(heroPath = f.absolutePath)
        ArtKind.logo -> cur.copy(logoPath = f.absolutePath)
        ArtKind.icon -> cur.copy(iconPath = f.absolutePath)
    })
    return true
}

@Composable
fun ArtworkPickerDialog(lib: Library, game: Game, onDismiss: () -> Unit, initialKind: ArtKind = ArtKind.cover) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(initialKind) }
    var keyEdit by remember { mutableStateOf(Sgdb.apiKey.isBlank()) }
    var keyText by remember { mutableStateOf(Sgdb.apiKey) }
    var items by remember { mutableStateOf<List<SgdbImage>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }

    // Mismo tamaño que el editor: ≈90 % del ancho y 93 % del alto de la ventana.
    val winInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val winW = with(density) { winInfo.containerSize.width.toDp() }
    val winH = with(density) { winInfo.containerSize.height.toDp() }

    LaunchedEffect(kind, reload, keyEdit) {
        if (keyEdit) return@LaunchedEffect
        items = null; error = null
        runCatching { Sgdb.images(game, kind) }
            .onSuccess { r -> r.onSuccess { items = it }.onFailure { error = it.message } }
            .onFailure { error = "Error inesperado: ${it.message}" }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(32.dp), shadowElevation = 6.dp,
            modifier = Modifier.width(winW * 0.9f).height(winH * 0.93f),
        ) {
            Column(Modifier.padding(28.dp, 22.dp, 28.dp, 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Artwork · ${game.name}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f), maxLines = 1)
                    TextButton(onClick = { keyEdit = !keyEdit }) { Text("API key") }
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
                Spacer(Modifier.height(12.dp))
                if (keyEdit) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Pega tu API key de SteamGridDB (steamgriddb.com → Preferencias → API).", color = cs.onSurfaceVariant)
                        OutlinedTextField(keyText, { keyText = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(28.dp), label = { Text("API key") })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { Sgdb.apiKey = keyText; keyEdit = Sgdb.apiKey.isBlank(); reload++ }) { Text("Guardar") }
                            TextButton(onClick = {
                                runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI("https://www.steamgriddb.com/profile/preferences/api")) }
                            }) { Text("Abrir página de la key") }
                        }
                    }
                } else {
                    ConnectedButtonGroup(ArtKind.entries.toList(), kind, { it.label }, { kind = it })
                    Spacer(Modifier.height(12.dp))
                    error?.let { Text(it, color = cs.error) }
                    val list = items
                    when {
                        list == null && error == null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { LoadingIndicator() }
                        list != null && list.isEmpty() -> Text("No hay imágenes de este tipo en SteamGridDB.", color = cs.onSurfaceVariant)
                        list != null -> LazyVerticalStaggeredGrid(
                            StaggeredGridCells.Adaptive(kind.thumbW.dp), Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalItemSpacing = 12.dp,
                        ) {
                            itemsIndexed(list, key = { i, img -> "${img.id}-$i" }) { _, img ->
                                // Se muestra con la proporción real de la imagen.
                                val ratio = if (img.width > 0 && img.height > 0) (img.width.toFloat() / img.height).coerceIn(0.3f, 5f) else 1f
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(14.dp))
                                        .background(cs.surfaceContainerHighest)
                                        .clickable(enabled = !busy) {
                                            busy = true
                                            scope.launch {
                                                val ok = runCatching { lib.applyArtwork(game, kind, img) }.getOrDefault(false)
                                                busy = false
                                                lib.message = if (ok) "${kind.label.dropLast(1)} aplicada." else "No se pudo descargar la imagen."
                                                if (ok) onDismiss()
                                            }
                                        },
                                ) {
                                    GameImage(img.thumb, game.name, 500, Modifier.fillMaxSize(), RoundedCornerShape(14.dp), spinner = true)
                                    if (img.width > 0) Surface(
                                        color = Color.Black.copy(alpha = 0.6f), shape = androidx.compose.foundation.shape.CircleShape,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                                    ) {
                                        Text("${img.width}×${img.height}", Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }
}
