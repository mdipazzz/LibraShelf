import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Asistente de primer arranque: se abre solo la primera vez y se puede repetir desde el menú del engranaje. */
object Setup {
    /** Al terminar el asistente, detecta Epic, GOG, Microsoft Store, Ubisoft y EA de forma automática. */
    var autoStores by mutableStateOf(true)
    var open by mutableStateOf(!Prefs.bool("setup_done", false))
}

@Composable
fun SetupHost(lib: Library) {
    if (Setup.open) SetupDialog(lib)
}

private const val STEPS = 4

@Composable
private fun SetupDialog(lib: Library) {
    val cs = MaterialTheme.colorScheme
    var step by remember { mutableIntStateOf(0) }
    var forward by remember { mutableStateOf(true) }
    fun go(to: Int) { forward = to > step; step = to }
    fun finish() {
        Prefs.put("setup_done", true)
        Setup.open = false
        if (ScanSettings.dirs.isNotEmpty()) CoroutineScope(Dispatchers.Default).launch { runCatching { lib.scanFolders() } }
        if (Setup.autoStores) {
            listOf("epic", "gog", "msstore", "ubisoft", "ea").forEach { Prefs.put("import_on_start_$it", true) }
            CoroutineScope(Dispatchers.Main).launch {
                listOf(GameSource.epic, GameSource.gog, GameSource.msstore).forEach { runCatching { lib.importLauncher(it) } }
                runCatching { StoreImporters.importAsync(lib) }
            }
        }
    }

    Dialog(onDismissRequest = { }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(36.dp), modifier = Modifier.width(660.dp).heightIn(max = 600.dp)) {
            Column(Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(STEPS) { i ->
                            Box(Modifier.height(6.dp).width(if (i == step) 28.dp else 10.dp).clip(CircleShape).background(if (i <= step) cs.primary else cs.surfaceContainerHighest))
                        }
                    }
                    TextButton(onClick = { finish() }) { Text("Omitir") }
                }
                Box(Modifier.weight(1f, fill = false)) {
                    AnimatedContent(
                        targetState = step, label = "setup",
                        transitionSpec = {
                            val s = if (forward) 1 else -1
                            (fadeIn() + slideInHorizontally { it / 8 * s }) togetherWith (fadeOut() + slideOutHorizontally { -it / 8 * s })
                        },
                    ) { s ->
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            when (s) {
                                0 -> StepWelcome()
                                1 -> StepLibrary(lib)
                                2 -> StepOptions()
                                else -> StepImages()
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (step > 0) OutlinedButton(onClick = { go(step - 1) }, shape = RoundedCornerShape(24.dp)) { Text("Atrás") }
                    Spacer(Modifier.weight(1f))
                    if (step < STEPS - 1) Button(onClick = { go(step + 1) }, shape = RoundedCornerShape(24.dp)) { Text("Siguiente") }
                    else Button(onClick = { finish() }, shape = RoundedCornerShape(24.dp)) { Text("Empezar") }
                }
            }
        }
    }
}

@Composable
private fun StepTitle(title: String, sub: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(sub, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StepWelcome() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ShapeBadge(Icons.Rounded.RocketLaunch, ExpressiveShapes.Cookie9, size = 88.dp)
    }
    StepTitle("Te damos la bienvenida a LibraShelf", "Vamos a dejar lo importante listo en un minuto. Puedes saltarte cualquier paso y cambiarlo después en Configuración.")
    Text("Este asistente se puede repetir cuando quieras desde Configuración → Biblioteca → Mantenimiento → Asistente inicial.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StepLibrary(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    StepTitle("Tu biblioteca", "Elige dónde buscar tus juegos. Se añaden al terminar el asistente.")
    ScanSettings.dirs.forEach { d ->
        Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(20.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.FolderOpen, null, tint = cs.primary)
                Text(d, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ ScanSettings.dirs = ScanSettings.dirs - d }) { Icon(Icons.Rounded.Close, "Quitar") }
            }
        }
    }
    Button(
        onClick = { scope.launch(Dispatchers.IO) { pickFolder("Carpeta con tus juegos")?.let { ScanSettings.dirs = (ScanSettings.dirs + it).distinct() } } },
        shape = RoundedCornerShape(24.dp),
    ) { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Añadir carpeta de juegos") }
    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Detectar mis otras tiendas", style = MaterialTheme.typography.titleSmall)
                Text("Epic, GOG, Microsoft Store, Ubisoft y EA se añaden solos al terminar. Se actualizan también al abrir la app.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            var on by remember { mutableStateOf(Setup.autoStores) }
            Switch(on, { on = it; Setup.autoStores = it })
        }
    }
    var steamBusy by remember { mutableStateOf(false) }
    var steamMsg by remember { mutableStateOf(if (SteamAccount.id.isNotBlank()) "Cuenta de Steam conectada." else "") }
    OutlinedButton(
        onClick = {
            if (steamBusy) return@OutlinedButton
            steamBusy = true
            scope.launch {
                try {
                    if (SteamAccount.id.isBlank()) {
                        steamMsg = "Se abrió Steam en tu navegador: inicia sesión allí y vuelve."
                        val r = SteamAccount.signIn()
                        if (r.isFailure) { steamMsg = r.exceptionOrNull()?.message ?: "No se pudo iniciar sesión."; return@launch }
                    }
                    steamMsg = lib.syncSteam { steamMsg = it }
                } catch (e: Exception) { steamMsg = "Error: ${e.message}" } finally { steamBusy = false }
            }
        },
        enabled = !steamBusy, shape = RoundedCornerShape(24.dp),
    ) {
        Icon(androidx.compose.ui.res.painterResource("icons/steam.svg"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
        Text(if (SteamAccount.id.isBlank()) "Importar desde Steam" else "Sincronizar Steam")
    }
    if (steamBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (steamMsg.isNotBlank()) Text(steamMsg, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    Text("Puedes gestionar todas tus tiendas después en Configuración → Cuenta.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
}

@Composable
private fun SetupSwitch(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(22.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Switch(checked, onChange)
        }
    }
}

@Composable
private fun StepOptions() {
    StepTitle("Preferencias", "Lo más importante del día a día.")
    var tray by remember { mutableStateOf(TraySettings.enabled && TraySettings.closeToTray) }
    var scan by remember { mutableStateOf(ScanSettings.onStart) }
    var discord by remember { mutableStateOf(Discord.enabled) }
    var mods by remember { mutableStateOf(Prefs.bool("mods_autoinstall")) }
    var upd by remember { mutableStateOf(Prefs.bool("auto_update", true)) }
    var night by remember { mutableStateOf(Updater.nightly) }
    SetupSwitch("Cerrar a la bandeja", "Al pulsar la X, LibraShelf sigue abierta en segundo plano.", tray) { tray = it; TraySettings.enabled = it; TraySettings.closeToTray = true }
    SetupSwitch("Buscar juegos nuevos al abrir", "Revisa tus carpetas cada vez que se inicia la app.", scan) { scan = it; ScanSettings.onStart = it }
    SetupSwitch("Mostrar el juego en Discord", "Rich Presence mientras juegas.", discord) { discord = it; Discord.enabled = it }
    SetupSwitch("Instalar mods automáticamente", "Al terminar una descarga se instala sin preguntar.", mods) { mods = it; Prefs.put("mods_autoinstall", it) }
    SetupSwitch("Buscar actualizaciones al abrir", "Te avisa cuando hay una versión nueva.", upd) { upd = it; Prefs.put("auto_update", it) }
    SetupSwitch("Recibir versiones nightly", "Automáticas y sin probar. Déjalo apagado si quieres estabilidad.", night) { night = it; Updater.nightly = it; Prefs.put("update_nightly", it) }
}

@Composable
private fun StepImages() {
    StepTitle("Imágenes e información", "Opcional: con estas claves la app descarga portadas, logos y descripciones sola. Puedes dejarlo en blanco y ponerlo luego.")
    var sgdb by remember { mutableStateOf(Prefs.str("sgdb_key")) }
    var igdbId by remember { mutableStateOf(Prefs.str("igdb_client_id")) }
    var igdbSecret by remember { mutableStateOf(Prefs.str("igdb_client_secret")) }
    val shape = RoundedCornerShape(16.dp)
    OutlinedTextField(sgdb, { sgdb = it; Prefs.put("sgdb_key", it.trim()); Sgdb.apiKey = it.trim() }, singleLine = true, shape = shape,
        label = { Text("Clave de SteamGridDB") }, supportingText = { Text("steamgriddb.com → tu perfil → Preferencias → API") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(igdbId, { igdbId = it; Prefs.put("igdb_client_id", it.trim()) }, singleLine = true, shape = shape,
        label = { Text("IGDB Client ID") }, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(igdbSecret, { igdbSecret = it; Prefs.put("igdb_client_secret", it.trim()) }, singleLine = true, shape = shape,
        label = { Text("IGDB Client Secret") }, supportingText = { Text("api-docs.igdb.com → Getting Started (cuenta de Twitch)") }, modifier = Modifier.fillMaxWidth())
}
