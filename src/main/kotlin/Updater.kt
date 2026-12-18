import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Actualizador: mira la última "release" pública de un repositorio de GitHub (owner/repo), compara versiones,
 * descarga el instalador (.exe o .msi) y lo ejecuta cerrando la app. Los datos del usuario no se tocan.
 *
 * Para publicar una versión: sube `packageVersion` en build.gradle.kts y `Updater.CURRENT`, construye el instalador y
 * crea en GitHub una release con etiqueta v1.0.1 adjuntando el .exe (o .msi).
 */
object Updater {
    /** Viene de BuildInfo.kt (lo actualiza nightly.ps1; coincide con packageVersion). */
    const val CURRENT = BuildInfo.VERSION

    class Release(val version: String, val notes: String, val name: String, val url: String, val size: Long)

    /** Repositorio oficial: las versiones se buscan siempre aquí, sin configurar nada. */
    const val REPO = "mdipazzz/LibraShelf"
    var status by mutableStateOf("")
    var available by mutableStateOf<Release?>(null)
    var progress by mutableStateOf<Float?>(null)
    var dialogOpen by mutableStateOf(false)
    var dismissed by mutableStateOf(false)
    var checking by mutableStateOf(false)
    var lastCheck by mutableStateOf(Prefs.str("update_last", ""))
    var nightly by mutableStateOf(Prefs.bool("update_nightly", false))

    private val client: HttpClient by lazy { HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build() }

    /** Compara versiones tipo 3.6.7 y 3.6.8-nightly.12. A igual número, la estable gana a la nightly. */
    /** Ruta del LibraShelf.exe en ejecución si la app está instalada (no al lanzarla con Gradle); null en otro caso. */
    fun installedExe(): String? = runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
        ?.takeIf { it.endsWith("LibraShelf.exe", true) }

    fun isNewer(a: String, b: String): Boolean {
        fun core(v: String) = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').split('.').mapNotNull { it.toIntOrNull() }
        fun pre(v: String): Int = v.trim().substringAfter('-', "").let { if (it.isEmpty()) Int.MAX_VALUE else Regex("\\d+").findAll(it).lastOrNull()?.value?.toIntOrNull() ?: 0 }
        val x = core(a); val y = core(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return pre(a) > pre(b)
    }

    suspend fun check(manual: Boolean) = withContext(Dispatchers.IO) {
        val r = REPO
        checking = true
        try {
            val api = if (nightly) "https://api.github.com/repos/$r/releases?per_page=10" else "https://api.github.com/repos/$r/releases/latest"
            val req = HttpRequest.newBuilder(URI.create(api))
                .header("Accept", "application/vnd.github+json").header("User-Agent", "LibraShelf").timeout(java.time.Duration.ofSeconds(20)).build()
            val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
            if (resp.statusCode() == 200) { lastCheck = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yy, HH:mm")); Prefs.put("update_last", lastCheck) }
            if (resp.statusCode() != 200) { if (manual) status = if (resp.statusCode() == 404) "Todavía no hay versiones publicadas." else "No se pudo consultar GitHub (${resp.statusCode()})."; return@withContext }
            val j = if (nightly) {
                // Canal nightly: la release más nueva que no sea borrador (incluye las pre-release automáticas).
                val arr = org.json.JSONArray(resp.body())
                var best: JSONObject? = null
                for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); if (!o.optBoolean("draft") && (best == null || isNewer(o.optString("tag_name"), best.optString("tag_name")))) best = o }
                best ?: run { if (manual) status = "No hay releases todavía."; return@withContext }
            } else JSONObject(resp.body())
            val tag = j.optString("tag_name")
            val assets = j.optJSONArray("assets")
            var pick: JSONObject? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i); val n = a.optString("name").lowercase()
                // Si la app está instalada se prefiere el .msi (actualiza con barra de progreso, sin asistente); si no, el .exe.
                if (n.endsWith(".msi")) { if (installedExe() != null || pick == null) pick = a }
                else if (n.endsWith(".exe") && (pick == null || (installedExe() == null && !pick.optString("name").lowercase().endsWith(".exe")))) pick = a
            }
            if (!isNewer(tag, CURRENT)) { available = null; if (manual) status = "Ya tienes la última versión ($CURRENT)."; return@withContext }
            if (pick == null) { if (manual) status = "Hay una versión nueva ($tag) pero sin instalador adjunto."; return@withContext }
            available = Release(tag.removePrefix("v"), j.optString("body"), pick.optString("name"), pick.optString("browser_download_url"), pick.optLong("size"))
            dismissed = false
            status = "Versión nueva: ${available!!.version}"
        } catch (e: Exception) { if (manual) status = "No se pudo buscar actualizaciones: ${e.message}" }
        finally { checking = false }
    }

    /** Descarga el instalador a la carpeta temporal, lo ejecuta y cierra la app. */
    suspend fun install(rel: Release) = withContext(Dispatchers.IO) {
        try {
            progress = 0f
            val out = File(System.getProperty("java.io.tmpdir"), "LibraShelf-update-" + rel.name)
            val req = HttpRequest.newBuilder(URI.create(rel.url)).header("User-Agent", "LibraShelf").build()
            val resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream())
            if (resp.statusCode() != 200) { status = "Descarga fallida (${resp.statusCode()})."; progress = null; return@withContext }
            val total = resp.headers().firstValueAsLong("content-length").orElse(rel.size).coerceAtLeast(1)
            resp.body().use { inp -> out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024); var done = 0L
                while (true) { val n = inp.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n; progress = (done.toFloat() / total).coerceIn(0f, 1f) }
            } }
            status = "Abriendo el instalador…"
            if (out.name.endsWith(".msi", true)) {
                // Actualización casi silenciosa: espera a que la app se cierre, instala con barra de progreso (sin preguntas) y vuelve a abrirla.
                val bat = File(System.getProperty("java.io.tmpdir"), "LibraShelf-update.bat")
                val exe = installedExe()
                bat.writeText("@echo off\r\ntimeout /t 3 /nobreak >nul\r\nmsiexec /i \"${out.absolutePath}\" /passive /norestart\r\n" +
                    (if (exe != null) "start \"\" \"$exe\"\r\n" else ""))
                ProcessBuilder("cmd", "/c", "start", "", "/min", bat.absolutePath).start()
            } else ProcessBuilder("cmd", "/c", "start", "", out.absolutePath).start()
            kotlinx.coroutines.delay(800)
            AppActions.close()
            // La ventana puede ocultarse a la bandeja al cerrar: se sale del todo para que el instalador pueda reemplazar archivos.
            kotlinx.coroutines.delay(500)
            System.exit(0)
        } catch (e: Exception) { status = "No se pudo actualizar: ${e.message}"; progress = null }
    }
}

/** Busca al arrancar (si está activado y hay repositorio) y muestra el aviso de versión nueva. */
@Composable
fun UpdateHost() {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { if (Prefs.bool("auto_update", true)) Updater.check(false) }
    val rel = Updater.available
    if (rel != null && !Updater.dismissed && !Updater.dialogOpen && Prefs.bool("update_notify", true)) {
        AlertDialog(
            onDismissRequest = { Updater.dismissed = true },
            title = { Text("Actualización disponible") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("LibraShelf ${rel.version} (tienes ${Updater.CURRENT}).")
                    if (rel.notes.isNotBlank()) Text(rel.notes.take(600), style = MaterialTheme.typography.bodySmall)
                    Updater.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                    if (Updater.status.isNotBlank()) Text(Updater.status, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { scope.launch { Updater.install(rel) } }, enabled = Updater.progress == null) { Text("Actualizar") } },
            dismissButton = { TextButton(onClick = { Updater.dismissed = true }) { Text("Después") } },
        )
    }
    if (Updater.dialogOpen) UpdateSettingsDialog()
}

@Composable
private fun UpdateSettingsDialog() {
    val scope = rememberCoroutineScope()
    var auto by remember { mutableStateOf(Prefs.bool("auto_update", true)) }
    val rel = Updater.available
    AlertDialog(
        onDismissRequest = { Updater.dialogOpen = false },
        title = { Text("Actualizaciones") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Versión instalada: ${Updater.CURRENT}")
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Recibir versiones nightly (automáticas, sin probar)", Modifier.weight(1f))
                    Switch(Updater.nightly, { Updater.nightly = it; Prefs.put("update_nightly", it); Updater.available = null })
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Buscar al abrir la app", Modifier.weight(1f))
                    Switch(auto, { auto = it; Prefs.put("auto_update", it) })
                }
                Updater.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth()) }
                if (Updater.checking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (Updater.status.isNotBlank()) Text(Updater.status, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            if (rel != null) TextButton(onClick = { scope.launch { Updater.install(rel) } }, enabled = Updater.progress == null) { Text("Actualizar a ${rel.version}") }
            else TextButton(onClick = { scope.launch { Updater.check(true) } }, enabled = !Updater.checking) { Text("Buscar ahora") }
        },
        dismissButton = { TextButton(onClick = { Updater.dialogOpen = false }) { Text("Cerrar") } },
    )
}
