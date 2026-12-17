import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpOffset

/** Envuelve un juego de la lista o la cuadrícula: al hacer clic derecho abre su menú contextual en el cursor. */
@Composable
fun GameContextArea(lib: Library, game: Game, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var pos by remember { mutableStateOf(DpOffset.Zero) }
    val density = LocalDensity.current
    Box(
        modifier.pointerInput(game.id) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                        val p = e.changes.first().position
                        pos = with(density) { DpOffset(p.x.toDp(), p.y.toDp()) }
                        lib.select(game.id)
                        open = true
                    }
                }
            }
        },
    ) {
        content()
        MetroGameMenu(lib, game, open, onDismiss = { open = false }, offset = pos)
    }
}

internal class MenuEntry(val icon: ImageVector, val title: String, val desc: String? = null, val onClick: () -> Unit)

/** Menú de un juego con el aspecto del menú contextual de Metrolist: cabecera, fichas de acción rápida y grupos de opciones con descripción. */
@Composable
fun MetroGameMenu(lib: Library, game: Game, expanded: Boolean, onDismiss: () -> Unit, offset: DpOffset = DpOffset.Zero) {
    val cs = MaterialTheme.colorScheme
    val running = lib.isRunning(game.id)
    val mods = remember(expanded) { if (expanded) game.installedMods().size else 0 }
    fun act(f: () -> Unit): () -> Unit = { onDismiss(); f() }

    val gameItems = listOf(
        MenuEntry(Icons.Rounded.Edit, "Opciones de lanzamiento", "Ejecutable, argumentos y datos", act { lib.editGameId = game.id }),
        MenuEntry(Icons.AutoMirrored.Rounded.StickyNote2, "Notas y capturas", "Tus apuntes e imágenes", act { lib.notesGameId = game.id }),
        MenuEntry(Icons.Rounded.AutoAwesome, "Buscar metadatos", "Completa carátula e información", act { Metadata.fillAsync(lib, game.id) }),
    )
    val toolItems = buildList {
        add(MenuEntry(Icons.Rounded.Tune, "Compatibilidad", "Administrador, modo Windows, ejecutor", act { lib.compatGameId = game.id }))
        add(MenuEntry(Icons.Rounded.Save, "Copias de guardado", "Guardar y restaurar tu progreso", act { lib.backupGameId = game.id }))
        if (mods > 0) add(MenuEntry(Icons.Rounded.Extension, "Mods instalados ($mods)", "Ver y desinstalar sus mods", act { lib.installedModsGame = game.id }))
    }
    var openIdx by remember { mutableStateOf(-1) }
    LaunchedEffect(expanded) { if (!expanded) openIdx = -1 }
    val group2 = listOf(MenuEntry(Icons.Rounded.Delete, "Quitar de la biblioteca", "Los archivos del juego no se tocan", act { lib.removeGameId = game.id }))

    DropdownMenu(
        expanded, onDismiss, offset = offset, shape = RoundedCornerShape(28.dp),
        containerColor = cs.surfaceContainerLow, tonalElevation = 0.dp,
    ) {
        Column(Modifier.width(320.dp).padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Cabecera
            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                GameImage(game.iconSrc(), game.name, 128, Modifier.size(48.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(game.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (game.playSeconds > 0) formatHours(game.playSeconds) + " jugadas" else "Sin jugar", style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            // Acciones rápidas
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val shapes = listOf(
                    RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 5.dp, bottomEnd = 5.dp),
                    RoundedCornerShape(5.dp),
                    RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp, topEnd = 20.dp, bottomEnd = 20.dp),
                )
                MenuTile(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, if (running) "Detener" else "Jugar", shapes[0], Modifier.weight(1f),
                    act { if (running) lib.stop(game.id) else lib.launch(game.id) })
                MenuTile(Icons.Rounded.Favorite, if (game.favorite) "Quitar fav." else "Favorito", shapes[1], Modifier.weight(1f), act { lib.toggleFavorite(game.id) })
                MenuTile(Icons.Rounded.Folder, "Carpeta", shapes[2], Modifier.weight(1f),
                    act { if (!openFolder(game)) lib.message = "No se conoce la carpeta de este juego." })
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HoverSection(0, Icons.Rounded.SportsEsports, "Juego", openIdx, { openIdx = it }, gameItems, openLeft = true)
                HoverSection(1, Icons.Rounded.Build, "Herramientas", openIdx, { openIdx = it }, toolItems, openLeft = true)
            }
            MenuGroup(group2)
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun MenuTile(icon: ImageVector, label: String, shape: RoundedCornerShape, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.height(76.dp).clip(shape).background(cs.secondaryContainer).clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = cs.onSecondaryContainer)
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MenuGroup(items: List<MenuEntry>) {
    val cs = MaterialTheme.colorScheme
    // Un solo bloque redondeado; al pasar el ratón, cada opción se resalta como una píldora propia, algo hundida respecto al borde del bloque.
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainerHigh).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { MenuRows(items) }
}

/** Las filas de un grupo (sin el bloque de fondo), para poder anidarlas dentro de una sección desplegable. */
@Composable
internal fun MenuRows(items: List<MenuEntry>) {
    val cs = MaterialTheme.colorScheme
    items.forEach { e ->
        val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val hover by src.collectIsHoveredAsState()
        val bg by androidx.compose.animation.animateColorAsState(if (hover) cs.surfaceContainerHighest else cs.surfaceContainerHighest.copy(alpha = 0f), androidx.compose.animation.core.tween(120))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)
                .hoverable(src).clickable(interactionSource = src, indication = null, onClick = e.onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(e.icon, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium)
                e.desc?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
            }
        }
    }
}

