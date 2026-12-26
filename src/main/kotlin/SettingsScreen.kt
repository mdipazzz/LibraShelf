@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Ajustes de apariencia y comportamiento compartidos (se guardan en Prefs). */
object UiSettings {
    /** Desenfoque (dp) del banner de la pantalla de HowLongToBeat. */
    var heroBlur by mutableFloatStateOf(Prefs.double("heroBlur", 6.0).toFloat())
    fun saveBlur() { Prefs.put("heroBlur", heroBlur.toDouble()) }

    /** Escala de toda la interfaz (0.8 … 1.3). */
    var uiScale by mutableFloatStateOf(Prefs.double("uiScale", 1.0).toFloat())
    fun saveScale() { Prefs.put("uiScale", uiScale.toDouble()) }
    private var fontState by mutableStateOf(runCatching { AppFont.valueOf(Prefs.str("appFont", "flex")) }.getOrDefault(AppFont.flex))
    var font: AppFont get() = fontState; set(v) { fontState = v; Prefs.put("appFont", v.name) }
    /** Animaciones sobrias (sin rebote) en vez de las expresivas. */
    private var calmState by mutableStateOf(Prefs.bool("calmMotion", false))
    var calmMotion: Boolean get() = calmState; set(v) { calmState = v; Prefs.put("calmMotion", v) }

    /** Buscar automáticamente los tiempos de HowLongToBeat al añadir un juego. */
    private var autoHltbState by mutableStateOf(Prefs.bool("autoHltb", true))
    var autoHltb: Boolean get() = autoHltbState; set(v) { autoHltbState = v; Prefs.put("autoHltb", v) }

    /** Ancho mínimo (dp) de las portadas en la cuadrícula. */
    var coverSize by mutableFloatStateOf(Prefs.double("coverSize", 180.0).toFloat())
    /** Redondeo (dp) de las esquinas de las portadas. */
    var coverCorner by mutableFloatStateOf(Prefs.double("coverCorner", 20.0).toFloat())
    /** Oscurecido (0..0.7) sobre el fondo Aurora. */
    var auroraDim by mutableFloatStateOf(Prefs.double("auroraDim", 0.35).toFloat())
    fun saveLook() { Prefs.put("coverSize", coverSize.toDouble()); Prefs.put("coverCorner", coverCorner.toDouble()); Prefs.put("auroraDim", auroraDim.toDouble()) }

    /** La interfaz toma el color de la portada/hero del juego seleccionado. */
    private var coverState by mutableStateOf(Prefs.bool("coverColors", true))
    var coverColors: Boolean
        get() = coverState
        set(v) { coverState = v; Prefs.put("coverColors", v) }

    private var barState by mutableStateOf(Prefs.bool("floatingBar", true))
    var floatingBar: Boolean
        get() = barState
        set(v) { barState = v; Prefs.put("floatingBar", v) }

    private var linksState by mutableStateOf(Prefs.bool("storeLinks", true))
    var storeLinks: Boolean
        get() = linksState
        set(v) { linksState = v; Prefs.put("storeLinks", v) }

    /** Intensidad del color de la paleta (0.05 apagado … 0.30 vivo). */
    private var variantS by mutableStateOf(runCatching { ColorVariant.valueOf(Prefs.str("colorVariant", "tonalSpot")) }.getOrDefault(ColorVariant.tonalSpot).let { if (it == ColorVariant.auto) ColorVariant.tonalSpot else it })
    var variant: ColorVariant get() = variantS; set(v) { variantS = v; Prefs.put("colorVariant", v.name) }
}

/** Fuentes de juegos: no salen en el menú lateral, se abren desde «Todas las bibliotecas». */
private val LIB_SUBS get() = setOf(Section.steam, Section.epic, Section.gog, Section.msstore, Section.ubisoft, Section.ea, Section.playnite, Section.emulation)

private enum class Section(val label: String, val icon: ImageVector, val blurb: String, val integ: Boolean, val group: String, val brand: String? = null) {
    appearance("Apariencia", Icons.Rounded.Palette, "Colores y detalles visuales", false, "Personalización"),
    library("Biblioteca", Icons.Rounded.GridView, "Vista, carpetas y mantenimiento de la biblioteca", false, "Personalización"),
    achievements("Logros", Icons.Rounded.EmojiEvents, "Avisos, posición y sonido al desbloquear", false, "Logros"),
    achlook("Personalizar logros", Icons.Rounded.Brush, "Aspecto del aviso y de la lista de logros", false, "Logros"),
    // Launchers: tiendas y fuentes de las que importas tus juegos (en Configuración › Bibliotecas).
    libraries("Todas las bibliotecas", Icons.Rounded.LibraryBooks, "Resumen y acceso rápido a cada fuente de juegos", false, "Bibliotecas"),
    steam("Steam", Icons.Rounded.ManageAccounts, "Cuenta, inicio de sesión y sincronización", false, "Bibliotecas", "steam"),
    epic("Epic Games", Icons.Rounded.SportsEsports, "Importar juegos instalados de Epic", false, "Bibliotecas", "epicgames"),
    gog("GOG", Icons.Rounded.SportsEsports, "Importar juegos instalados de GOG Galaxy", false, "Bibliotecas", "gogdotcom"),
    msstore("Microsoft Store", Icons.Rounded.Store, "Importar juegos de la Store y Xbox", false, "Bibliotecas", "xbox"),
    ubisoft("Ubisoft Connect", Icons.Rounded.SportsEsports, "Importar juegos instalados de Ubisoft", false, "Bibliotecas", "ubisoft"),
    ea("EA App", Icons.Rounded.SportsEsports, "Importar juegos instalados de EA", false, "Bibliotecas", "ea"),
    playnite("Playnite", Icons.Rounded.Download, "Importa tu biblioteca con horas, notas y multimedia", false, "Bibliotecas"),
    emulation("Emuladores", Icons.Rounded.VideogameAsset, "RetroArch y otros emuladores, ROMs", false, "Bibliotecas"),
    gamepad("Mandos", Icons.Rounded.Gamepad, "Prueba de botones, sticks y gatillos", false, "Sistema"),
    updates("Actualizaciones", Icons.Rounded.SystemUpdate, "Buscar y instalar nuevas versiones", false, "Sistema"),
    storage("Almacenamiento", Icons.Rounded.Storage, "Espacio usado y limpieza de datos", false, "Almacenamiento y datos"),
    backup("Copia de seguridad e importación", Icons.Rounded.SettingsBackupRestore, "Haz una copia de seguridad de tu biblioteca o impórtala desde otras aplicaciones", false, "Almacenamiento y datos"),
    // Integraciones, agrupadas por lo que hacen.
    artwork("SteamGridDB", Icons.Rounded.Image, "Portadas, banners, logos e iconos", true, "Contenido", "steamgriddb"),
    igdb("IGDB", Icons.Rounded.LibraryBooks, "Metadatos de los juegos", true, "Contenido", "igdb"),
    retroachievements("RetroAchievements", Icons.Rounded.EmojiEvents, "Logros de tus juegos emulados", true, "Logros"),
    newgrounds("Newgrounds", Icons.Rounded.Public, "Medallas de juegos de Newgrounds", true, "Logros"),
    discord("Discord", Icons.Rounded.Forum, "Rich Presence mientras juegas", true, "Social", "discord"),
}

/** Subsecciones (pestañas) de cada sección; las que no figuran aquí no tienen pestañas. */
private fun tabsFor(s: Section): List<String> = when (s) {
    Section.appearance -> listOf("General", "Tema", "Interfaz", "Portadas")
    Section.library -> listOf("Vista", "Carpetas", "Mantenimiento")
    Section.achievements -> listOf("Aviso", "Sonido")
    Section.achlook -> listOf("Aviso", "Lista de logros")
    else -> emptyList()
}

@Composable
fun SettingsScreen(lib: Library, integrations: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val pool = Section.entries.filter { it.integ == integrations && it !in LIB_SUBS && it != Section.achlook }
    var section by remember(integrations) { mutableStateOf(pool.first()) }
    var query by remember(integrations) { mutableStateOf("") }
    var tab by remember(section) { mutableStateOf(0) }
    val shown = (if (query.isBlank()) pool else Section.entries.filter { it.integ == integrations }).filter { query.isBlank() || it.label.contains(query, true) || it.blurb.contains(query, true) }
    val noRipple = remember { MutableInteractionSource() }
    // Velo oscuro + panel flotante, como un diálogo grande.
    Box(
        modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = noRipple, indication = null, onClick = onBack),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = cs.surfaceContainer, shape = RoundedCornerShape(36.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp).widthIn(max = 1180.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        ) {
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Navegación
                Column(Modifier.width(320.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text(if (integrations) "Buscar integraciones" else "Buscar ajustes") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        shape = CircleShape,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = cs.surfaceContainerHigh, unfocusedContainerColor = cs.surfaceContainerHigh,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        shown.groupBy { it.group }.forEach { (group, items) ->
                            Text(group, style = MaterialTheme.typography.labelLarge, color = cs.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                            items.forEachIndexed { i, s ->
                                val sel = s == section || (s == Section.libraries && section in LIB_SUBS) || (s == Section.appearance && section == Section.achlook)
                                val shape = RoundedCornerShape(
                                    topStart = if (i == 0) 24.dp else 8.dp, topEnd = if (i == 0) 24.dp else 8.dp,
                                    bottomStart = if (i == items.lastIndex) 24.dp else 8.dp, bottomEnd = if (i == items.lastIndex) 24.dp else 8.dp,
                                )
                                Row(
                                    Modifier.fillMaxWidth().clip(shape)
                                        .background(if (sel) cs.secondaryContainer else cs.surfaceContainerHigh)
                                        .clickable { section = s }.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    val tint = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant
                                    if (s.brand != null) Icon(androidx.compose.ui.res.painterResource("icons/${s.brand}.svg"), null, Modifier.size(24.dp), tint = tint)
                                    else Icon(s.icon, null, tint = tint)
                                    Column {
                                        Text(s.label, style = MaterialTheme.typography.titleMedium, color = if (sel) cs.onSecondaryContainer else cs.onSurface)
                                        Text(s.blurb, style = MaterialTheme.typography.bodyMedium, color = if (sel) cs.onSecondaryContainer else cs.onSurfaceVariant, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                }
                // Contenido
                Surface(color = cs.surface, shape = RoundedCornerShape(28.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (section in LIB_SUBS || section == Section.achlook) IconButton(onClick = { section = if (section == Section.achlook) Section.appearance else Section.libraries }) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                            Text(section.label, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = onBack) { Icon(Icons.Rounded.Close, "Cerrar") }
                        }
                        val tabs = tabsFor(section)
                        if (tabs.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 8.dp, bottom = 10.dp)) {
                            ConnectedButtonGroup(tabs.indices.toList(), tab, { tabs[it] }, { tab = it })
                        }
                        AnimatedContent(
                            section, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "settings",
                            modifier = Modifier.fillMaxSize(),
                        ) { s ->
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
                              SegmentedColumn(Modifier.fillMaxWidth()) {
                                when (s) {
                                    Section.appearance -> AppearanceSection(tab) { section = it }
                                    Section.library -> LibrarySection(lib, tab)
                                    Section.achievements -> AchievementsSettings(tab)
                                    Section.achlook -> AchievementsLook(tab)
                                    Section.libraries -> LibrariesOverview(lib) { section = it }
                                    Section.steam -> AccountsSection(lib)
                                    Section.epic -> LauncherImport(lib, GameSource.epic, "Epic Games Store", "Lee los juegos instalados de Epic en este equipo")
                                    Section.gog -> LauncherImport(lib, GameSource.gog, "GOG Galaxy", "Lee los juegos instalados de GOG desde el registro de Windows")
                                    Section.msstore -> LauncherImport(lib, GameSource.msstore, "Microsoft Store / Xbox", "Detecta juegos de la Store (puede tardar unos segundos)")
                                    Section.ubisoft -> StoreImportSection(lib, "ubisoft", "Ubisoft Connect", "Lee los juegos instalados de Ubisoft Connect desde el registro de Windows")
                                    Section.ea -> StoreImportSection(lib, "ea", "EA App", "Lee los juegos instalados de EA App desde el registro de Windows")
                                    Section.artwork -> ArtworkSection(lib)
                                    Section.igdb -> ContentSection()
                                    Section.retroachievements -> RetroAchievementsSection(lib)
                                    Section.newgrounds -> NewgroundsSection(lib)
                                    Section.discord -> DiscordSettings(lib)
                                    Section.playnite -> PlayniteSection(lib)
                                    Section.emulation -> EmulationSection(lib)
                                    Section.storage -> StoragePage()
                                    Section.backup -> DataSection(lib)
                                    Section.gamepad -> GamepadSection()
                                    Section.updates -> UpdatesSection()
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

// ── Piezas reutilizables ──────────────────────────────────────────────

@Composable
fun SettingsLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.segBreak().padding(start = 8.dp, top = 12.dp, bottom = 2.dp))
}

@Composable
fun SettingsTile(title: String, subtitle: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}, below: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Surface(
        color = cs.surfaceContainerHigh, shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                leading?.let { it(); Spacer(Modifier.width(16.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
                trailing()
            }
            below?.invoke()
        }
    }
}

/** Interruptor principal de una página: fila grande que se tiñe con el color primario al activarse. */
@Composable
fun HeroSwitchTile(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by androidx.compose.animation.animateColorAsState(if (value) cs.primaryContainer else cs.surfaceContainerHigh)
    Surface(color = bg, shape = RoundedCornerShape(28.dp), onClick = { onChange(!value) }, modifier = Modifier.segBreak().fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 28.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = if (value) cs.onPrimaryContainer else cs.onSurface, modifier = Modifier.weight(1f))
            Switch(value, onChange)
        }
    }
}

@Composable
fun SwitchTile(title: String, subtitle: String, value: Boolean, onChange: (Boolean) -> Unit) =
    SettingsTile(title, subtitle, onClick = { onChange(!value) }, trailing = { Switch(value, onChange) })

@Composable
fun <T> ChoiceTile(title: String, subtitle: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) =
    SettingsTile(title, subtitle, below = {
        Spacer(Modifier.height(10.dp))
        ConnectedButtonGroup(options, selected, label, onSelect)
    })

@Composable
fun SliderTile(title: String, subtitle: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String,
               onChange: (Float) -> Unit, onDone: () -> Unit) =
    SettingsTile(title, subtitle, trailing = { Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }, below = {
        Slider(value, onChange, valueRange = range, onValueChangeFinished = onDone)
    })

// ── Secciones ─────────────────────────────────────────────────────────

@Composable
private fun AppearanceSection(tab: Int, open: (Section) -> Unit) {
    if (tab == 0) {
        SettingsLabel("Idioma")
        SettingsTile("Idioma de la interfaz", "Español o inglés. Se aplica al instante.", below = {
            Spacer(Modifier.height(10.dp))
            ConnectedButtonGroup(listOf(false, true), Lang.english, { if (it) "English" else "Español" }, { Lang.english = it })
        })
        SettingsLabel("Ventana")
        SwitchTile("Icono en la bandeja del sistema", "Abrir LibraShelf, lanzar tus últimos juegos y salir desde la bandeja",
            TraySettings.enabled) { TraySettings.enabled = it }
        if (TraySettings.enabled) SwitchTile("Cerrar a la bandeja", "La X oculta la ventana en vez de cerrar la app; los juegos se siguen contando",
            TraySettings.closeToTray) { TraySettings.closeToTray = it }
    }
    if (tab == 1) {
        SettingsLabel("Tema")
        SwitchTile("Colores de las portadas", "Usar los colores de la portada o hero del juego seleccionado",
            UiSettings.coverColors) { UiSettings.coverColors = it }
        var varOpen by remember { mutableStateOf(false) }
        SettingsTile("Variante", UiSettings.variant.desc, trailing = {
            Box {
                FilledTonalButton(onClick = { varOpen = true }) { Text(UiSettings.variant.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                SelectMenu(varOpen, { varOpen = false }, ColorVariant.entries.filter { it != ColorVariant.auto }.map { it to it.label }, UiSettings.variant, { UiSettings.variant = it; varOpen = false })
            }
        })
        SettingsLabel("Pantallas")
        var bgOpen by remember { mutableStateOf(false) }
        SettingsTile("Fondo de las pantallas", "Fondo de HowLongToBeat, logros y otras pantallas de un juego",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { bgOpen = true }) { Text(Backdrop.mode.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(bgOpen, { bgOpen = false }, BackdropMode.entries.map { it to it.label }, Backdrop.mode, { Backdrop.mode = it; bgOpen = false })
                }
            })
        if (Backdrop.mode == BackdropMode.aurora) SliderTile("Oscurecer el fondo Aurora", "Más oscuro hace el texto más legible",
            UiSettings.auroraDim, 0f..0.7f, "${(UiSettings.auroraDim * 100).toInt()} %", { UiSettings.auroraDim = it }, { UiSettings.saveLook() })
    }
    if (tab == 2) {
        SettingsLabel("Interfaz")
        SliderTile("Tamaño de la interfaz", "Hace todo más pequeño o más grande, texto incluido",
            UiSettings.uiScale, 0.8f..1.3f, "${(UiSettings.uiScale * 100).toInt()} %", { UiSettings.uiScale = (it * 20).toInt() / 20f }, { UiSettings.saveScale() })
        ChoiceTile("Fuente", "Tipo de letra de toda la aplicación", AppFont.entries, UiSettings.font, { it.label }, { UiSettings.font = it })
        SwitchTile("Animaciones sobrias", "Movimientos suaves y sin rebote en lugar de los expresivos", UiSettings.calmMotion) { UiSettings.calmMotion = it }
        SwitchTile("Barra flotante", "Accesos rápidos abajo: añadir, descargas y juego aleatorio",
            UiSettings.floatingBar) { UiSettings.floatingBar = it }
        SettingsLabel("Logros")
        SettingsTile("Personalización de los logros", "Color, fondo, forma, animación y qué muestra el aviso de los logros, y el aspecto de su lista",
            onClick = { open(Section.achlook) }, trailing = { Icon(Icons.Rounded.ChevronRight, null) })
    }
    if (tab == 3) {
        SettingsLabel("Portadas")
        SliderTile("Tamaño de las portadas", "Ancho de cada portada en la cuadrícula de la biblioteca",
            UiSettings.coverSize, 120f..300f, "${UiSettings.coverSize.toInt()} dp", { UiSettings.coverSize = it }, { UiSettings.saveLook() })
        SliderTile("Esquinas de las portadas", "De rectas a muy redondeadas",
            UiSettings.coverCorner, 0f..32f, "${UiSettings.coverCorner.toInt()} dp", { UiSettings.coverCorner = it }, { UiSettings.saveLook() })
    }
}

@Composable
private fun LibrarySection(lib: Library, tab: Int) {
    if (tab == 0) {
        SettingsLabel("Vista")
        ChoiceTile(
            "Vista de la biblioteca",
            if (lib.gridView) "Cuadrícula de portadas; al tocar una se abre su detalle" else "Lista agrupada a la izquierda y detalle a la derecha",
            listOf(false, true), lib.gridView, { if (it) "Cuadrícula" else "Lista expandida" }, { lib.gridView = it },
        )
        SwitchTile("Enlaces de la tienda", "Página de la tienda, comunidad, guías y soporte en el detalle del juego",
            UiSettings.storeLinks) { UiSettings.storeLinks = it }

        SwitchTile("Buscar HowLongToBeat al añadir", "Al importar o añadir un juego se buscan sus horas de duración en segundo plano",
            UiSettings.autoHltb) { UiSettings.autoHltb = it }
    }
    if (tab == 1) {
        SettingsLabel("Carpetas de juegos")
        ScanFoldersSettings(lib)
    }
    if (tab == 2) {
        SettingsLabel("Mantenimiento")
        var dupOpen by remember { mutableStateOf(false) }
        val dupCount = Duplicates.find(lib.games).size
        SettingsTile(
            "Juegos duplicados", if (dupCount == 0) "No se encontró ninguno" else "$dupCount juegos aparecen más de una vez (por ejemplo en Steam y Epic)",
            onClick = { dupOpen = true }, trailing = { Icon(Icons.Rounded.ChevronRight, null) },
        )
        if (dupOpen) DuplicatesDialog(lib) { dupOpen = false }
        SettingsTile("Asistente inicial", "Repetir la configuración de bienvenida", onClick = { Setup.open = true }, trailing = { Icon(Icons.Rounded.ChevronRight, null) })
    }
}

// ── Cuentas ───────────────────────────────────────────────────────────

/** Campo de texto que guarda al escribir; `secret` oculta el contenido (claves). */
@Composable
fun PrefField(label: String, initial: String, icon: ImageVector, secret: Boolean = false, hint: String? = null, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var value by remember { mutableStateOf(initial) }
    var visible by remember { mutableStateOf(!secret) }
    OutlinedTextField(
        value = value, onValueChange = { value = it; onChange(it) }, singleLine = true,
        label = { Text(label) }, placeholder = hint?.let { { Text(it) } },
        leadingIcon = { Icon(icon, null, tint = cs.onSurfaceVariant) },
        trailingIcon = if (secret) { { IconButton(onClick = { visible = !visible }) {
            Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, "Mostrar u ocultar") } } } else null,
        visualTransformation = if (visible) androidx.compose.ui.text.input.VisualTransformation.None
        else androidx.compose.ui.text.input.PasswordVisualTransformation(),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = cs.surfaceContainerHighest, focusedContainerColor = cs.surfaceContainerHighest,
            unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent, focusedBorderColor = cs.primary,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AccountsSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) { local = SteamAccount.localInfo() }

    SettingsLabel("Cuenta de Steam")
    var idTick by remember { mutableIntStateOf(0) }
    val signedIn = SteamAccount.id.isNotBlank()
    SettingsTile(
        if (signedIn) "Sesión iniciada" else "Sin sesión iniciada",
        if (signedIn) "SteamID ${SteamAccount.id}" else "Inicia sesión en la página oficial de Steam (LibraShelf no ve tu contraseña)",
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (signedIn) {
                    FilledTonalButton(enabled = !busy, onClick = {
                        busy = true; status = null
                        scope.launch {
                            SteamAccount.test().onSuccess { ok = true; status = "Conectado como $it" }.onFailure { ok = false; status = it.message }
                            busy = false; tick++
                        }
                    }) { Icon(Icons.Rounded.WifiTethering, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Probando…" else "Probar") }
                    FilledTonalButton(onClick = { SteamAccount.id = ""; status = null; idTick++ }) {
                        Icon(Icons.Rounded.Logout, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Cerrar sesión")
                    }
                } else {
                    Button(enabled = !busy, onClick = {
                        busy = true; status = "Se abrió Steam en tu navegador. Inicia sesión allí."; ok = true
                        scope.launch {
                            SteamAccount.signIn().onSuccess { id ->
                                ok = true; status = "Sesión iniciada (SteamID $id)."; idTick++
                                SteamAccount.test().onSuccess { n -> status = "Conectado como $n" }
                            }.onFailure { ok = false; status = it.message }
                            busy = false; tick++
                        }
                    }) { Icon(Icons.Rounded.Login, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Esperando…" else "Iniciar sesión") }
                }
            }
        },
        below = {
            status?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = if (ok) cs.primary else cs.error)
            }
        },
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        key(idTick) { PrefField("O pega tu perfil (URL, nombre o SteamID64)", SteamAccount.id, Icons.Rounded.Person) { SteamAccount.id = it } }
        PrefField("Carpeta de Steam (opcional)", SteamAccount.path, Icons.Rounded.Folder, hint = "C:\\Program Files (x86)\\Steam") { SteamAccount.path = it; tick++ }
        PrefField("Steam Web API key (opcional)", SteamAccount.apiKey, Icons.Rounded.Key, secret = true) { SteamAccount.apiKey = it }
    }
    var syncing by remember { mutableStateOf(false) }
    var syncMsg by remember { mutableStateOf<String?>(null) }
    SettingsTile(
        "Sincronizar con Steam", "Importa tus juegos instalados y tuyos, con horas y datos de la tienda",
        trailing = {
            Button(enabled = !syncing, onClick = {
                syncing = true; syncMsg = "Iniciando…"
                scope.launch {
                    syncMsg = runCatching { lib.syncSteam { syncMsg = it } }.getOrElse { "Error: ${it.message}" }
                    syncing = false
                }
            }) { Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (syncing) "Sincronizando…" else "Sincronizar") }
        },
        below = { syncMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) } },
    )
    Text(
        local, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp),
    )
    Text(
        "Si tu perfil es privado o Steam falla, LibraShelf usa tu API key (steamcommunity.com/dev/apikey) y los archivos de Steam de este equipo. " +
            "Para que se lean tus logros y juegos, el perfil y los detalles de juego deben estar públicos en Steam.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp),
    )

}

@Composable
private fun ArtworkSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var testMsg by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(true) }
    var testBusy by remember { mutableStateOf(false) }
    val hasKey = Metadata.sgdbKey.isNotBlank()

    SettingsLabel("Cuenta")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrefField("SteamGridDB API key", Metadata.sgdbKey, Icons.Rounded.Key, secret = true) { Metadata.sgdbKey = it }
    }
    SettingsTile(
        "Probar clave", "Se obtiene en steamgriddb.com → Preferences → API",
        trailing = {
            FilledTonalButton(enabled = hasKey && !testBusy, onClick = {
                testBusy = true; testMsg = null
                scope.launch {
                    Sgdb.test().onSuccess { testOk = true; testMsg = it }.onFailure { testOk = false; testMsg = it.message }
                    testBusy = false
                }
            }) { Icon(Icons.Rounded.WifiTethering, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (testBusy) "Probando…" else "Probar") }
        },
        below = { testMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = if (testOk) cs.primary else cs.error) } },
    )

    SettingsLabel("Opciones")
    SwitchTile("Buscar por nombre", "Si el juego no se encuentra por su ID de Steam, busca por nombre", SgdbPrefs.nameFallback) { SgdbPrefs.nameFallback = it }
    SwitchTile("Reemplazar siempre las imágenes propias", "Al rehacer todo, sustituye también las que elegiste tú o pusiste a mano", SgdbPrefs.replaceCustom) { SgdbPrefs.replaceCustom = it }
    SwitchTile("Mostrar contenido para adultos", "Incluye imágenes marcadas como NSFW en los resultados", SgdbPrefs.nsfw) { SgdbPrefs.nsfw = it }
    SettingsTile("Qué descargar", "Tipos de imagen que se bajan en la descarga masiva", below = {
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtKind.entries.forEach { k ->
                val on = k in SgdbPrefs.kinds
                FilterChip(selected = on, onClick = { SgdbPrefs.kinds = if (on) SgdbPrefs.kinds - k else SgdbPrefs.kinds + k }, label = { Text(k.label) })
            }
        }
    })

    SettingsLabel("Descarga masiva")
    SettingsTile(
        "Descargar artwork faltante", "Completa lo que le falta a cada juego con la imagen mejor valorada",
        trailing = { Button(enabled = hasKey && !lib.artworkBusy, onClick = { scope.launch { lib.fetchAllArtwork(onlyMissing = true) } }) {
            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Descargar") } },
    )
    SettingsTile(
        "Rehacer todo", "Vuelve a elegir la imagen de todos los juegos",
        trailing = { FilledTonalButton(enabled = hasKey && !lib.artworkBusy, onClick = { scope.launch { lib.fetchAllArtwork(onlyMissing = false) } }) {
            Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Rehacer") } },
        below = {
            if (lib.artworkBusy) { Spacer(Modifier.height(12.dp)); LinearWavyProgressIndicator(progress = { lib.artworkProgress }, modifier = Modifier.fillMaxWidth()) }
            if (lib.artworkStatus.isNotEmpty()) { Spacer(Modifier.height(8.dp)); Text(lib.artworkStatus, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant) }
        },
    )
}

@Composable
private fun ContentSection() {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    SettingsLabel("IGDB (opcional)")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PrefField("Client ID", Prefs.str("igdb_client_id"), Icons.Rounded.Badge) { Prefs.put("igdb_client_id", it.trim()) }
        PrefField("Client Secret", Prefs.str("igdb_client_secret"), Icons.Rounded.Key, secret = true) { Prefs.put("igdb_client_secret", it.trim()) }
    }
    var igdbMsg by remember { mutableStateOf<String?>(null) }
    var igdbOk by remember { mutableStateOf(true) }
    var igdbBusy by remember { mutableStateOf(false) }
    SettingsTile(
        "Probar IGDB", "Las claves se piden en dev.twitch.tv. Se usan en el editor con \"Buscar en IGDB\".",
        trailing = {
            FilledTonalButton(enabled = !igdbBusy, onClick = {
                igdbBusy = true; igdbMsg = null
                scope.launch {
                    Igdb.test().onSuccess { igdbOk = true; igdbMsg = it }.onFailure { igdbOk = false; igdbMsg = it.message }
                    igdbBusy = false
                }
            }) { Icon(Icons.Rounded.WifiTethering, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (igdbBusy) "Probando…" else "Probar") }
        },
        below = { igdbMsg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = if (igdbOk) cs.primary else cs.error) } },
    )
}

@Composable
fun LauncherImport(lib: Library, src: GameSource, title: String, sub: String) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var autoOn by remember { mutableStateOf(Prefs.bool("import_on_start_${src.name}", false)) }
    var confirmRemove by remember { mutableStateOf(false) }
    val mine = lib.games.filter { it.source == src }
    val hours = mine.sumOf { it.playSeconds } / 3600

    SettingsLabel("Estado")
    SettingsTile(
        "${mine.size} juegos en tu biblioteca", if (mine.isEmpty()) "Aún no has importado nada de ${src.label}" else "$hours h jugadas en total",
    )

    SettingsLabel("Importar")
    SettingsTile(title, sub, trailing = {
        FilledTonalButton(enabled = !busy, onClick = {
            busy = true; msg = "Buscando juegos de ${src.label}…"
            scope.launch {
                msg = runCatching { lib.importLauncher(src) }.getOrElse { "Error: ${it.message}" }
                busy = false
            }
        }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Buscando…" else "Importar") }
    }, below = { msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } })
    SwitchTile("Importar al iniciar", "Busca juegos nuevos de ${src.label} cada vez que abres LibraShelf", autoOn) {
        autoOn = it; Prefs.put("import_on_start_${src.name}", it)
    }

    SettingsLabel("Mantenimiento")
    SettingsTile(
        "Quitar juegos de ${src.label}", "Los saca de la biblioteca; no borra nada del disco ni de tu cuenta",
        trailing = {
            if (!confirmRemove) FilledTonalButton(enabled = mine.isNotEmpty(), onClick = { confirmRemove = true }) { Text("Quitar") }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") }
                Button(colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError), onClick = {
                    mine.forEach { lib.remove(it.id) }; confirmRemove = false; msg = "Se quitaron ${mine.size} juegos."
                }) { Text("Confirmar") }
            }
        },
    )
    Text(
        "Se detectan los juegos instalados en este equipo. Si instalas o desinstalas algo, vuelve a importar para actualizar la lista.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Ubisoft Connect y EA App: se detectan por el registro de Windows; misma página que Epic, GOG y la Store. */
@Composable
private fun StoreImportSection(lib: Library, which: String, title: String, sub: String) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val label = if (which == "ubisoft") "Ubisoft Connect" else "EA App"
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var autoOn by remember { mutableStateOf(Prefs.bool("import_on_start_$which", false)) }
    var confirmRemove by remember { mutableStateOf(false) }
    val known = StoreImporters.known(which)
    val mine = lib.games.filter { it.exePath?.lowercase() in known }
    val hours = mine.sumOf { it.playSeconds } / 3600

    SettingsLabel("Estado")
    SettingsTile("${mine.size} juegos en tu biblioteca", if (mine.isEmpty()) "Aún no has importado nada de $label" else "$hours h jugadas en total")

    SettingsLabel("Importar")
    SettingsTile(title, sub, trailing = {
        FilledTonalButton(enabled = !busy, onClick = {
            busy = true; msg = "Buscando juegos de $label…"
            scope.launch { msg = runCatching { StoreImporters.import(lib, which) }.getOrElse { "Error: ${it.message}" }; busy = false }
        }) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Buscando…" else "Importar") }
    }, below = { msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) } })
    SwitchTile("Importar al iniciar", "Busca juegos nuevos de $label cada vez que abres LibraShelf", autoOn) {
        autoOn = it; Prefs.put("import_on_start_$which", it)
    }

    SettingsLabel("Mantenimiento")
    SettingsTile(
        "Quitar juegos de $label", "Los saca de la biblioteca; no borra nada del disco ni de tu cuenta",
        trailing = {
            if (!confirmRemove) FilledTonalButton(enabled = mine.isNotEmpty(), onClick = { confirmRemove = true }) { Text("Quitar") }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") }
                Button(colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError), onClick = {
                    mine.forEach { lib.remove(it.id) }; confirmRemove = false; msg = "Se quitaron ${mine.size} juegos."
                }) { Text("Confirmar") }
            }
        },
    )
    Text(
        "Se detectan los juegos instalados en este equipo. Si instalas o desinstalas algo, vuelve a importar para actualizar la lista.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
private fun PlayniteSection(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<Playnite.Found>>(emptyList()) }
    fun run(all: Boolean) {
        busy = true; msg = "Buscando Playnite…"
        scope.launch {
            msg = runCatching {
                val f = if (!all && found.isNotEmpty()) found else Playnite.find { msg = it }
                found = f
                if (f.isEmpty()) "No se encontró Playnite en ningún disco."
                else Playnite.import(lib, f.first()) { msg = it }.message
            }.getOrElse { "Error: ${it.message}" }
            busy = false
        }
    }
    var confirmRemove by remember { mutableStateOf(false) }
    val mine = lib.games.filter { it.id.startsWith("playnite-") }
    SettingsLabel("Estado")
    SettingsTile("${mine.size} juegos de Playnite en tu biblioteca",
        if (mine.isEmpty()) "Aún no has importado nada de Playnite" else "${mine.sumOf { it.playSeconds } / 3600} h jugadas en total")
    SettingsLabel("Importar")
    SettingsTile("Importar desde Playnite", "Busca Playnite en todos los discos y trae tus juegos con sus datos", trailing = {
        FilledTonalButton(enabled = !busy, onClick = { run(true) }) {
            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (busy) "Trabajando…" else "Buscar e importar")
        }
    }, below = {
        found.firstOrNull()?.let { Spacer(Modifier.height(8.dp)); Text("Encontrado: ${it.libraryDir.absolutePath}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
        msg?.let { Spacer(Modifier.height(8.dp)); Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) }
    })
    SettingsLabel("Mantenimiento")
    SettingsTile(
        "Quitar juegos de Playnite", "Los saca de la biblioteca; no borra nada del disco ni de Playnite",
        trailing = {
            if (!confirmRemove) FilledTonalButton(enabled = mine.isNotEmpty() && !busy, onClick = { confirmRemove = true }) { Text("Quitar") }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancelar") }
                Button(colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError), onClick = {
                    mine.forEach { lib.remove(it.id) }; confirmRemove = false; msg = "Se quitaron ${mine.size} juegos."
                }) { Text("Confirmar") }
            }
        },
    )
    Text(
        "Se importan horas jugadas, última partida, favoritos, notas, estado, valoración, descripción, desarrollador, género, etiquetas, fecha, portada, fondo e icono. " +
            "Los juegos que ya tienes se completan sin pisar tus datos. Playnite no se modifica.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

// ── Actualizaciones ───────────────────────────────────────────────────

@Composable
private fun UpdatesSection() {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val rel = Updater.available
    var auto by remember { mutableStateOf(Prefs.bool("auto_update", true)) }
    var notify by remember { mutableStateOf(Prefs.bool("update_notify", true)) }
    val busy = Updater.checking || Updater.progress != null

    // Tarjeta principal: estado de un vistazo y la acción que toca.
    Surface(color = if (rel != null) cs.tertiaryContainer else cs.primaryContainer, shape = RoundedCornerShape(32.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(ExpressiveShapes.Cookie9).background(if (rel != null) cs.tertiary else cs.primary), contentAlignment = Alignment.Center) {
                    Icon(if (rel != null) Icons.Rounded.Download else Icons.Rounded.CheckCircle, null, Modifier.size(32.dp), tint = if (rel != null) cs.onTertiary else cs.onPrimary)
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (rel != null) "Hay una versión nueva" else "LibraShelf ${Updater.CURRENT}", style = MaterialTheme.typography.headlineSmall,
                        color = if (rel != null) cs.onTertiaryContainer else cs.onPrimaryContainer)
                    Text(
                        when {
                            Updater.progress != null -> "Descargando…"
                            Updater.checking -> "Buscando…"
                            rel != null -> "${Updater.CURRENT}  →  ${rel.version}"
                            Updater.status.isNotBlank() -> Updater.status
                            else -> "Pulsa «Buscar ahora» para comprobarlo"
                        },
                        style = MaterialTheme.typography.bodyMedium, color = (if (rel != null) cs.onTertiaryContainer else cs.onPrimaryContainer).copy(alpha = 0.8f),
                    )
                }
                Spacer(Modifier.width(12.dp))
                if (rel != null) Button(enabled = !busy, onClick = { scope.launch { Updater.install(rel) } },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.tertiary, contentColor = cs.onTertiary)) { Text("Instalar") }
                else FilledTonalButton(enabled = !busy, onClick = { scope.launch { Updater.check(true) } }) {
                    if (Updater.checking) LoadingShapes(22.dp) else Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp)); Text("Buscar ahora")
                }
            }
            Updater.progress?.let { Spacer(Modifier.height(16.dp)); LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
            if (rel != null && rel.notes.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text("Novedades", style = MaterialTheme.typography.labelLarge, color = cs.onTertiaryContainer)
                Text(rel.notes.take(600), style = MaterialTheme.typography.bodyMedium, color = cs.onTertiaryContainer.copy(alpha = 0.85f))
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        listOf("Versión instalada" to Updater.CURRENT, "Última comprobación" to Updater.lastCheck.ifBlank { "Nunca" }).forEach { (label, value) ->
            Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                }
            }
        }
    }
    SettingsLabel("Preferencias")
    SwitchTile("Buscar al abrir la app", "Comprueba si hay una versión nueva cada vez que inicias LibraShelf", auto) { auto = it; Prefs.put("auto_update", it) }
    SwitchTile("Avisarme de versiones nuevas", "Muestra un aviso cuando hay algo que instalar", notify) { notify = it; Prefs.put("update_notify", it) }
    SwitchTile("Canal de pruebas (nightly)", "Versiones automáticas tras cada cambio; pueden fallar", Updater.nightly) {
        Updater.nightly = it; Prefs.put("update_nightly", it); Updater.available = null
    }
}


/** Resumen de las fuentes de juegos soportadas, con acceso rápido a cada una. */
@Composable
private fun LibrariesOverview(lib: Library, go: (Section) -> Unit) {
    val cs = MaterialTheme.colorScheme
    SettingsTile(
        "Importar de una tienda", "Detecta los juegos instalados de Steam, Epic, GOG, Xbox, EA y Ubisoft y elige cuáles añadir",
        onClick = { lib.settingsOpen = false; StoreImportUi.open = true },
        trailing = { Icon(Icons.Rounded.Download, null, tint = cs.primary) },
    )
    SettingsLabel("Fuentes soportadas")
    val counts = lib.games.groupingBy { it.source }.eachCount()
    listOf(Section.steam, Section.epic, Section.gog, Section.msstore, Section.ubisoft, Section.ea, Section.playnite, Section.emulation).forEach { s ->
        val src = when (s) { Section.steam -> GameSource.steam; Section.epic -> GameSource.epic; Section.gog -> GameSource.gog; Section.msstore -> GameSource.msstore; else -> null }
        val n = src?.let { counts[it] ?: 0 }
        SettingsTile(
            s.label, s.blurb, onClick = { go(s) },
            leading = {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                    if (s.brand != null) Icon(androidx.compose.ui.res.painterResource("icons/${s.brand}.svg"), null, Modifier.size(24.dp), tint = cs.onSurface)
                    else Icon(s.icon, null, Modifier.size(24.dp), tint = cs.onSurface)
                }
            },
            trailing = {
                if (n != null) Text(if (n == 1) "1 juego" else "$n juegos", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                Icon(Icons.Rounded.ChevronRight, null, tint = cs.onSurfaceVariant)
            },
        )
    }
}


@Composable
private fun AchievementsSettings(tab: Int) {
    if (tab == 0) {
        SettingsLabel("Aviso al desbloquear")
        SwitchTile("Avisar al conseguir un logro", "Aparece una tarjeta con el icono, el nombre y la rareza del logro mientras juegas (juegos con emulador de Steam)",
            AchPopup.enabled) { AchPopup.enabled = it }
        SwitchTile("Mostrar encima de los juegos", "Ventana propia siempre visible, para ver el aviso con un juego en ventana o sin bordes (no funciona con pantalla completa exclusiva)",
            AchPopup.overlay) { AchPopup.overlay = it }
        var posOpen by remember { mutableStateOf(false) }
        SettingsTile("Posición", "De qué esquina de la pantalla sale el aviso y hacia dónde se desliza",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { posOpen = true }) { Text(AchPopup.position.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(posOpen, { posOpen = false }, ToastPos.entries.map { it to it.label }, AchPopup.position, { AchPopup.position = it; posOpen = false })
                }
            })
        SwitchTile("Pegado al borde", "La tarjeta sale pegada al borde de la pantalla, como en Steam, en vez de flotar con margen", AchPopup.docked) { AchPopup.docked = it }
        SliderTile("Duración", "Cuánto tiempo se queda en pantalla",
            AchPopup.seconds, 2f..12f, "${AchPopup.seconds.toInt()} s", { AchPopup.seconds = (it * 2).toInt() / 2f }, { AchPopup.saveSeconds() })
        SliderTile("Tamaño", "Escala de la tarjeta",
            AchPopup.scale, 0.8f..1.4f, "${(AchPopup.scale * 100).toInt()} %", { AchPopup.scale = (it * 20).toInt() / 20f }, { AchPopup.saveScale() })
        SwitchTile("Notificación de Windows", "Además, avisa con una notificación del sistema (se ve encima de los juegos en ventana)", AchPopup.windows) { AchPopup.windows = it }
    }
    if (tab == 1) {
        SettingsLabel("Sonido")
        var sndOpen by remember { mutableStateOf(false) }
        SettingsTile("Sonido al desbloquear", "El de LibraShelf, PS5, Steam, Xbox o un archivo .wav tuyo",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { sndOpen = true }) { Text(AchSound.kind.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(sndOpen, { sndOpen = false }, AchSoundKind.entries.map { it to it.label }, AchSound.kind, { AchSound.kind = it; sndOpen = false; AchSound.play() })
                }
            })
        if (AchSound.kind == AchSoundKind.custom) {
            SettingsTile("Archivo de sonido", AchSound.customPath.ifBlank { "Ningún archivo elegido (formato .wav)" },
                onClick = { Thread { nativePickFile("Elige un sonido (.wav)", listOf("wav"))?.let { AchSound.customPath = it; AchSound.play() } }.start() },
                trailing = { Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary) })
        }
        if (AchSound.kind != AchSoundKind.none) SliderTile("Volumen", "Volumen del sonido del aviso",
            AchSound.volume, 0.1f..1f, "${(AchSound.volume * 100).toInt()} %", { AchSound.volume = it }, { AchSound.saveVolume() })
    }
    SettingsLabel("Vista previa")
    SettingsTile("Probar el aviso", "Muestra un logro de ejemplo con tus ajustes", onClick = { AchToast.test() },
        trailing = { Icon(Icons.Rounded.EmojiEvents, null, tint = MaterialTheme.colorScheme.primary) })
}

@Composable
private fun AchievementsLook(tab: Int) {
    SettingsLabel("Vista previa")
    SettingsTile("Probar el aviso", "Muestra un logro de ejemplo con tus ajustes", onClick = { AchToast.test() },
        trailing = { Icon(Icons.Rounded.EmojiEvents, null, tint = MaterialTheme.colorScheme.primary) })
    if (tab == 0) {
        SettingsLabel("Color y fondo del aviso")
        var colOpen by remember { mutableStateOf(false) }
        SettingsTile("Color de la tarjeta", "Del icono del logro (paleta M3E de su imagen), un color propio solo para los logros o neutro",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { colOpen = true }) { Text(AchPopup.colorMode.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(colOpen, { colOpen = false }, ToastColor.entries.map { it to it.label }, AchPopup.colorMode, { AchPopup.colorMode = it; colOpen = false })
                }
            })
        if (AchPopup.colorMode != ToastColor.neutral) {
            var varOpen by remember { mutableStateOf(false) }
            SettingsTile("Variante de color", "Estilo de la paleta de los logros (independiente del tema de la app): " + AchPopup.variant.label, trailing = {
                Box {
                    FilledTonalButton(onClick = { varOpen = true }) { Text(AchPopup.variant.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(varOpen, { varOpen = false }, ColorVariant.entries.filter { it != ColorVariant.auto }.map { it to it.label }, AchPopup.variant, { AchPopup.variant = it; varOpen = false })
                }
            })
            SettingsTile("Color base", if (AchPopup.colorMode == ToastColor.custom) "El color con el que se genera la paleta de los avisos" else "Solo se usa si el icono no tiene un color claro o no carga", below = {
                Spacer(Modifier.height(10.dp))
                val swatches = listOf(0xFFB4536B, 0xFFE53935, 0xFFF4511E, 0xFFFFB300, 0xFF7CB342, 0xFF00897B, 0xFF039BE5, 0xFF3949AB, 0xFF8E24AA, 0xFF6750A4, 0xFF8D6E63, 0xFF78909C).map { it.toInt() }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { c ->
                        val sel = AchPopup.seed == c
                        Box(
                            Modifier.size(38.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(c))
                                .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                .clickable { AchPopup.seed = c },
                        )
                    }
                }
            })
        }
        var bgOpen by remember { mutableStateOf(false) }
        SettingsTile("Fondo", "Sólido, degradado, el icono difuminado o una aurora animada con los colores del icono",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { bgOpen = true }) { Text(AchPopup.background.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(bgOpen, { bgOpen = false }, ToastBg.entries.map { it to it.label }, AchPopup.background, { AchPopup.background = it; bgOpen = false })
                }
            })
        if (AchPopup.background != ToastBg.solid) SliderTile("Tinte oscuro", "Oscurece el fondo del aviso para que el texto se lea mejor",
            AchPopup.scrim, 0f..0.8f, "${(AchPopup.scrim * 100).toInt()} %", { AchPopup.scrim = (it * 20).toInt() / 20f }, { AchPopup.saveScrim() })
        SliderTile("Opacidad del fondo", "Transparencia de la tarjeta (100 % = sólida)",
            AchPopup.opacity, 0.5f..1f, "${(AchPopup.opacity * 100).toInt()} %", { AchPopup.opacity = (it * 20).toInt() / 20f }, { AchPopup.saveOpacity() })
        SettingsLabel("Forma y tamaño del aviso")
        var shpOpen by remember { mutableStateOf(false) }
        SettingsTile("Forma del icono", "Forma del icono en el aviso (por defecto, la de la lista de logros)",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { shpOpen = true }) { Text(AchPopup.shape?.label ?: "Como en la lista"); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(shpOpen, { shpOpen = false }, listOf<Pair<AchShape?, String>>(null to "Como en la lista") + AchShape.entries.map { it to it.label }, AchPopup.shape, { AchPopup.shape = it; shpOpen = false })
                }
            })
        SliderTile("Ancho", "Ancho de la tarjeta",
            AchPopup.width, 320f..560f, "${AchPopup.width.toInt()} dp", { AchPopup.width = (it / 10).toInt() * 10f }, { AchPopup.saveWidth() })
        SliderTile("Tamaño del icono", "Tamaño del icono del logro dentro de la tarjeta",
            AchPopup.iconSize, 44f..100f, "${AchPopup.iconSize.toInt()} dp", { AchPopup.iconSize = (it / 2).toInt() * 2f }, { AchPopup.saveIconSize() })
        SettingsLabel("Animación del aviso")
        var animOpen by remember { mutableStateOf(false) }
        SettingsTile("Animación", "Cómo entra la tarjeta: deslizar, con rebote o aparecer con fundido",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { animOpen = true }) { Text(AchPopup.anim.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(animOpen, { animOpen = false }, ToastAnim.entries.map { it to it.label }, AchPopup.anim, { AchPopup.anim = it; animOpen = false })
                }
            })
        SettingsLabel("Qué muestra el aviso")
        SwitchTile("Mostrar la descripción", "Texto que explica cómo se consigue el logro", AchPopup.showDesc) { AchPopup.showDesc = it }
        SwitchTile("Mostrar juego y progreso", "Nombre del juego y logros conseguidos (3/20)", AchPopup.showGame) { AchPopup.showGame = it }
        SwitchTile("Barra de tiempo", "Línea inferior que indica cuánto falta para que se cierre", AchPopup.showBar) { AchPopup.showBar = it }
        SwitchTile("Mostrar la rareza", "Porcentaje de jugadores que tienen el logro", AchPopup.rarity) { AchPopup.rarity = it }
    }
    if (tab == 1) {
        SettingsLabel("Lista de logros")
        var lShape by remember { mutableStateOf(false) }
        SettingsTile("Forma de los iconos", "Forma de los iconos en la tarjeta de logros del juego",
            trailing = {
                Box {
                    FilledTonalButton(onClick = { lShape = true }) { Text(AchPrefs.shape.label); Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.ArrowDropDown, null) }
                    SelectMenu(lShape, { lShape = false }, AchShape.entries.map { it to it.label }, AchPrefs.shape, { AchPrefs.shape = it; lShape = false })
                }
            })
        SliderTile("Tamaño de los iconos", "Tamaño de los iconos en la lista",
            AchPrefs.iconSize, 40f..96f, "${AchPrefs.iconSize.toInt()} dp", { AchPrefs.iconSize = (it / 2).toInt() * 2f }, {})
        SwitchTile("Vista en cuadrícula", "Muestra los logros como una cuadrícula de iconos", AchPrefs.grid) { AchPrefs.grid = it }
        SwitchTile("Descripciones", "Texto que explica cada logro", AchPrefs.descriptions) { AchPrefs.descriptions = it }
        SwitchTile("Fechas", "Cuándo desbloqueaste cada logro", AchPrefs.dates) { AchPrefs.dates = it }
        SwitchTile("Rareza", "Porcentaje de jugadores que lo tienen", AchPrefs.rarity) { AchPrefs.rarity = it }
        SwitchTile("Atenuar los bloqueados", "Los logros sin conseguir se ven grises", AchPrefs.dimLocked) { AchPrefs.dimLocked = it }
        SwitchTile("Aro en los conseguidos", "Borde de color alrededor del icono desbloqueado", AchPrefs.ring) { AchPrefs.ring = it }
    }
}
