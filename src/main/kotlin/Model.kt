
enum class GameSource(val label: String) {
    steam("Steam"), manual("Manual"), epic("Epic Games"), gog("GOG"), msstore("Microsoft Store")
}

enum class LaunchRunner(val label: String) { native("Nativo"), wine("Wine (Linux)") }

enum class PlayStatus(val label: String) {
    none("Sin estado"), playing("Jugando"), completed("Completado"),
    backlog("Pendiente"), dropped("Abandonado")
}

/** Mismo modelo y columnas que la versión Flutter (DB versión 10). */
data class Game(
    val id: String,
    val name: String,
    val source: GameSource = GameSource.manual,
    val steamAppId: Int? = null,
    val steamGridDbId: Int? = null,
    val coverPath: String? = null,
    val heroPath: String? = null,
    val logoPath: String? = null,
    val iconPath: String? = null,
    val category: String? = null,
    val description: String = "",
    val developer: String = "",
    val publisher: String = "",
    val releaseDate: Long? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val installed: Boolean = true,
    val playSeconds: Long = 0,
    val lastPlayed: Long? = null,
    val achievementsDone: Int = 0,
    val achievementsTotal: Int = 0,
    val reviews: String? = null,
    val exePath: String? = null,
    val launchArgs: String = "",
    val runner: LaunchRunner = LaunchRunner.native,
    val installDir: String? = null,
    val status: PlayStatus = PlayStatus.none,
    val logoScale: Double = 1.0,
    val logoDx: Double = 0.0,
    val logoDy: Double = 0.06,
    val notes: String = "",
    val rating: Int = 0,
    val collections: List<String> = emptyList(),
    val screenshots: List<String> = emptyList(),
    val preLaunch: String = "",
    val postExit: String = "",
    val ttbHastily: Int = 0,
    val ttbNormally: Int = 0,
    val ttbCompletely: Int = 0,
    val accentColor: Int? = null,
    val newgroundsAppId: String = "",
    val newgroundsSession: String = "",
)

data class GameSession(val gameId: String, val start: Long, val seconds: Long)

data class GameGroup(val title: String, val games: List<Game>)

enum class LibraryFilter(val label: String) {
    all("Todos"), installed("Instalados"), steam("Steam"), epic("Epic"),
    gog("GOG"), msstore("Microsoft Store"), manual("Manual")
}

enum class LibrarySort(val label: String) { byName("Nombre"), recent("Reciente"), playTime("Tiempo jugado") }

fun formatHours(seconds: Long): String {
    if (seconds <= 0) return "0 min"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return when {
        h >= 10 -> "$h h"
        h > 0 -> "$h h $m min"
        else -> "$m min"
    }
}

fun formatAgo(epochMs: Long?): String {
    if (epochMs == null) return "Nunca"
    val secs = (System.currentTimeMillis() - epochMs) / 1000
    val days = secs / 86400
    return when {
        secs < 60 -> "Ahora mismo"
        secs < 3600 -> "hace ${secs / 60} min"
        secs < 86400 -> "hace ${secs / 3600} h"
        days == 1L -> "ayer"
        days < 7 -> "hace $days días"
        days < 30 -> "hace ${days / 7} sem"
        days < 365 -> "hace ${days / 30} meses"
        else -> "hace ${days / 365} años"
    }
}


private val monthsEs = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

fun formatDayMonth(epochMs: Long?): String {
    if (epochMs == null) return "—"
    val d = java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    return "${d.dayOfMonth} ${monthsEs[d.monthValue - 1]}"
}

fun formatHoursMinutes(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h == 0L) "$m min" else "$h h · $m min"
}

fun hoursText(seconds: Long): String = "%.1f h".format(seconds / 3600.0).replace('.', ',')

/** Progreso hacia el siguiente hito de HowLongToBeat, en porcentaje (texto corto). */
fun beatHint(g: Game): String {
    val played = g.playSeconds
    fun pct(target: Int) = "${(played * 100 / target).toInt().coerceIn(0, 99)} %"
    return when {
        g.ttbHastily > 0 && played < g.ttbHastily -> "${pct(g.ttbHastily)} · historia"
        g.ttbNormally > g.ttbHastily && played < g.ttbNormally -> "${pct(g.ttbNormally)} · extras"
        g.ttbCompletely > 0 && played < g.ttbCompletely -> "${pct(g.ttbCompletely)} · 100 %"
        else -> "100 %"
    }
}
