@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.VideogameAsset
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Un emulador configurado. En [args], `{rom}` es la ruta del juego y `{core}` el core (RetroArch). */
data class Emulator(val id: String, val name: String, val exe: String, val args: String, val exts: String)

/** [exes] = nombres posibles del ejecutable (para detectarlo solo); [key] = palabra que suele llevar su carpeta. */
class EmuPreset(val name: String, val args: String, val exts: String, val exes: String = "", val key: String = "")

val EMU_PRESETS = listOf(
    EmuPreset("Genérico", "\"{rom}\"", ""),
    EmuPreset("RetroArch", "-L \"{core}\" \"{rom}\"", "zip,7z,nes,fds,sfc,smc,gb,gbc,gba,md,gen,smd,sms,gg,n64,z64,v64,nds,iso,cue,chd,bin,pce", "retroarch.exe", "retroarch"),
    EmuPreset("Dolphin (GameCube / Wii)", "-b -e \"{rom}\"", "iso,gcm,rvz,wbfs,gcz,wad,ciso", "dolphin.exe", "dolphin"),
    EmuPreset("PCSX2 (PS2)", "-batch -- \"{rom}\"", "iso,chd,cso,bin,gz", "pcsx2-qt.exe,pcsx2.exe,pcsx2x64.exe", "pcsx2"),
    EmuPreset("DuckStation (PS1)", "-batch -- \"{rom}\"", "chd,cue,bin,iso,pbp,m3u", "duckstation-qt-x64-releaseltcg.exe,duckstation-qt.exe,duckstation-nogui-x64-releaseltcg.exe", "duckstation"),
    EmuPreset("PPSSPP (PSP)", "\"{rom}\"", "iso,cso,pbp", "ppssppwindows64.exe,ppssppwindows.exe", "ppsspp"),
    EmuPreset("RPCS3 (PS3)", "\"{rom}\"", "iso,pkg", "rpcs3.exe", "rpcs3"),
    EmuPreset("Ryujinx (Switch)", "\"{rom}\"", "nsp,xci,nca,nro", "ryujinx.exe", "ryujinx"),
    EmuPreset("Cemu (Wii U)", "-g \"{rom}\" -f", "wua,wud,wux,rpx", "cemu.exe", "cemu"),
    EmuPreset("mGBA (Game Boy)", "-f \"{rom}\"", "gba,gbc,gb,zip", "mgba.exe,mgba-qt.exe", "mgba"),
    EmuPreset("melonDS (DS)", "\"{rom}\"", "nds,dsi", "melonds.exe", "melonds"),
)

object Emulators {
    private fun load(): List<Emulator> = runCatching {
        val a = JSONArray(Prefs.str("emulators_json", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Emulator(o.getString("id"), o.getString("name"), o.getString("exe"), o.optString("args", "\"{rom}\""), o.optString("exts", ""))
        }
    }.getOrDefault(emptyList())

    var list by mutableStateOf(load())
        private set

    private fun persist() {
        Prefs.put("emulators_json", JSONArray(list.map {
            JSONObject().put("id", it.id).put("name", it.name).put("exe", it.exe).put("args", it.args).put("exts", it.exts)
        }).toString())
    }

    fun save(e: Emulator) { list = if (list.any { it.id == e.id }) list.map { if (it.id == e.id) e else it } else list + e; persist() }
    fun remove(id: String) { list = list.filter { it.id != id }; persist() }
}


/** Busca el ejecutable de un emulador en el equipo: primero si ya está abierto y luego en las carpetas habituales. */
object EmuDetect {
    private val skip = setOf("windows", "\$recycle.bin", "system volume information", "node_modules", ".git", "winsxs", "programdata", "microsoft")

    fun find(p: EmuPreset): String? {
        val names = p.exes.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (names.isEmpty()) return null
        // 1) Si el emulador está abierto ahora mismo, se conoce su ruta exacta.
        val running: String? = try {
            var hit: String? = null
            ProcessHandle.allProcesses().use { stream ->
                for (ph in stream) {
                    val cmd: String? = ph.info().command().orElse(null)
                    if (cmd != null && File(cmd).name.lowercase() in names) { hit = cmd; break }
                }
            }
            hit
        } catch (e: Exception) { null }
        if (running != null) return running
        // 2) Carpetas habituales y, después, todos los discos (C:, D:, F:…) en paralelo.
        val env = System.getenv()
        val home = System.getProperty("user.home")
        val deep = listOfNotNull(
            env["ProgramFiles"], env["ProgramFiles(x86)"], env["LOCALAPPDATA"]?.let { "$it\\Programs" }, env["LOCALAPPDATA"], env["APPDATA"],
            "$home\\scoop\\apps", "$home\\Downloads", "$home\\Desktop", "$home\\Documents", "$home\\Games", "$home\\Emulators",
        )
        val deadline = System.nanoTime() + 20_000_000_000L
        val found = java.util.concurrent.ConcurrentLinkedQueue<File>()
        fun scan(root: String, depth: Int, skipAppData: Boolean) {
            val dir = File(root)
            if (!dir.isDirectory) return
            dir.walkTopDown().maxDepth(depth).onEnter { d ->
                val n = d.name.lowercase()
                System.nanoTime() < deadline && found.isEmpty() && n !in skip && !(skipAppData && n == "appdata") && !n.startsWith(".")
            }.filter { it.isFile && it.name.lowercase() in names }.forEach { found.add(it) }
        }
        for (r in deep.distinct()) { scan(r, 4, false); if (found.isNotEmpty()) break }
        if (found.isEmpty()) {
            // Cada disco en su propio hilo. Las carpetas típicas de emuladores se miran primero.
            val extra = listOf("Games", "Juegos", "Emulators", "Emuladores", "Emulation", "Emulacion", "Programas", "Apps", "Software")
            val threads = File.listRoots().map { r ->
                kotlin.concurrent.thread(isDaemon = true) {
                    for (e in extra) { if (found.isNotEmpty()) return@thread; scan(File(r, e).absolutePath, 4, true) }
                    if (found.isEmpty()) scan(r.absolutePath, 5, true)
                }
            }
            threads.forEach { it.join(22_000) }
        }
        val list = found.toList()
        // Si hay varios, se prefiere el que lleva el nombre del emulador en la ruta.
        return (list.firstOrNull { p.key.isNotEmpty() && p.key in it.absolutePath.lowercase() } ?: list.firstOrNull())?.absolutePath
    }

    /** Qué plantilla corresponde a un ejecutable ya elegido (por su nombre). */
    fun presetFor(exe: String): EmuPreset? {
        val n = File(exe).name.lowercase()
        return EMU_PRESETS.firstOrNull { p -> p.exes.split(',').any { it.trim() == n } }
    }
}

/** «Super Mario (USA) [!]» → «Super Mario». */
fun cleanRomName(raw: String): String {
    val s = raw.replace('_', ' ').replace(Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]"), "").replace(Regex("\\s+"), " ").trim()
    return s.ifBlank { raw }
}

/** Vínculo juego ⇄ emulador (como los perfiles de Playnite): la ROM y el core se guardan aparte y el comando se arma al lanzar. */
data class EmuLink(val emuId: String, val rom: String, val core: String)

object EmuLaunch {
    fun save(gameId: String, l: EmuLink) =
        Prefs.put("emu_link_$gameId", JSONObject().put("emu", l.emuId).put("rom", l.rom).put("core", l.core).toString())

    fun link(gameId: String): EmuLink? = runCatching {
        val raw = Prefs.str("emu_link_$gameId"); if (raw.isBlank()) return null
        val o = JSONObject(raw); EmuLink(o.getString("emu"), o.getString("rom"), o.optString("core", ""))
    }.getOrNull()

    /** Variables de Playnite: {ImagePath} {ImageName} {ImageNameNoExt} {ImageDir} {EmulatorDir} {Name}; y las antiguas {rom} {core}. */
    fun expand(emu: Emulator, rom: String, core: String, name: String): String {
        val f = File(rom)
        return emu.args
            .replace("{ImagePath}", rom).replace("{ImageNameNoExt}", f.nameWithoutExtension).replace("{ImageName}", f.name)
            .replace("{ImageDir}", f.parent ?: "").replace("{EmulatorDir}", File(emu.exe).parent ?: "").replace("{Name}", name)
            .replace("{rom}", rom).replace("{core}", core)
    }

    /** Vínculo del juego; si es un juego emulado anterior al vínculo, se reconstruye y se guarda. */
    fun linkOf(g: Game): EmuLink? = link(g.id) ?: backfill(g)

    /** Juegos emulados anteriores al vínculo: se reconstruye emulador, ROM y core desde sus argumentos guardados. */
    fun backfill(g: Game): EmuLink? {
        val ex = g.exePath?.takeIf { it.isNotBlank() } ?: return null
        val emu = Emulators.list.firstOrNull { File(it.exe).path.equals(File(ex).path, true) } ?: return null
        if (g.launchArgs.isBlank()) return null
        val quoted = Regex("\"([^\"]+)\"").findAll(g.launchArgs).map { it.groupValues[1] }.toList()
        val rom = quoted.lastOrNull() ?: return null
        val core = Regex("-L\\s+\"([^\"]+)\"").find(g.launchArgs)?.groupValues?.get(1) ?: ""
        return EmuLink(emu.id, rom, core).also { save(g.id, it) }
    }

    /** Mensaje si el core elegido no sirve para la ROM (p. ej. no hay ningún core de SNES instalado). */
    fun problem(g: Game): String? {
        val l = link(g.id) ?: return null
        val emu = Emulators.list.firstOrNull { it.id == l.emuId } ?: return null
        if ("{core}" !in emu.args) return null
        val rom = File(l.rom)
        if (l.core.isNotBlank() && File(l.core).exists() && EmuCores.valid(l.core, rom)) return null
        return "No tienes un core de RetroArch para ROMs .${rom.extension.lowercase()}.\n" +
            "Ábrelo → Cargar núcleo → Descargar un núcleo (SNES: Snes9x o bsnes) y vuelve a pulsar Jugar."
    }

    /** Ejecutable y argumentos actuales del emulador para este juego, o null si no es un juego emulado. */
    fun resolve(g: Game): Pair<String, String>? {
        var l = link(g.id) ?: backfill(g) ?: return null
        val emu = Emulators.list.firstOrNull { it.id == l.emuId } ?: return null
        // Si el core guardado no corresponde al sistema de la ROM (o ya no existe), se corrige solo.
        if ("{core}" in emu.args) {
            val rom = File(l.rom)
            if (l.core.isBlank() || !File(l.core).exists() || !EmuCores.valid(l.core, rom)) {
                EmuCores.pick(emu, rom)?.let { l = l.copy(core = it); save(g.id, l) }
            }
        }
        return emu.exe to expand(emu, l.rom, l.core, g.name)
    }
}

/** Elige solo el core de RetroArch que corresponde a la extensión de la ROM (el core es del sistema, no del juego). */
object EmuCores {
    private val byExt: Map<String, List<String>> = mapOf(
        "sfc,smc,swc,fig" to listOf("snes9x", "bsnes", "bsnes_hd_beta", "mesen-s", "snes9x2010"),
        "nes,fds,unf,unif" to listOf("mesen", "nestopia", "fceumm", "quicknes"),
        "gb,gbc" to listOf("gambatte", "sameboy", "mgba", "gearboy"),
        "gba" to listOf("mgba", "vba_next", "vbam", "gpsp"),
        "md,gen,smd,sms,gg,32x" to listOf("genesis_plus_gx", "picodrive", "blastem"),
        "n64,z64,v64" to listOf("mupen64plus_next", "parallel_n64"),
        "nds,dsi" to listOf("melonds", "desmume", "melondsds"),
        "pce,sgx" to listOf("mednafen_pce_fast", "mednafen_pce", "mednafen_supergrafx"),
        "cue,chd,pbp,m3u,iso,bin" to listOf("swanstation", "beetle_psx_hw", "pcsx_rearmed", "mednafen_psx_hw", "duckstation"),
    )

    fun cores(emu: Emulator): List<File> =
        File(File(emu.exe).parentFile, "cores").listFiles { f -> f.extension.equals("dll", true) }?.sortedBy { it.name } ?: emptyList()

    /** Extensiones que declara el propio core en retroarch\info\<core>.info (así lo sabe RetroArch). */
    private fun infoExts(core: File): Set<String>? {
        val info = File(File(core.parentFile?.parentFile, "info"), core.name.removeSuffix(".dll").removeSuffix(".DLL") + ".info")
        if (!info.isFile) return null
        val line = runCatching { info.readLines().firstOrNull { it.trim().startsWith("supported_extensions") } }.getOrNull() ?: return null
        return line.substringAfter('=').trim().trim('"').split('|').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    }

    private fun shortName(core: File) = core.name.lowercase().removeSuffix(".dll").removeSuffix("_libretro")

    /** ¿Este core sirve para la extensión de la ROM? */
    fun valid(core: String, rom: File): Boolean {
        val ext = rom.extension.lowercase()
        val f = File(core)
        infoExts(f)?.let { return ext in it }
        val names = byExt.entries.firstOrNull { ext in it.key.split(',') }?.value ?: return true
        return shortName(f) in names
    }

    /** Como Playnite/RetroArch: el core que declara soportar la extensión; entre varios, el preferido de la lista. */
    fun pick(emu: Emulator, rom: File): String? {
        val ext = rom.extension.lowercase()
        val all = cores(emu)
        val pref = byExt.entries.firstOrNull { ext in it.key.split(',') }?.value ?: emptyList()
        val fit = all.filter { c -> infoExts(c)?.let { ext in it } ?: (shortName(c) in pref) }
        if (fit.isEmpty()) return null
        return (pref.firstNotNullOfOrNull { n -> fit.firstOrNull { shortName(it) == n } } ?: fit.first()).absolutePath
    }
}

/** Crea un juego por cada ROM nueva (mismo emulador y mismos argumentos = ya existe). */
fun Library.addRoms(emu: Emulator, roms: List<File>, core: String): List<Game> {
    val added = mutableListOf<Game>()
    for (f in roms) {
        val c = if ("{core}" in emu.args && core.isBlank()) (EmuCores.pick(emu, f) ?: continue) else core
        val args = EmuLaunch.expand(emu, f.absolutePath, c, f.nameWithoutExtension)
        if (games.any { it.exePath == emu.exe && it.launchArgs == args }) continue
        val g = Game(
            id = UUID.randomUUID().toString(), name = cleanRomName(f.nameWithoutExtension), source = GameSource.manual,
            exePath = emu.exe, launchArgs = args, category = "Emulados", tags = listOf("Emulado", emu.name),
        )
        add(g); added += g
        EmuLaunch.save(g.id, EmuLink(emu.id, f.absolutePath, c))
    }
    return added
}

/** Busca portada, hero, logo e icono del juego en SteamGridDB por su nombre. */
suspend fun Library.fetchArtworkFor(g: Game) {
    for (k in ArtKind.entries.filter { it in SgdbPrefs.kinds }) {
        val cur = byId(g.id) ?: return
        val imgs = Sgdb.images(cur, k)
        if (imgs.isFailure) return
        val best = imgs.getOrNull()?.firstOrNull() ?: continue
        applyArtwork(cur, k, best, auto = true)
        delay(250)
    }
}

@Composable
fun EmulatedGamesDialog(lib: Library, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val emus = Emulators.list
    var selId by remember { mutableStateOf(emus.firstOrNull()?.id) }
    val emu = emus.firstOrNull { it.id == selId } ?: emus.firstOrNull()
    var core by remember { mutableStateOf("") }
    var art by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Emulator?>(null) }

    fun addFiles(files: List<File>) {
        if (emu == null) { msg = "Primero añade o elige un emulador."; return }
        val noCore = if ("{core}" in emu.args && core.isBlank()) files.count { EmuCores.pick(emu, it) == null } else 0
        val added = lib.addRoms(emu, files, core)
        msg = if (added.isEmpty()) (if (noCore > 0) "No sé qué core usar para esas ROMs: elige uno abajo." else "No había juegos nuevos.")
              else "Se añadieron ${added.size} juegos." + if (noCore > 0) " $noCore sin core: elige uno y vuelve a añadirlas." else ""
        if (art && added.isNotEmpty()) {
            busy = true
            scope.launch { added.forEach { lib.fetchArtworkFor(it) }; busy = false; msg = (msg ?: "") + " Portadas listas." }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(32.dp),
        title = { Text("Añadir juegos emulados") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Emulador", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    emus.forEach { e -> FilterChip(selected = e.id == emu?.id, onClick = { selId = e.id; core = "" }, label = { Text(e.name) }) }
                    AssistChip(onClick = { editing = Emulator(UUID.randomUUID().toString(), "", "", "\"{rom}\"", "") }, label = { Text("＋ Añadir emulador") })
                }
                if (emu != null && "{core}" in emu.args) {
                    val cores = remember(emu.id) {
                        File(File(emu.exe).parentFile, "cores").listFiles { f -> f.extension.equals("dll", true) }?.sortedBy { it.name } ?: emptyList()
                    }
                    Text("Core de RetroArch", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                    Text(if (core.isBlank()) "Automático: se elige el core según la extensión de cada ROM (SNES, GBA, PS1…). Solo elige uno si falla." else File(core).name,
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    if (cores.isNotEmpty()) Column(Modifier.heightIn(max = 130.dp).verticalScroll(rememberScrollState())) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            cores.forEach { c ->
                                FilterChip(selected = core == c.absolutePath, onClick = { core = c.absolutePath },
                                    label = { Text(c.name.removeSuffix("_libretro.dll").removeSuffix(".dll")) })
                            }
                        }
                    }
                    TextButton(onClick = { pickFile("Core de RetroArch (.dll)", listOf("dll"))?.let { core = it } }) { Text("Elegir otro core…") }
                }
                Text("Juegos", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val exts = emu?.exts?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() } ?: emptyList()
                    FilledTonalButton(enabled = emu != null && !busy, onClick = {
                        addFiles(pickFiles("Elige las ROMs", exts).map { File(it) })
                    }) { Icon(Icons.Rounded.VideogameAsset, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Elegir ROMs…") }
                    FilledTonalButton(enabled = emu != null && !busy, onClick = {
                        val dir = pickFolder("Carpeta con ROMs") ?: return@FilledTonalButton
                        busy = true; msg = "Buscando ROMs…"
                        scope.launch {
                            val files = withContext(Dispatchers.IO) {
                                File(dir).walkTopDown().maxDepth(6).filter { it.isFile && (exts.isEmpty() || it.extension.lowercase() in exts) }.toList()
                            }
                            busy = false
                            if (files.isEmpty()) msg = "No se encontraron ROMs con las extensiones de este emulador." else addFiles(files)
                        }
                    }) { Icon(Icons.Rounded.FolderOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Escanear carpeta…") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(art, { art = it }); Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Buscar portadas en SteamGridDB", style = MaterialTheme.typography.bodyMedium)
                        Text("Usa el nombre del juego; necesita tu clave en Ajustes → SteamGridDB", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                msg?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.primary) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
    editing?.let { e -> EmulatorEditDialog(e, onDismiss = { editing = null }, onSave = { Emulators.save(it); selId = it.id; editing = null }) }
}

@Composable
fun EmulatorEditDialog(initial: Emulator, onDismiss: () -> Unit, onSave: (Emulator) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var name by remember { mutableStateOf(initial.name) }
    var exe by remember { mutableStateOf(initial.exe) }
    var args by remember { mutableStateOf(initial.args) }
    var exts by remember { mutableStateOf(initial.exts) }
    var detectMsg by remember { mutableStateOf<String?>(null) }
    var detecting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    /** Busca el .exe solo (si la plantilla lo permite) y lo rellena. */
    fun detect(p: EmuPreset?) {
        if (p == null || p.exes.isEmpty()) { detectMsg = "Elige primero una plantilla para poder detectarlo."; return }
        detecting = true; detectMsg = "Buscando ${p.name.substringBefore(" (")}…"
        scope.launch {
            val f = withContext(Dispatchers.IO) { EmuDetect.find(p) }
            detecting = false
            if (f != null) { exe = f; detectMsg = "Detectado: $f" } else detectMsg = "No se encontró. Elige el .exe con el botón de carpeta."
        }
    }
    fun matchPreset(): EmuPreset? = EMU_PRESETS.firstOrNull { it.key.isNotEmpty() && it.key in name.lowercase() } ?: EmuDetect.presetFor(exe)
    AlertDialog(
        onDismissRequest = onDismiss, shape = RoundedCornerShape(32.dp),
        title = { Text(if (initial.name.isBlank()) "Añadir emulador" else "Editar emulador") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Plantilla", style = MaterialTheme.typography.titleSmall, color = cs.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EMU_PRESETS.forEach { p ->
                        FilterChip(selected = false, onClick = {
                            if (name.isBlank()) name = p.name.substringBefore(" ("); args = p.args; exts = p.exts
                            if (exe.isBlank()) detect(p)
                        }, label = { Text(p.name) })
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(exe, { exe = it }, label = { Text("Ejecutable del emulador (.exe)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { IconButton(onClick = {
                        pickFile("Ejecutable del emulador", listOf("exe", "bat", "lnk"))?.let { path ->
                            exe = path
                            // Si reconocemos el emulador por el nombre del archivo, se rellena todo lo demás.
                            EmuDetect.presetFor(path)?.let { p ->
                                if (name.isBlank()) name = p.name.substringBefore(" ("); if (args == "\"{rom}\"" || args.isBlank()) args = p.args; if (exts.isBlank()) exts = p.exts
                            }
                        }
                    }) { Icon(Icons.Rounded.Folder, "Buscar") } })
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(enabled = !detecting, onClick = { detect(matchPreset()) }) { Text("Detectar automáticamente") }
                    if (detecting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
                detectMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.primary) }
                OutlinedTextField(args, { args = it }, label = { Text("Argumentos") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("{rom} = ruta del juego · {core} = core de RetroArch") })
                OutlinedTextField(exts, { exts = it }, label = { Text("Extensiones de ROM (separadas por coma)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Se usan al escanear carpetas. Vacío = todos los archivos") })
            }
        },
        confirmButton = {
            Button(enabled = name.isNotBlank() && exe.isNotBlank() && "{rom}" in args,
                onClick = { onSave(initial.copy(name = name.trim(), exe = exe.trim(), args = args.trim(), exts = exts.trim())) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun EmulationSection(lib: Library) {
    var editing by remember { mutableStateOf<Emulator?>(null) }
    SettingsLabel("Emuladores")
    Emulators.list.forEach { e ->
        SettingsTile(e.name, e.exe, trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { editing = e }) { Text("Editar") }
                IconButton(onClick = { Emulators.remove(e.id) }) { Icon(Icons.Rounded.Close, "Quitar emulador") }
            }
        })
    }
    SettingsTile(
        "Añadir emulador", if (Emulators.list.isEmpty()) "Elige una plantilla (RetroArch, Dolphin, PCSX2…) o configura uno genérico" else null,
        trailing = { Button(onClick = { editing = Emulator(UUID.randomUUID().toString(), "", "", "\"{rom}\"", "") }) { Text("Añadir") } },
    )
    SettingsLabel("Juegos")
    SettingsTile(
        "Añadir juegos emulados", "Elige emulador y ROMs, o escanea una carpeta. Se buscan portadas en SteamGridDB",
        trailing = { Button(onClick = { lib.addingEmu = true }) { Text("Añadir juegos") } },
    )
    editing?.let { e -> EmulatorEditDialog(e, onDismiss = { editing = null }, onSave = { Emulators.save(it); editing = null }) }
}
