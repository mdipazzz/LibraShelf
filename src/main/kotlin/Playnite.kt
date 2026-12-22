import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Importa tu biblioteca de Playnite con todo lo que tiene guardado: horas jugadas, favoritos, notas, estado,
 * metadatos (descripción, desarrollador, géneros, etiquetas, fecha) e imágenes (portada, fondo, icono).
 *
 * Playnite guarda todo en bases LiteDB v4 (`library\games.db`, `companies.db`, …). No hay librería para leerlas aquí,
 * así que se leen directamente: se buscan los documentos BSON válidos dentro del fichero y se descartan los que no
 * encajan. Se abre en solo lectura, sin tocar nada de Playnite.
 */
object Playnite {
    class Found(val libraryDir: File, val label: String)
    class Result(val added: Int, val updated: Int, val skipped: Int, val total: Int, val message: String)

    private val PLUGINS = mapOf(
        "cb91dfc9-b977-43bf-8e70-55f46e410fab" to GameSource.steam,
        "00000002-dbd1-46c6-b5d0-b1ba559d10e4" to GameSource.epic,
        "aebe8b7c-6dc3-4a66-af31-e7375c6b5e9e" to GameSource.gog,
    )

    // ------------------------------------------------------------------ localizar Playnite

    private fun hasLib(dir: File) = File(dir, "games.db").isFile

    /** Busca Playnite: primero la ruta habitual (%APPDATA%\Playnite) y luego todos los discos. */
    suspend fun find(progress: (String) -> Unit = {}): List<Found> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, Found>()
        fun add(lib: File, label: String) { runCatching { out.putIfAbsent(lib.canonicalPath.lowercase(), Found(lib, label)) } }

        System.getenv("APPDATA")?.let { File(it, "Playnite/library").takeIf(::hasLib)?.let { l -> add(l, "Instalación normal") } }
        if (out.isNotEmpty()) return@withContext out.values.toList()

        val skip = setOf("windows", "\$recycle.bin", "system volume information", "programdata", "node_modules", ".git",
            "\$windows.~bt", "recovery", "perflogs", "appdata", "winsxs", "steamapps", "program files (x86)\\common files")
        var visited = 0
        fun walk(dir: File, depth: Int) {
            if (depth > 5 || visited > 250_000) return
            val kids = dir.listFiles() ?: return
            visited++
            val lib = File(dir, "library")
            if (hasLib(lib) && (File(dir, "Playnite.DesktopApp.exe").exists() || File(dir, "config.json").exists() || dir.name.contains("playnite", true))) {
                add(lib, "Portable en ${dir.absolutePath}")
            }
            for (k in kids) {
                if (!k.isDirectory) continue
                if (k.name.lowercase() in skip) continue
                walk(k, depth + 1)
            }
        }
        for (root in File.listRoots()) {
            progress("Buscando en ${root.absolutePath}…")
            walk(root, 0)
        }
        out.values.toList()
    }

    // ------------------------------------------------------------------ lector LiteDB v4 / BSON

    private const val PAGE = 4096
    private const val HDR = 25

    private class Reader(val b: ByteArray) {
        var p = 0
        val bb: ByteBuffer = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    }

    private fun guidOf(b: ByteArray, o: Int): String {
        fun hx(i: Int) = "%02x".format(b[o + i])
        // .NET: los tres primeros grupos van en little-endian.
        return listOf(3, 2, 1, 0).joinToString("") { hx(it) } + "-" + hx(5) + hx(4) + "-" + hx(7) + hx(6) + "-" +
            hx(8) + hx(9) + "-" + (10..15).joinToString("") { hx(it) }
    }

    private fun parseDoc(r: Reader, depth: Int = 0): Map<String, Any?> {
        if (depth > 12) error("profundo")
        val start = r.p
        val len = r.bb.getInt(start)
        val end = start + len
        if (len < 5 || end > r.b.size || r.b[end - 1].toInt() != 0) error("len")
        r.p = start + 4
        val m = LinkedHashMap<String, Any?>()
        while (r.p < end - 1) {
            val t = r.b[r.p++].toInt() and 0xFF
            var e = r.p
            while (e < end && r.b[e].toInt() != 0) e++
            if (e >= end) error("clave")
            val key = String(r.b, r.p, e - r.p, Charsets.UTF_8)
            r.p = e + 1
            m[key] = when (t) {
                0x01 -> r.bb.getDouble(r.p).also { r.p += 8 }
                0x02 -> {
                    val n = r.bb.getInt(r.p); r.p += 4
                    if (n < 1 || r.p + n > end) error("str")
                    String(r.b, r.p, n - 1, Charsets.UTF_8).also { r.p += n }
                }
                0x03 -> parseDoc(r, depth + 1)
                0x04 -> {
                    val sub = parseDoc(r, depth + 1)
                    sub.values.toList()
                }
                0x05 -> {
                    val n = r.bb.getInt(r.p); r.p += 4
                    val sub = r.b[r.p].toInt(); r.p += 1
                    if (n < 0 || r.p + n > end) error("bin")
                    val v: Any = if (n == 16 && (sub == 4 || sub == 3)) guidOf(r.b, r.p) else r.b.copyOfRange(r.p, r.p + n)
                    r.p += n; v
                }
                0x07 -> r.b.copyOfRange(r.p, r.p + 12).joinToString("") { "%02x".format(it) }.also { r.p += 12 }
                0x08 -> (r.b[r.p++].toInt() != 0)
                0x09 -> DateMs(r.bb.getLong(r.p)).also { r.p += 8 }
                0x0A -> null
                0x10 -> r.bb.getInt(r.p).also { r.p += 4 }
                0x12 -> r.bb.getLong(r.p).also { r.p += 8 }
                0x13 -> { r.p += 16; null }
                0xFF, 0x7F -> null
                else -> error("tipo $t")
            }
        }
        if (r.p != end - 1) error("fin")
        r.p = end
        return m
    }

    class DateMs(val raw: Long) {
        /** Milisegundos Unix; si parece una cuenta de ticks de .NET, se convierte. */
        val ms: Long get() = if (raw > 100_000_000_000_000L) (raw - 621_355_968_000_000_000L) / 10_000 else raw
    }

    /** Todos los documentos de un fichero .db (último por _id gana, según «Modified»). */
    private fun readDb(file: File): Pair<List<Map<String, Any?>>, Int> {
        val data = try { file.readBytes() } catch (e: Exception) {
            val tmp = File.createTempFile("playnite", ".db"); try { file.copyTo(tmp, true); tmp.readBytes() } finally { tmp.delete() }
        }
        val r = Reader(data)
        val byId = LinkedHashMap<String, Map<String, Any?>>()
        var bad = 0
        fun accept(doc: Map<String, Any?>) {
            val id = doc["_id"]?.toString() ?: return
            val old = byId[id]
            if (old != null) {
                val mo = (old["Modified"] as? DateMs)?.ms ?: 0L
                val mn = (doc["Modified"] as? DateMs)?.ms ?: 0L
                if (mn < mo) return
            }
            byId[id] = doc
        }
        val pages = data.size / PAGE
        for (pg in 1 until pages) {
            val base = pg * PAGE
            val type = data[base + 4].toInt()
            if (type != 4 && type != 5) continue
            var i = base + HDR
            val pageEnd = base + PAGE
            while (i + 9 < pageEnd) {
                val len = r.bb.getInt(i)
                val t = data[i + 4].toInt()
                val idOk = data[i + 5] == '_'.code.toByte() && data[i + 6] == 'i'.code.toByte() && data[i + 7] == 'd'.code.toByte() && data[i + 8].toInt() == 0
                if (idOk && len in 20..(32 * 1024 * 1024) && (t == 0x07 || t == 0x05 || t == 0x10 || t == 0x12 || t == 0x02)) {
                    if (i + len <= pageEnd && data[i + len - 1].toInt() == 0) {
                        r.p = i
                        val d = runCatching { parseDoc(r) }.getOrNull()
                        if (d != null) { accept(d); i += len; continue } else bad++
                    } else if (type == 5 && i == base + HDR) {
                        // Documento grande: continúa en las páginas de extensión enlazadas.
                        val buf = java.io.ByteArrayOutputStream(len)
                        var cur = pg
                        var guard = 0
                        while (buf.size() < len && guard++ < 20000) {
                            val b0 = cur * PAGE
                            if (b0 + PAGE > data.size) break
                            buf.write(data, b0 + HDR, PAGE - HDR)
                            val next = r.bb.getInt(b0 + 9)
                            if (next <= 0 || next >= pages) break
                            cur = next
                        }
                        val all = buf.toByteArray()
                        if (all.size >= len) {
                            val rr = Reader(all.copyOf(len))
                            val d = runCatching { parseDoc(rr) }.getOrNull()
                            if (d != null) accept(d) else bad++
                        } else bad++
                        break
                    }
                }
                i++
            }
        }
        return byId.values.toList() to bad
    }

    private fun names(dir: File, file: String): Map<String, String> =
        runCatching { readDb(File(dir, file)).first.mapNotNull { d -> (d["_id"]?.toString() ?: return@mapNotNull null) to (d["Name"] as? String ?: return@mapNotNull null) }.toMap() }
            .getOrDefault(emptyMap())

    // ------------------------------------------------------------------ conversión

    @Suppress("UNCHECKED_CAST")
    private fun list(v: Any?): List<Any?> = (v as? List<Any?>) ?: emptyList()
    private fun num(v: Any?): Long? = when (v) { is Int -> v.toLong(); is Long -> v; is Double -> v.toLong(); is DateMs -> v.ms; else -> null }

    private fun releaseMs(v: Any?): Long? = when (v) {
        is DateMs -> v.ms
        is String -> runCatching { LocalDate.parse(v.take(10)).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        is Map<*, *> -> {
            val y = num(v["Year"])?.toInt(); val m = num(v["Month"])?.toInt() ?: 1; val d = num(v["Day"])?.toInt() ?: 1
            if (y != null && y > 0) runCatching { LocalDate.of(y, m.coerceIn(1, 12), d.coerceIn(1, 28)).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull() else null
        }
        else -> null
    }

    private fun copyMedia(lib: File, rel: Any?, dest: File): String? {
        val r = (rel as? String)?.takeIf { it.isNotBlank() && !it.startsWith("http", true) } ?: return null
        val src = File(lib, "files/" + r.replace('\\', '/'))
        if (!src.isFile) return null
        return runCatching {
            dest.parentFile.mkdirs()
            val out = File(dest.parentFile, dest.name + "." + src.extension.ifBlank { "png" })
            if (!out.isFile || out.length() != src.length()) src.copyTo(out, true)
            out.absolutePath
        }.getOrNull()
    }

    suspend fun import(lib: Library, found: Found, progress: (String) -> Unit = {}): Result = withContext(Dispatchers.IO) {
        val dir = found.libraryDir
        progress("Leyendo la biblioteca de Playnite…")
        val (docs, bad) = try { readDb(File(dir, "games.db")) } catch (e: Exception) {
            return@withContext Result(0, 0, 0, 0, "No se pudo abrir games.db (${e.message}). Cierra Playnite e inténtalo de nuevo.")
        }
        val games = docs.filter { it["Name"] is String }
        if (games.isEmpty()) return@withContext Result(0, 0, 0, 0,
            "No se pudo leer ningún juego de ${File(dir, "games.db").absolutePath}. Puede que tu versión de Playnite use otro formato; mándame ese archivo para adaptarlo.")

        val companies = names(dir, "companies.db")
        val genres = names(dir, "genres.db")
        val tags = names(dir, "tags.db")
        val cats = names(dir, "categories.db")
        val status = names(dir, "completionstatuses.db")

        fun ids(v: Any?, m: Map<String, String>) = list(v).mapNotNull { m[it?.toString()] }.filter { it.isNotBlank() }

        var added = 0; var updated = 0; var skipped = 0
        games.forEachIndexed { n, d ->
            if (n % 20 == 0) progress("Importando ${n + 1} de ${games.size}…")
            runCatching {
                val name = (d["Name"] as String).trim()
                if (name.isEmpty()) { skipped++; return@runCatching }
                val pid = (d["PluginId"]?.toString() ?: "").lowercase()
                var src = PLUGINS[pid] ?: GameSource.manual
                val gameId = d["GameId"]?.toString().orEmpty()
                val steamId = if (src == GameSource.steam) gameId.toIntOrNull() else null
                if (src == GameSource.steam && steamId == null) src = GameSource.manual
                val installDir = (d["InstallDirectory"] as? String)?.takeIf { it.isNotBlank() }
                val play = list(d["GameActions"]).filterIsInstance<Map<String, Any?>>()
                    .firstOrNull { it["IsPlayAction"] == true && (num(it["Type"]) ?: 0L) == 0L && !(it["Path"] as? String).isNullOrBlank() }
                var exe = (play?.get("Path") as? String)?.replace("{InstallDir}", installDir ?: "", true)
                val wd = (play?.get("WorkingDir") as? String)?.replace("{InstallDir}", installDir ?: "", true)
                if (exe != null && !File(exe).isAbsolute && installDir != null) exe = File(installDir, exe).path
                val args = (play?.get("Arguments") as? String)?.replace("{InstallDir}", installDir ?: "", true).orEmpty()
                val guid = d["_id"].toString()
                val id = "playnite-$guid"
                val stat = when (status[d["CompletionStatusId"]?.toString()]?.lowercase()) {
                    null -> PlayStatus.none
                    else -> status[d["CompletionStatusId"]?.toString()]!!.lowercase().let {
                        when {
                            "complet" in it || "beaten" in it -> PlayStatus.completed
                            "play" in it -> PlayStatus.playing
                            "plan" in it || "backlog" in it || "not played" in it -> PlayStatus.backlog
                            "abandon" in it || "dropped" in it -> PlayStatus.dropped
                            else -> PlayStatus.none
                        }
                    }
                }
                val tmpG = Game(id = id, name = name)
                val mediaBase = File(AppPaths.dataDir, "meta/${id.replace(Regex("[^A-Za-z0-9_-]"), "_")}")
                val cover = copyMedia(dir, d["CoverImage"], File(mediaBase, "cover"))
                val hero = copyMedia(dir, d["BackgroundImage"], File(mediaBase, "hero"))
                val icon = copyMedia(dir, d["Icon"], File(mediaBase, "icon"))
                val score = (num(d["UserScore"]) ?: 0L).toInt().coerceIn(0, 100)
                val base = tmpG.copy(
                    source = src, steamAppId = steamId,
                    coverPath = cover, heroPath = hero, iconPath = icon,
                    description = (d["Description"] as? String).orEmpty().trim(),
                    developer = ids(d["DeveloperIds"], companies).joinToString(", "),
                    publisher = ids(d["PublisherIds"], companies).joinToString(", "),
                    releaseDate = releaseMs(d["ReleaseDate"]),
                    genres = ids(d["GenreIds"], genres), tags = TagClean.clean(ids(d["TagIds"], tags)),
                    favorite = d["Favorite"] == true,
                    installed = d["IsInstalled"] == true,
                    playSeconds = num(d["Playtime"]) ?: 0L,
                    lastPlayed = (d["LastActivity"] as? DateMs)?.ms?.takeIf { it > 0 },
                    exePath = exe, launchArgs = args, installDir = installDir ?: wd,
                    status = stat, notes = (d["Notes"] as? String).orEmpty(),
                    rating = score / 20,
                    collections = ids(d["CategoryIds"], cats),
                )
                val extra = GameExtras.Extra(
                    (d["Version"] as? String).orEmpty().trim(), (d["Manual"] as? String).orEmpty().trim(),
                    (d["Added"] as? DateMs)?.ms?.takeIf { it > 0 },
                )
                val links = list(d["Links"]).filterIsInstance<Map<String, Any?>>().mapNotNull { l ->
                    val u = (l["Url"] as? String)?.trim().orEmpty(); if (u.isEmpty()) null else ((l["Name"] as? String)?.trim()?.ifEmpty { null } ?: u) to u
                }
                val key = Duplicates.key(name)
                val twin = if (key.isEmpty()) null else lib.games.firstOrNull {
                    Duplicates.key(it.name) == key && (src != GameSource.steam || it.steamAppId == null || it.steamAppId == steamId)
                }
                if (twin == null) {
                    lib.add(base); added++
                    GameLinks.add(base.id, links); GameExtras.fill(base.id, extra)
                } else {
                    // Ya estaba: se completa con lo de Playnite sin pisar lo que ya tengas.
                    lib.update(twin.copy(
                        coverPath = twin.coverPath ?: base.coverPath, heroPath = twin.heroPath ?: base.heroPath, iconPath = twin.iconPath ?: base.iconPath,
                        description = twin.description.ifBlank { base.description },
                        developer = twin.developer.ifBlank { base.developer }, publisher = twin.publisher.ifBlank { base.publisher },
                        releaseDate = twin.releaseDate ?: base.releaseDate,
                        genres = twin.genres.ifEmpty { base.genres }, tags = (twin.tags + base.tags).distinct(),
                        favorite = twin.favorite || base.favorite,
                        playSeconds = maxOf(twin.playSeconds, base.playSeconds),
                        lastPlayed = listOfNotNull(twin.lastPlayed, base.lastPlayed).maxOrNull(),
                        status = if (twin.status == PlayStatus.none) base.status else twin.status,
                        notes = twin.notes.ifBlank { base.notes },
                        rating = if (twin.rating == 0) base.rating else twin.rating,
                        collections = (twin.collections + base.collections).distinct(),
                        exePath = twin.exePath ?: base.exePath, launchArgs = twin.launchArgs.ifBlank { base.launchArgs },
                        installDir = twin.installDir ?: base.installDir,
                    ))
                    updated++
                    GameLinks.add(twin.id, links); GameExtras.fill(twin.id, extra)
                }
            }.onFailure { skipped++ }
        }
        GameLinks.save(); GameExtras.save()
        val msg = buildString {
            append("$added juegos nuevos, $updated actualizados")
            if (skipped > 0) append(", $skipped omitidos")
            append(" (de ${games.size} leídos")
            if (bad > 0) append("; $bad registros ilegibles")
            append(").")
        }
        Result(added, updated, skipped, games.size, msg)
    }
}

/** Playnite trae etiquetas de PCGamingWiki/Wikipedia con prefijos entre corchetes ([People], [Category]…): se limpian para no llenar la ficha. */
object TagClean {
    private val drop = setOf("people", "category", "categories", "series", "monetization", "microtransactions", "wikipedia")
    fun clean(tags: List<String>): List<String> = tags.mapNotNull { raw ->
        var t = raw.trim()
        // Quita un ")" o "]" final sobrante (llegan así de la wiki), sin tocar los emparejados.
        if (t.count { it == ')' } > t.count { it == '(' } && t.endsWith(")")) t = t.dropLast(1).trim()
        val m = Regex("^\\[([^\\]]+)\\]\\s*(.*)$").find(t)
        if (m != null) {
            val k = m.groupValues[1].lowercase(); val rest = m.groupValues[2].trim()
            when {
                k in drop || rest.isEmpty() -> return@mapNotNull null
                k == "game engine" -> "Motor: $rest"
                else -> rest
            }
        } else t
    }.map { it.trim() }.filter { it.isNotEmpty() && it.length <= 60 }.distinctBy { it.lowercase() }
}
