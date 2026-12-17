import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Datos de la cuenta de Steam (comparten claves con la versión Flutter). */
object SteamAccount {
    var id: String
        get() = Prefs.str("steam_id")
        set(v) = Prefs.put("steam_id", v.trim())
    var apiKey: String
        get() = Prefs.str("steam_api_key")
        set(v) = Prefs.put("steam_api_key", v.trim())
    var path: String
        get() = Prefs.str("steam_path")
        set(v) = Prefs.put("steam_path", v.trim())

    /** Carpeta de Steam: la configurada o la habitual en Windows. */
    fun steamDir(): File? {
        val candidates = listOfNotNull(
            path.takeIf { it.isNotBlank() },
            "C:\\Program Files (x86)\\Steam", "C:\\Program Files\\Steam",
            System.getProperty("user.home") + "/.steam/steam", System.getProperty("user.home") + "/.local/share/Steam",
        )
        return candidates.map { File(it) }.firstOrNull { File(it, "steamapps").isDirectory }
    }

    /** Acepta SteamID64, URL del perfil o nombre personalizado y devuelve el SteamID64. */
    suspend fun resolve(input: String): String? {
        val raw = input.trim().trimEnd('/')
        if (raw.isEmpty()) return null
        if (Regex("^\\d{17}$").matches(raw)) return raw
        Regex("steamcommunity\\.com/profiles/(\\d{17})").find(raw)?.let { return it.groupValues[1] }
        val vanity = Regex("steamcommunity\\.com/id/([^/?#]+)").find(raw)?.groupValues?.get(1) ?: raw
        if (apiKey.isNotBlank()) {
            val txt = Http.get(
                "https://api.steampowered.com/ISteamUser/ResolveVanityURL/v1/?key=$apiKey&vanityurl=" +
                    java.net.URLEncoder.encode(vanity, "UTF-8"), emptyMap(),
            )
            runCatching { JSONObject(txt ?: "").getJSONObject("response").optString("steamid") }.getOrNull()
                ?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val xml = Http.get("https://steamcommunity.com/id/${java.net.URLEncoder.encode(vanity, "UTF-8")}/?xml=1", emptyMap()) ?: return null
        return Regex("<steamID64>(\\d{17})</steamID64>").find(xml)?.groupValues?.get(1)
    }

    /** Comprueba la conexión: devuelve el nombre del perfil o un mensaje de error. */
    suspend fun test(): Result<String> {
        val sid = resolve(id) ?: return Result.failure(Exception("No se reconoce el perfil. Pega tu URL de perfil, tu nombre o tu SteamID64."))
        if (sid != id.trim()) id = sid
        if (apiKey.isNotBlank()) {
            val txt = Http.get("https://api.steampowered.com/ISteamUser/GetPlayerSummaries/v2/?key=$apiKey&steamids=$sid", emptyMap())
            val name = runCatching {
                JSONObject(txt ?: "").getJSONObject("response").getJSONArray("players").getJSONObject(0).optString("personaname")
            }.getOrNull()
            if (!name.isNullOrBlank()) return Result.success(name)
            if (txt == null) return Result.failure(Exception("Steam no respondió."))
            return Result.failure(Exception("La API key no es válida o el perfil no existe."))
        }
        val xml = Http.get("https://steamcommunity.com/profiles/$sid/?xml=1", emptyMap())
            ?: return Result.failure(Exception("Steam no respondió."))
        val name = Regex("<steamID><!\\[CDATA\\[(.*?)]]></steamID>").find(xml)?.groupValues?.get(1)
        return if (name != null) Result.success(name)
        else Result.failure(Exception("No se pudo leer el perfil (puede ser privado)."))
    }

    /**
     * Inicio de sesión con Steam (OpenID 2.0): se abre la página oficial de Steam en el navegador,
     * ahí se entra (LibraShelf nunca ve la contraseña) y Steam devuelve el SteamID a un servidor local temporal.
     */
    suspend fun signIn(): Result<String> = withContext(Dispatchers.IO) {
        val ns = "http://specs.openid.net/auth/2.0"
        var server: com.sun.net.httpserver.HttpServer? = null
        try {
            val srv = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0)
            server = srv
            val origin = "http://127.0.0.1:${srv.address.port}"
            val done = CompletableDeferred<Pair<Boolean, Map<String, String>>>()
            srv.createContext("/callback") { ex ->
                val params = (ex.requestURI.rawQuery ?: "").split('&').filter { it.contains('=') }.associate {
                    java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8")
                }
                val ok = runCatching { runBlocking { verify(params) } }.getOrDefault(false)
                val html = "<!doctype html><meta charset=\"utf-8\"><body style=\"font-family:sans-serif;background:#1b1b1f;color:#eee;" +
                    "display:grid;place-items:center;height:100vh;margin:0\"><h2>" +
                    (if (ok) "¡Listo! Ya puedes volver a LibraShelf." else "No se pudo iniciar sesión.") + "</h2>"
                val bytes = html.toByteArray()
                ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
                done.complete(ok to params)
            }
            srv.start()
            val url = "https://steamcommunity.com/openid/login?" + listOf(
                "openid.ns" to ns, "openid.mode" to "checkid_setup", "openid.return_to" to "$origin/callback",
                "openid.realm" to origin, "openid.identity" to "$ns/identifier_select", "openid.claimed_id" to "$ns/identifier_select",
            ).joinToString("&") { (k, v) -> k + "=" + java.net.URLEncoder.encode(v, "UTF-8") }
            java.awt.Desktop.getDesktop().browse(java.net.URI(url))

            val (ok, params) = withTimeout(180_000) { done.await() }
            if (!ok) return@withContext Result.failure(Exception("Steam no validó el inicio de sesión."))
            val id = Regex("/openid/id/(\\d{17})$").find(params["openid.claimed_id"] ?: "")?.groupValues?.get(1)
                ?: return@withContext Result.failure(Exception("Steam no devolvió un SteamID válido."))
            this@SteamAccount.id = id
            Result.success(id)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(Exception("Se agotó el tiempo de espera del inicio de sesión."))
        } catch (e: Exception) {
            Result.failure(Exception("No se pudo iniciar sesión: ${e.message}"))
        } finally {
            server?.stop(0)
        }
    }

    private suspend fun verify(params: Map<String, String>): Boolean {
        val form = params.filterKeys { it.startsWith("openid.") } + ("openid.mode" to "check_authentication")
        val res = Http.postForm("https://steamcommunity.com/openid/login", form)
        return res?.contains("is_valid:true") == true
    }

    /** Detección de Steam local para mostrar en Configuración. */
    suspend fun localInfo(): String = withContext(Dispatchers.IO) {
        val dir = steamDir()
        if (dir == null) "No se encontró Steam en este equipo."
        else "Steam encontrado en ${dir.absolutePath}"
    }
}
