import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Juego instalado detectado en otro launcher. */
data class DetectedGame(
    val id: String, val name: String, val exePath: String?, val installDir: String?, val args: String = "",
)

/** Detección local de Epic Games Store, GOG Galaxy y Microsoft Store / Xbox (sin cuentas ni APIs). */
object OtherLaunchers {
    /** Epic: un `.item` (JSON) por juego instalado en ProgramData. */
    suspend fun epic(): List<DetectedGame> = withContext(Dispatchers.IO) {
        val dir = File("C:\\ProgramData\\Epic\\EpicGamesLauncher\\Data\\Manifests")
        val out = mutableListOf<DetectedGame>()
        dir.listFiles { f -> f.isFile && f.name.lowercase().endsWith(".item") }?.forEach { f ->
            runCatching {
                val m = JSONObject(f.readText())
                val name = m.optString("DisplayName").ifEmpty { return@runCatching }
                val app = m.optString("AppName").ifEmpty { return@runCatching }
                val loc = m.optString("InstallLocation").ifEmpty { return@runCatching }
                if (m.optBoolean("bIsIncompleteInstall")) return@runCatching
                val exe = m.optString("LaunchExecutable")
                out += DetectedGame("epic-$app", name, if (exe.isEmpty()) null else "$loc\\$exe", loc, m.optString("LaunchCommand"))
            }
        }
        out
    }

    private fun run(vararg cmd: String): String = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        p.waitFor(); text
    }.getOrDefault("")

    /** Microsoft Store / Xbox: paquetes con `MicrosoftGame.config`. Se lanzan con shell:AppsFolder\familia!id. */
    suspend fun msStore(): List<DetectedGame> = withContext(Dispatchers.IO) {
        val script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; " +
            "Get-AppxPackage | Where-Object { -not \$_.IsFramework -and \$_.InstallLocation -and (Test-Path (Join-Path \$_.InstallLocation 'MicrosoftGame.config')) } | ForEach-Object { " +
            "\$m = Get-AppxPackageManifest \$_; \$app = @(\$m.Package.Applications.Application)[0]; " +
            "[pscustomobject]@{ Name=\$_.Name; Family=\$_.PackageFamilyName; Loc=\$_.InstallLocation; AppId=\$app.Id } } | ConvertTo-Json -Compress"
        val text = run("powershell", "-NoProfile", "-NonInteractive", "-Command", script).trim()
        if (text.isEmpty()) return@withContext emptyList()
        val arr = runCatching { if (text.startsWith("[")) JSONArray(text) else JSONArray().put(JSONObject(text)) }.getOrNull()
            ?: return@withContext emptyList()
        val out = mutableListOf<DetectedGame>()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val family = m.optString("Family").ifEmpty { continue }
            val appId = m.optString("AppId").ifEmpty { continue }
            val loc = m.optString("Loc").ifEmpty { continue }
            var name = m.optString("Name", family).substringAfterLast('.')
            runCatching {
                val cfg = File(loc, "MicrosoftGame.config").readText()
                Regex("DefaultDisplayName=\"([^\"]+)\"").find(cfg)?.groupValues?.get(1)?.takeIf { !it.startsWith("ms-resource") }?.let { name = it }
            }
            out += DetectedGame("msstore-$family", name, "shell:AppsFolder\\$family!$appId", loc)
        }
        out
    }

    /** GOG Galaxy: claves del registro de Windows con cada juego instalado. */
    suspend fun gog(): List<DetectedGame> = withContext(Dispatchers.IO) {
        val text = run("reg", "query", "HKLM\\SOFTWARE\\WOW6432Node\\GOG.com\\Games", "/s")
        val out = mutableListOf<DetectedGame>()
        for (b in text.split(Regex("\r?\n(?=HKEY_)"))) {
            fun v(key: String) = Regex("\\s$key\\s+REG_SZ\\s+(.+)").find(b)?.groupValues?.get(1)?.trim()
            val id = v("gameID") ?: continue
            val name = v("gameName") ?: continue
            out += DetectedGame("gog-$id", name, v("exe"), v("path"), v("launchParam") ?: "")
        }
        out
    }
}

/** Detecta los juegos instalados de un launcher y añade los nuevos (sin duplicar). */
suspend fun Library.importLauncher(source: GameSource): String {
    val detected = when (source) {
        GameSource.epic -> OtherLaunchers.epic()
        GameSource.gog -> OtherLaunchers.gog()
        GameSource.msstore -> OtherLaunchers.msStore()
        else -> emptyList()
    }
    if (detected.isEmpty()) return "No se encontraron juegos de ${source.label} en este equipo."
    var added = 0; var attached = 0
    for (d in detected) {
        if (games.any { it.id == d.id }) continue
        when (addOrAttach(Game(id = d.id, name = d.name, source = source, exePath = d.exePath, launchArgs = d.args, installDir = d.installDir))) {
            1 -> added++; 2 -> attached++
        }
    }
    return "$added juegos nuevos de ${source.label} (${detected.size} detectados)." +
        if (attached > 0) " $attached se unieron a juegos que ya tenías en otro launcher." else ""
}
