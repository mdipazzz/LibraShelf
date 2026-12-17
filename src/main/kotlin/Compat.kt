import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.json.JSONObject

/** Ajustes de compatibilidad por juego (se guardan en las preferencias, clave `compat_<id>`). */
class CompatCfg(val admin: Boolean = false, val mode: String = "", val flags: Set<String> = emptySet(), val runner: String = "") {
    val isDefault get() = !admin && mode.isBlank() && flags.isEmpty() && runner.isBlank()
}

object Compat {
    val MODES = listOf("" to "Sin cambios", "WINXPSP3" to "Windows XP (SP3)", "WIN7RTM" to "Windows 7", "WIN8RTM" to "Windows 8", "WIN10RTM" to "Windows 10")
    val FLAGS = listOf(
        "256COLOR" to "Color reducido (256)", "640X480" to "Resolución 640×480",
        "DISABLEDXMAXIMIZEDWINDOWEDMODE" to "Desactivar optimizaciones de pantalla completa", "HIGHDPIAWARE" to "Escalado de DPI por la aplicación",
    )
    private val isWin get() = System.getProperty("os.name").lowercase().contains("win")

    fun get(id: String): CompatCfg = runCatching {
        val o = JSONObject(Prefs.str("compat_$id").ifBlank { "{}" })
        val f = o.optJSONArray("flags")
        CompatCfg(o.optBoolean("admin"), o.optString("mode"), (0 until (f?.length() ?: 0)).map { f!!.getString(it) }.toSet(), o.optString("runner"))
    }.getOrDefault(CompatCfg())

    fun set(id: String, c: CompatCfg) {
        if (c.isDefault) Prefs.remove("compat_$id")
        else Prefs.put("compat_$id", JSONObject().put("admin", c.admin).put("mode", c.mode).put("flags", org.json.JSONArray(c.flags.toList())).put("runner", c.runner).toString())
    }

    fun env(id: String): Map<String, String> {
        val c = get(id)
        val layers = listOfNotNull(c.mode.takeIf { it.isNotBlank() }) + c.flags
        return if (isWin && layers.isNotEmpty()) mapOf("__COMPAT_LAYER" to layers.joinToString(" ")) else emptyMap()
    }

    /** Envuelve la línea de comandos: «ejecutar como administrador» en Windows (con -Wait para poder vigilarlo) o un ejecutor (wine, umu-run…) en otros sistemas. */
    fun wrap(id: String, cmd: List<String>, workDir: String?): List<String> {
        val c = get(id)
        if (isWin) {
            if (!c.admin) return cmd
            fun q(s: String) = "'" + s.replace("'", "''") + "'"
            val args = cmd.drop(1)
            val ps = "Start-Process -FilePath ${q(cmd.first())}" +
                (if (args.isNotEmpty()) " -ArgumentList ${q(args.joinToString(" "))}" else "") +
                (if (workDir != null) " -WorkingDirectory ${q(workDir)}" else "") + " -Verb RunAs -Wait"
            return listOf("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", ps)
        }
        return if (c.runner.isNotBlank()) c.runner.trim().split(Regex("\\s+")) + cmd else cmd
    }
}

@Composable
fun CompatDialog(game: Game, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val init = remember(game.id) { Compat.get(game.id) }
    var admin by remember { mutableStateOf(init.admin) }
    var mode by remember { mutableStateOf(init.mode) }
    var flags by remember { mutableStateOf(init.flags) }
    var runner by remember { mutableStateOf(init.runner) }
    var modeMenu by remember { mutableStateOf(false) }
    val isWin = System.getProperty("os.name").lowercase().contains("win")
    fun save() = Compat.set(game.id, CompatCfg(admin, mode, flags, runner.trim()))
    Dialog(onDismissRequest = { save(); onClose() }) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, null, tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Compatibilidad · ${game.name}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = { save(); onClose() }) { Icon(Icons.Rounded.Check, "Guardar y cerrar") }
                }
                if (isWin) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Ejecutar como administrador", style = MaterialTheme.typography.bodyLarge)
                            Text("Windows pedirá confirmación (UAC) al jugar.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        Switch(admin, { admin = it })
                    }
                    Box {
                        OutlinedButton(onClick = { modeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Modo de compatibilidad: " + (Compat.MODES.firstOrNull { it.first == mode }?.second ?: "Sin cambios"), modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ExpandMore, null)
                        }
                        SelectMenu(modeMenu, { modeMenu = false }, Compat.MODES, mode, { mode = it })
                    }
                    Compat.FLAGS.forEach { (k, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(k in flags, { on -> flags = if (on) flags + k else flags - k })
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    Text("Ejecutor (por ejemplo: wine, umu-run, proton run). Se antepone al ejecutable del juego.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    OutlinedTextField(runner, { runner = it }, singleLine = true, label = { Text("Comando") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                }
            }
        }
    }
}
