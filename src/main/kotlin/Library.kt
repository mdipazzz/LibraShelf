import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

const val FAVORITES_TITLE = "FAVORITOS"
const val UNCATEGORIZED_TITLE = "SIN CATEGORÍA"

/** Estado de la biblioteca (equivalente a LibraryController de Flutter). */
class Library {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var games by mutableStateOf<List<Game>>(emptyList()); private set
    var sessions by mutableStateOf<List<GameSession>>(emptyList()); private set
    var loaded by mutableStateOf(false); private set

    var query by mutableStateOf("")
    var filter by mutableStateOf(LibraryFilter.all)
    var sort by mutableStateOf(LibrarySort.byName)
    /** Orden por fecha extra (tiene prioridad sobre [sort] mientras no sea null). */
    var sortExtra by mutableStateOf<DateSort?>(null)
    var statusFilter by mutableStateOf<PlayStatus?>(null)
    var genreFilter by mutableStateOf<String?>(null)
    var tagFilter by mutableStateOf<String?>(null)
    var collectionFilter by mutableStateOf<String?>(null)
    var selectedId by mutableStateOf<String?>(null)
    /** Juego cuya pantalla de HowLongToBeat está abierta (null = cerrada). */
    /** true mientras se muestra el editor para añadir un juego. */
    /** Se incrementa con Ctrl+F para enfocar el buscador. */
    var searchTick by mutableStateOf(0)
    /** Paleta de comandos (Ctrl+Shift+P). */
    var paletteOpen by mutableStateOf(false)
    var collectionsOpen by mutableStateOf(false)
    var duplicatesOpen by mutableStateOf(false)
    /** Juego cuyas copias de guardado están abiertas. */
    var backupGameId by mutableStateOf<String?>(null)
    var notesGameId by mutableStateOf<String?>(null)
    var compatGameId by mutableStateOf<String?>(null)
    var metadataOpen by mutableStateOf(false)
    /** Vista de la biblioteca: false = lista + detalle, true = cuadrícula de portadas. */
    private var gridState by mutableStateOf(Prefs.str("viewMode") == "grid")
    var gridView: Boolean
        get() = gridState
        set(v) { gridState = v; Prefs.put("viewMode", if (v) "grid" else "list") }
    /** Pantalla de Configuración abierta. */
    var settingsOpen by mutableStateOf(false)
    var downloadsOpen by mutableStateOf(false)
    /** Id del juego cuya pantalla de mods instalados está abierta. */
    var installedModsGame by mutableStateOf<String?>(null)
    /** Juego cuyo editor / confirmación de quitar se abrió desde el clic derecho. */
    var editGameId by mutableStateOf<String?>(null)
    var removeGameId by mutableStateOf<String?>(null)
    /** Juego que está esperando a que elijas en qué launcher abrirlo. */
    var launchChoice by mutableStateOf<String?>(null)
    /** true = pantalla de Integraciones; false = Configuración. */
    var settingsIntegrations by mutableStateOf(false)
    var addingGame by mutableStateOf(false)
    var addingEmu by mutableStateOf(false)
    var hltbId by mutableStateOf<String?>(null)
    /** Juego cuya pantalla de logros está abierta (null = cerrada). */
    var achievementsId by mutableStateOf<String?>(null)
    var running by mutableStateOf<Set<String>>(emptySet()); private set

    /** Mensaje para mostrar en una barra inferior (errores de lanzamiento, etc.). */
    var message by mutableStateOf<String?>(null)
    var artworkBusy by mutableStateOf(false)
    var artworkProgress by mutableStateOf(0f)
    var artworkStatus by mutableStateOf("")

    private val procs = ConcurrentHashMap<String, Process>()

    fun load() {
        scope.launch {
            val g = runCatching { Db.loadGames() }.getOrElse { emptyList() }
            val s = runCatching { Db.loadSessions() }.getOrElse { emptyList() }
            withContext(Dispatchers.Main) {
                games = g
                sessions = s
                if (selectedId == null) selectedId = Prefs.str("lastSelected").takeIf { id -> g.any { it.id == id } } ?: g.minByOrNull { it.name.lowercase() }?.id
                loaded = true
            }
            if (ScanSettings.onStart && ScanSettings.dirs.isNotEmpty()) {
                val n = runCatching { scanFolders() }.getOrDefault(0)
                if (n > 0) withContext(Dispatchers.Main) { message = "Se añadieron $n juegos de tus carpetas." }
            }
            for (src in listOf(GameSource.epic, GameSource.gog, GameSource.msstore)) {
                if (Prefs.bool("import_on_start_${src.name}", false)) runCatching { importLauncher(src) }
            }
            for (st in listOf("ubisoft", "ea")) {
                if (Prefs.bool("import_on_start_$st", false)) runCatching { StoreImporters.import(this@Library, st) }
            }
            if (g.isNotEmpty() && Prefs.bool("auto_backup", true)) Backups.autoIfDue(Prefs.int("backup_days", 7))
        }
    }

    fun byId(id: String?): Game? = games.firstOrNull { it.id == id }

    // ------------------------------------------------------------ vistas

    val allGenres get() = facet { it.genres }
    val allTags get() = facet { it.tags }
    val allCollections get() = facet { it.collections }

    private fun facet(pick: (Game) -> List<String>): List<String> =
        games.flatMap(pick).groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
            .map { it.key }

    val hasExtraFilters get() = statusFilter != null || genreFilter != null ||
        tagFilter != null || collectionFilter != null

    fun clearExtraFilters() {
        statusFilter = null; genreFilter = null; tagFilter = null; collectionFilter = null
    }

    val visible: List<Game>
        get() {
            val q = query.trim().lowercase()
            val list = games.filter { g ->
                (q.isEmpty() || g.name.lowercase().contains(q)) &&
                    (statusFilter == null || g.status == statusFilter) &&
                    (genreFilter == null || genreFilter in g.genres) &&
                    (tagFilter == null || tagFilter in g.tags) &&
                    (collectionFilter == null || collectionFilter in g.collections) &&
                    when (filter) {
                        LibraryFilter.all -> true
                        LibraryFilter.installed -> g.installed
                        LibraryFilter.steam -> g.source == GameSource.steam
                        LibraryFilter.epic -> g.source == GameSource.epic
                        LibraryFilter.gog -> g.source == GameSource.gog
                        LibraryFilter.msstore -> g.source == GameSource.msstore
                        LibraryFilter.manual -> g.source == GameSource.manual
                    }
            }
            sortExtra?.let { return it.apply(list) }
            return when (sort) {
                LibrarySort.recent -> list.sortedByDescending { it.lastPlayed ?: 0L }
                LibrarySort.playTime -> list.sortedByDescending { it.playSeconds }
                LibrarySort.byName -> list.sortedBy { it.name.lowercase() }
            }
        }

    /** Favoritos primero, luego por categoría (sin categoría al final). */
    val groups: List<GameGroup>
        get() {
            val v = visible
            val favs = v.filter { it.favorite }
            val byCat = v.filter { !it.favorite }
                .groupBy { it.category?.uppercase() ?: UNCATEGORIZED_TITLE }
            val titles = byCat.keys.sortedWith(Comparator { a, b ->
                when {
                    a == UNCATEGORIZED_TITLE -> 1
                    b == UNCATEGORIZED_TITLE -> -1
                    else -> a.compareTo(b)
                }
            })
            return buildList {
                if (favs.isNotEmpty()) add(GameGroup(FAVORITES_TITLE, favs))
                titles.forEach { add(GameGroup(it, byCat.getValue(it))) }
            }
        }

    /** Juego seleccionado; si ya no es visible, el primero de la lista. */
    val selected: Game?
        get() {
            val flat = groups.flatMap { it.games }
            return flat.firstOrNull { it.id == selectedId } ?: flat.firstOrNull()
        }

    // ------------------------------------------------------------ edición

    private fun persist(g: Game) { scope.launch { runCatching { Db.upsert(g) } } }

    fun select(id: String) { selectedId = id }

    fun update(game: Game) {
        games = games.map { if (it.id == game.id) game else it }
        persist(game)
    }

    fun toggleFavorite(id: String) {
        byId(id)?.let { update(it.copy(favorite = !it.favorite)) }
    }

    fun add(game: Game) {
        games = games + game
        selectedId = game.id
        persist(game)
        queueHltb(game.id)
    }

    // Cola de HowLongToBeat: al añadir un juego se buscan sus tiempos en segundo plano, de uno en uno.
    private val hltbQueue = java.util.concurrent.ConcurrentLinkedQueue<String>()
    @Volatile private var hltbRunning = false
    fun queueHltb(id: String) {
        if (!UiSettings.autoHltb) return
        hltbQueue.add(id)
        if (hltbRunning) return
        hltbRunning = true
        scope.launch {
            try {
                while (true) {
                    val next = hltbQueue.poll() ?: break
                    if (byId(next) != null && HltbCache.read(next) == null) runCatching { fetchHltb(next) }
                    delay(1500)
                }
            } finally { hltbRunning = false }
        }
    }

    /**
     * Añade un juego; si ya tienes el mismo (por nombre) de otro launcher, lo une a ese en lugar de duplicarlo.
     * Devuelve 1 si se añadió, 2 si se unió a uno existente, 0 si ya estaba unido.
     */
    fun addOrAttach(game: Game): Int {
        val k = Duplicates.key(game.name)
        val twin = if (k.isEmpty()) null else games.firstOrNull { it.id != game.id && it.source != game.source && Duplicates.key(it.name) == k }
        if (twin == null) { add(game); return 1 }
        val opt = game.ownOpt()
        if (launchOptions(twin).any { it.key == opt.key || (opt.source == GameSource.steam && it.source == GameSource.steam && it.steamAppId == opt.steamAppId) }) return 0
        LaunchAlts.set(twin.id, LaunchAlts.of(twin.id) + opt)
        update(twin.copy(
            steamAppId = twin.steamAppId ?: game.steamAppId, playSeconds = twin.playSeconds + game.playSeconds,
            lastPlayed = listOfNotNull(twin.lastPlayed, game.lastPlayed).maxOrNull(),
        ))
        return 2
    }

    fun addFromExe(path: String): Game {
        val f = File(path)
        val g = Game(
            id = UUID.randomUUID().toString(),
            name = f.nameWithoutExtension.ifBlank { f.name },
            source = GameSource.manual,
            exePath = f.absolutePath,
        )
        val k = Duplicates.key(g.name)
        val twin = if (k.isEmpty()) null else games.firstOrNull { it.source != GameSource.manual && Duplicates.key(it.name) == k }
        if (twin != null) { addOrAttach(g); selectedId = twin.id; return twin }
        add(g)
        return g
    }

    fun remove(id: String) {
        games = games.filterNot { it.id == id }
        sessions = sessions.filterNot { it.gameId == id }
        if (selectedId == id) selectedId = null
        scope.launch { runCatching { Db.delete(id); Db.deleteSessionsFor(id) } }
    }

    /** Fusiona juegos repetidos en [primaryId]: suma horas, une datos y movimientos de sesiones, y quita los demás. */
    fun mergeGames(primaryId: String, otherIds: List<String>) {
        val p = byId(primaryId) ?: return
        val others = otherIds.mapNotNull { byId(it) }.filter { it.id != primaryId }
        if (others.isEmpty()) return
        fun first(a: String, f: (Game) -> String) = a.ifBlank { others.map(f).firstOrNull { it.isNotBlank() } ?: "" }
        fun <T> firstN(a: T?, f: (Game) -> T?) = a ?: others.firstNotNullOfOrNull(f)
        val done = if (p.achievementsTotal > 0) p.achievementsDone to p.achievementsTotal
            else others.firstOrNull { it.achievementsTotal > 0 }?.let { it.achievementsDone to it.achievementsTotal } ?: (0 to 0)
        val merged = p.copy(
            playSeconds = p.playSeconds + others.sumOf { it.playSeconds },
            lastPlayed = (listOfNotNull(p.lastPlayed) + others.mapNotNull { it.lastPlayed }).maxOrNull(),
            favorite = p.favorite || others.any { it.favorite },
            coverPath = firstN(p.coverPath) { it.coverPath }, heroPath = firstN(p.heroPath) { it.heroPath },
            logoPath = firstN(p.logoPath) { it.logoPath }, iconPath = firstN(p.iconPath) { it.iconPath },
            description = first(p.description) { it.description }, developer = first(p.developer) { it.developer },
            publisher = first(p.publisher) { it.publisher },
            releaseDate = firstN(p.releaseDate) { it.releaseDate },
            genres = (p.genres + others.flatMap { it.genres }).distinct(), tags = (p.tags + others.flatMap { it.tags }).distinct(),
            collections = (p.collections + others.flatMap { it.collections }).distinct(),
            screenshots = (p.screenshots + others.flatMap { it.screenshots }).distinct(),
            rating = maxOf(p.rating, others.maxOf { it.rating }),
            status = if (p.status != PlayStatus.none) p.status else others.firstOrNull { it.status != PlayStatus.none }?.status ?: PlayStatus.none,
            achievementsDone = done.first, achievementsTotal = done.second,
            exePath = p.exePath?.takeIf { it.isNotBlank() } ?: others.firstNotNullOfOrNull { it.exePath?.takeIf { e -> e.isNotBlank() } },
            installDir = p.installDir?.takeIf { it.isNotBlank() } ?: others.firstNotNullOfOrNull { it.installDir?.takeIf { e -> e.isNotBlank() } },
            steamAppId = firstN(p.steamAppId) { it.steamAppId },
            notes = (listOf(p.notes) + others.map { it.notes }).filter { it.isNotBlank() }.distinct().joinToString("\n\n"),
            accentColor = firstN(p.accentColor) { it.accentColor },
        )
        val ids = others.map { it.id }.toSet()
        // Conserva cómo abrir cada copia: al jugar se preguntará por el launcher.
        val extra = others.flatMap { listOf(it.ownOpt()) + LaunchAlts.of(it.id) }
        LaunchAlts.set(primaryId, (LaunchAlts.of(primaryId) + extra).distinctBy { it.key }.filter { it.key != p.ownOpt().key })
        ids.forEach { LaunchAlts.set(it, emptyList()) }
        sessions = sessions.map { if (it.gameId in ids) it.copy(gameId = primaryId) else it }
        games = games.filterNot { it.id in ids }.map { if (it.id == primaryId) merged else it }
        if (selectedId in ids) selectedId = primaryId
        scope.launch { runCatching { Db.upsert(merged); ids.forEach { Db.moveSessions(it, primaryId); Db.delete(it) } } }
    }

    /** Pasa al juego siguiente/anterior de la lista visible. */
    fun step(delta: Int) {
        val flat = groups.flatMap { it.games }
        if (flat.isEmpty()) return
        val i = flat.indexOfFirst { it.id == selected?.id }.coerceAtLeast(0)
        selectedId = flat[(i + delta).mod(flat.size)].id
    }

    /** Juego aleatorio: prefiere instalados y sin terminar ni abandonar. */
    fun randomGame() {
        if (games.isEmpty()) return
        var pool = games.filter { it.installed && it.status != PlayStatus.completed && it.status != PlayStatus.dropped }
        if (pool.isEmpty()) pool = games
        val g = pool.random()
        selectedId = g.id
    }

    // ------------------------------------------------------------ jugar

    fun isRunning(id: String) = id in running

    /** Detecta en una sola pasada los juegos abiertos fuera de LibraShelf (Steam, escritorio…) para vigilarlos como «en juego». */
    fun externalRunning(): Set<String> {
        val cmds = ArrayList<String>()
        runCatching {
            ProcessHandle.allProcesses().use { stream ->
                for (ph in stream) ph.info().command().orElse(null)?.lowercase()?.let { cmds.add(it) }
            }
        }
        if (cmds.isEmpty()) return emptySet()
        return games.filterNot { it.id in running }.filter { g ->
            val dir = gameDir(g)?.replace('/', File.separatorChar)?.trimEnd(File.separatorChar)?.lowercase()?.plus(File.separator)
            val pkg = storePackage(g)?.lowercase()
            val extra = extraProcessNames(g)
            val key = (g.name + " " + (g.exePath ?: "")).lowercase()
            val minecraft = "minecraft" in key || "tlauncher" in key
            cmds.any { cmd ->
                (dir != null && cmd.startsWith(dir)) || (pkg != null && cmd.contains(pkg)) ||
                    extra.any { cmd.endsWith("\\$it") || cmd.endsWith("/$it") } ||
                    (minecraft && (cmd.endsWith("javaw.exe") || cmd.endsWith("java.exe")))
            }
        }.map { it.id }.toSet()
    }

    /** Inserta sesiones (p. ej. de los juegos de prueba) en memoria y base de datos. */
    fun importSessions(list: List<GameSession>) {
        sessions = (list + sessions).sortedByDescending { it.start }
        scope.launch { runCatching { list.forEach { Db.addSession(it.gameId, it.start, it.seconds) } } }
    }

    private fun setRunning(id: String, on: Boolean) {
        running = if (on) running + id else running - id
    }

    private fun markPlayed(id: String) {
        byId(id)?.let { update(it.copy(lastPlayed = System.currentTimeMillis())) }
    }

    private fun recordSession(id: String, startMs: Long, seconds: Long) {
        if (seconds >= 10) {
            sessions = listOf(GameSession(id, startMs, seconds)) + sessions
            scope.launch { runCatching { Db.addSession(id, startMs, seconds) } }
        }
    }

    private fun addPlayTime(id: String, startMs: Long, seconds: Long) {
        recordSession(id, startMs, seconds)
        byId(id)?.let { update(it.copy(playSeconds = it.playSeconds + seconds)) }
    }

    // ------------------------------------------------- vigilar juegos (Steam / Microsoft Store)

    private class WatchState(val started: Long = System.currentTimeMillis()) {
        @Volatile var seenAt: Long? = null
        @Volatile var lastAlive: Long = 0
        @Volatile var misses: Int = 0
        /** Procesos lanzados por LibraShelf y sus descendientes (launchers que abren java y se cierran). */
        val tracked: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    }

    private val watchJobs = ConcurrentHashMap<String, Job>()
    private val watchStates = ConcurrentHashMap<String, WatchState>()
    /** Variante (launcher) con la que se abrió cada juego, para vigilar sus procesos. */
    private val watchGames = ConcurrentHashMap<String, Game>()

    private fun gameDir(g: Game): String? =
        g.installDir?.takeIf { it.isNotBlank() }
            ?: g.exePath?.takeIf { it.isNotBlank() && !it.startsWith("shell:") }?.let { File(it).parent }

    /** Nombre del paquete de un juego de la Microsoft Store (sale de su ruta shell:AppsFolder). */
    private fun storePackage(g: Game): String? {
        val target = g.exePath ?: return null
        if (g.source != GameSource.msstore) return null
        return Regex("AppsFolder\\\\([^!_]+)_").find(target)?.groupValues?.get(1)
    }

    /** Juegos cuyo proceso real no está en su carpeta ni en su paquete (p. ej. Roblox abre su propio cliente). */
    private fun extraProcessNames(g: Game): List<String> {
        val key = (g.name + " " + (g.exePath ?: "")).lowercase()
        return buildList {
            if ("roblox" in key) { add("robloxplayerbeta.exe"); add("windows10universal.exe") }
            // Los navegadores no cuentan: los juegos web usan su propio perfil y se siguen por proceso, no por nombre de ejecutable.
            g.exePath?.takeIf { it.isNotBlank() && !it.startsWith("shell:") }?.let { p -> File(p).name.lowercase().takeIf { it !in setOf("chrome.exe", "msedge.exe", "brave.exe", "firefox.exe") }?.let { add(it) } }
        }
    }

    /** Procesos del juego: ejecutables dentro de su carpeta o dentro del paquete de la Store. */
    private fun processesOf(g: Game): List<ProcessHandle> {
        val dir = gameDir(g)?.replace('/', File.separatorChar)?.trimEnd(File.separatorChar)?.lowercase()?.plus(File.separator)
        val pkg = storePackage(g)?.lowercase()
        val extra = extraProcessNames(g)
        val tracked = watchStates[g.id]?.tracked
        val key = (g.name + " " + (g.exePath ?: "")).lowercase()
        val minecraft = "minecraft" in key || "tlauncher" in key
        if (dir == null && pkg == null && extra.isEmpty() && tracked.isNullOrEmpty() && !minecraft) return emptyList()
        // Los descendientes de lo que lanzamos también cuentan (aunque el launcher ya se haya cerrado).
        if (tracked != null) ProcessHandle.allProcesses().forEach { h ->
            val par = h.parent().orElse(null)
            if (par != null && par.pid() in tracked) tracked.add(h.pid())
        }
        return ProcessHandle.allProcesses().filter { h ->
            if (tracked != null && h.pid() in tracked) return@filter true
            val info = h.info()
            val cmd = info.command().orElse(null)?.lowercase() ?: return@filter false
            (dir != null && cmd.startsWith(dir)) || (pkg != null && cmd.contains(pkg)) ||
                extra.any { cmd.endsWith("\\$it") || cmd.endsWith("/$it") } ||
                (minecraft && (cmd.endsWith("javaw.exe") || cmd.endsWith("java.exe")) &&
                    (info.commandLine().orElse("") + " " + info.arguments().map { it.joinToString(" ") }.orElse("")).lowercase().contains(".minecraft"))
        }.toList()
    }

    /** Marca el juego como en ejecución y vigila hasta que se cierre (tolera relanzamientos y launchers). */
    private suspend fun startWatch(id: String, root: ProcessHandle? = null) {
        val game = watchGames[id] ?: byId(id) ?: return
        watchJobs.remove(id)?.cancel()
        val st = WatchState()
        watchStates[id] = st
        if (root != null) { st.tracked.add(root.pid()); st.seenAt = st.started; st.lastAlive = st.started }
        withContext(Dispatchers.Main) { setRunning(id, true) }
        val isStore = game.source == GameSource.msstore
        val startWait = if (isStore) 240_000L else 90_000L
        watchJobs[id] = scope.launch {
            while (isActive) {
                delay(2000)
                val g = watchGames[id] ?: byId(id) ?: break
                val alive = runCatching { processesOf(g).isNotEmpty() }.getOrDefault(true)
                val now = System.currentTimeMillis()
                if (alive) {
                    if (st.seenAt == null) st.seenAt = now
                    st.lastAlive = now
                    continue
                }
                val seen = st.seenAt
                if (seen == null) { if (now - st.started < startWait) continue else break }
                // Margen para launchers que se cierran y abren el juego después; corto si ya llevaba un rato jugando.
                val ranFor = st.lastAlive - seen
                val grace = when {
                    isStore -> 60_000L
                    root != null && ranFor < 90_000L -> 60_000L
                    root != null -> 3_000L
                    else -> 8_000L
                }
                if (now - st.lastAlive < grace) continue
                break
            }
            finishWatch(id)
        }
    }

    /** Cierra el seguimiento: suma el tiempo jugado al total y guarda la sesión (Steam lo reconcilia luego con max()). */
    private suspend fun finishWatch(id: String) {
        val st = watchStates.remove(id) ?: return
        watchGames.remove(id)
        watchJobs.remove(id)
        val g = byId(id)
        withContext(NonCancellable + Dispatchers.Main) {
            setRunning(id, false)
            val seen = st.seenAt
            if (seen != null && g != null) {
                val secs = (st.lastAlive - seen) / 1000
                addPlayTime(id, seen, secs)
            }
        }
        if (st.seenAt != null && g != null) runHook(g.postExit, gameDir(g)?.let { File(it) }, wait = false)
        if (st.seenAt != null && g != null && SaveBackups.auto(id)) withContext(Dispatchers.IO) { runCatching { SaveBackups.autoBackup(id) } }
    }

    /** Divide los argumentos respetando las comillas. */
    private fun splitArgs(s: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote = false
        for (c in s) {
            when {
                c == '"' -> quote = !quote
                c.isWhitespace() && !quote -> if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /** Separa por espacios respetando comillas, pero dejándolas en cada token. */
    private fun splitRaw(s: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote = false
        for (c in s) {
            when {
                c == '"' -> { quote = !quote; cur.append(c) }
                c.isWhitespace() && !quote -> if (cur.isNotEmpty()) { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    private fun runHook(cmd: String, dir: File?, wait: Boolean) {
        if (cmd.isBlank()) return
        runCatching {
            val isWin = System.getProperty("os.name").lowercase().contains("win")
            val pb = if (isWin) ProcessBuilder("cmd", "/c", cmd) else ProcessBuilder("sh", "-c", cmd)
            dir?.let { pb.directory(it) }
            val p = pb.start()
            if (wait) p.waitFor()
        }
    }

    /** Lanza el juego. Steam: `steam://run/<appid>`; manual: ejecuta el archivo. */
    fun launch(id: String) {
        val g = byId(id) ?: return
        if (isRunning(id)) return
        // Juego en varios launchers: pregunta cuál abrir.
        val opts = launchOptions(g)
        if (opts.size > 1) {
            // Si marcaste "no preguntar", se abre siempre con el launcher que elegiste.
            val saved = LaunchPrefs.get(id)?.let { k -> opts.firstOrNull { it.key == k } }
            if (saved != null) { launchWith(id, saved); return }
            launchChoice = id; return
        }
        launchVariant(id, g)
    }

    /** Abre el juego con el launcher elegido. */
    fun launchWith(id: String, opt: LaunchOpt) {
        val g = byId(id) ?: return
        launchChoice = null
        launchVariant(id, g.copy(source = opt.source, exePath = opt.exePath, installDir = opt.installDir,
            steamAppId = opt.steamAppId, launchArgs = opt.args))
    }

    private fun launchVariant(id: String, game: Game) {
        if (isRunning(id)) return
        watchGames[id] = game
        setRunning(id, true) // el botón cambia a "Detener" al instante
        scope.launch {
            val dir = game.exePath?.takeIf { it.isNotBlank() && !it.startsWith("shell:") }
                ?.let { File(it).parentFile }
            runHook(game.preLaunch, dir, wait = true)

            val target = game.exePath
            if (game.source == GameSource.msstore && target != null && target.startsWith("shell:")) {
                runCatching { ProcessBuilder("explorer.exe", target).start() }
                    .onFailure { failLaunch(id, "No se pudo abrir el juego: ${it.message}") }
                    .onSuccess { withContext(Dispatchers.Main) { markPlayed(id) }; startWatch(id) }
                return@launch
            }
            if (game.source == GameSource.steam && game.steamAppId != null) {
                // explorer.exe entrega el protocolo steam:// directo a Steam (Desktop.browse lo mandaba al navegador).
                val ok = runCatching { ProcessBuilder("explorer.exe", "steam://run/${game.steamAppId}").start() }.isSuccess
                if (!ok) failLaunch(id, "No se pudo abrir Steam.") else { withContext(Dispatchers.Main) { markPlayed(id) }; startWatch(id) }
                return@launch
            }
            // Juegos emulados (como Playnite): emulador + ROM se resuelven al lanzar, con el emulador actual.
            val emuCmd = EmuLaunch.resolve(game)
            if (emuCmd != null) EmuLaunch.problem(game)?.let { failLaunch(id, it); return@launch }
            val exe = emuCmd?.first ?: game.exePath
            if (exe.isNullOrBlank()) { failLaunch(id, "Este juego no tiene ejecutable. Edítalo y añade la ruta."); return@launch }
            val file = File(exe)
            if (!file.exists()) { failLaunch(id, "No se encuentra el archivo:\n$exe"); return@launch }

            // Los tokens conservan sus comillas (como la línea de comandos cruda de Playnite).
            val args = if (emuCmd != null) splitRaw(emuCmd.second) else splitArgs(game.launchArgs)
            val started = System.currentTimeMillis()
            val logFile = runCatching {
                File(AppPaths.dataDir, "launch_logs").also { it.mkdirs() }.resolve(id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".log")
            }.getOrNull()
            val cmdLine = (listOf(exe) + args).joinToString(" ") { if (' ' in it && !it.startsWith("\"")) "\"$it\"" else it }
            val process = try {
                val pb = ProcessBuilder(Compat.wrap(id, listOf(exe) + args, file.parentFile?.absolutePath)).directory(file.parentFile).redirectErrorStream(true)
                Compat.env(id).forEach { (k, v) -> pb.environment()[k] = v }
                if (logFile != null) pb.redirectOutput(logFile) else pb.redirectOutput(ProcessBuilder.Redirect.DISCARD)
                pb.start()
            } catch (e: Exception) {
                failLaunch(id, "No se pudo lanzar: ${e.message}\n$cmdLine"); return@launch
            }
            procs[id] = process
            withContext(Dispatchers.Main) { markPlayed(id) }
            // Vigila el proceso y sus hijos: muchos launchers (TLauncher, etc.) abren java y se cierran.
            startWatch(id, process.toHandle())
            process.waitFor()
            procs.remove(id)
            val code = runCatching { process.exitValue() }.getOrDefault(0)
            if (code != 0 && System.currentTimeMillis() - started < 8000) {
                val tail = runCatching { logFile?.readLines()?.takeLast(6)?.joinToString("\n") }.getOrNull().orEmpty()
                delay(300)
                if (processesOf(game).isEmpty()) {
                    failLaunch(id, "El programa se cerró enseguida (código $code).\n$cmdLine" + if (tail.isNotBlank()) "\n\n$tail" else "")
                }
            }
            return@launch
        }
    }

    fun stop(id: String) {
        procs[id]?.let { p ->
            runCatching { p.toHandle().descendants().forEach { it.destroyForcibly() }; p.destroyForcibly() }
        }
        val g = watchGames[id] ?: byId(id) ?: return
        if (!watchStates.containsKey(id) && procs[id] == null) { setRunning(id, false); return }
        if (watchStates.containsKey(id)) scope.launch {
            // Mata lo que quede y comprueba rápido; en cuanto no hay procesos, se cierra el seguimiento.
            repeat(30) {
                val hs = processesOf(g)
                if (hs.isEmpty()) {
                    watchJobs.remove(id)?.cancel()
                    watchStates[id]?.let { if (it.seenAt != null) it.lastAlive = System.currentTimeMillis() }
                    finishWatch(id)
                    return@launch
                }
                hs.forEach { h -> runCatching { h.descendants().forEach { it.destroyForcibly() }; h.destroyForcibly() } }
                delay(150)
            }
        }
    }

    private suspend fun fail(msg: String) = withContext(Dispatchers.Main) { message = msg }
    private suspend fun failLaunch(id: String, msg: String) = withContext(Dispatchers.Main) { setRunning(id, false); message = msg }
}


/** Valor ordenable de la fecha de lanzamiento (ms; 0 si no hay). Acepta Long en ms o texto con fecha/año. */
fun releaseKey(v: Any?): Long = when (v) {
    null -> 0L
    is Number -> v.toLong().coerceAtLeast(0L)
    else -> {
        val t = v.toString()
        val full = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})").find(t)
        val year = Regex("(19|20)\\d{2}").find(t)?.value?.toIntOrNull()
        runCatching {
            when {
                full != null -> java.time.LocalDate.of(full.groupValues[1].toInt(), full.groupValues[2].toInt(), full.groupValues[3].toInt())
                year != null -> java.time.LocalDate.of(year, 1, 1)
                else -> null
            }?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli() ?: 0L
        }.getOrDefault(0L)
    }
}

enum class DateSort(val label: String) {
    releaseNew("Lanzamiento: más nuevos"), releaseOld("Lanzamiento: más antiguos"),
    playedOld("Último juego: más antiguo"), neverPlayed("Nunca jugados primero");
    fun apply(list: List<Game>): List<Game> = when (this) {
        releaseNew -> list.sortedByDescending { releaseKey(it.releaseDate) }
        releaseOld -> list.sortedWith(compareBy<Game> { releaseKey(it.releaseDate) == 0L }.thenBy { releaseKey(it.releaseDate) })
        playedOld -> list.sortedWith(compareBy<Game> { (it.lastPlayed ?: 0L) == 0L }.thenBy { it.lastPlayed ?: 0L })
        neverPlayed -> list.sortedWith(compareBy<Game> { (it.lastPlayed ?: 0L) != 0L }.thenBy { it.name.lowercase() })
    }
}
