import org.json.JSONArray
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * Base SQLite compartida con la versión Flutter: si encuentra `librashelf.db`
 * en %APPDATA% (o en LIBRASHELF_DB) la reutiliza, así tu biblioteca se conserva.
 */
object AppPaths {
    val dataDir: File by lazy { dbFile.parentFile }

    val dbFile: File by lazy {
        System.getenv("LIBRASHELF_DB")?.let { File(it) }?.takeIf { it.exists() }
            ?: findExisting()
            ?: File(System.getProperty("user.home"), ".librashelf/librashelf.db").also { it.parentFile.mkdirs() }
    }

    private fun findExisting(): File? {
        val roots = listOfNotNull(System.getenv("APPDATA"), System.getenv("LOCALAPPDATA"))
            .map { File(it) }
        for (root in roots) {
            runCatching {
                root.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == "librashelf.db" }
            }.getOrNull()?.let { return it }
        }
        return null
    }
}

object Db {
    private val conn: Connection by lazy {
        Class.forName("org.sqlite.JDBC")
        val file = AppPaths.dbFile
        // Copia de seguridad única antes de tocar una base existente.
        if (file.exists()) {
            val bak = File(file.parentFile, "librashelf.db.bak-compose")
            if (!bak.exists()) runCatching { file.copyTo(bak) }
        }
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}").also { c ->
            c.createStatement().use { s ->
                s.execute("PRAGMA busy_timeout = 5000")
                s.execute(GAMES_SQL)
                s.execute("CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT)")
                s.execute(SESSIONS_SQL)
                val v = s.executeQuery("PRAGMA user_version").use { if (it.next()) it.getInt(1) else 0 }
                if (v < 10) s.execute("PRAGMA user_version = 10")
            }
        }
    }

    private const val GAMES_SQL = """
        CREATE TABLE IF NOT EXISTS games (
          id TEXT PRIMARY KEY, name TEXT NOT NULL, source TEXT NOT NULL,
          steam_app_id INTEGER, sgdb_id INTEGER, cover_path TEXT, hero_path TEXT,
          logo_path TEXT, icon_path TEXT, category TEXT, description TEXT,
          developer TEXT, publisher TEXT, release_date INTEGER, genres TEXT,
          tags TEXT, favorite INTEGER NOT NULL DEFAULT 0,
          installed INTEGER NOT NULL DEFAULT 1, play_seconds INTEGER NOT NULL DEFAULT 0,
          last_played INTEGER, ach_done INTEGER NOT NULL DEFAULT 0,
          ach_total INTEGER NOT NULL DEFAULT 0, reviews TEXT, exe_path TEXT,
          launch_args TEXT, runner TEXT, install_dir TEXT, status TEXT,
          logo_scale REAL, logo_dx REAL, logo_dy REAL, notes TEXT, rating INTEGER,
          collections TEXT, screenshots TEXT, pre_launch TEXT, post_exit TEXT,
          ttb_hastily INTEGER, ttb_normally INTEGER, ttb_completely INTEGER,
          accent_color INTEGER, ng_app_id TEXT, ng_session TEXT)"""

    private const val SESSIONS_SQL = """
        CREATE TABLE IF NOT EXISTS sessions (
          id INTEGER PRIMARY KEY AUTOINCREMENT, game_id TEXT NOT NULL,
          start INTEGER NOT NULL, seconds INTEGER NOT NULL)"""

    private fun list(s: String?): List<String> {
        if (s.isNullOrEmpty()) return emptyList()
        return try {
            val a = JSONArray(s)
            List(a.length()) { a.getString(it) }
        } catch (e: Exception) { emptyList() }
    }

    private fun ResultSet.str(c: String): String? = getString(c)
    private fun ResultSet.lng(c: String): Long? = getLong(c).takeUnless { wasNull() }
    private fun ResultSet.int(c: String): Int? = getInt(c).takeUnless { wasNull() }
    private fun ResultSet.dbl(c: String): Double? = getDouble(c).takeUnless { wasNull() }

    private fun ResultSet.toGame() = Game(
        id = str("id")!!,
        name = str("name") ?: "",
        source = GameSource.values().firstOrNull { it.name == str("source") } ?: GameSource.manual,
        steamAppId = int("steam_app_id"),
        steamGridDbId = int("sgdb_id"),
        coverPath = str("cover_path"),
        heroPath = str("hero_path"),
        logoPath = str("logo_path"),
        iconPath = str("icon_path"),
        category = str("category"),
        description = str("description") ?: "",
        developer = str("developer") ?: "",
        publisher = str("publisher") ?: "",
        releaseDate = lng("release_date"),
        genres = list(str("genres")),
        tags = list(str("tags")),
        favorite = int("favorite") == 1,
        installed = (int("installed") ?: 1) != 0,
        playSeconds = lng("play_seconds") ?: 0,
        lastPlayed = lng("last_played"),
        achievementsDone = int("ach_done") ?: 0,
        achievementsTotal = int("ach_total") ?: 0,
        reviews = str("reviews"),
        exePath = str("exe_path"),
        launchArgs = str("launch_args") ?: "",
        runner = LaunchRunner.values().firstOrNull { it.name == str("runner") } ?: LaunchRunner.native,
        installDir = str("install_dir"),
        status = PlayStatus.values().firstOrNull { it.name == str("status") } ?: PlayStatus.none,
        logoScale = dbl("logo_scale") ?: 1.0,
        logoDx = dbl("logo_dx") ?: 0.0,
        logoDy = dbl("logo_dy") ?: 0.06,
        notes = str("notes") ?: "",
        rating = (int("rating") ?: 0).coerceIn(0, 5),
        collections = list(str("collections")),
        screenshots = list(str("screenshots")),
        preLaunch = str("pre_launch") ?: "",
        postExit = str("post_exit") ?: "",
        ttbHastily = int("ttb_hastily") ?: 0,
        ttbNormally = int("ttb_normally") ?: 0,
        ttbCompletely = int("ttb_completely") ?: 0,
        accentColor = int("accent_color"),
        newgroundsAppId = str("ng_app_id") ?: "",
        newgroundsSession = str("ng_session") ?: "",
    )

    @Synchronized
    fun loadGames(): List<Game> = conn.createStatement().use { st ->
        st.executeQuery("SELECT * FROM games").use { rs ->
            buildList { while (rs.next()) add(rs.toGame()) }
        }
    }

    private const val UPSERT = """INSERT OR REPLACE INTO games (id,name,source,steam_app_id,sgdb_id,
        cover_path,hero_path,logo_path,icon_path,category,description,developer,publisher,release_date,
        genres,tags,favorite,installed,play_seconds,last_played,ach_done,ach_total,reviews,exe_path,
        launch_args,runner,install_dir,status,logo_scale,logo_dx,logo_dy,notes,rating,collections,
        screenshots,pre_launch,post_exit,ttb_hastily,ttb_normally,ttb_completely,accent_color,
        ng_app_id,ng_session) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"""

    @Synchronized
    fun upsert(g: Game) {
        conn.prepareStatement(UPSERT).use { p ->
            var i = 1
            fun o(v: Any?) { p.setObject(i++, v) }
            o(g.id); o(g.name); o(g.source.name); o(g.steamAppId); o(g.steamGridDbId)
            o(g.coverPath); o(g.heroPath); o(g.logoPath); o(g.iconPath); o(g.category)
            o(g.description); o(g.developer); o(g.publisher); o(g.releaseDate)
            o(JSONArray(g.genres).toString()); o(JSONArray(g.tags).toString())
            o(if (g.favorite) 1 else 0); o(if (g.installed) 1 else 0)
            o(g.playSeconds); o(g.lastPlayed); o(g.achievementsDone); o(g.achievementsTotal)
            o(g.reviews); o(g.exePath); o(g.launchArgs); o(g.runner.name); o(g.installDir)
            o(g.status.name); o(g.logoScale); o(g.logoDx); o(g.logoDy); o(g.notes); o(g.rating)
            o(JSONArray(g.collections).toString()); o(JSONArray(g.screenshots).toString())
            o(g.preLaunch); o(g.postExit); o(g.ttbHastily); o(g.ttbNormally); o(g.ttbCompletely)
            o(g.accentColor); o(g.newgroundsAppId); o(g.newgroundsSession)
            p.executeUpdate()
        }
    }

    @Synchronized
    fun delete(id: String) {
        conn.prepareStatement("DELETE FROM games WHERE id = ?").use { it.setString(1, id); it.executeUpdate() }
    }

    @Synchronized
    fun addSession(gameId: String, start: Long, seconds: Long) {
        conn.prepareStatement("INSERT INTO sessions (game_id,start,seconds) VALUES (?,?,?)").use {
            it.setString(1, gameId); it.setLong(2, start); it.setLong(3, seconds); it.executeUpdate()
        }
    }

    @Synchronized
    fun loadSessions(): List<GameSession> = conn.createStatement().use { st ->
        st.executeQuery("SELECT game_id,start,seconds FROM sessions ORDER BY start DESC").use { rs ->
            buildList { while (rs.next()) add(GameSession(rs.getString(1), rs.getLong(2), rs.getLong(3))) }
        }
    }

    @Synchronized
    fun deleteSessionsFor(id: String) {
        conn.prepareStatement("DELETE FROM sessions WHERE game_id = ?").use { it.setString(1, id); it.executeUpdate() }
    }

    @Synchronized
    fun moveSessions(from: String, to: String) {
        conn.prepareStatement("UPDATE sessions SET game_id = ? WHERE game_id = ?").use { it.setString(1, to); it.setString(2, from); it.executeUpdate() }
    }

    /**
     * Reemplaza el contenido de la biblioteca por el de una copia (.db). Usa la conexión abierta (ATTACH),
     * así no hay que cerrar ni mover archivos. Se copian las tablas y columnas que existan en ambas bases.
     * Devuelve cuántos juegos quedaron.
     */
    @Synchronized
    fun restoreFrom(backup: File): Int {
        fun tables(schema: String) = conn.createStatement().use { st ->
            st.executeQuery("SELECT name FROM $schema.sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").use { r ->
                buildList { while (r.next()) add(r.getString(1)) }
            }
        }
        fun cols(schema: String, t: String) = conn.createStatement().use { st ->
            st.executeQuery("PRAGMA $schema.table_info(\"$t\")").use { r -> buildList { while (r.next()) add(r.getString("name")) } }
        }
        conn.createStatement().use { it.execute("ATTACH DATABASE '${backup.absolutePath.replace("'", "''")}' AS bk") }
        val wasAuto = conn.autoCommit
        try {
            val mine = tables("main")
            val theirs = tables("bk").toSet()
            conn.autoCommit = false
            conn.createStatement().use { st ->
                for (t in mine.filter { it in theirs }) {
                    val common = cols("main", t).filter { it in cols("bk", t) }
                    if (common.isEmpty()) continue
                    val list = common.joinToString(",") { "\"$it\"" }
                    st.execute("DELETE FROM main.\"$t\"")
                    st.execute("INSERT INTO main.\"$t\" ($list) SELECT $list FROM bk.\"$t\"")
                }
            }
            conn.commit()
        } catch (e: Exception) {
            runCatching { conn.rollback() }
            throw e
        } finally {
            conn.autoCommit = wasAuto
            runCatching { conn.createStatement().use { it.execute("DETACH DATABASE bk") } }
        }
        return conn.createStatement().use { st -> st.executeQuery("SELECT COUNT(*) FROM games").use { if (it.next()) it.getInt(1) else 0 } }
    }
}
