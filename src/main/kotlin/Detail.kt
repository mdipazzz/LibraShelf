@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

private val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

private fun dayMonth(ms: Long?): String {
    if (ms == null) return "—"
    val d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault())
    return "${d.dayOfMonth} ${months[d.monthValue - 1]}"
}

fun openFolder(game: Game): Boolean {
    val dir = game.installDir?.takeIf { it.isNotBlank() }?.let { File(it) }
        ?: game.exePath?.takeIf { it.isNotBlank() && !it.startsWith("shell:") }?.let { File(it).parentFile }
    if (dir != null && dir.exists()) {
        runCatching { java.awt.Desktop.getDesktop().open(dir) }
        return true
    }
    return false
}

private fun openUrl(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
}

/** Detalle de un juego: hero a todo el ancho con su logo, acciones, "Acerca de" y logros. */
@Composable
fun Detail(lib: Library, game: Game, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 860.dp
            val heroH = min(maxWidth.value / 3.3f, maxHeight.value * 0.48f).dp
            Column(Modifier.fillMaxSize().smoothVScroll().padding(bottom = 96.dp)) {
                Hero(lib, game, heroH)
                Column(Modifier.padding(horizontal = 28.dp)) {
                    Spacer(Modifier.height(22.dp))
                    Reveal(game.id, 40) { ActionRow(lib, game) }
                    if ((game.steamAppId != null && UiSettings.storeLinks) || GameLinks.get(game.id).isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Reveal(game.id, 90) { StoreLinks(if (UiSettings.storeLinks) game.steamAppId else null, game.id) }
                    }
                    Spacer(Modifier.height(28.dp))
                    Reveal(game.id, 140) { AboutRow(lib, game, wide) }
                    if (game.screenshots.isNotEmpty()) {
                        Spacer(Modifier.height(28.dp))
                        Reveal(game.id, 190) { Screenshots(game) }
                    }
                }
            }
        }
    }
}

/** Panel vertical (estilo Playnite) que se abre a la derecha de la cuadrícula. */
@Composable
fun DetailPanel(lib: Library, game: Game, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().smoothVScroll().padding(bottom = 96.dp)) {
                Hero(lib, game, 210.dp)
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Spacer(Modifier.height(18.dp))
                    Reveal(game.id, 40) { ActionRow(lib, game, compact = true) }
                    if ((game.steamAppId != null && UiSettings.storeLinks) || GameLinks.get(game.id).isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Reveal(game.id, 90) { StoreLinks(if (UiSettings.storeLinks) game.steamAppId else null, game.id) }
                    }
                    Spacer(Modifier.height(22.dp))
                    Reveal(game.id, 140) { AboutRow(lib, game, wide = false) }
                    if (game.screenshots.isNotEmpty()) {
                        Spacer(Modifier.height(22.dp))
                        Reveal(game.id, 190) { Screenshots(game) }
                    }
                }
            }
            FilledTonalIconButton(
                onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(36.dp),
            ) { Icon(Icons.Rounded.Close, "Cerrar", Modifier.size(18.dp)) }
        }
    }
}

// ------------------------------------------------------------------ Hero

@Composable
private fun Hero(lib: Library, game: Game, height: androidx.compose.ui.unit.Dp) {
    val cs = MaterialTheme.colorScheme
    val heroImg by rememberImage(game.heroSrc(), 1800)
    val logoSrc = game.logoSrc()
    val logoImg by rememberImage(logoSrc, 900)
    var editing by remember(game.id) { mutableStateOf(false) }
    var sc by remember(game.id) { mutableStateOf(game.logoScale.toFloat()) }
    var dx by remember(game.id) { mutableStateOf(game.logoDx.toFloat()) }
    var dy by remember(game.id) { mutableStateOf(game.logoDy.toFloat()) }
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }

        Crossfade(heroImg, animationSpec = tween(450)) { l ->
            if (l != null) Image(l.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(cs.surfaceContainerHighest))
        }
        // Degradado inferior: el hero se funde con el panel.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.7f to Color.Transparent,
                    1f to cs.surface.copy(alpha = 0.92f),
                )
            )
        )

        val lg = logoImg
        if (lg != null) {
            val scale = if (editing) sc else game.logoScale.toFloat()
            val ldx = if (editing) dx else game.logoDx.toFloat()
            val ldy = if (editing) dy else game.logoDy.toFloat()
            val aspect = lg.image.width.toFloat() / lg.image.height.toFloat()
            val logoHPx = (hPx * 0.42f * scale).coerceIn(24f, hPx * 0.9f)
            val logoWPx = min(logoHPx * aspect, wPx * 0.9f)
            val logoHDp = with(density) { logoHPx.toDp() }
            val logoWDp = with(density) { logoWPx.toDp() }
            Box(
                Modifier
                    .offset { IntOffset((wPx / 2 + ldx * wPx - logoWPx / 2).roundToInt(), (ldy * hPx).roundToInt()) }
                    .size(logoWDp, logoHDp)
                    .then(if (editing) Modifier.border(2.dp, cs.primary, RoundedCornerShape(8.dp)) else Modifier)
                    .pointerInput(editing) {
                        if (editing) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                dx = (dx + drag.x / wPx).coerceIn(-0.5f, 0.5f)
                                dy = (dy + drag.y / hPx).coerceIn(-0.1f, 0.95f)
                            }
                        } else {
                            detectTapGestures(onDoubleTap = {
                                sc = game.logoScale.toFloat(); dx = game.logoDx.toFloat(); dy = game.logoDy.toFloat()
                                editing = true
                            })
                        }
                    },
            ) {
                // Sombra suave que sigue la silueta del PNG.
                Image(
                    lg.image, null, contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.Black, BlendMode.SrcIn),
                    modifier = Modifier.fillMaxSize().offset(y = 3.dp).blur(4.dp).alpha(0.6f),
                )
                Image(lg.image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        } else if (logoSrc == null) {
            // Sin logo: el nombre sobre el hero.
            Text(
                game.name, style = MaterialTheme.typography.displaySmall, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 20.dp, end = 24.dp),
            )
        }

        if (editing) {
            Surface(
                color = cs.surfaceContainerHigh.copy(alpha = 0.95f), shape = CircleShape,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Arrastra para mover", style = MaterialTheme.typography.labelMedium, color = cs.onSurface)
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { sc = (sc - 0.1f).coerceAtLeast(0.3f) }) { Text("−") }
                    TextButton(onClick = { sc = (sc + 0.1f).coerceAtMost(2.1f) }) { Text("+") }
                    TextButton(onClick = { sc = 1f; dx = 0f; dy = 0.06f }) {
                        Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp))
                    }
                    Button(onClick = {
                        lib.update(game.copy(logoScale = sc.toDouble(), logoDx = dx.toDouble(), logoDy = dy.toDouble()))
                        editing = false
                    }) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Listo")
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Acciones

@Composable
private fun ActionRow(lib: Library, game: Game, compact: Boolean = false) {
    val running = lib.isRunning(game.id)
    var editing by remember(game.id) { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    val modCount = remember(game.id, lib.installedModsGame) { game.installedMods().size }
    var confirmRemove by remember(game.id) { mutableStateOf(false) }

    val play: @Composable () -> Unit = {
        SplitButton(
            label = if (running) "Detener" else "Jugar",
            icon = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            onClick = { if (running) lib.stop(game.id) else lib.launch(game.id) },
            inverted = running,
        )
    }
    val stats: @Composable (Modifier) -> Unit = { m ->
        FlowRow(
            m,
            horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Stat(null, "Última sesión", dayMonth(game.lastPlayed))
            Stat(Icons.Rounded.Timer, "Tiempo de juego", if (game.playSeconds <= 0) "Sin jugar" else formatHours(game.playSeconds))
            Stat(
                Icons.Rounded.HourglassBottom, "HLTB",
                if (game.ttbNormally > 0 || game.ttbHastily > 0) beatHint(game) else "Buscar",
                onClick = { lib.hltbId = game.id },
            )
        }
    }
    val buttons: @Composable () -> Unit = { ButtonGroup {
        GroupButton(Icons.Rounded.Favorite, game.favorite, first = true, last = false) { lib.toggleFavorite(game.id) }
        Spacer(Modifier.width(2.dp))
        GroupButton(Icons.Rounded.Edit, false, first = false, last = false) { editing = true }
        Spacer(Modifier.width(2.dp))
        Box {
            GroupButton(Icons.Rounded.MoreVert, false, first = false, last = true) { moreMenu = true }
            MetroGameMenu(lib, game, moreMenu, onDismiss = { moreMenu = false })
        }
    } }
    if (compact) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                play(); Spacer(Modifier.weight(1f)); buttons()
            }
            Spacer(Modifier.height(18.dp))
            stats(Modifier.fillMaxWidth())
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            play()
            Spacer(Modifier.width(32.dp))
            stats(Modifier.weight(1f))
            Spacer(Modifier.width(16.dp))
            buttons()
        }
    }

    if (editing) GameEditor(lib, game, onClose = { editing = false })
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("¿Quitar \"${game.name}\"?") },
            text = { Text("Solo se quita de la biblioteca; los archivos del juego no se tocan.") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; lib.remove(game.id) }) { Text("Quitar") } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") } },
        )
    }
}

/** Botón dividido M3E: acción principal + flecha con menú; las esquinas se aplanan al presionar. */
@Composable
fun SplitButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    inverted: Boolean = false,
    menu: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    // Igual que MetrolistPlayPauseButton: FilledTonalButton con primaryContainer / onPrimaryContainer (0.9 de alfa al pasar el ratón).
    val btnBg = cs.primaryContainer
    val btnFg = cs.onPrimaryContainer
    var open by remember { mutableStateOf(false) }
    val mainSrc = remember { MutableInteractionSource() }
    val arrowSrc = remember { MutableInteractionSource() }
    val mainPressed by mainSrc.collectIsPressedAsState()
    val arrowPressed by arrowSrc.collectIsPressedAsState()
    val mainHover by mainSrc.collectIsHoveredAsState()
    val arrowHover by arrowSrc.collectIsHoveredAsState()
    val full = 26.dp
    val soft = 8.dp
    // Al presionar, el botón se ensancha con rebote (las esquinas no cambian).
    val grow by animateDpAsState(
        if (mainPressed) 22.dp else 0.dp,
        spring(dampingRatio = 0.4f, stiffness = 380f),
    )
    val arrowGrow by animateDpAsState(
        if (arrowPressed) 10.dp else 0.dp,
        spring(dampingRatio = 0.4f, stiffness = 380f),
    )
    val arrL by animateDpAsState(if (open) 14.dp else soft, spring(dampingRatio = 0.6f, stiffness = 500f))
    val arrR by animateDpAsState(if (open) 14.dp else full, spring(dampingRatio = 0.6f, stiffness = 500f))
    val rot by animateFloatAsState(if (open) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f))
    val ripple = androidx.compose.material3.ripple()
    // Sin jugar: rectángulo redondeado; jugando (inverted): píldora completa.
    val mainR by animateDpAsState(if (inverted) 24.dp else 14.dp, spring(dampingRatio = 0.6f, stiffness = 500f))
    // Al presionar Jugar, el color claro y el oscuro se intercambian.
    val mainBg by androidx.compose.animation.animateColorAsState(if (inverted) btnFg else if (mainHover) btnBg.copy(alpha = 0.9f) else btnBg, androidx.compose.animation.core.tween(140))
    val mainFg by androidx.compose.animation.animateColorAsState(if (inverted) btnBg else btnFg, androidx.compose.animation.core.tween(140))

    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.height(48.dp)
                .clip(RoundedCornerShape(topStart = mainR, bottomStart = mainR, topEnd = if (menu != null) soft else mainR, bottomEnd = if (menu != null) soft else mainR))
                .background(mainBg)
                .clickable(interactionSource = mainSrc, indication = ripple, onClick = onClick)
                .padding(horizontal = 26.dp + grow / 2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(24.dp), tint = mainFg)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = mainFg)
        }
        if (menu != null) Box {
            Box(
                Modifier.height(48.dp).width(48.dp + arrowGrow)
                    .clip(RoundedCornerShape(topStart = arrL, bottomStart = arrL, topEnd = arrR, bottomEnd = arrR))
                    .background(if (arrowHover) btnBg.copy(alpha = 0.9f) else btnBg)
                    .clickable(interactionSource = arrowSrc, indication = ripple) { open = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.KeyboardArrowDown, null, tint = btnFg,
                    modifier = Modifier.rotate(rot),
                )
            }
            DropdownMenu(open, { open = false }, shape = RoundedCornerShape(20.dp)) { menu { open = false } }
        }
    }
}

@Composable
private fun Stat(icon: ImageVector?, label: String, value: String, onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val base = Modifier.clip(RoundedCornerShape(16.dp))
    Row(
        (if (onClick != null) base.clickable(onClick = onClick) else base).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            ShapeBadge(icon, ExpressiveShapes.Cookie9, size = 46.dp, container = cs.secondaryContainer, content = cs.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
        }
        Column {
            Text(label, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = cs.onSurface)
        }
    }
}

@Composable
private fun StoreLinks(appId: Int?, gameId: String) {
    val cs = MaterialTheme.colorScheme
    val steam = if (appId == null) emptyList() else listOf(
        "Página de la tienda" to "https://store.steampowered.com/app/$appId",
        "Centro de la comunidad" to "https://steamcommunity.com/app/$appId",
        "Tienda de puntos" to "https://store.steampowered.com/points/shop/app/$appId",
        "Discusiones" to "https://steamcommunity.com/app/$appId/discussions/",
        "Guías" to "https://steamcommunity.com/app/$appId/guides/",
        "Soporte" to "https://help.steampowered.com/wizard/HelpWithGame/?appid=$appId",
    )
    // Los enlaces extra (p. ej. los de Playnite) salen junto a los de Steam.
    val links = steam + GameLinks.get(gameId)
    // Una sola fila con desplazamiento horizontal (rueda del ratón o arrastre con Shift) para que no se amontonen si son muchos.
    val scroll = androidx.compose.foundation.rememberScrollState()
    Row(
        Modifier.fillMaxWidth().hScroll(scroll),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        links.forEach { (label, url) ->
            AssistChip(
                onClick = { openUrl(url) },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                shape = androidx.compose.foundation.shape.CircleShape,
                colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(containerColor = cs.secondaryContainer, labelColor = cs.onSecondaryContainer),
                border = null,
            )
        }
    }
}

// ------------------------------------------------------------------ Acerca de + logros + info

private class InfoData(val icon: ImageVector, val label: String, val value: String)

@Composable
private fun AboutRow(lib: Library, game: Game, wide: Boolean) {
    val cs = MaterialTheme.colorScheme
    val hasAch = game.achievementsTotal > 0 || (game.id !in achNone && (game.steamAppId != null || game.newgroundsAppId.isNotBlank() || (RaLinks.get(game.id) != null || EmuLaunch.linkOf(game) != null)))
    val achW = 360.dp
    LaunchedEffect(game.id) { lib.autoLinkSteamAch(game.id) }
    val info = buildList {
        add(InfoData(Icons.Rounded.Storefront, "Biblioteca", game.source.label))
        if (game.status != PlayStatus.none) add(InfoData(Icons.Rounded.Flag, "Estado", game.status.label))
        game.reviews?.takeIf { it.isNotBlank() }?.let { add(InfoData(Icons.Rounded.Star, "Reseñas", it)) }
        if (game.genres.isNotEmpty()) add(InfoData(Icons.Rounded.Category, "Géneros", game.genres.joinToString(", ")))
        game.developer.toString().takeIf { it.isNotBlank() && it != "null" }?.let { add(InfoData(Icons.Rounded.Code, "Desarrollador", it)) }
        game.publisher.toString().takeIf { it.isNotBlank() && it != "null" }?.let { add(InfoData(Icons.Rounded.Business, "Editor", it)) }
        releaseText(game.releaseDate)?.let { add(InfoData(Icons.Rounded.Event, "Lanzamiento", it)) }
        game.tags.filter { tagGroup(it) == "Mando" }.takeIf { it.isNotEmpty() }?.let { add(InfoData(Icons.Rounded.SportsEsports, "Mando", it.joinToString(", "))) }
        if (game.collections.isNotEmpty()) add(InfoData(Icons.Rounded.CollectionsBookmark, "Colecciones", game.collections.joinToString(", ")))
        if (game.notes.isNotBlank()) add(InfoData(Icons.AutoMirrored.Rounded.StickyNote2, "Notas", game.notes))
    }

    Column {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    GameImage(game.coverSrc(), game.name, 600, Modifier.width(130.dp).height(195.dp), RoundedCornerShape(16.dp), spinner = true)
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                .background(cs.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Info, null, Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                            Spacer(Modifier.width(6.dp))
                            Text("Acerca de", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                        }
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(topEnd = 28.dp, bottomStart = 28.dp, bottomEnd = 28.dp))
                                .background(cs.surfaceContainerHigh).padding(24.dp),
                        ) {
                            ExpandableText(
                                if (game.description.isBlank()) "Sin descripción todavía." else game.description,
                                style = MaterialTheme.typography.bodyLarge, color = cs.onSurface, key = game.id,
                            )
                            AboutDetails(game)
                        }
                    }
                }
                if (hasAch && wide && info.isNotEmpty()) {
                    Spacer(Modifier.height(20.dp))
                    InfoGroup(info)
                }
            }
            if (hasAch && wide) {
                Spacer(Modifier.width(28.dp))
                AchievementsCard(lib, game, Modifier.width(achW))
            }
        }
        if (hasAch && !wide) {
            Spacer(Modifier.height(20.dp))
            AchievementsCard(lib, game, Modifier.fillMaxWidth())
        }
        if (info.isNotEmpty() && !(hasAch && wide)) {
            Spacer(Modifier.height(20.dp))
            InfoGroup(info)
        }
    }
}

@Composable
private fun TagChip(text: String) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(cs.secondaryContainer)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer) }
}

@Composable
private fun InfoGroup(items: List<InfoData>) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 12.dp
        val cols = (maxWidth.value / 260f).toInt().coerceIn(1, 6)
        val w = (maxWidth - gap * (cols - 1)) / cols
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            val shapes = listOf(ExpressiveShapes.Cookie9, ExpressiveShapes.Flower, ExpressiveShapes.Clover4, ExpressiveShapes.Burst6, ExpressiveShapes.Pebble5, ExpressiveShapes.Sunny)
            val tones = listOf(cs.primaryContainer to cs.onPrimaryContainer, cs.secondaryContainer to cs.onSecondaryContainer, cs.tertiaryContainer to cs.onTertiaryContainer)
            items.forEachIndexed { i, it ->
                Row(
                    Modifier.width(w).clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShapeBadge(it.icon, shapes[i % shapes.size], size = 44.dp, container = tones[i % tones.size].first, content = tones[i % tones.size].second)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(it.label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                        Text(it.value, style = MaterialTheme.typography.titleSmall, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private val achTried = mutableSetOf<String>()
/** Juegos cuyos logros ya se consultaron y no tienen ninguno: no se muestra su tarjeta. */
private val achNone = androidx.compose.runtime.mutableStateListOf<String>()

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AchievementsCard(lib: Library, game: Game, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val total = game.achievementsTotal
    val done = game.achievementsDone
    val src = remember { MutableInteractionSource() }
    var list by remember(game.id, done, total) { mutableStateOf(Achievements.readCache(game.id)) }
    LaunchedEffect(game.id) {
        if (list == null && ((game.steamAppId != null && SteamAccount.id.isNotBlank()) || ((RaLinks.get(game.id) != null || EmuLaunch.linkOf(game) != null) && RaPrefs.ready) || (game.newgroundsAppId.isNotBlank() && NgPrefs.user.isNotBlank())) && achTried.add(game.id)) {
            lib.fetchAchievements(game.id)
            list = Achievements.readCache(game.id)
        }
        if (game.achievementsTotal == 0 && list.isNullOrEmpty() && game.id in achTried && game.id !in achNone) achNone.add(game.id)
        // La fecha y la rareza pueden llegar después (detalles de Newgrounds, porcentajes de Steam): refresca la lista abierta.
        while (true) {
            kotlinx.coroutines.delay(3000)
            val fresh = Achievements.readCache(game.id)
            if (fresh != null && fresh != list) list = fresh
        }
    }
    val items = list.orEmpty()
    val unlocked = items.filter { it.unlocked }.sortedByDescending { it.unlockedAt ?: 0L }
    val locked = items.filter { !it.unlocked }
    val shownTotal = if (items.isNotEmpty()) items.size else total
    val shownDone = if (items.isNotEmpty()) unlocked.size else done

    Column(
        modifier.clip(RoundedCornerShape(28.dp)).background(cs.surfaceContainerHigh)
            .clickable(interactionSource = src, indication = androidx.compose.material3.ripple()) { lib.achievementsId = game.id }
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(cs.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = cs.onSecondaryContainer)
            }
            Spacer(Modifier.width(12.dp))
            Text("Logros", style = tp.titleLarge, color = cs.onSurface, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurface)
        }
        if (shownTotal > 0) {
            val p by animateFloatAsState(shownDone.toFloat() / shownTotal, tween(700))
            val unlockedText = tr("Has desbloqueado $shownDone/$shownTotal ")
            Text(
                buildAnnotatedString {
                    append(unlockedText)
                    withStyle(SpanStyle(color = cs.onSurfaceVariant)) { append("(${"%.1f".format(shownDone * 100.0 / shownTotal)} %)") }
                },
                style = tp.bodyMedium, color = cs.onSurface,
            )
            LinearProgressIndicator(
                progress = { p }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = cs.primary, trackColor = cs.surfaceContainerHighest,
            )
        }
        if (items.isNotEmpty()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val iconSize = 48.dp
                val gap = 6.dp
                val slots = ((maxWidth + gap) / (iconSize + gap)).toInt().coerceAtLeast(3)
                @Composable fun strip(list: List<Achievement>) {
                    val fits = list.size <= slots
                    val shown = if (fits) list else list.take(slots - 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        shown.forEach { AchIcon(it, iconSize) }
                        if (!fits) Box(
                            Modifier.size(iconSize).clip(RoundedCornerShape(14.dp)).background(cs.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) { Text("+${list.size - shown.size}", style = tp.titleSmall, color = cs.onPrimaryContainer) }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (unlocked.isNotEmpty()) {
                        val last = unlocked.first()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AchIcon(last, 56.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(last.name, style = tp.titleSmall, color = cs.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if (last.description.isNotBlank())
                                    Text(last.description, style = tp.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        strip(unlocked.drop(1).ifEmpty { unlocked })
                    } else {
                        Text("Aún no has desbloqueado ninguno.", style = tp.bodyMedium, color = cs.onSurfaceVariant)
                    }
                    if (locked.isNotEmpty()) {
                        HorizontalDivider(color = cs.outlineVariant)
                        Text("Logros bloqueados", style = tp.labelLarge, color = cs.onSurfaceVariant)
                        strip(locked)
                    }
                }
            }
        } else if (total == 0) {
            Text("Pulsa para ver los logros de este juego.", style = tp.bodyMedium, color = cs.onSurfaceVariant)
        }
        Text(
            if (game.steamAppId != null || (RaLinks.get(game.id) != null || EmuLaunch.linkOf(game) != null) || game.newgroundsAppId.isNotBlank()) "Ver mis logros" else "Ver logros", style = tp.labelLarge, color = cs.primary,
            modifier = Modifier.align(Alignment.End).padding(top = 4.dp),
        )
    }
}

@Composable
private fun Screenshots(game: Game) {
    val cs = MaterialTheme.colorScheme
    Text("Capturas", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
    Spacer(Modifier.height(8.dp))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(game.screenshots) { path ->
            GameImage(
                path.takeIf { File(it).exists() }, "", 480,
                Modifier.width(240.dp).height(135.dp)
                    .clickable { runCatching { java.awt.Desktop.getDesktop().open(File(path)) } },
                RoundedCornerShape(16.dp),
            )
        }
    }
}

private fun tagIcon(t: String): ImageVector {
    val s = t.lowercase()
    return when {
        "remote play" in s -> Icons.Rounded.Cast
        "cooperativ" in s || "multijugador" in s || "jcj" in s -> Icons.Rounded.Groups
        "jugador" in s -> Icons.Rounded.Person
        "logros" in s -> Icons.Rounded.EmojiEvents
        "cromos" in s -> Icons.Rounded.Style
        "mando" in s -> Icons.Rounded.SportsEsports
        "editor" in s || "workshop" in s || "mods" in s -> Icons.Rounded.Build
        "préstamo" in s || "familiar" in s -> Icons.Rounded.FamilyRestroom
        "nube" in s -> Icons.Rounded.Cloud
        else -> Icons.Rounded.Sell
    }
}

private fun releaseText(v: Any?): String? = when (v) {
    null -> null
    is Long -> if (v <= 0) null else java.time.Instant.ofEpochMilli(v).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .let { "${it.dayOfMonth} ${months[it.monthValue - 1]} ${it.year}" }
    else -> v.toString().takeIf { it.isNotBlank() && it != "0" }
}

/** Bajo la descripción: datos del juego (desarrollador, editor, lanzamiento) y, al lado, sus características con icono. */
@Composable
private fun AboutDetails(game: Game) {
    val cs = MaterialTheme.colorScheme
    // Desarrollador, editor, lanzamiento y mando se muestran abajo, con el resto de datos; los logros de Steam ya tienen su tarjeta.
    val shown = TagClean.clean(game.tags).filter { tagGroup(it) != "Mando" && "logros" !in it.lowercase() }
    if (shown.isEmpty()) return
    Spacer(Modifier.height(18.dp))
    androidx.compose.material3.HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
    Spacer(Modifier.height(16.dp))
    Column {
        // Las características, agrupadas por tipo y en línea para que no se alargue tanto.
        val groups = shown.groupBy { tagGroup(it) }.toList().sortedBy { (g, _) -> TAG_GROUPS.indexOf(g) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            groups.forEach { (g, list) ->
                Row(verticalAlignment = Alignment.Top) {
                    Text(g, style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.width(84.dp).padding(top = 2.dp))
                    var all by remember(game.id, g) { mutableStateOf(false) }
                    val visible = if (all || list.size <= 10) list else list.take(8)
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visible.forEach { t ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(tagIcon(t), null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                                Spacer(Modifier.width(6.dp))
                                Text(t, style = MaterialTheme.typography.bodySmall, color = cs.onSurface, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                        }
                        if (list.size > 10) TextButton(onClick = { all = !all }) { Text(if (all) "Mostrar menos" else "Mostrar ${list.size - 8} más") }
                    }
                }
            }
        }
    }
}

private val TAG_GROUPS = listOf("Jugadores", "Mando", "Steam", "Extras")

private fun tagGroup(t: String): String {
    val s = t.lowercase()
    return when {
        "jugador" in s || "cooperativ" in s || "jcj" in s || "multi" in s || "pantalla dividida" in s || "split" in s -> "Jugadores"
        "mando" in s || "controlador" in s -> "Mando"
        "steam" in s || "remote play" in s || "préstamo" in s || "familiar" in s || "nube" in s || "cromos" in s || "workshop" in s || "logros" in s -> "Steam"
        else -> "Extras"
    }
}
