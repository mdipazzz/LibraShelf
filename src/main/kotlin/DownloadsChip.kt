import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

/** Contenido extra que la barra de título dibuja a la derecha, antes de los botones de ventana. */
object TitleExtras { var content by mutableStateOf<(@Composable () -> Unit)?>(null) }

/** Descargas de Steam en curso (se leen de los archivos de Steam cada pocos segundos mientras la app está abierta). */
object ActiveDownloads {
    var steam by mutableStateOf<List<SteamDownload>>(emptyList())
}

@Composable
fun DownloadsWatchEffect() {
    LaunchedEffect(Unit) {
        while (true) {
            ActiveDownloads.steam = runCatching { SteamDownloads.read().second.filter { it.state == "downloading" } }.getOrDefault(emptyList())
            delay(3000)
        }
    }
}

private class DlRow(val name: String, val progress: Float?, val detail: String)

/**
 * Chip de la barra superior con el número de descargas en curso y una barra de progreso. Al pasar el ratón se abre un panel
 * con el detalle (descargando, completadas y errores); al hacer clic se abre la pantalla de Descargas.
 */
@Composable
fun DownloadsChip(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val mods = ModDownloads.list.toList()
    val activeMods = mods.filter { it.state == "downloading" || it.state == "queued" }
    val steam = ActiveDownloads.steam
    val rows = steam.map { DlRow(it.name, it.progress, "Steam · " + sizeText(it.downloaded) + (if (it.toDownload > 0) " / " + sizeText(it.toDownload) else "")) } +
        activeMods.map { m -> DlRow(m.modName, if (m.total > 0) (m.downloaded.toFloat() / m.total).coerceIn(0f, 1f) else null,
            if (m.state == "queued") "En cola" else sizeText(m.downloaded) + (if (m.total > 0) " / " + sizeText(m.total) else "")) }
    val done = mods.count { it.state == "done" }
    val failed = mods.count { it.state == "failed" }
    val count = rows.size
    val known = rows.mapNotNull { it.progress }
    val overall = if (known.isEmpty()) null else known.average().toFloat()

    val chipSrc = remember { MutableInteractionSource() }
    val panelSrc = remember { MutableInteractionSource() }
    val chipHover by chipSrc.collectIsHoveredAsState()
    val panelHover by panelSrc.collectIsHoveredAsState()
    var open by remember { mutableStateOf(false) }
    val any = chipHover || panelHover
    LaunchedEffect(any) { if (any) open = true else { delay(250); open = false } }

    AnimatedVisibility(
        visible = count > 0,
        enter = fadeIn(tween(250)) + expandHorizontally(tween(300)),
        exit = fadeOut(tween(200)) + shrinkHorizontally(tween(250)),
    ) {
        Box {
            Row(
                Modifier.height(40.dp).clip(CircleShape).background(cs.primaryContainer)
                    .hoverable(chipSrc).clickable(interactionSource = chipSrc, indication = null) { lib.downloadsOpen = true }
                    .padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Download, "Descargas", Modifier.size(20.dp), tint = cs.onPrimaryContainer)
                Spacer(Modifier.width(12.dp))
                if (overall != null) LinearProgressIndicator(progress = { overall }, modifier = Modifier.width(60.dp).height(4.dp), strokeCap = StrokeCap.Round,
                    color = cs.primary, trackColor = cs.onPrimaryContainer.copy(alpha = 0.2f), gapSize = 0.dp, drawStopIndicator = {})
                else LinearProgressIndicator(modifier = Modifier.width(60.dp).height(4.dp), strokeCap = StrokeCap.Round,
                    color = cs.primary, trackColor = cs.onPrimaryContainer.copy(alpha = 0.2f))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.size(24.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                    Text("$count", style = tp.labelMedium, color = cs.onPrimary)
                }
            }
            if (open) {
                val dy = with(LocalDensity.current) { 48.dp.roundToPx() }
                Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, dy), properties = PopupProperties(focusable = false)) {
                    Surface(
                        color = cs.surfaceContainerLow, shape = RoundedCornerShape(28.dp), tonalElevation = 0.dp, shadowElevation = 8.dp,
                        modifier = Modifier.width(320.dp).hoverable(panelSrc),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Descargas", style = tp.titleMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { lib.downloadsOpen = true; open = false }) { Text("Ver todo") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatPill("En curso", count, cs.primaryContainer, cs.onPrimaryContainer)
                                StatPill("Listas", done, cs.secondaryContainer, cs.onSecondaryContainer)
                                if (failed > 0) StatPill("Errores", failed, cs.errorContainer, cs.onErrorContainer)
                            }
                            Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                rows.forEach { r ->
                                    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(18.dp)) {
                                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(r.name, style = tp.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                if (r.progress != null) Text("${(r.progress * 100).toInt()} %", style = tp.labelMedium, color = cs.onSurfaceVariant)
                                            }
                                            if (r.progress != null) LinearProgressIndicator(progress = { r.progress }, modifier = Modifier.fillMaxWidth().height(5.dp), strokeCap = StrokeCap.Round)
                                            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(5.dp), strokeCap = StrokeCap.Round)
                                            Text(r.detail, style = tp.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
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
private fun StatPill(label: String, n: Int, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
    Row(Modifier.clip(CircleShape).background(bg).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("$label $n", style = MaterialTheme.typography.labelLarge, color = fg)
    }
}
