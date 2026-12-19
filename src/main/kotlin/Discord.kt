@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.material3.*
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Discord Rich Presence por IPC (tubería local de Discord), sin programas auxiliares.
 * Muestra el juego en ejecución con su portada (solo si tiene dirección pública, como los de Steam).
 */
object Discord {
    const val APP_ID = "1575334723381633205"

    private var enabledS by mutableStateOf(Prefs.bool("discord_enabled", false))
    var enabled: Boolean get() = enabledS; set(v) { enabledS = v; Prefs.put("discord_enabled", v) }
    var status by mutableStateOf("")
        private set

    private val lock = Mutex()
    private var pipe: RandomAccessFile? = null
    private var shownId: String? = null
    private var since = 0L
    private var lastJson: String? = null

    private fun frame(op: Int, json: String): ByteArray {
        val body = json.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(8 + body.size).order(ByteOrder.LITTLE_ENDIAN).putInt(op).putInt(body.size).put(body).array()
    }

    private fun readFrame(p: RandomAccessFile): String {
        val head = ByteArray(8); p.readFully(head)
        val len = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
        val body = ByteArray(len); p.readFully(body)
        return String(body, Charsets.UTF_8)
    }

    private fun connect(): RandomAccessFile? {
        for (i in 0..9) {
            val p = runCatching { RandomAccessFile("\\\\.\\pipe\\discord-ipc-$i", "rw") }.getOrNull() ?: continue
            return runCatching {
                p.write(frame(0, JSONObject().put("v", 1).put("client_id", APP_ID).toString()))
                readFrame(p)
                p
            }.getOrElse { runCatching { p.close() }; null }
        }
        return null
    }

    fun forceResend() { lastJson = null; rev++ }

    private fun close() { runCatching { pipe?.close() }; pipe = null; lastJson = null }

    private fun send(activity: JSONObject?) {
        val args = JSONObject().put("pid", ProcessHandle.current().pid())
        if (activity != null) args.put("activity", activity)
        val msg = JSONObject().put("cmd", "SET_ACTIVITY").put("args", args).put("nonce", UUID.randomUUID().toString()).toString()
        if (msg == lastJson) return
        repeat(2) {
            val p = pipe ?: connect().also { pipe = it }
            if (p == null) { status = "No se encontró Discord abierto en este equipo."; return }
            val resp = runCatching { p.write(frame(1, msg)); readFrame(p) }
            if (resp.isSuccess) {
                lastJson = msg
                val r = runCatching { JSONObject(resp.getOrThrow()) }.getOrNull()
                val err = r?.takeIf { it.optString("evt") == "ERROR" }?.optJSONObject("data")?.optString("message")
                val sent = activity?.optJSONObject("assets")?.optString("large_image").orEmpty()
                val got = r?.optJSONObject("data")?.optJSONObject("assets")?.optString("large_image").orEmpty()
                status = when {
                    activity == null -> "Conectado a Discord."
                    err != null -> "Discord rechazó el estado: $err"
                    sent.isNotEmpty() && got.isEmpty() -> "Mostrando el juego, pero Discord no aceptó la imagen (enviada: ${sent.take(200)})"
                    sent.isNotEmpty() -> "Mostrando el juego en Discord. Imagen resuelta: ${got.take(200)}"
                    else -> "Mostrando el juego en Discord (sin imagen)."
                }
                return
            }
            close()
        }
        status = "No se pudo hablar con Discord."
    }

    private fun skipped(id: String) = id in Prefs.strList("discord_skip")
    fun isSkipped(id: String) = skipped(id)
    fun setSkipped(id: String, v: Boolean) {
        val cur = Prefs.strList("discord_skip").toMutableList()
        if (v) { if (id !in cur) cur += id } else cur.remove(id)
        Prefs.put("discord_skip", cur)
        rev++
    }

    // ---- ajustes de Rich Presence (se guardan como discord_p_<clave>)
    var rev by mutableStateOf(0)
    fun pref(key: String, def: String): String { rev; return Prefs.str("discord_p_$key", def) } // leer rev hace que la interfaz se actualice
    fun setPref(key: String, v: String) { Prefs.put("discord_p_$key", v); rev++ }

    class Preview(val type: Int, val display: Int, val name: String, val details: String, val state: String,
                  val image: String, val time: Boolean, val buttons: List<Pair<String, String>>)

    /** Rellena las plantillas: {game} {achievements} {done} {total} {hours} {developer} {publisher} {genre} {steam}. */
    fun expand(t: String, g: Game, fallback: String = ""): String {
        val hours = g.playSeconds / 3600.0
        val map = mapOf(
            "game" to g.name,
            "achievements" to if (g.achievementsTotal > 0) "${g.achievementsDone} / ${g.achievementsTotal} logros" else "",
            "done" to "${g.achievementsDone}", "total" to "${g.achievementsTotal}",
            "hours" to "%.${if (hours < 10) 1 else 0}f".format(hours),
            "developer" to g.developer, "publisher" to g.publisher, "genre" to (g.genres.firstOrNull() ?: ""),
            "steam" to (g.steamAppId?.let { "https://store.steampowered.com/app/$it" } ?: ""),
        )
        var out = Regex("\\{(\\w+)}").replace(t) { m -> map[m.groupValues[1]] ?: m.value }.trim()
        if (out.isEmpty()) return fallback
        if (out.length < 2) out = "$out "
        return out
    }

    /** Dirección de origen guardada junto al archivo, solo si sigue siendo de ese archivo (si el archivo se cambió después, se ignora). */
    fun sidecar(path: String): String? = runCatching {
        val f = java.io.File(path); val u = java.io.File("$path.url")
        if (!u.exists() || (f.exists() && f.lastModified() > u.lastModified() + 5_000)) null else u.readText().trim().takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Archivo local de [g] que habría que subir para mostrarlo en Discord (null si no hace falta: ya tiene dirección pública, es de Steam sin archivos o no se usa imagen). */
    fun localToUpload(g: Game): String? {
        val mode = pref("image", "cover")
        val c = when (mode) { "cover" -> listOf(g.coverPath, g.iconPath, g.heroPath); "icon" -> listOf(g.iconPath, g.coverPath); else -> emptyList() }
            .filterNotNull().filter { it.isNotBlank() }
        if (c.any { it.startsWith("http", true) || sidecar(it) != null }) return null
        return c.firstOrNull { !it.startsWith("http", true) && java.io.File(it).exists() && DiscordImages.usable(it) }
    }

    /** Lo que se mostraría en Discord para [g] con los ajustes actuales. */
    fun preview(g: Game): Preview {
        val adv = pref("adv", "0") == "1"
        fun p(k: String, def: String) = if (adv) pref(k, def) else def
        val mode = pref("image", "cover")
        // Discord solo acepta imágenes con dirección pública: las de Steam sirven tal cual
        // y las locales se suben una vez a catbox.moe (DiscordImages).
        val steam = g.steamAppId
        // Candidatos en orden de preferencia; vale una dirección pública (http) o un archivo local que se sube a catbox.moe.
        val candidates = when (mode) {
            "cover" -> listOf(g.coverPath, g.iconPath, g.heroPath)
            "icon" -> listOf(g.iconPath, g.coverPath)
            else -> emptyList()
        }.filterNotNull().filter { it.isNotBlank() }
        // Dirección pública: la propia (http) o la de origen que guardó Metadatos automáticos junto al archivo (así no hace falta subir nada).
        val remote = candidates.firstOrNull { it.startsWith("http", ignoreCase = true) }
            ?: candidates.firstNotNullOfOrNull { c -> sidecar(c)?.takeIf { it.startsWith("https://") && !it.substringBefore('?').endsWith(".ico", true) } }
        val local = candidates.firstOrNull { !it.startsWith("http", ignoreCase = true) && java.io.File(it).exists() && DiscordImages.usable(it) }
        val image = when {
            mode == "none" -> ""
            steam != null && mode == "cover" && local == null && remote == null -> "https://cdn.cloudflare.steamstatic.com/steam/apps/$steam/library_600x900.jpg"
            steam != null && mode == "icon" && local == null && remote == null -> "https://cdn.cloudflare.steamstatic.com/steam/apps/$steam/capsule_184x69.jpg"
            remote != null -> remote
            local != null && steam == null -> DiscordImages.urlFor(local) ?: ""
            local != null -> DiscordImages.urlFor(local) ?: ""
            steam != null -> if (mode == "cover") "https://cdn.cloudflare.steamstatic.com/steam/apps/$steam/library_600x900.jpg"
                else "https://cdn.cloudflare.steamstatic.com/steam/apps/$steam/capsule_184x69.jpg"
            else -> ""
        }
        fun btn(n: String): Pair<String, String>? {
            if (!adv || pref("b${n}on", "0") != "1") return null
            val l = expand(pref("b${n}l", ""), g).trim(); val u = expand(pref("b${n}u", ""), g).trim()
            return if (l.isNotEmpty() && u.startsWith("http")) l to u else null
        }
        return Preview(
            p("type", "0").toIntOrNull() ?: 0, p("display", "2").toIntOrNull() ?: 2,
            expand(p("name", "{game}"), g, g.name), expand(p("details", "{game}"), g), expand(p("state", "{achievements}"), g),
            image, pref("time", "1") == "1", listOfNotNull(btn("1"), btn("2")),
        )
    }

    /** Pone (o quita, con null) el estado del juego en ejecución. */
    suspend fun sync(game: Game?) = withContext(Dispatchers.IO) {
        lock.withLock {
            val g = game?.takeIf { enabled && !skipped(it.id) }
            if (g == null) {
                if (!enabled) { status = ""; close(); shownId = null; return@withLock }
                if (shownId != null) { send(null); shownId = null }
                status = "Esperando a que abras un juego desde LibraShelf."
                return@withLock
            }
            if (shownId != g.id) { shownId = g.id; since = System.currentTimeMillis() / 1000 }
            val v = preview(g)
            val act = JSONObject().put("type", v.type).put("status_display_type", v.display)
            if (v.name.isNotEmpty()) act.put("name", v.name)
            if (v.details.isNotEmpty()) act.put("details", v.details)
            if (v.state.isNotEmpty()) act.put("state", v.state)
            if (v.time) act.put("timestamps", JSONObject().put("start", since))
            if (v.image.isNotEmpty()) act.put("assets", JSONObject().put("large_image", v.image).put("large_text", g.name))
            if (v.buttons.isNotEmpty()) act.put("buttons", org.json.JSONArray(v.buttons.map { JSONObject().put("label", it.first).put("url", it.second) }))
            send(act)
        }
    }

    suspend fun shutdown() = withContext(Dispatchers.IO) { lock.withLock { runCatching { send(null) }; close() } }
}

/** Engancha la biblioteca con Discord: cada cambio de juego en ejecución actualiza el estado. */
@Composable
fun DiscordEffect(lib: Library) {
    // Deja subidas a Discord las imágenes que falten: al abrir la app y cada vez que se importan o añaden juegos o cambia una portada/icono.
    // Las ya enviadas no se repiten.
    LaunchedEffect(lib) {
        var first = true
        snapshotFlow { lib.games.map { Triple(it.id, it.coverPath, it.iconPath) } }.collectLatest {
            kotlinx.coroutines.delay(if (first) 8000 else 4000)
            first = false
            if (Discord.enabled) DiscordImages.prewarm(lib.games.mapNotNull { Discord.localToUpload(it) })
        }
    }
    LaunchedEffect(lib) {
        snapshotFlow {
            val g = lib.running.firstOrNull()?.let { lib.byId(it) }
            listOf(Discord.enabled, g?.id, g?.achievementsDone, Discord.rev)
        }.collect { Discord.sync(lib.running.firstOrNull()?.let { lib.byId(it) }) }
    }
}

private val dcVars = listOf("{game}", "{achievements}", "{done}", "{total}", "{hours}", "{developer}", "{publisher}", "{genre}", "{steam}")

/** Ajuste con menú desplegable que se abre donde haces clic (el elegido lleva un check). */
@Composable
private fun DcPick(title: String, sub: String, key: String, def: String, options: List<Pair<String, String>>) {
    val cs = MaterialTheme.colorScheme
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cur = Discord.pref(key, def)
    var open by remember { mutableStateOf(false) }
    var click by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var boxH by remember { mutableStateOf(0) }
    Box(
        Modifier.onSizeChanged { boxH = it.height }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                click = down.position
            }
        },
    ) {
        SettingsTile(title, sub, onClick = { open = true }, trailing = {
            Text(options.firstOrNull { it.first == cur }?.second ?: "", color = cs.primary, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Rounded.ExpandMore, null, tint = cs.primary)
        })
        SelectMenu(
            open, { open = false }, options.map { it.first to it.second }, cur, { Discord.setPref(key, it) },
            offset = with(density) { androidx.compose.ui.unit.DpOffset(click.x.toDp(), (click.y - boxH).toDp()) },
        )
    }
}

/** Campo de plantilla con botones de variables y vista previa en vivo. */
@Composable
private fun DcField(label: String, value: String, onChange: (String) -> Unit, chips: List<String>, sample: Game?) {
    val cs = MaterialTheme.colorScheme
    Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    OutlinedTextField(value, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { c ->
            Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(10.dp), onClick = { onChange(value + c) }) {
                Text(c, style = MaterialTheme.typography.labelMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
    if (sample != null) {
        Text("Vista previa", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Text(Discord.expand(value, sample).ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DcDialog(title: String, onDismiss: () -> Unit, onSave: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(32.dp),
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) },
        confirmButton = { TextButton(onClick = onSave) { Text("Hecho") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun DcEditDialog(title: String, key: String, def: String, sample: Game?, onClose: () -> Unit) {
    var text by remember { mutableStateOf(Discord.pref(key, def)) }
    DcDialog(title, onDismiss = onClose, onSave = { Discord.setPref("adv", "1"); Discord.setPref(key, text.trim()); onClose() }) {
        DcField(title, text, { text = it }, dcVars, sample)
    }
}

/** Ajuste de texto con plantilla: fila con flecha que abre el editor. */
@Composable
private fun DcEdit(title: String, key: String, def: String, sample: Game?) {
    var show by remember { mutableStateOf(false) }
    val cur = Discord.pref(key, def)
    SettingsTile(title, cur.ifEmpty { "Sin definir" }, onClick = { show = true }, trailing = { Icon(Icons.Rounded.ChevronRight, null) })
    if (show) DcEditDialog(title, key, def, sample) { show = false }
}

@Composable
private fun DcButton(n: String, sample: Game?) {
    val on = Discord.pref("b${n}on", "0") == "1"
    SwitchTile("Botón $n", "Muestra un botón con un enlace en tu perfil de Discord", on) { Discord.setPref("b${n}on", if (it) "1" else "0") }
    if (on) {
        var show by remember { mutableStateOf(false) }
        val label = Discord.pref("b${n}l", "")
        SettingsTile("Botón $n", label.ifEmpty { "Sin definir" }, onClick = { show = true }, trailing = { Icon(Icons.Rounded.ChevronRight, null) })
        if (show) {
            var l by remember { mutableStateOf(label) }
            var u by remember { mutableStateOf(Discord.pref("b${n}u", "")) }
            DcDialog("Etiqueta del botón $n", onDismiss = { show = false }, onSave = {
                Discord.setPref("adv", "1"); Discord.setPref("b${n}l", l.trim()); Discord.setPref("b${n}u", u.trim()); show = false
            }) {
                DcField("Etiqueta del botón $n", l, { l = it }, dcVars.take(8), sample)
                DcField("URL del botón $n (https://…)", u, { u = it }, listOf("{steam}"), sample)
            }
        }
    }
}

@Composable
fun DiscordSettings(lib: Library) {
    val cs = MaterialTheme.colorScheme
    val adv = Discord.pref("adv", "0") == "1"
    // Juego de muestra: el que se juega ahora o el primero de la biblioteca.
    val sample = lib.running.firstOrNull()?.let { lib.byId(it) } ?: lib.games.firstOrNull()
    var editing by remember { mutableStateOf<String?>(null) } // "name" | "details" | "state"
    var editMode by remember { mutableStateOf(false) } // las líneas solo se editan tras pulsar "Editar"

    HeroSwitchTile("Discord Rich Presence", Discord.enabled) { Discord.enabled = it }
    SettingsLabel("Ajustes")
    Text("Cuando está activado, Rich Presence muestra en tu perfil de Discord el juego que abres desde LibraShelf.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp))
    // Vista previa interactiva: toca una línea para editarla.
    sample?.let { g ->
        val pv = Discord.preview(g)
        val header = when (pv.type) { 2 -> "ESCUCHANDO"; 3 -> "VIENDO"; 5 -> "COMPITIENDO EN"; else -> "JUGANDO A" }
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.segBreak().fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DcLine(Modifier.weight(1f), pv.name, editMode, small = header, bold = true) { editing = "name" }
                    FilledTonalButton(onClick = { editMode = !editMode },
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (editMode) cs.primaryContainer else cs.surfaceContainerHigh,
                            contentColor = if (editMode) cs.onPrimaryContainer else cs.onSurfaceVariant)) {
                        Icon(if (editMode) Icons.Rounded.Check else Icons.Rounded.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (editMode) "Listo" else "Editar")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(128.dp)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainerHighest)) {
                            GameImage(g.coverSrc(), g.name, 400, Modifier.fillMaxSize(), RoundedCornerShape(22.dp))
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DcLine(Modifier.fillMaxWidth(), pv.details.ifEmpty { "(vacío)" }, editMode, bold = true) { editing = "details" }
                        DcLine(Modifier.fillMaxWidth(), pv.state.ifEmpty { "(vacío)" }, editMode) { editing = "state" }
                        if (pv.time) Text("00:00", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
                        pv.buttons.forEach { (l, _) ->
                            Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(8.dp)) {
                                Text(l, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        (if (Discord.enabled) "Activado" else "Desactivado") to (if (Discord.enabled) Icons.Rounded.CheckCircle else Icons.Rounded.PauseCircle),
                        (if (pv.time) "Con tiempo" else "Sin tiempo") to Icons.Rounded.Schedule,
                        (when (Discord.pref("image", "cover")) { "cover" -> "Portada"; "icon" -> "Icono"; else -> "Sin imagen" }) to Icons.Rounded.Image,
                        ("${pv.buttons.size} botones") to Icons.Rounded.SmartButton,
                    ).forEach { (t, ic) ->
                        Surface(color = cs.secondaryContainer, shape = RoundedCornerShape(50)) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(ic, null, Modifier.size(16.dp), tint = cs.onSecondaryContainer); Spacer(Modifier.width(6.dp))
                                Text(t, style = MaterialTheme.typography.labelMedium, color = cs.onSecondaryContainer)
                            }
                        }
                    }
                }
                Text(if (editMode) "Toca una línea de la vista previa para editarla" else "Pulsa Editar para cambiar las líneas de la vista previa", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
    when (editing) {
        "name" -> DcEditDialog("Nombre de la actividad", "name", "{game}", sample) { editing = null }
        "details" -> DcEditDialog("Detalles", "details", "{game}", sample) { editing = null }
        "state" -> DcEditDialog("Estado", "state", "{achievements}", sample) { editing = null }
    }

    SettingsTile("Actualizar RPC", "Reenvía tu estado actual a Discord", onClick = { DiscordImages.retry(); Discord.forceResend() })
    SwitchTile("Mostrar tiempo transcurrido", "\"Jugando desde hace 1 h 20 min\"", Discord.pref("time", "1") == "1") { Discord.setPref("time", if (it) "1" else "0") }
    DcPick("Imagen", "Portada o icono del juego. Los locales se suben a un servidor de imágenes temporal (litterbox) para que Discord los vea.", "image", "cover",
        listOf("cover" to "Portada", "icon" to "Icono", "none" to "Ninguna"))
    if (DiscordImages.status.isNotBlank())
        Text(DiscordImages.status, style = MaterialTheme.typography.bodySmall, color = cs.primary, modifier = Modifier.segBreak().padding(horizontal = 8.dp))
    if (Discord.enabled && Discord.status.isNotBlank())
        Text(Discord.status, style = MaterialTheme.typography.bodyMedium, color = cs.primary, modifier = Modifier.segBreak().padding(horizontal = 8.dp))
    Text("Discord de escritorio debe estar abierto. Si un juego ya muestra su propio estado en Discord, añádelo en Exclusiones, más abajo.",
        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.segBreak().padding(horizontal = 8.dp))

    SettingsLabel("Exclusiones")
    DiscordExclusions(lib)

    SettingsLabel("Avanzado")
    SwitchTile("Modo avanzado", "Muestra plantillas de actividad y botones con enlaces personalizados", adv) { Discord.setPref("adv", if (it) "1" else "0") }
    if (adv) {
        DcPick("Tipo de actividad", "Elige cómo Discord describe tu actividad", "type", "0",
            listOf("0" to "Jugando", "2" to "Escuchando", "3" to "Viendo", "5" to "Compitiendo"))
        DcPick("Texto del estado de Discord", "Qué se ve en tu estado junto al nombre", "display", "2",
            listOf("0" to "Nombre", "1" to "Estado", "2" to "Detalles"))
        DcEdit("Nombre de la actividad", "name", "{game}", sample)
        DcEdit("Detalles", "details", "{game}", sample)
        DcEdit("Estado", "state", "{achievements}", sample)
        DcButton("1", sample)
        DcButton("2", sample)
    }
}

/** Juegos que no se muestran en Discord: una fila que abre su propia página con la lista (con iconos) y un buscador. */
@Composable
private fun DiscordExclusions(lib: Library) {
    val cs = MaterialTheme.colorScheme
    var rev by remember { mutableStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val count = remember(rev, lib.games) { lib.games.count { Discord.isSkipped(it.id) } }
    SettingsTile(
        "Exclusiones", if (count == 0) "Ningún juego excluido. Úsalo para los que ya muestran su propio estado en Discord." else "$count ${if (count == 1) "juego excluido" else "juegos excluidos"} de Discord",
        onClick = { open = true }, trailing = { Icon(Icons.Rounded.ChevronRight, null) },
    )
    if (open) androidx.compose.ui.window.Dialog(onDismissRequest = { open = false; rev++ }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        var query by remember { mutableStateOf("") }
        var onlyExcluded by remember { mutableStateOf(false) }
        val list = remember(rev, lib.games, query, onlyExcluded) {
            lib.games.filter { (!onlyExcluded || Discord.isSkipped(it.id)) && (query.isBlank() || it.name.contains(query, true)) }
                .sortedBy { it.name.lowercase() }
        }
        Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(36.dp), modifier = Modifier.width(720.dp).fillMaxHeight(0.86f)) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open = false; rev++ }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver") }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Exclusiones de Discord", style = MaterialTheme.typography.titleLarge)
                        Text("Los juegos marcados no aparecen en tu perfil al abrirlos.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                    TextButton(enabled = count > 0, onClick = { lib.games.forEach { if (Discord.isSkipped(it.id)) Discord.setSkipped(it.id, false) }; rev++; Discord.forceResend() }) { Text("Quitar todas") }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    query, { query = it }, singleLine = true, label = { Text("Buscar un juego") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                ConnectedButtonGroup(listOf(false, true), onlyExcluded, { if (it) "Excluidos ($count)" else "Todos (${lib.games.size})" }, onSelect = { onlyExcluded = it })
                Spacer(Modifier.height(12.dp))
                if (list.isEmpty()) Text(if (onlyExcluded && query.isBlank()) "No hay juegos excluidos." else "Ningún juego coincide.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                androidx.compose.foundation.lazy.LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                    items(list.size, key = { list[it].id }) { i ->
                        val g = list[i]
                        val on = remember(rev, g.id) { Discord.isSkipped(g.id) }
                        val toggle = { v: Boolean -> Discord.setSkipped(g.id, v); rev++; Discord.forceResend() }
                        Surface(
                            color = if (on) cs.secondaryContainer else cs.surfaceContainerHigh, shape = RoundedCornerShape(20.dp),
                            onClick = { toggle(!on) }, modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                GameImage(g.iconSrc() ?: g.coverSrc(), g.name, 128, Modifier.size(48.dp), RoundedCornerShape(14.dp))
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(g.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(if (on) "Excluido de Discord" else g.source.label, style = MaterialTheme.typography.bodySmall,
                                        color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant)
                                }
                                Switch(on, { toggle(it) })
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Línea de la vista previa: se toca para editarla. */
@Composable
private fun DcLine(modifier: Modifier, text: String, editable: Boolean, small: String? = null, bold: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by androidx.compose.animation.animateColorAsState(if (editable) cs.surfaceContainerHighest else cs.surfaceContainerHighest.copy(alpha = 0f))
    Surface(color = bg, shape = RoundedCornerShape(12.dp), onClick = onClick, enabled = editable, modifier = modifier) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (small != null) Text(small, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                Text(text, style = MaterialTheme.typography.titleSmall.let { if (bold) it.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) else it },
                    color = if (bold) cs.onSurface else cs.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (editable) Icon(Icons.Rounded.Edit, null, tint = cs.primary, modifier = Modifier.size(16.dp))
        }
    }
}

/**
 * Discord solo muestra imágenes con dirección pública. Las portadas e iconos locales se suben una vez
 * a catbox.moe (alojamiento anónimo, sin cuenta) y se recuerda el enlace.
 */
object DiscordImages {
    private val store by lazy { java.io.File(AppPaths.dataDir, "discord_images.json") }
    private val urls: MutableMap<String, String> by lazy {
        runCatching {
            val j = JSONObject(store.readText())
            j.keys().asSequence().associateWith { j.getString(it) }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }
    private val busy = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val failed = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
    var status by mutableStateOf("")

    fun retry() { failed.clear() }

    // La clave es el archivo (ruta + tamaño + fecha): si cambias el icono, cambia la clave y se vuelve a subir.
    private fun key(f: java.io.File) = "v5|${f.path}|${f.length()}|${f.lastModified()}"

    /** Valor guardado: "enlace|caducidad" (0 = permanente). Un enlace caducado cuenta como no subido. */
    private fun cached(k: String): String? = synchronized(urls) { urls[k] }?.let { v ->
        val exp = v.substringAfter('|', "0").toLongOrNull() ?: 0L
        if (exp > 0 && exp < System.currentTimeMillis()) null else v.substringBefore('|')
    }
    private fun remember(k: String, r: Pair<String, Long>) = synchronized(urls) {
        urls[k] = r.first + "|" + r.second
        runCatching { store.writeText(JSONObject(urls as Map<*, *>).toString()) }
    }

    /** Enlace público si ya está subida; si no, la sube en segundo plano y devuelve null por ahora. */
    fun urlFor(path: String): String? {
        val f = java.io.File(path).takeIf { it.exists() } ?: return null
        val k = key(f)
        cached(k)?.let { return it }
        if (k in busy) return null
        failed[k]?.let { if (System.currentTimeMillis() - it < 600_000) return null else failed.remove(k) }   // tras un fallo se reintenta a los 10 min
        busy += k
        status = "Subiendo imagen a catbox.moe…"
        scope.launch {
            val t0 = System.currentTimeMillis()
            val u = upload(f)
            busy -= k
            if (u == null) failed[k] = System.currentTimeMillis()
            else {
                remember(k, u)
                status = "Imagen subida en ${(System.currentTimeMillis() - t0) / 1000} s: ${u.first}"
                Discord.forceResend()
            }
        }
        return null
    }

    /**
     * Al abrir la app sube, una a una, las imágenes que Discord aún no tiene. Las ya subidas se reconocen por la memoria
     * (archivo + tamaño + fecha) y no se vuelven a enviar mientras el icono no cambie; los enlaces temporales (litterbox) caducan y se renuevan,
     * los de catbox.moe son permanentes. Si el servidor bloquea la conexión se detiene para no insistir.
     */
    suspend fun prewarm(paths: List<String>) = withContext(Dispatchers.IO) {
        val todo = paths.distinct().mapNotNull { p -> java.io.File(p).takeIf { it.exists() } }
            .filter { f -> cached(key(f)) == null }
        var n = 0
        for (f in todo) {
            n++
            val k = key(f)
            val recentFail = failed[k]?.let { System.currentTimeMillis() - it < 600_000 } == true
            if (recentFail || k in busy) continue
            busy += k
            status = "Subiendo imágenes a Discord ($n/${todo.size})…"
            val u = upload(f)
            busy -= k
            if (u == null) { failed[k] = System.currentTimeMillis(); if (status.startsWith("Litterbox ocupado")) break }
            else remember(k, u)
            kotlinx.coroutines.delay(1500)
        }
        if (todo.isNotEmpty() && !status.startsWith("Litterbox") && !status.startsWith("No se pudo")) status = "Imágenes de Discord al día."
        Discord.forceResend()
    }

    private const val UPLOAD_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) LibraShelf"

    /** Imgur (si hay Client-ID en Discord → Imgur) → catbox.moe → litterbox (72 h) → uguu.se. */
    /** Reduce a 512 px y JPEG (unos KB): sube en un instante y Discord la acepta siempre. Si no se puede leer, usa el original. */
    private val usableCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    /** ¿Discord podrá mostrar este archivo? PNG/JPG/GIF sí; un .ico solo si sé convertirlo. */
    fun usable(path: String): Boolean = usableCache.getOrPut(path) {
        val ext = path.substringAfterLast('.', "").lowercase()
        when (ext) {
            "png", "jpg", "jpeg", "gif" -> true
            "ico" -> (decodeIco(java.io.File(path)) != null).also { if (!it) status = "No se pudo leer el icono .ico; se usa la portada." }
            else -> runCatching { javax.imageio.ImageIO.read(java.io.File(path)) != null }.getOrDefault(false)
        }
    }

    /** Lee un .ico (Java no lo soporta): toma la entrada más grande, PNG o BMP de 24/32 bits. */
    private fun decodeIco(f: java.io.File): java.awt.image.BufferedImage? = try {
        val b = java.nio.ByteBuffer.wrap(f.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val n = b.getShort(4).toInt() and 0xFFFF
        var best = -1; var bestScore = -1
        for (i in 0 until n) {
            val o = 6 + 16 * i
            val w = (b.get(o).toInt() and 0xFF).let { if (it == 0) 256 else it }
            val score = w * 100 + (b.getShort(o + 6).toInt() and 0xFFFF)
            if (score > bestScore) { bestScore = score; best = i }
        }
        if (best < 0) null else {
            val o = 6 + 16 * best
            val size = b.getInt(o + 8); val off = b.getInt(o + 12)
            val data = ByteArray(size).also { b.position(off); b.get(it) }
            if (data.size > 4 && data[0] == 0x89.toByte() && data[1] == 'P'.code.toByte()) javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(data))
            else {
                val d = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                val hdr = d.getInt(0); val w = d.getInt(4); val h = d.getInt(8) / 2; val bpp = d.getShort(14).toInt()
                if (w <= 0 || h <= 0 || bpp !in intArrayOf(1, 4, 8, 24, 32)) null else {
                    val img = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                    val used = d.getInt(32).let { if (it > 0) it else if (bpp <= 8) 1 shl bpp else 0 }
                    val palOff = hdr
                    val pixOff = hdr + (if (bpp <= 8) used * 4 else 0)
                    val rowBytes = ((w * bpp + 31) / 32) * 4
                    val maskOff = pixOff + rowBytes * h
                    val maskRow = ((w + 31) / 32) * 4
                    var anyAlpha = false
                    val argb = IntArray(w * h)
                    for (y in 0 until h) for (x in 0 until w) {
                        val rowStart = pixOff + (h - 1 - y) * rowBytes
                        var al = 255; val rd: Int; val gr: Int; val bl: Int
                        when (bpp) {
                            32 -> { val p = rowStart + x * 4; bl = data[p].toInt() and 0xFF; gr = data[p + 1].toInt() and 0xFF; rd = data[p + 2].toInt() and 0xFF; al = data[p + 3].toInt() and 0xFF; if (al != 0) anyAlpha = true }
                            24 -> { val p = rowStart + x * 3; bl = data[p].toInt() and 0xFF; gr = data[p + 1].toInt() and 0xFF; rd = data[p + 2].toInt() and 0xFF }
                            else -> {
                                val idx = when (bpp) {
                                    8 -> data[rowStart + x].toInt() and 0xFF
                                    4 -> (data[rowStart + x / 2].toInt() shr (if (x % 2 == 0) 4 else 0)) and 0xF
                                    else -> (data[rowStart + x / 8].toInt() shr (7 - x % 8)) and 1
                                }
                                val p = palOff + idx * 4
                                bl = data[p].toInt() and 0xFF; gr = data[p + 1].toInt() and 0xFF; rd = data[p + 2].toInt() and 0xFF
                            }
                        }
                        if (bpp != 32) {
                            val mp = maskOff + (h - 1 - y) * maskRow + x / 8
                            if (mp < data.size && ((data[mp].toInt() shr (7 - x % 8)) and 1) == 1) al = 0
                        }
                        argb[y * w + x] = (al shl 24) or (rd shl 16) or (gr shl 8) or bl
                    }
                    // Algunos iconos de 32 bits traen el canal alfa a cero: se tratan como opacos.
                    for (i in argb.indices) img.setRGB(i % w, i / w, if (bpp == 32 && !anyAlpha) argb[i] or (0xFF shl 24) else argb[i])
                    img
                }
            }
        }
    } catch (_: Throwable) { null }

    private fun slim(f: java.io.File): java.io.File {
        return try {
            val img = (if (f.extension.equals("ico", true)) decodeIco(f) else null) ?: javax.imageio.ImageIO.read(f) ?: return f
            val k = minOf(1.0, 512.0 / maxOf(img.width, img.height))
            val w = maxOf(1, (img.width * k).toInt()); val h = maxOf(1, (img.height * k).toInt())
            // ARGB y sin fondo: se conserva la transparencia (por eso se sube como PNG).
            val out = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics()
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(img, 0, 0, w, h, null); g.dispose()
            val tmp = java.io.File.createTempFile("ls_rpc_", ".png").also { it.deleteOnExit() }
            if (javax.imageio.ImageIO.write(out, "png", tmp)) tmp else f
        } catch (_: Throwable) { f }
    }

    /**
     * Primero catbox.moe (el enlace no caduca nunca); si no responde, litterbox (72 h). Devuelve el enlace y cuándo caduca (0 = nunca).
     * Si el primer servidor falla pero el segundo funciona, queda el enlace temporal y se renueva solo cuando caduque.
     */
    private fun upload(orig: java.io.File): Pair<String, Long>? {
        val f = slim(orig)
        post("https://catbox.moe/user/api.php", f, emptyMap(), "catbox.moe")?.let { return it to 0L }
        val first = status
        post("https://litterbox.catbox.moe/resources/internals/api.php", f, mapOf("time" to "72h"), "litterbox")
            ?.let { return it to (System.currentTimeMillis() + 70L * 3_600_000) }
        if (status.isBlank()) status = first
        return null
    }

    /** Subida multipart a mano con HttpURLConnection (HTTP/1.1, longitud fija): es lo más parecido a curl y evita el "No file!" de litterbox. */
    private fun post(url: String, f: java.io.File, extra: Map<String, String>, host: String): String? = try {
        val boundary = "LibraShelf" + java.lang.Long.toHexString(System.nanoTime())
        val data = f.readBytes()
        if (data.isEmpty()) { status = "La imagen está vacía; se muestra el juego sin imagen."; null } else {
            val png = f.extension.equals("png", true)
            val head = StringBuilder()
            (mapOf("reqtype" to "fileupload") + extra).forEach { (k, v) ->
                head.append("--$boundary\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n")
            }
            head.append("--$boundary\r\nContent-Disposition: form-data; name=\"fileToUpload\"; filename=\"cover.${if (png) "png" else "jpg"}\"\r\n" +
                "Content-Type: image/${if (png) "png" else "jpeg"}\r\n\r\n")
            val headB = head.toString().toByteArray(Charsets.UTF_8)
            val tailB = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            val c = java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", UPLOAD_UA)
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.setFixedLengthStreamingMode((headB.size + data.size + tailB.size).toLong())
            c.outputStream.use { it.write(headB); it.write(data); it.write(tailB) }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty().trim()
            c.disconnect()
            if (code == 200 && body.startsWith("https://")) body
            else { status = if (body.startsWith("<")) "Litterbox ocupado o bloqueado temporalmente. Inténtalo de nuevo en unos minutos." else "No se pudo subir la imagen a $host ($code): ${body.take(120)}"; null }
        }
    } catch (e: Exception) { status = "No se pudo subir la imagen a $host: ${e.message}"; null }
}
