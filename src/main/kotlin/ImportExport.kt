import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Lector de CSV tolerante (separador , ; o tabulador; comillas dobles). Cabeceras en minúscula. */
fun parseCsv(input: String): List<Map<String, String>> {
    val text = input.removePrefix("﻿")
    val first = text.lineSequence().firstOrNull() ?: return emptyList()
    val sep = listOf(',', ';', '\t').maxByOrNull { c -> first.count { it == c } } ?: ','
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            quoted -> if (c == '"') {
                if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
            } else cell.append(c)
            c == '"' -> quoted = true
            c == sep -> { row.add(cell.toString()); cell.clear() }
            c == '\n' || c == '\r' -> {
                if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                row.add(cell.toString()); cell.clear()
                if (row.any { it.isNotBlank() }) rows.add(row)
                row = mutableListOf()
            }
            else -> cell.append(c)
        }
        i++
    }
    row.add(cell.toString())
    if (row.any { it.isNotBlank() }) rows.add(row)
    if (rows.size < 2) return emptyList()
    val headers = rows.first().map { it.trim().lowercase() }
    return rows.drop(1).map { r -> headers.indices.associate { headers[it] to r.getOrElse(it) { "" }.trim() } }
}

/** "12.5" (horas o segundos), "1:30:00", "12h 30m", "90 min" → segundos. */
fun parsePlaytime(raw: String, hours: Boolean): Long {
    val s = raw.trim().lowercase()
    if (s.isEmpty()) return 0
    Regex("^(\\d+):(\\d{1,2})(?::(\\d{1,2}))?$").find(s)?.let {
        return it.groupValues[1].toLong() * 3600 + it.groupValues[2].toLong() * 60 + (it.groupValues[3].toLongOrNull() ?: 0)
    }
    val units = Regex("(\\d+(?:[.,]\\d+)?)\\s*(h|hr|hrs|hora|horas|m|min|mins|s|seg)\\b").findAll(s).toList()
    if (units.isNotEmpty()) {
        var total = 0.0
        for (m in units) {
            val v = m.groupValues[1].replace(',', '.').toDouble()
            val u = m.groupValues[2]
            total += if (u.startsWith("h")) v * 3600 else if (u.startsWith("m")) v * 60 else v
        }
        return Math.round(total)
    }
    val n = s.replace(',', '.').toDoubleOrNull() ?: return 0
    return Math.round(if (hours) n * 3600 else n)
}

private fun statusFrom(raw: String): PlayStatus {
    val s = raw.lowercase()
    return when {
        s.isEmpty() -> PlayStatus.none
        s.contains("complet") || s.contains("beat") || s.contains("played") ->
            if (s.contains("not played") || s.contains("plan")) PlayStatus.backlog else PlayStatus.completed
        s.contains("plan") || s.contains("not") || s.contains("pend") -> PlayStatus.backlog
        s.contains("playing") || s.contains("jugando") -> PlayStatus.playing
        s.contains("abandon") || s.contains("drop") -> PlayStatus.dropped
        else -> PlayStatus.none
    }
}

private fun splitList(raw: String) = raw.split(Regex("[;|,]")).map { it.trim() }.filter { it.isNotEmpty() }

private fun parseDateMs(s: String): Long? = runCatching {
    val t = s.trim()
    if (t.isEmpty()) return null
    runCatching { java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { java.time.LocalDateTime.parse(t.replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        ?: java.time.LocalDate.parse(t.take(10)).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

/** Importa un CSV (p. ej. el de "Library Exporter" de Playnite). Mismo nombre = se completa, no se duplica. */
fun Library.importCsv(content: String): String {
    val rows = parseCsv(content)
    if (rows.isEmpty()) return "El archivo no tiene filas que importar."
    fun pick(r: Map<String, String>, keys: List<String>): String {
        for (k in keys) for ((h, v) in r) if ((h == k || h.contains(k)) && v.isNotEmpty()) return v
        return ""
    }
    var added = 0; var merged = 0
    for (r in rows) {
        val name = pick(r, listOf("name", "nombre", "title", "título", "titulo"))
        if (name.isEmpty()) continue
        val ptKey = r.keys.firstOrNull { k -> listOf("playtime", "tiempo", "hours", "horas").any { k.contains(it) } }
        val play = if (ptKey == null) 0L else parsePlaytime(r[ptKey] ?: "", ptKey.contains("hour") || ptKey.contains("hora"))
        val last = parseDateMs(pick(r, listOf("lastactivity", "last played", "lastplayed", "última", "ultima")))
        val genres = splitList(pick(r, listOf("genre", "género", "genero")))
        val tags = splitList(pick(r, listOf("tag", "etiqueta")))
        val dev = splitList(pick(r, listOf("developer", "desarrollador"))).joinToString(", ")
        val pub = splitList(pick(r, listOf("publisher", "distribuidor", "editor"))).joinToString(", ")
        val desc = pick(r, listOf("description", "descripción", "descripcion"))
        val dir = pick(r, listOf("installdirectory", "install dir", "carpeta"))
        val exe = pick(r, listOf("executable", "ejecutable", "path", "ruta"))
        val fav = pick(r, listOf("favorite", "favorito")).lowercase() in setOf("true", "1", "yes", "sí", "si")
        val status = statusFrom(pick(r, listOf("completionstatus", "completion", "estado", "status")))
        val category = splitList(pick(r, listOf("categor"))).firstOrNull()

        val g = games.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (g != null) {
            update(g.copy(
                playSeconds = maxOf(g.playSeconds, play),
                lastPlayed = if (last != null && (g.lastPlayed == null || last > g.lastPlayed!!)) last else g.lastPlayed,
                description = if (g.description.isEmpty() && desc.isNotEmpty()) desc else g.description,
                developer = if (g.developer.isEmpty() && dev.isNotEmpty()) dev else g.developer,
                publisher = if (g.publisher.isEmpty() && pub.isNotEmpty()) pub else g.publisher,
                genres = if (g.genres.isEmpty() && genres.isNotEmpty()) genres else g.genres,
                tags = if (g.tags.isEmpty() && tags.isNotEmpty()) tags else g.tags,
                category = g.category ?: category,
                status = if (g.status == PlayStatus.none && status != PlayStatus.none) status else g.status,
                favorite = g.favorite || fav,
            ))
            merged++
        } else {
            add(Game(
                id = "import-" + UUID.randomUUID(), name = name, source = GameSource.manual, description = desc,
                developer = dev, publisher = pub, genres = genres, tags = tags, category = category,
                playSeconds = play, lastPlayed = last, favorite = fav, status = status,
                exePath = exe.ifEmpty { null }, installDir = dir.ifEmpty { null }, installed = dir.isNotEmpty() || exe.isNotEmpty(),
            ))
            added++
        }
    }
    return "$added juegos nuevos y $merged actualizados."
}

// ---- JSON (mismo formato que la versión Flutter) --------------------------------------------

private fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else optString(k).takeIf { it.isNotEmpty() }
private fun JSONObject.lng(k: String): Long? = if (isNull(k) || !has(k)) null else optLong(k)
private fun JSONObject.strs(k: String): List<String> {
    val raw = str(k) ?: return emptyList()
    return runCatching { JSONArray(raw).let { a -> List(a.length()) { a.getString(it) } } }.getOrDefault(emptyList())
}

private inline fun <reified E : Enum<E>> enumOr(name: String?, def: E): E = enumValues<E>().firstOrNull { it.name == name } ?: def

private fun gameFromMap(m: JSONObject): Game = Game(
    id = m.getString("id"), name = m.optString("name"),
    source = enumOr(m.str("source"), GameSource.manual),
    steamAppId = m.lng("steam_app_id")?.toInt(), steamGridDbId = m.lng("sgdb_id")?.toInt(),
    coverPath = m.str("cover_path"), heroPath = m.str("hero_path"), logoPath = m.str("logo_path"), iconPath = m.str("icon_path"),
    category = m.str("category"), description = m.optString("description"),
    developer = m.optString("developer"), publisher = m.optString("publisher"),
    releaseDate = m.lng("release_date"), genres = m.strs("genres"), tags = m.strs("tags"),
    favorite = m.optInt("favorite") == 1, installed = m.optInt("installed", 1) == 1,
    playSeconds = m.optLong("play_seconds"), lastPlayed = m.lng("last_played"),
    achievementsDone = m.optInt("ach_done"), achievementsTotal = m.optInt("ach_total"),
    reviews = m.str("reviews"), exePath = m.str("exe_path"), launchArgs = m.optString("launch_args"),
    runner = enumOr(m.str("runner"), LaunchRunner.native), installDir = m.str("install_dir"),
    status = enumOr(m.str("status"), PlayStatus.none),
    logoScale = m.optDouble("logo_scale", 1.0), logoDx = m.optDouble("logo_dx", 0.0), logoDy = m.optDouble("logo_dy", 0.06),
    notes = m.optString("notes"), rating = m.optInt("rating"), collections = m.strs("collections"), screenshots = m.strs("screenshots"),
    preLaunch = m.optString("pre_launch"), postExit = m.optString("post_exit"),
    ttbHastily = m.optInt("ttb_hastily"), ttbNormally = m.optInt("ttb_normally"), ttbCompletely = m.optInt("ttb_completely"),
    accentColor = m.lng("accent_color")?.toInt(), newgroundsAppId = m.optString("ng_app_id"), newgroundsSession = m.optString("ng_session"),
)

private fun Game.toMap(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("source", source.name).put("steam_app_id", steamAppId ?: JSONObject.NULL)
    .put("sgdb_id", steamGridDbId ?: JSONObject.NULL).put("cover_path", coverPath ?: JSONObject.NULL)
    .put("hero_path", heroPath ?: JSONObject.NULL).put("logo_path", logoPath ?: JSONObject.NULL).put("icon_path", iconPath ?: JSONObject.NULL)
    .put("category", category ?: JSONObject.NULL).put("description", description).put("developer", developer).put("publisher", publisher)
    .put("release_date", releaseDate ?: JSONObject.NULL).put("genres", JSONArray(genres).toString()).put("tags", JSONArray(tags).toString())
    .put("favorite", if (favorite) 1 else 0).put("installed", if (installed) 1 else 0)
    .put("play_seconds", playSeconds).put("last_played", lastPlayed ?: JSONObject.NULL)
    .put("ach_done", achievementsDone).put("ach_total", achievementsTotal).put("reviews", reviews ?: JSONObject.NULL)
    .put("exe_path", exePath ?: JSONObject.NULL).put("launch_args", launchArgs).put("runner", runner.name)
    .put("install_dir", installDir ?: JSONObject.NULL).put("status", status.name)
    .put("logo_scale", logoScale).put("logo_dx", logoDx).put("logo_dy", logoDy)
    .put("notes", notes).put("rating", rating).put("collections", JSONArray(collections).toString())
    .put("screenshots", JSONArray(screenshots).toString()).put("pre_launch", preLaunch).put("post_exit", postExit)
    .put("ttb_hastily", ttbHastily).put("ttb_normally", ttbNormally).put("ttb_completely", ttbCompletely)
    .put("accent_color", accentColor ?: JSONObject.NULL).put("ng_app_id", newgroundsAppId).put("ng_session", newgroundsSession)

fun Library.exportJson(): String = JSONObject()
    .put("app", "LibraShelf").put("version", 1).put("exported", java.time.LocalDateTime.now().toString())
    .put("games", JSONArray(games.map { it.toMap() })).toString(2)

/** Importa un respaldo JSON; los juegos con el mismo id se reemplazan. Devuelve cuántos leyó. */
fun Library.importJson(content: String): Int {
    val root = content.trim()
    val arr = if (root.startsWith("[")) JSONArray(root) else JSONObject(root).optJSONArray("games") ?: throw Exception("Archivo no válido.")
    var n = 0
    for (i in 0 until arr.length()) {
        val g = runCatching { gameFromMap(arr.getJSONObject(i)) }.getOrNull() ?: continue
        if (games.any { it.id == g.id }) update(g) else add(g)
        n++
    }
    return n
}

/** Importa un archivo CSV o JSON según su extensión. */
fun Library.importFile(file: File): String {
    val text = file.readText()
    return if (file.name.lowercase().endsWith(".json")) "${importJson(text)} juegos importados." else importCsv(text)
}

/** Guarda la biblioteca en JSON con un diálogo de "Guardar como". Devuelve la ruta o null. */
fun Library.exportToFile(): String? {
    val dlg = java.awt.FileDialog(null as java.awt.Frame?, "Exportar biblioteca", java.awt.FileDialog.SAVE)
    dlg.file = "librashelf-biblioteca.json"
    dlg.isVisible = true
    val name = dlg.file ?: return null
    val f = File(dlg.directory, name)
    f.writeText(exportJson())
    return f.absolutePath
}
