@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import java.awt.FileDialog
import java.awt.Frame
import java.time.LocalDate
import java.time.ZoneId

/** Selector de archivo moderno del sistema. Devuelve la ruta o null. */
fun pickFile(title: String, extensions: List<String> = emptyList()): String? =
    pickFiles(title, extensions, false).firstOrNull()

/** Varios archivos con el selector moderno del Explorador (NativeDialogs.kt). */
fun pickFiles(title: String, extensions: List<String> = emptyList(), multiple: Boolean = true): List<String> =
    nativePickFiles(title, extensions, multiple)

private fun csv(s: String) = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }
private val dateFmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")
private fun fmtDate(ms: Long?): String =
    ms?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFmt) } ?: ""
private fun parseDate(s: String): Long? = runCatching {
    LocalDate.parse(s.trim(), dateFmt).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

private enum class EdTab(val label: String) { general("General"), media("Multimedia"), user("Usuario"), advanced("Avanzado"), links("Enlaces"), install("Instalación") }

/** Campo de fecha dd/mm/aaaa con botón de calendario. */
@Composable
private fun DateField(label: String, value: String, onChange: (String) -> Unit, icon: ImageVector, error: String?) {
    var open by remember { mutableStateOf(false) }
    Field(label, value, onChange, icon = icon, hint = "Sin definir", error = error, trailing = {
        Row {
            if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Quitar fecha") }
            IconButton(onClick = { open = true }) { Icon(Icons.Rounded.CalendarMonth, "Elegir fecha") }
        }
    })
    if (open) {
        val initial = runCatching { LocalDate.parse(value.trim(), dateFmt).toEpochDay() * 86_400_000L }.getOrNull()
        val st = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L)).format(dateFmt)) }
                    open = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
        ) { DatePicker(st) }
    }
}

@Composable
private fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    icon: ImageVector? = null, hint: String? = null, error: String? = null, lines: Int = 1,
    keyboardNumbers: Boolean = false, trailing: @Composable (() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        placeholder = hint?.let { { Text(it) } },
        singleLine = lines == 1, minLines = lines,
        isError = error != null, supportingText = error?.let { { Text(it) } },
        leadingIcon = icon?.let { { Icon(it, null, tint = cs.onSurfaceVariant) } },
        trailingIcon = trailing,
        keyboardOptions = if (keyboardNumbers) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
        else androidx.compose.foundation.text.KeyboardOptions.Default,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = cs.surfaceContainerHighest, focusedContainerColor = cs.surfaceContainerHighest,
            errorContainerColor = cs.surfaceContainerHighest,
            unfocusedBorderColor = Color.Transparent, focusedBorderColor = cs.primary,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun EdCard(icon: ImageVector, title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp, 16.dp, 18.dp, 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(11.dp)).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp))
                }
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.primary)
            }
            content()
        }
    }
}

@Composable
private fun Two(a: @Composable RowScope.() -> Unit, b: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.weight(1f)) { a() }
        Row(Modifier.weight(1f)) { b() }
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, tint = cs.onSurfaceVariant)
        Text(title, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

/** Editor de metadatos: [game] = null añade un juego nuevo. */
@Composable
fun GameEditor(lib: Library, game: Game?, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tp = MaterialTheme.typography
    val scope = rememberCoroutineScope()
    val isNew = game == null
    val isSteam = game?.source == GameSource.steam
    val g0 = game ?: Game(id = "manual-${System.currentTimeMillis()}", name = "")
    /** Versión viva (el artwork se aplica al momento desde Multimedia). */
    val cur = lib.byId(g0.id) ?: g0

    var tab by remember { mutableStateOf(EdTab.general) }
    var igdbOpen by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(g0.name) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var developer by remember { mutableStateOf(g0.developer) }
    var publisher by remember { mutableStateOf(g0.publisher) }
    var status by remember { mutableStateOf(g0.status) }
    var category by remember { mutableStateOf(g0.category ?: "") }
    var genres by remember { mutableStateOf(g0.genres.joinToString(", ")) }
    var tags by remember { mutableStateOf(g0.tags.joinToString(", ")) }
    var description by remember { mutableStateOf(g0.description) }
    var collections by remember { mutableStateOf(g0.collections.joinToString(", ")) }
    var notes by remember { mutableStateOf(g0.notes) }
    var ngApp by remember { mutableStateOf(g0.newgroundsAppId) }
    var accent by remember { mutableStateOf(g0.accentColor?.let { "#%06X".format(it and 0xFFFFFF) } ?: "") }
    var hours by remember { mutableStateOf((g0.playSeconds / 3600).toString()) }
    var minutes by remember { mutableStateOf(((g0.playSeconds % 3600) / 60).toString()) }
    var lastPlayed by remember { mutableStateOf(fmtDate(g0.lastPlayed)) }
    var achDone by remember { mutableStateOf(g0.achievementsDone.toString()) }
    var achTotal by remember { mutableStateOf(g0.achievementsTotal.toString()) }
    var release by remember { mutableStateOf(fmtDate(g0.releaseDate)) }
    var favorite by remember { mutableStateOf(g0.favorite) }
    var installed by remember { mutableStateOf(g0.installed) }
    var exe by remember { mutableStateOf(g0.exePath ?: "") }
    var args by remember { mutableStateOf(g0.launchArgs) }
    var appId by remember { mutableStateOf(g0.steamAppId?.toString() ?: "") }
    var runner by remember { mutableStateOf(g0.runner) }
    var pre by remember { mutableStateOf(g0.preLaunch) }
    var post by remember { mutableStateOf(g0.postExit) }
    var logoScale by remember { mutableStateOf(g0.logoScale.toFloat()) }
    var pickerKind by remember { mutableStateOf<ArtKind?>(null) }
    var linkKind by remember { mutableStateOf<ArtKind?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var dcSkip by remember { mutableStateOf(Discord.isSkipped(g0.id)) }
    val ex0 = remember(g0.id) { GameExtras.get(g0.id) }
    var version by remember { mutableStateOf(ex0.version) }
    var manual by remember { mutableStateOf(ex0.manual) }
    var addedOn by remember { mutableStateOf(fmtDate(ex0.added)) }
    val timesPlayed = remember(g0.id) { if (isNew) 0 else runCatching { Db.loadSessions().count { it.gameId == g0.id } }.getOrDefault(0) }
    val links = remember(g0.id) { mutableStateListOf<Pair<String, String>>().apply { addAll(GameLinks.get(g0.id)) } }

    // El tamaño sigue al de la ventana principal (≈90 % de ancho, 93 % de alto).
    val winInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val winW = with(density) { winInfo.containerSize.width.toDp() }
    val winH = with(density) { winInfo.containerSize.height.toDp() }

    val tabs = EdTab.entries.filter { !(isNew && it == EdTab.media) }

    fun save() {
        val n = name.trim()
        if (n.isEmpty()) { nameError = "Escribe un nombre"; tab = EdTab.general; return }
        val done = (achDone.trim().toIntOrNull() ?: 0).coerceIn(0, 99999)
        val total = maxOf((achTotal.trim().toIntOrNull() ?: 0).coerceIn(0, 99999), done)
        val accentInt = accent.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.let { 0xFF000000.toInt() or it }
        val updated = cur.copy(
            name = n, category = category.trim().ifEmpty { null }, description = description.trim(),
            developer = developer.trim(), publisher = publisher.trim(), genres = csv(genres), tags = csv(tags),
            exePath = if (isSteam) cur.exePath else exe.replace("\"", "").trim().ifEmpty { null },
            launchArgs = if (isSteam) cur.launchArgs else args.trim(),
            runner = if (isSteam) cur.runner else runner,
            status = status, logoScale = logoScale.toDouble(), favorite = favorite, installed = installed,
            notes = notes.trim(), preLaunch = pre.trim(), postExit = post.trim(), accentColor = accentInt,
            newgroundsAppId = ngApp.trim(), collections = csv(collections),
            playSeconds = (hours.trim().toLongOrNull() ?: 0).coerceAtLeast(0) * 3600 +
                (minutes.trim().toLongOrNull() ?: 0).coerceIn(0, 59) * 60,
            lastPlayed = parseDate(lastPlayed), releaseDate = parseDate(release),
            achievementsDone = done, achievementsTotal = total,
            steamAppId = if (isSteam) cur.steamAppId else appId.trim().toIntOrNull(),
        )
        Discord.setSkipped(updated.id, dcSkip)
        GameExtras.set(updated.id, GameExtras.Extra(version.trim(), manual.trim(), parseDate(addedOn)))
        GameLinks.set(updated.id, links.toList())
        if (isNew) lib.add(updated) else lib.update(updated)
        onClose()
    }

    Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(32.dp), shadowElevation = 6.dp,
            modifier = Modifier.width(winW * 0.9f).height(winH * 0.93f),
        ) {
            Column {
                Row(Modifier.padding(28.dp, 22.dp, 20.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 14.dp).size(44.dp).clip(RoundedCornerShape(16.dp)).background(cs.primary), contentAlignment = Alignment.Center) {
                        Icon(if (isNew) Icons.Rounded.Add else Icons.Rounded.Edit, null, tint = cs.onPrimary)
                    }
                    Text(if (isNew) "Añadir juego" else "Editar · ${g0.name}", style = tp.headlineSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                ConnectedButtonGroup(tabs, tab, { it.label }, { tab = it }, Modifier.padding(28.dp, 6.dp, 28.dp, 14.dp))
                Column(
                    Modifier.weight(1f).smoothVScroll().padding(28.dp, 4.dp, 28.dp, 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (tab) {
                        EdTab.general -> {
                            EdCard(Icons.Rounded.SportsEsports, "Información") {
                                Field("Nombre", name, { name = it; nameError = null }, icon = Icons.Rounded.Title, error = nameError)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Rellena descripción, géneros, desarrollador y fecha desde IGDB.", Modifier.weight(1f), style = tp.bodySmall, color = cs.onSurfaceVariant)
                                    FilledTonalButton(onClick = { igdbOpen = true }) {
                                        Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Buscar en IGDB")
                                    }
                                }
                                Two(
                                    { Field("Desarrollador", developer, { developer = it }, icon = Icons.Rounded.Code) },
                                    { Field("Distribuidor", publisher, { publisher = it }, icon = Icons.Rounded.Business) },
                                )
                            }
                            EdCard(Icons.Rounded.Flag, "Estado") {
                                ConnectedButtonGroup(PlayStatus.entries.toList(), status, { it.label }, { status = it })
                            }
                            EdCard(Icons.Rounded.Category, "Clasificación") {
                                Field("Categoría", category, { category = it }, icon = Icons.Rounded.Folder, hint = "Sin categoría")
                                Two(
                                    { Field("Géneros", genres, { genres = it }, icon = Icons.Rounded.TheaterComedy, hint = "Separados por comas") },
                                    { Field("Etiquetas", tags, { tags = it }, icon = Icons.Rounded.Sell, hint = "Separadas por comas") },
                                )
                                // Etiquetas rápidas: un toque las pone o las quita.
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("Fangame", "Mod", "Demo", "Early Access", "Indie").forEach { t ->
                                        val on = csv(tags).any { it.equals(t, true) }
                                        FilterChip(
                                            selected = on, shape = CircleShape, label = { Text(t) },
                                            onClick = { tags = (if (on) csv(tags).filterNot { it.equals(t, true) } else csv(tags) + t).joinToString(", ") },
                                        )
                                    }
                                }
                            }
                            EdCard(Icons.Rounded.Notes, "Descripción") {
                                Field("Describe el juego", description, { description = it }, lines = 5)
                            }
                        }

                        EdTab.media -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
                                Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                    ArtSection("Icono", 76.dp, cur.iconPath?.takeIf { java.io.File(it).exists() }, cur.iconPath != null,
                                        { lib.update(cur.copy(iconPath = null)) },
                                        { pickFile("Elige una imagen", IMG)?.let { lib.update(cur.copy(iconPath = it)) } },
                                        { pickerKind = ArtKind.icon },
                                        { linkKind = ArtKind.icon })
                                    ArtSection("Carátula", 340.dp, cur.coverSrc(), cur.coverPath != null,
                                        { lib.update(cur.copy(coverPath = null)) },
                                        { pickFile("Elige una imagen", IMG)?.let { lib.update(cur.copy(coverPath = it)) } },
                                        { pickerKind = ArtKind.cover },
                                        { linkKind = ArtKind.cover })
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                                    ArtSection("Heroes", 190.dp, cur.heroSrc(), cur.heroPath != null,
                                        { lib.update(cur.copy(heroPath = null)) },
                                        { pickFile("Elige una imagen", IMG)?.let { lib.update(cur.copy(heroPath = it)) } },
                                        { pickerKind = ArtKind.hero },
                                        { linkKind = ArtKind.hero })
                                    ArtSection("Logo", 170.dp, cur.logoSrc(), cur.logoPath != null,
                                        { lib.update(cur.copy(logoPath = null)) },
                                        { pickFile("Elige una imagen", IMG)?.let { lib.update(cur.copy(logoPath = it)) } },
                                        { pickerKind = ArtKind.logo },
                                        { linkKind = ArtKind.logo })
                                }
                            }
                            if (cur.logoPath != null) EdCard(Icons.Rounded.FormatSize, "Tamaño del logo") {
                                Text("También puedes hacer doble clic en el logo de la biblioteca para moverlo y cambiar su tamaño.",
                                    style = tp.bodySmall, color = cs.onSurfaceVariant)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Slider(logoScale, { logoScale = it }, valueRange = 0.3f..2.5f, modifier = Modifier.weight(1f))
                                    Text("${(logoScale * 100).toInt()}%", Modifier.width(56.dp), style = tp.labelLarge)
                                    IconButton(onClick = { logoScale = 1f }) { Icon(Icons.Rounded.RestartAlt, "Restablecer") }
                                }
                            }
                            EdCard(Icons.Rounded.PhotoLibrary, "Capturas") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilledTonalButton(onClick = {
                                        val files = pickFiles("Elige capturas", IMG)
                                        if (files.isNotEmpty()) lib.update(cur.copy(screenshots = (cur.screenshots + files).distinct()))
                                    }) { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Añadir imágenes") }
                                    if (cur.screenshots.isNotEmpty()) TextButton(onClick = { lib.update(cur.copy(screenshots = emptyList())) }) { Text("Quitar todas") }
                                }
                                Text(if (cur.screenshots.isEmpty()) "Aún no hay capturas." else "${cur.screenshots.size} capturas.",
                                    style = tp.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }

                        EdTab.user -> {
                            EdCard(Icons.Rounded.EmojiEvents, "Newgrounds") {
                                Text("Pega la URL del juego en Newgrounds (newgrounds.com/portal/view/123456) para traer sus medallas.",
                                    style = tp.bodySmall, color = cs.onSurfaceVariant)
                                Field("URL del juego en Newgrounds", ngApp, { ngApp = it }, icon = Icons.Rounded.Link)
                            }
                            val launchOpts = launchOptions(cur)
                            if (!isNew && launchOpts.size > 1) EdCard(Icons.Rounded.SportsEsports, "Launchers") {
                                val saved = LaunchPrefs.get(cur.id)?.takeIf { k -> launchOpts.any { it.key == k } }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Preguntar desde dónde abrirlo", style = tp.titleSmall)
                                        Text("Si lo desactivas, siempre se abre con el launcher que elijas aquí", style = tp.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    Switch(saved == null, { ask -> LaunchPrefs.set(cur.id, if (ask) null else launchOpts.first().key) })
                                }
                                if (saved != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    launchOpts.forEach { o -> FilterChip(selected = o.key == saved, onClick = { LaunchPrefs.set(cur.id, o.key) }, label = { Text(o.source.label) }) }
                                }
                            }
                            EdCard(Icons.Rounded.Forum, "Discord") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Ya muestra su propio Discord", style = tp.titleSmall)
                                        Text("LibraShelf no pondrá su estado en Discord para este juego", style = tp.bodySmall, color = cs.onSurfaceVariant)
                                    }
                                    Switch(dcSkip, { dcSkip = it })
                                }
                            }
                            EdCard(Icons.Rounded.Palette, "Color del juego") {
                                Text("Por defecto sale de la portada. Si no te gusta, elige uno a mano.", style = tp.bodySmall, color = cs.onSurfaceVariant)
                                val parsed = accent.trim().removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(48.dp).clip(ExpressiveShapes.Cookie9)
                                        .background(parsed?.let { Color(0xFF000000.toInt() or it) } ?: cs.surfaceContainerHighest))
                                    Field("Color (#RRGGBB)", accent, { accent = it }, Modifier.weight(1f), hint = "Automático")
                                    if (accent.isNotEmpty()) IconButton(onClick = { accent = "" }) { Icon(Icons.Rounded.Close, "Quitar color") }
                                }
                                ColorPicker(accent) { accent = it }
                            }
                            EdCard(Icons.Rounded.Bookmark, "Colecciones y notas") {
                                Field("Colecciones", collections, { collections = it }, icon = Icons.Rounded.Collections,
                                    hint = "Separadas por comas, p. ej. Para jugar este mes")
                                val existing = lib.games.flatMap { it.collections }.distinct().filter { it !in csv(collections) }
                                if (existing.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    existing.forEach { c -> AssistChip(onClick = { collections = (csv(collections) + c).joinToString(", ") }, label = { Text(c) }) }
                                }
                                Field("Notas", notes, { notes = it }, icon = Icons.Rounded.StickyNote2, lines = 4)
                            }
                            if (!isNew) EdCard(Icons.Rounded.HourglassBottom, "Tiempo para terminar") {
                                val has = cur.ttbHastily + cur.ttbNormally + cur.ttbCompletely > 0
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        if (has) "Historia ${hoursText(cur.ttbHastily.toLong())} · Historia + extras ${hoursText(cur.ttbNormally.toLong())} · Completista ${hoursText(cur.ttbCompletely.toLong())}"
                                        else "Sin datos todavía.", Modifier.weight(1f), style = tp.bodyMedium)
                                    FilledTonalButton(onClick = { scope.launch { lib.message = lib.fetchHltb(cur.id) } }) {
                                        Icon(Icons.Rounded.CloudDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Obtener de HowLongToBeat")
                                    }
                                }
                            }
                            EdCard(Icons.Rounded.Timer, "Tiempo de juego") {
                                Two(
                                    { Field("Horas", hours, { hours = it }, icon = Icons.Rounded.HourglassBottom, keyboardNumbers = true) },
                                    { Field("Minutos", minutes, { minutes = it }, icon = Icons.Rounded.Schedule, keyboardNumbers = true) },
                                )
                                DateField("Última sesión", lastPlayed, { lastPlayed = it }, Icons.Rounded.History,
                                    error = if (lastPlayed.isNotBlank() && parseDate(lastPlayed) == null) "Formato dd/mm/aaaa" else null)
                            }
                            EdCard(Icons.Rounded.EmojiEvents, "Logros") {
                                Two(
                                    { Field("Completados", achDone, { achDone = it }, icon = Icons.Rounded.CheckCircle, keyboardNumbers = true) },
                                    { Field("Totales", achTotal, { achTotal = it }, icon = Icons.Rounded.Flag, keyboardNumbers = true) },
                                )
                            }
                            EdCard(Icons.Rounded.Person, "Datos del usuario") {
                                DateField("Fecha de lanzamiento", release, { release = it }, Icons.Rounded.Event,
                                    error = if (release.isNotBlank() && parseDate(release) == null) "Formato dd/mm/aaaa" else null)
                                SwitchRow(Icons.Rounded.Favorite, "Favorito", favorite) { favorite = it }
                                SwitchRow(Icons.Rounded.DownloadDone, "Instalado", installed) { installed = it }
                            }
                        }

                        EdTab.advanced -> {
                            EdCard(Icons.Rounded.History, "Actividad") {
                                DateField("Última partida", lastPlayed, { lastPlayed = it }, Icons.Rounded.History,
                                    error = if (lastPlayed.isNotBlank() && parseDate(lastPlayed) == null) "Formato dd/mm/aaaa" else null)
                                Two(
                                    { Field("Horas jugadas", hours, { hours = it }, icon = Icons.Rounded.HourglassBottom, keyboardNumbers = true) },
                                    { Field("Minutos", minutes, { minutes = it }, icon = Icons.Rounded.Schedule, keyboardNumbers = true) },
                                )
                                Text("Veces jugado: $timesPlayed  ·  Total: ${(hours.toLongOrNull() ?: 0) * 60 + (minutes.toLongOrNull() ?: 0)} minutos",
                                    style = tp.bodyMedium, color = cs.onSurfaceVariant)
                            }
                            EdCard(Icons.Rounded.Info, "Datos del juego") {
                                Two(
                                    { Field("Versión", version, { version = it }, icon = Icons.Rounded.Tag, hint = "Sin definir") },
                                    { DateField("Añadido el", addedOn, { addedOn = it }, Icons.Rounded.Event, error = if (addedOn.isNotBlank() && parseDate(addedOn) == null) "Formato dd/mm/aaaa" else null) },
                                )
                                Field("Manual", manual, { manual = it }, icon = Icons.Rounded.MenuBook, hint = "Ruta o dirección del manual",
                                    trailing = {
                                        Row {
                                            IconButton(onClick = { pickFile("Elige el manual")?.let { manual = it } }) { Icon(Icons.Rounded.FolderOpen, "Examinar") }
                                            if (manual.startsWith("http", true) || manual.isNotBlank() && java.io.File(manual).exists()) IconButton(onClick = {
                                                runCatching { if (manual.startsWith("http", true)) java.awt.Desktop.getDesktop().browse(java.net.URI(manual)) else java.awt.Desktop.getDesktop().open(java.io.File(manual)) }
                                            }) { Icon(Icons.Rounded.OpenInNew, "Abrir") }
                                        }
                                    })
                                SwitchRow(Icons.Rounded.Favorite, "Favorito", favorite) { favorite = it }
                            }
                            EdCard(Icons.Rounded.Notes, "Notas") {
                                Field("Notas", notes, { notes = it }, icon = Icons.Rounded.StickyNote2, lines = 6)
                            }
                            EdCard(Icons.Rounded.Fingerprint, "Identificación") {
                                Text("Id del juego", style = tp.labelMedium, color = cs.onSurfaceVariant)
                                SelectionContainer { Text(g0.id, style = tp.bodyMedium) }
                                Text("Biblioteca: ${g0.source.label}", style = tp.bodyMedium)
                            }
                        }

                        EdTab.links -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                FilledTonalButton(onClick = { links.add("" to "") }) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Agregar enlace")
                                }
                                Text("Salen como botones junto a los de Steam en el detalle del juego.", style = tp.bodySmall, color = cs.onSurfaceVariant)
                            }
                            if (links.isEmpty()) Text("Aún no hay enlaces.", style = tp.bodyMedium, color = cs.onSurfaceVariant)
                            links.forEachIndexed { i, (n, u) ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Field("Nombre", n, { links[i] = it to u }, Modifier.weight(0.35f), icon = Icons.Rounded.Label)
                                    Field("Dirección", u, { links[i] = n to it }, Modifier.weight(0.65f), icon = Icons.Rounded.Link, hint = "https://…")
                                    IconButton(enabled = i > 0, onClick = { val t = links.removeAt(i); links.add(i - 1, t) }) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir") }
                                    IconButton(enabled = i < links.lastIndex, onClick = { val t = links.removeAt(i); links.add(i + 1, t) }) { Icon(Icons.Rounded.KeyboardArrowDown, "Bajar") }
                                    IconButton(onClick = { links.removeAt(i) }) { Icon(Icons.Rounded.Close, "Quitar") }
                                }
                            }
                        }

                        EdTab.install -> {
                            if (!isSteam) {
                                EdCard(Icons.Rounded.Terminal, "Lanzamiento") {
                                    Field("Ejecutable", exe, { exe = it }, icon = Icons.Rounded.InsertDriveFile, hint = "C:\\Juegos\\MiJuego\\juego.exe",
                                        trailing = {
                                            IconButton(onClick = {
                                                pickFile("Elige el ejecutable del juego", listOf("exe", "lnk", "bat", "cmd", "jar", "sh"))?.let { p ->
                                                    exe = p
                                                    if (name.isBlank()) name = java.io.File(p).nameWithoutExtension
                                                }
                                            }) { Icon(Icons.Rounded.FolderOpen, "Examinar") }
                                        })
                                    Field("Argumentos", args, { args = it }, icon = Icons.Rounded.Tune, hint = "-windowed -fps 60")
                                    Field("AppID de Steam", appId, { appId = it }, icon = Icons.Rounded.Tag, hint = "Opcional", keyboardNumbers = true)
                                }
                                EdCard(Icons.Rounded.PlayCircle, "Ejecutar con") {
                                    ConnectedButtonGroup(LaunchRunner.entries.toList(), runner, { it.label }, { runner = it })
                                }
                            }
                            EdCard(Icons.Rounded.Bolt, "Scripts") {
                                Text("Comandos o archivos .bat que se ejecutan al abrir el juego (se espera a que terminen, máx. 30 s) y al cerrarlo. " +
                                    "Útil para mods, overlays o copias de partidas. Variables: LIBRASHELF_GAME, LIBRASHELF_GAME_DIR.",
                                    style = tp.bodySmall, color = cs.onSurfaceVariant)
                                Field("Antes de jugar", pre, { pre = it }, icon = Icons.Rounded.PlayCircle, hint = "\"C:\\Tools\\mods.bat\"")
                                Field("Después de jugar", post, { post = it }, icon = Icons.Rounded.StopCircle, hint = "\"C:\\Tools\\backup-saves.bat\"")
                            }
                        }
                    }
                }
                Row(Modifier.padding(28.dp, 8.dp, 28.dp, 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!isNew) {
                        TextButton(onClick = { confirmDelete = true }, colors = ButtonDefaults.textButtonColors(contentColor = cs.error)) {
                            Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Eliminar")
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Cancelar") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { save() }) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (isNew) "Añadir" else "Guardar")
                    }
                }
            }
        }
    }

    if (igdbOpen) IgdbDialog(name, allowArt = !isNew, onDismiss = { igdbOpen = false }) { g, cover, hero ->
        igdbOpen = false
        if (g.summary.isNotBlank()) description = g.summary
        if (g.developers.isNotEmpty()) developer = g.developers.joinToString(", ")
        if (g.publishers.isNotEmpty()) publisher = g.publishers.joinToString(", ")
        if (g.genres.isNotEmpty()) genres = g.genres.joinToString(", ")
        if (g.themes.isNotEmpty()) tags = g.themes.joinToString(", ")
        g.releaseMs?.let { release = fmtDate(it) }
        if (name.isBlank()) name = g.name
        if (cover || hero) scope.launch { lib.applyIgdbArt(cur, g, cover, hero); lib.message = "Datos e imágenes de IGDB aplicados." }
        else lib.message = "Datos de IGDB aplicados (pulsa Guardar para conservarlos)."
    }
    linkKind?.let { k ->
        ImageLinkDialog(
            title = when (k) { ArtKind.icon -> "Icono"; ArtKind.cover -> "Carátula"; ArtKind.hero -> "Hero"; ArtKind.logo -> "Logo"; else -> "Imagen" },
            gameId = cur.id, kind = k.name, onDismiss = { linkKind = null },
        ) { path ->
            linkKind = null
            val c = lib.byId(cur.id) ?: cur
            lib.update(when (k) {
                ArtKind.icon -> c.copy(iconPath = path); ArtKind.cover -> c.copy(coverPath = path)
                ArtKind.hero -> c.copy(heroPath = path); ArtKind.logo -> c.copy(logoPath = path); else -> c
            })
        }
    }
    pickerKind?.let { k -> ArtworkPickerDialog(lib, cur, onDismiss = { pickerKind = null }, initialKind = k) }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("¿Eliminar de la biblioteca?") },
        text = { Text("«${g0.name}» se quitará de LibraShelf. No se borra el juego de tu equipo.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; lib.remove(g0.id); onClose() }) { Text("Eliminar") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
    )
}

private val IMG = listOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "ico")

@Composable
private fun ArtSection(
    title: String, height: Dp, previewSrc: String?, hasOwn: Boolean,
    onClear: () -> Unit, onPick: () -> Unit, onSearch: () -> Unit, onLink: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val img by rememberImage(previewSrc, 900)
    @Composable
    fun Btn(icon: ImageVector, desc: String, strong: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
        Surface(
            onClick = onClick, enabled = enabled, shape = CircleShape,
            color = if (strong) cs.primaryContainer else cs.surfaceContainerHighest,
            contentColor = if (strong) cs.onPrimaryContainer else cs.onSurfaceVariant,
            modifier = Modifier.size(width = 38.dp, height = 34.dp),
        ) { Box(contentAlignment = Alignment.Center) { Icon(icon, desc, Modifier.size(18.dp)) } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Btn(Icons.Rounded.Add, "Elegir archivo", onClick = onPick)
            Btn(Icons.Rounded.Link, "Usar un enlace de imagen", onClick = onLink)
            Btn(Icons.Rounded.Search, "Buscar en SteamGridDB", onClick = onSearch)
            Btn(Icons.Rounded.Delete, "Quitar imagen", strong = hasOwn, enabled = hasOwn, onClick = onClear)
        }
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().height(height)) {
            Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) {
                val l = img
                if (l != null) Image(l.image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)))
                else Icon(Icons.Rounded.ImageNotSupported, null, tint = cs.onSurfaceVariant.copy(alpha = 0.6f))
            }
        }
    }
}


private val linkHttp by lazy { java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).connectTimeout(java.time.Duration.ofSeconds(15)).build() }

/** Descarga una imagen desde un enlace y la guarda junto a los datos del juego. Devuelve la ruta o lanza un error legible. */
private fun downloadImage(url: String, gameId: String, kind: String): String {
    val u = url.trim()
    if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) throw Exception("El enlace debe empezar por http:// o https://")
    val req = java.net.http.HttpRequest.newBuilder(java.net.URI(u)).timeout(java.time.Duration.ofSeconds(60))
        .header("User-Agent", "Mozilla/5.0 LibraShelf").GET().build()
    val r = linkHttp.send(req, java.net.http.HttpResponse.BodyHandlers.ofByteArray())
    if (r.statusCode() !in 200..299) throw Exception("El servidor respondió ${r.statusCode()}")
    val bytes = r.body()
    if (bytes.isEmpty()) throw Exception("La respuesta está vacía")
    val type = r.headers().firstValue("content-type").orElse("").lowercase()
    val ext = when {
        "png" in type -> "png"; "jpeg" in type || "jpg" in type -> "jpg"; "webp" in type -> "webp"; "gif" in type -> "gif"
        "bmp" in type -> "bmp"; "icon" in type -> "ico"
        else -> u.substringBefore('?').substringAfterLast('.', "").lowercase().takeIf { it in listOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "ico") } ?: "png"
    }
    if (type.isNotEmpty() && !type.startsWith("image") && !type.contains("octet-stream")) throw Exception("El enlace no es una imagen ($type)")
    // La marca de tiempo evita que la caché de imágenes enseñe la anterior con la misma ruta.
    val f = java.io.File(AppPaths.dataDir, "meta/${gameId.replace(Regex("[^A-Za-z0-9_-]"), "_")}/${kind}_${System.currentTimeMillis()}.$ext")
    f.parentFile.mkdirs(); f.writeBytes(bytes)
    runCatching { java.io.File(f.absolutePath + ".url").writeText(u) }
    return f.absolutePath
}

@Composable
private fun ImageLinkDialog(title: String, gameId: String, kind: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    fun go() {
        if (url.isBlank() || busy) return
        busy = true; error = null
        scope.launch {
            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { downloadImage(url, gameId, kind) } }
            busy = false
            r.onSuccess(onDone).onFailure { error = it.message ?: "No se pudo descargar la imagen" }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("$title desde un enlace") },
        text = {
            Column(Modifier.widthIn(min = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pega la dirección de una imagen (png, jpg, webp…). Se descarga y se guarda en LibraShelf.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    url, { url = it; error = null }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Enlace de la imagen") },
                    placeholder = { Text("https://…") }, isError = error != null, supportingText = error?.let { { Text(it) } },
                    trailingIcon = { IconButton(onClick = { clip.getText()?.text?.let { url = it.trim(); error = null } }) { Icon(Icons.Rounded.ContentPaste, "Pegar") } },
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(enabled = url.isNotBlank() && !busy, onClick = { go() }) { Text("Descargar") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancelar") } },
    )
}
