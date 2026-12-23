@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Abre/cierra el diálogo «Importar de tienda» (se dibuja en Main.kt). */
object StoreImportUi {
    var open by mutableStateOf(false)
}

/** Juego detectado y todavía no añadido. [game] o [found] según el launcher. */
private class Cand(val key: String, val name: String, val detail: String?, val game: Game? = null, val found: FoundGame? = null)

private class Def(val key: String, val label: String, val icon: ImageVector, val shape: Shape, val sub: String)

private val DEFS = listOf(
    Def("steam", "Steam", Icons.Rounded.SportsEsports, ExpressiveShapes.Cookie9, "Juegos instalados"),
    Def("epic", "Epic Games", Icons.Rounded.SportsEsports, ExpressiveShapes.Flower, "Juegos instalados"),
    Def("gog", "GOG", Icons.Rounded.SportsEsports, ExpressiveShapes.Clover4, "Juegos instalados"),
    Def("msstore", "Microsoft Store / Xbox", Icons.Rounded.Store, ExpressiveShapes.Cookie9, "Juegos instalados"),
    Def("ea", "EA App", Icons.Rounded.SportsEsports, ExpressiveShapes.Flower, "Juegos instalados"),
    Def("ubisoft", "Ubisoft Connect", Icons.Rounded.SportsEsports, ExpressiveShapes.Clover4, "Juegos instalados"),
)

private fun inLibrary(lib: Library, g: Game): Boolean =
    lib.games.any { it.id == g.id || (g.steamAppId != null && it.steamAppId == g.steamAppId) }

private suspend fun detect(lib: Library, key: String): List<Cand> = withContext(Dispatchers.IO) {
    fun det(src: GameSource, list: List<DetectedGame>) = list.map {
        Cand(it.id, it.name, it.installDir, game = Game(id = it.id, name = it.name, source = src, exePath = it.exePath, launchArgs = it.args, installDir = it.installDir))
    }.filter { c -> lib.games.none { it.id == c.key } }
    suspend fun dirs(list: List<File>) = list.mapNotNull { d ->
        FolderScanner.bestExe(d)?.let { x -> Cand("$key:${x.absolutePath}", FolderScanner.cleanName(d.name), d.absolutePath, found = FoundGame(FolderScanner.cleanName(d.name), d.absolutePath, x.absolutePath)) }
    }.filter { c -> lib.games.none { it.exePath?.equals(c.found!!.exe, true) == true } }
    runCatching {
        when (key) {
            "steam" -> SteamImport.installed().map {
                Cand("steam-${it.appId}", it.name, it.installDir, game = Game(id = "steam-${it.appId}", name = it.name, source = GameSource.steam,
                    steamAppId = it.appId, installed = true, installDir = it.installDir, lastPlayed = it.lastPlayed))
            }.filter { c -> !inLibrary(lib, c.game!!) }
            "epic" -> det(GameSource.epic, OtherLaunchers.epic())
            "gog" -> det(GameSource.gog, OtherLaunchers.gog())
            "msstore" -> det(GameSource.msstore, OtherLaunchers.msStore())
            "ea" -> dirs(StoreImporters.ea())
            "ubisoft" -> dirs(StoreImporters.ubisoft())
            else -> emptyList()
        }.sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())
}

/** «Importar de tienda»: elige el launcher, mira qué juegos instalados detectó y añade solo los que quieras. */
@Composable
fun StoreImportDialog(lib: Library, onClose: () -> Unit, onEmulators: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val results = remember { mutableStateMapOf<String, List<Cand>>() }
    var current by remember { mutableStateOf<String?>(null) }
    val unchecked = remember { mutableStateMapOf<String, Boolean>() }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        DEFS.forEach { d -> launch { results[d.key] = detect(lib, d.key); if (current == null && results[d.key].orEmpty().isNotEmpty()) current = d.key } }
    }
    val cur = current ?: DEFS.first().key
    val list = results[cur]
    val chosen = list.orEmpty().filter { unchecked[it.key] != true }

    val winInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val winW = with(density) { winInfo.containerSize.width.toDp() }
    val winH = with(density) { winInfo.containerSize.height.toDp() }

    Dialog(onDismissRequest = { if (busy == null) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(32.dp), shadowElevation = 6.dp,
            modifier = Modifier.width((winW * 0.8f).coerceAtMost(980.dp)).height((winH * 0.85f).coerceAtMost(720.dp)),
        ) {
            Column(Modifier.padding(24.dp, 20.dp, 24.dp, 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Importar de tienda", style = MaterialTheme.typography.headlineSmall)
                        Text("Se detectan solos los juegos instalados. Elige cuáles añadir.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    IconButton(onClick = onClose, enabled = busy == null) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Selector de launchers
                    Column(Modifier.width(260.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        DEFS.forEachIndexed { i, d ->
                            val r = results[d.key]
                            val sel = d.key == cur
                            val top = if (i == 0) 24.dp else 6.dp
                            val bottom = 6.dp
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                                    .background(if (sel) cs.secondaryContainer else cs.surfaceContainerHigh)
                                    .clickable { current = d.key }.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ShapeBadge(d.icon, d.shape, size = 38.dp, container = if (sel) cs.primary else cs.primaryContainer, content = if (sel) cs.onPrimary else cs.onPrimaryContainer)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(d.label, style = MaterialTheme.typography.titleSmall, color = if (sel) cs.onSecondaryContainer else cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (r == null) "Buscando…" else if (r.isEmpty()) "Nada nuevo" else "${r.size} nuevos",
                                        style = MaterialTheme.typography.bodySmall, color = if (sel) cs.onSecondaryContainer.copy(alpha = 0.8f) else cs.onSurfaceVariant)
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 24.dp, bottomEnd = 24.dp))
                                .background(cs.surfaceContainerHigh).clickable { onClose(); onEmulators() }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ShapeBadge(Icons.Rounded.VideogameAsset, ExpressiveShapes.Pebble5, size = 38.dp, container = cs.tertiaryContainer, content = cs.onTertiaryContainer)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Emuladores", style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                                Text("ROMs y núcleos", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    }
                    // Lista del launcher elegido
                    Column(Modifier.weight(1f)) {
                        when {
                            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("No hay juegos nuevos de ${DEFS.first { it.key == cur }.label} en este equipo.", color = cs.onSurfaceVariant)
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${chosen.size} de ${list.size} seleccionados", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { list.forEach { unchecked.remove(it.key) } }) { Text("Seleccionar todo") }
                                    TextButton(onClick = { list.forEach { unchecked[it.key] = true } }) { Text("Ninguno") }
                                }
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    items(list, key = { it.key }) { c ->
                                        val on = unchecked[c.key] != true
                                        Row(
                                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                                .background(if (on) cs.surfaceContainerHigh else cs.surfaceContainer)
                                                .clickable { if (on) unchecked[c.key] = true else unchecked.remove(c.key) }
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Checkbox(on, { if (it) unchecked.remove(c.key) else unchecked[c.key] = true })
                                            Column(Modifier.weight(1f)) {
                                                Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                c.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(busy ?: "", style = MaterialTheme.typography.bodyMedium, color = cs.primary, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose, enabled = busy == null) { Text("Cerrar") }
                    Spacer(Modifier.width(8.dp))
                    Button(enabled = busy == null && chosen.isNotEmpty(), onClick = {
                        val label = DEFS.first { it.key == cur }.label
                        val pick = chosen
                        scope.launch {
                            busy = "Añadiendo…"
                            var added = 0
                            val steamIds = mutableListOf<Int>()
                            pick.forEach { c ->
                                c.game?.let { g -> if (lib.addOrAttach(g) == 1) { added++; g.steamAppId?.let { steamIds += it } } }
                                c.found?.let { f -> added += lib.addFoundGames(listOf(f)) }
                            }
                            // Datos de la tienda de Steam para los nuevos (con pausa para no saturar).
                            for ((i, id) in steamIds.withIndex()) {
                                busy = "Datos de la tienda ${i + 1}/${steamIds.size}…"
                                SteamImport.store(id)?.let { info ->
                                    lib.byId("steam-$id")?.let { lib.update(it.copy(description = info.description, developer = info.developer, publisher = info.publisher,
                                        genres = info.genres, tags = info.tags, releaseDate = info.releaseDate ?: it.releaseDate)) }
                                }
                                delay(350)
                            }
                            results[cur] = results[cur].orEmpty().filter { c -> pick.none { it.key == c.key } }
                            busy = null
                            lib.message = "Se añadieron $added juegos de $label."
                        }
                    }) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                        Text(if (chosen.isEmpty()) "Añadir" else "Añadir ${chosen.size}")
                    }
                }
            }
        }
    }
}
