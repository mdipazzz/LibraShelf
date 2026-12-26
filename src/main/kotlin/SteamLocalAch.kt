import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Lector del formato binario KeyValues de Valve (los .bin de appcache/stats). */
private class BinaryKv(private val b: ByteArray) {
    private var p = 0
    private val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)

    fun parse(): Map<String, Any> = obj()

    private fun cstr(): String {
        val s = p
        while (p < b.size && b[p] != 0.toByte()) p++
        val r = String(b, s, p - s, Charsets.UTF_8)
        p++
        return r
    }

    private fun obj(): Map<String, Any> {
        val m = LinkedHashMap<String, Any>()
        while (p < b.size) {
            val t = b[p++].toInt() and 255
            if (t == 8) break
            val key = cstr()
            when (t) {
                0 -> m[key] = obj()
                1 -> m[key] = cstr()
                2 -> { m[key] = buf.getInt(p); p += 4 }
                3 -> { m[key] = buf.getFloat(p); p += 4 }
                4, 6 -> p += 4
                5 -> { while (p + 1 < b.size && !(b[p] == 0.toByte() && b[p + 1] == 0.toByte())) p += 2; p += 2 }
                7, 10 -> { m[key] = buf.getLong(p); p += 8 }
                else -> return m
            }
        }
        return m
    }
}

/** Logros leídos de la caché del cliente de Steam (appcache/stats/UserGameStats*.bin), sin conexión. */
object SteamLocalAch {
    private class Def(val statId: String, val bit: Int, val apiName: String, val name: String, val desc: String, val icon: String?, val gray: String?)

    private fun loc(v: Any?): String {
        if (v is String) return v
        if (v is Map<*, *>) {
            for (k in listOf("spanish", "latam", "english")) (v[k] as? String)?.let { return it }
            v.values.firstOrNull { it is String }?.let { return it as String }
        }
        return ""
    }

    @Suppress("UNCHECKED_CAST")
    private fun walk(key: String, node: Any?, out: MutableList<Def>) {
        val m = node as? Map<String, Any> ?: return
        (m["bits"] as? Map<String, Any>)?.forEach { (k, v) ->
            val vm = v as? Map<String, Any> ?: return@forEach
            val api = vm["name"] as? String ?: return@forEach
            val bit = k.toIntOrNull() ?: return@forEach
            val d = vm["display"] as? Map<String, Any>
            out += Def(key, bit, api, d?.get("name")?.let { loc(it) } ?: "", d?.get("desc")?.let { loc(it) } ?: "",
                d?.get("icon") as? String, d?.get("icon_gray") as? String)
        }
        m.forEach { (k, v) -> walk(k, v, out) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun find(node: Any?, key: String): Map<String, Any>? {
        val m = node as? Map<String, Any> ?: return null
        (m[key] as? Map<String, Any>)?.let { if (it.containsKey("data") || it.containsKey("AchievementTimes")) return it }
        for (v in m.values) find(v, key)?.let { return it }
        return null
    }

    private fun icon(appId: Int, h: String?) =
        if (h.isNullOrEmpty()) null else "https://cdn.cloudflare.steamstatic.com/steamcommunity/public/images/apps/$appId/$h"

    private fun schemaOf(appId: Int): List<Def>? = runCatching {
        val root = SteamAccount.steamDir() ?: return null
        val schemaFile = File(root, "appcache/stats/UserGameStatsSchema_$appId.bin").takeIf { it.exists() } ?: return null
        val defs = mutableListOf<Def>()
        walk("", BinaryKv(schemaFile.readBytes()).parse(), defs)
        defs.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun userFile(appId: Int): File? = runCatching {
        val stats = File(SteamAccount.steamDir() ?: return null, "appcache/stats")
        val sid = SteamAccount.id.toLongOrNull()
        sid?.let { File(stats, "UserGameStats_${it - 76561197960265728L}_$appId.bin") }?.takeIf { it.exists() }
            ?: stats.listFiles { f -> Regex("UserGameStats_\\d+_$appId\\.bin").matches(f.name) }?.maxByOrNull { it.lastModified() }
    }.getOrNull()

    /** Esquema (nombres, descripciones e iconos) desde los .bin de Steam, sin conexión ni API key. */
    fun schema(appId: Int): List<Achievement>? = schemaOf(appId)?.map { d ->
        Achievement(
            d.apiName, if (d.name.isEmpty() || d.name.startsWith("#")) d.apiName else d.name,
            if (d.desc.startsWith("#")) "" else d.desc,
            icon(appId, d.icon), icon(appId, d.gray?.takeIf { it.isNotEmpty() } ?: d.icon),
        )
    }

    /** Huella de todos los archivos de Steam de este AppID; cambia al desbloquear un logro. */
    fun stamp(appId: Int): String = runCatching {
        val stats = File(SteamAccount.steamDir() ?: return "", "appcache/stats")
        val files = listOfNotNull(File(stats, "UserGameStatsSchema_$appId.bin").takeIf { it.exists() }) +
            (stats.listFiles { f -> Regex("UserGameStats_\\d+_$appId\\.bin").matches(f.name) }?.toList() ?: emptyList())
        files.sortedBy { it.name }.joinToString("|") { "${it.name}:${it.lastModified()}:${it.length()}" }
    }.getOrDefault("")

    /** null si Steam no guarda datos locales de ese juego. */
    fun read(appId: Int): List<Achievement>? = runCatching {
        val defs = schemaOf(appId) ?: return null
        val userRoot = userFile(appId)?.let { BinaryKv(it.readBytes()).parse() }
        defs.map { d ->
            val stat = userRoot?.let { find(it, d.statId) }
            val mask = stat?.get("data") as? Int
            val ts = ((stat?.get("AchievementTimes") as? Map<*, *>)?.get(d.bit.toString()) as? Int) ?: 0
            val unlocked = (mask != null && d.bit < 32 && ((mask shr d.bit) and 1) == 1) || ts > 0
            Achievement(
                d.apiName, if (d.name.isEmpty() || d.name.startsWith("#")) d.apiName else d.name,
                if (d.desc.startsWith("#")) "" else d.desc,
                icon(appId, d.icon), icon(appId, d.gray?.takeIf { it.isNotEmpty() } ?: d.icon), unlocked,
                if (ts > 0) ts * 1000L else null,
            )
        }
    }.getOrNull()
}
