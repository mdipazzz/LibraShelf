@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.layout.ColumnScope

/** Descarga o actualización de Steam en curso o pendiente (leída de los appmanifest). */
data class SteamDownload(val appId: Int, val name: String, val state: String, val toDownload: Long, val downloaded: Long, val sizeOnDisk: Long) {
    val progress: Float? get() = if (toDownload > 0) (downloaded.toFloat() / toDownload).coerceIn(0f, 1f) else null
}

object SteamDownloads {
    private val ignoredIds = setOf(228980)
    private val ignoredNames = Regex("^(Proton|Steam Linux Runtime|Steamworks Common|Steam Controller)", RegexOption.IGNORE_CASE)
    private fun field(t: String, k: String) = Regex("\"$k\"\\s+\"([^\"]*)\"", RegexOption.IGNORE_CASE).find(t)?.groupValues?.get(1)

    /** (¿se encontró Steam?, descargas). */
    suspend fun read(): Pair<Boolean, List<SteamDownload>> = withContext(Dispatchers.IO) {
        val root = SteamAccount.steamDir() ?: return@withContext false to emptyList()
        val libs = linkedSetOf(root.absolutePath)
        File(root, "steamapps/libraryfolders.vdf").takeIf { it.exists() }?.readText()?.let { t ->
            Regex("\"path\"\\s+\"([^\"]+)\"").findAll(t).forEach { libs += it.groupValues[1].replace("\\\\", "\\") }
        }
        val out = mutableListOf<SteamDownload>()
        for (lib in libs) {
            File(lib, "steamapps").listFiles { f -> Regex("appmanifest_\\d+\\.acf").matches(f.name) }?.forEach { f ->
                runCatching {
                    val t = f.readText()
                    val id = field(t, "appid")?.toIntOrNull() ?: return@runCatching
                    val name = field(t, "name") ?: return@runCatching
                    if (id in ignoredIds || ignoredNames.containsMatchIn(name)) return@runCatching
                    fun n(k: String) = field(t, k)?.toLongOrNull() ?: 0L
                    val flags = n("StateFlags"); val toDl = n("BytesToDownload"); val dl = n("BytesDownloaded")
                    val build = n("buildid"); val target = n("TargetBuildID")
                    val installed = flags and 4L != 0L
                    val updating = flags and 1024L != 0L || flags and 2048L != 0L
                    val pending = !installed || (toDl > 0 && dl < toDl) || (target != 0L && build != 0L && target != build) || flags and 2L != 0L
                    if (!pending) return@runCatching
                    val state = if (updating || (toDl > 0 && dl > 0)) "downloading" else if (installed) "pending" else "installing"
                    out += SteamDownload(id, name, state, toDl, dl, n("SizeOnDisk"))
                }
            }
        }
        true to out.sortedWith(compareBy({ it.state != "downloading" }, { it.name.lowercase() }))
    }
}

internal fun sizeText(bytes: Long): String {
    val u = listOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble(); var i = 0
    while (v >= 1024 && i < u.lastIndex) { v /= 1024; i++ }
    return if (v >= 100 || i == 0) "%.0f %s".format(v, u[i]) else "%.1f %s".format(v, u[i])
}

private fun openUrl(url: String, lib: Library) {
    runCatching { ProcessBuilder("explorer.exe", url).start() }
        .onFailure { lib.message = "No se pudo abrir esa plataforma. ¿Está instalada?" }
}

private fun rate(bps: Double) = if (bps <= 0) "0 B/s" else sizeText(bps.toLong()) + "/s"

private fun eta(seconds: Double): String {
    val s = seconds.toLong().coerceAtLeast(0)
    return when { s >= 3600 -> "${s / 3600} h ${(s % 3600) / 60} min"; s >= 60 -> "${s / 60} min"; else -> "$s s" }
}

@Composable
fun DownloadsScreen(lib: Library, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var steam by remember { mutableStateOf<List<SteamDownload>>(emptyList()) }
    var speeds by remember { mutableStateOf<Map<Int, Double>>(emptyMap()) }
    // Steam escribe el progreso en sus archivos: se relee cada 3 s y la velocidad sale de la diferencia.
    LaunchedEffect(Unit) {
        var last = mapOf<Int, Long>(); var lastT = System.currentTimeMillis()
        while (true) {
            val r = runCatching { SteamDownloads.read() }.getOrDefault(false to emptyList())
            val now = System.currentTimeMillis()
            val cur = r.second.filter { it.state == "downloading" }
            val curMap = cur.associate { it.appId to it.downloaded }
            val dt = (now - lastT).coerceAtLeast(1) / 1000.0
            speeds = cur.associate { d -> d.appId to (last[d.appId]?.let { if (d.downloaded > it) (d.downloaded - it) / dt else 0.0 } ?: 0.0) }
            last = curMap; lastT = now; steam = cur
            delay(3000)
        }
    }
    val mods = ModDownloads.list
    val activeMods = mods.count { it.state == "downloading" || it.state == "queued" }
    val total = steam.size + activeMods
    val totalSpeed = speeds.values.sum() + mods.filter { it.state == "downloading" }.sumOf { it.speed }
    var auto by remember { mutableStateOf(Prefs.bool("mods_autoinstall")) }

    Surface(color = cs.surface, modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
            // Banner pequeño de la pantalla
            Surface(color = cs.primaryContainer, contentColor = cs.onPrimaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = onBack, shape = CircleShape) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                    Spacer(Modifier.width(14.dp))
                    ShapeBadge(Icons.Rounded.Download, ExpressiveShapes.Cookie9, size = 48.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Descargas", style = MaterialTheme.typography.titleLarge)
                        Text(if (total == 0) "Nada en curso" else "$total en curso · ${rate(totalSpeed)}", style = MaterialTheme.typography.bodyMedium)
                    }
                    IconToggleButton(checked = auto, onCheckedChange = { auto = it; Prefs.put("mods_autoinstall", it) }) {
                        Icon(Icons.Rounded.AutoFixHigh, if (auto) "Instalar mods al terminar: sí" else "Instalar mods al terminar: no",
                            tint = if (auto) cs.primary else cs.onPrimaryContainer.copy(alpha = 0.5f))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val visibleMods = mods.toList()
                if (steam.isEmpty() && visibleMods.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShapeBadge(Icons.Rounded.DownloadDone, ExpressiveShapes.Cookie9, size = 72.dp)
                        Text("No hay descargas en curso", style = MaterialTheme.typography.titleMedium)
                    }
                }
                steam.forEach { dl ->
                    val g = lib.games.firstOrNull { it.steamAppId == dl.appId }
                    val sp = speeds[dl.appId] ?: 0.0
                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (g != null) GameImage(g.heroSrc() ?: g.coverSrc(), g.name, 300, Modifier.size(width = 120.dp, height = 56.dp), RoundedCornerShape(12.dp))
                            else Box(Modifier.size(width = 120.dp, height = 56.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHighest))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                Spacer(Modifier.height(6.dp))
                                dl.progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round) }
                                    ?: LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                                Text(
                                    "Steam · " + (if (dl.toDownload > 0) "${sizeText(dl.downloaded)} / ${sizeText(dl.toDownload)}" else "Descargando") + " · ${rate(sp)}" +
                                        (if (sp > 0 && dl.toDownload > dl.downloaded) " · faltan ${eta((dl.toDownload - dl.downloaded) / sp)}" else ""),
                                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                visibleMods.forEach { d ->
                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.modName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text("${d.file} · ${d.game}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Spacer(Modifier.height(6.dp))
                                when (d.state) {
                                    "downloading", "queued" -> {
                                        if (d.total > 0) LinearProgressIndicator(progress = { (d.downloaded.toFloat() / d.total).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                                        else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                                        Text(
                                            if (d.state == "queued") "En cola" else sizeText(d.downloaded) + (if (d.total > 0) " / ${sizeText(d.total)}" else "") + " · ${rate(d.speed)}" +
                                                (if (d.speed > 0 && d.total > d.downloaded) " · faltan ${eta((d.total - d.downloaded) / d.speed)}" else ""),
                                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                        )
                                    }
                                    "done" -> Text("Completada · ${sizeText(d.target.length())}", style = MaterialTheme.typography.bodySmall, color = cs.primary)
                                    "failed" -> Text("Falló: ${d.error ?: "error desconocido"}", style = MaterialTheme.typography.bodySmall, color = cs.error)
                                    else -> Text("Cancelada", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                            }
                            when (d.state) {
                                "downloading", "queued" -> IconButton(onClick = { ModDownloads.cancel(d) }) { Icon(Icons.Rounded.Close, "Cancelar") }
                                "done" -> {
                                    if (d.installing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                                    else if (d.installed) FilledTonalButton(onClick = { ModInstaller.uninstall(d) }) { Text("Desinstalar") }
                                    else Button(onClick = {
                                        if (!ModInstaller.ready(d)) {
                                            if (d.exe) nativePickFolder("Carpeta para mods ejecutables")?.let { ModInstaller.setExeBase(it) }
                                            else nativePickFolder("Carpeta de mods de ${d.game}")?.let { ModInstaller.setFolder(d.gameId, it) }
                                        }
                                        if (ModInstaller.ready(d)) scope.launch(Dispatchers.IO) { ModInstaller.install(d)?.let { lib.message = it } }
                                    }) { Text("Instalar") }
                                    IconButton(onClick = { ModDownloads.remove(d) }) { Icon(Icons.Rounded.Close, "Quitar de la lista") }
                                }
                                else -> {
                                    IconButton(onClick = { ModDownloads.retry(d) }) { Icon(Icons.Rounded.Refresh, "Reintentar") }
                                    IconButton(onClick = { ModDownloads.remove(d) }) { Icon(Icons.Rounded.Close, "Quitar de la lista") }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(72.dp))
            }
        }
    }
}
