import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Cliente HTTP compartido (JDK 11+). Todas las funciones son suspend y devuelven null si fallan. */
object Http {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36 LibraShelf"

    val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build()

    private fun req(url: String, headers: Map<String, String>): HttpRequest.Builder {
        val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(25)).header("User-Agent", UA)
        headers.forEach { (k, v) -> b.header(k, v) }
        return b
    }

    /** Respuesta de texto; null si hay error de red o el código no es 2xx. */
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): String? = withContext(Dispatchers.IO) {
        runCatching {
            val r = client.send(req(url, headers).GET().build(), HttpResponse.BodyHandlers.ofString())
            if (r.statusCode() in 200..299) r.body() else null
        }.getOrNull()
    }

    /** Igual que [get] pero devuelve también el código HTTP (para distinguir 403, 429...). */
    suspend fun getWithStatus(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String>? =
        withContext(Dispatchers.IO) {
            runCatching {
                val r = client.send(req(url, headers).GET().build(), HttpResponse.BodyHandlers.ofString())
                r.statusCode() to r.body()
            }.getOrNull()
        }

    suspend fun getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val r = client.send(req(url, headers).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
            if (r.statusCode() in 200..299) r.body() else null
        }.getOrNull()
    }

    suspend fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap()): String? = withContext(Dispatchers.IO) {
        runCatching {
            val r = client.send(
                req(url, headers).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            if (r.statusCode() in 200..299) r.body() else null
        }.getOrNull()
    }

    suspend fun postForm(url: String, form: Map<String, String>, headers: Map<String, String> = emptyMap()): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = form.entries.joinToString("&") {
                    java.net.URLEncoder.encode(it.key, "UTF-8") + "=" + java.net.URLEncoder.encode(it.value, "UTF-8")
                }
                val r = client.send(
                    req(url, headers).header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
                if (r.statusCode() in 200..299) r.body() else null
            }.getOrNull()
        }

    /** Descarga una URL a un archivo (crea carpetas). Devuelve true si salió bien. */
    suspend fun download(url: String, target: java.io.File, headers: Map<String, String> = emptyMap()): Boolean {
        val bytes = getBytes(url, headers) ?: return false
        return withContext(Dispatchers.IO) {
            runCatching { target.parentFile?.mkdirs(); target.writeBytes(bytes); true }.getOrDefault(false)
        }
    }
}
