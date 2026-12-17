import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Una forma de abrir un juego: cada launcher donde lo tienes. */
data class LaunchOpt(val source: GameSource, val exePath: String?, val installDir: String?, val steamAppId: Int?, val args: String) {
    val key: String get() = "${source.name}|${steamAppId ?: ""}|${exePath ?: ""}"
}

fun Game.ownOpt() = LaunchOpt(source, exePath, installDir, steamAppId, launchArgs)

/** Opciones de lanzamiento extra de los juegos fusionados (se guardan aparte de la base de datos). */
object LaunchAlts {
    private val file by lazy { File(AppPaths.dataDir, "launch_alts.json") }

    private fun load(): Map<String, List<LaunchOpt>> = runCatching {
        val j = JSONObject(file.readText())
        j.keys().asSequence().associateWith { id ->
            val a = j.getJSONArray(id)
            List(a.length()) {
                val o = a.getJSONObject(it)
                LaunchOpt(runCatching { GameSource.valueOf(o.getString("source")) }.getOrDefault(GameSource.manual),
                    o.optString("exe").ifEmpty { null }, o.optString("dir").ifEmpty { null },
                    o.optInt("steam").takeIf { s -> s > 0 }, o.optString("args"))
            }
        }
    }.getOrDefault(emptyMap())

    var map by mutableStateOf(load())
        private set

    fun of(id: String): List<LaunchOpt> = map[id].orEmpty()

    fun set(id: String, list: List<LaunchOpt>) {
        map = if (list.isEmpty()) map - id else map + (id to list)
        runCatching {
            file.parentFile.mkdirs()
            val j = JSONObject()
            map.forEach { (k, v) ->
                j.put(k, JSONArray(v.map { o ->
                    JSONObject().put("source", o.source.name).put("exe", o.exePath ?: "").put("dir", o.installDir ?: "")
                        .put("steam", o.steamAppId ?: 0).put("args", o.args)
                }))
            }
            file.writeText(j.toString())
        }
    }
}

/** Launcher que se usa siempre para un juego (si no hay, se pregunta cada vez). */
object LaunchPrefs {
    private var tick by mutableStateOf(0)
    fun get(id: String): String? { tick; return Prefs.str("launch_pref_$id").ifEmpty { null } }
    fun set(id: String, key: String?) { Prefs.put("launch_pref_$id", key ?: ""); tick++ }
}

/** Todas las formas de abrir el juego (la suya y las de los launchers fusionados). */
fun launchOptions(g: Game): List<LaunchOpt> = (listOf(g.ownOpt()) + LaunchAlts.of(g.id)).distinctBy { it.key }

@Composable
fun LaunchChooserDialog(lib: Library, id: String) {
    val g = lib.byId(id) ?: run { lib.launchChoice = null; return }
    val cs = MaterialTheme.colorScheme
    var askAlways by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = { lib.launchChoice = null }, shape = RoundedCornerShape(32.dp),
        modifier = Modifier.widthIn(min = 420.dp),
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        title = { Text("¿Dónde quieres jugar?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${g.name} está en varios launchers. Puedes cambiar esto luego en el editor del juego (pestaña Usuario).",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                // Selección horizontal con logos grandes.
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    launchOptions(g).forEach { o -> LauncherCard(o) { if (!askAlways) LaunchPrefs.set(id, o.key); lib.launchWith(id, o) } }
                }
            }
        },
        confirmButton = {
            Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { askAlways = !askAlways }.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(askAlways, { askAlways = it })
                Text("Preguntar siempre", style = MaterialTheme.typography.bodyMedium)
            }
        },
        dismissButton = { TextButton(onClick = { lib.launchChoice = null }) { Text("Cancelar") } },
    )
}

@Composable
private fun LauncherCard(o: LaunchOpt, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by src.collectIsHoveredAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (hovered) 1.05f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 450f))
    val brand = when (o.source) { GameSource.steam -> "steam"; GameSource.epic -> "epicgames"; GameSource.gog -> "gogdotcom"; else -> null }
    Column(
        Modifier.width(132.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(24.dp)).background(if (hovered) cs.secondaryContainer else cs.surfaceContainerHighest)
            .hoverable(src).clickable(interactionSource = src, indication = androidx.compose.material3.ripple(), onClick = onClick)
            .padding(vertical = 20.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val tint = if (hovered) cs.onSecondaryContainer else cs.primary
        if (brand != null) Icon(androidx.compose.ui.res.painterResource("icons/$brand.svg"), null, Modifier.size(64.dp), tint = tint)
        else Icon(if (o.source == GameSource.msstore) Icons.Rounded.Store else Icons.Rounded.Folder, null, Modifier.size(64.dp), tint = tint)
        Text(o.source.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (hovered) cs.onSecondaryContainer else cs.onSurface)
    }
}
