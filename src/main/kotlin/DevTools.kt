@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/** Ajustes del modo desarrollador. */
object DevSettings {
    var enabled by mutableStateOf(Prefs.bool("devMode", false))
        private set

    fun update(on: Boolean) {
        enabled = on
        Prefs.put("devMode", on)
    }
}

private const val DEMO_PREFIX = "demo-"

private class Demo(
    val steamId: Int, val name: String, val dev: String, val genres: List<String>,
    val hours: Double, val daysAgo: Int?, val status: PlayStatus, val fav: Boolean,
    val category: String?, val desc: String, val reviews: String?, val ach: Pair<Int, Int>,
    val ttb: Triple<Int, Int, Int>,
)

private fun h(x: Int) = x * 3600

private val demoList = listOf(
    Demo(620, "Portal 2", "Valve", listOf("Puzzle", "Un jugador"), 14.8, 60, PlayStatus.completed, true, "Puzzle",
        "Un juego de puzles en primera persona con portales, humor y una historia memorable.", "Metacritic 95", 38 to 51, Triple(h(8), h(10), h(14))),
    Demo(1145360, "Hades", "Supergiant Games", listOf("Roguelike", "Acción"), 31.0, 30, PlayStatus.playing, true, "Acción",
        "Escapa del inframundo en este roguelike de acción con una narrativa que evoluciona en cada intento.", "Metacritic 93", 20 to 49, Triple(h(22), h(47), h(95))),
    Demo(504230, "Celeste", "Maddy Makes Games", listOf("Plataformas", "Indie"), 12.6, 150, PlayStatus.completed, false, "Indie",
        "Sube la montaña Celeste en este plataformas de precisión con una historia muy humana.", "Metacritic 92", 31 to 32, Triple(h(8), h(13), h(36))),
    Demo(367520, "Hollow Knight", "Team Cherry", listOf("Metroidvania", "Indie"), 55.3, 120, PlayStatus.playing, true, "Indie",
        "Explora un vasto reino de insectos en ruinas en este metroidvania dibujado a mano.", "Metacritic 90", 30 to 63, Triple(h(26), h(41), h(64))),
    Demo(105600, "Terraria", "Re-Logic", listOf("Sandbox", "Aventura"), 210.7, 180, PlayStatus.none, false, "Sandbox",
        "Cava, construye, lucha y explora en un mundo 2D infinito lleno de secretos.", "Metacritic 83", 100 to 115, Triple(h(40), h(100), h(200))),
    Demo(413150, "Stardew Valley", "ConcernedApe", listOf("Simulación", "Indie"), 0.0, null, PlayStatus.backlog, false, null,
        "Hereda la granja de tu abuelo y construye una nueva vida en el pueblo.", "Metacritic 89", 0 to 49, Triple(h(52), h(97), h(165))),
    Demo(391540, "Undertale", "tobyfox", listOf("Indie", "Rol"), 7.5, 20, PlayStatus.completed, true, "Indie",
        "El juego de rol donde no tienes que destruir a nadie.", "Metacritic 92", 12 to 12, Triple(h(6), h(7), h(9))),
    Demo(379720, "DOOM", "id Software", listOf("Shooter", "Acción"), 42.5, 2, PlayStatus.playing, true, "Acción",
        "Rápido, brutal y sin descanso: el regreso del shooter clásico.", "Metacritic 85", 40 to 54, Triple(h(11), h(13), h(18))),
    Demo(550, "Left 4 Dead 2", "Valve", listOf("Cooperativo", "Shooter"), 118.0, 1, PlayStatus.none, true, "Cooperativo",
        "Sobrevive con tres amigos a hordas de infectados en cuatro campañas.", "Metacritic 89", 17 to 101, Triple(h(9), h(12), h(25))),
    Demo(292030, "The Witcher 3: Wild Hunt", "CD PROJEKT RED", listOf("Rol", "Mundo abierto"), 0.5, 400, PlayStatus.dropped, false, null,
        "Una cacería monstruosa en un enorme mundo abierto lleno de decisiones.", "Metacritic 93", 5 to 78, Triple(h(51), h(103), h(173))),
    Demo(374320, "DARK SOULS III", "FromSoftware", listOf("Rol", "Acción"), 3.2, 90, PlayStatus.backlog, false, null,
        "Desafiante y oscuro: el cierre de la saga que definió un género.", "Metacritic 89", 2 to 43, Triple(h(30), h(49), h(97))),
    Demo(1091500, "Cyberpunk 2077", "CD PROJEKT RED", listOf("Rol", "Mundo abierto"), 0.0, null, PlayStatus.none, false, null,
        "Un RPG de acción en Night City, una megalópolis obsesionada con el poder y la moda.", "Metacritic 86", 0 to 44, Triple(h(26), h(63), h(109))),
)

/** Añade juegos de ejemplo (portadas de la CDN de Steam; ids "demo-*"). Devuelve cuántos añadió. */
fun Library.addDemoGames(): Int {
    var n = 0
    val now = System.currentTimeMillis()
    demoList.forEach { d ->
        val id = DEMO_PREFIX + d.steamId
        if (byId(id) != null) return@forEach
        add(
            Game(
                id = id,
                name = d.name,
                source = GameSource.manual,
                steamAppId = d.steamId,
                category = d.category,
                description = d.desc,
                developer = d.dev,
                publisher = d.dev,
                genres = d.genres,
                tags = listOf("Demo"),
                favorite = d.fav,
                playSeconds = (d.hours * 3600).toLong(),
                lastPlayed = d.daysAgo?.let { now - it * 86_400_000L },
                achievementsDone = d.ach.first,
                achievementsTotal = d.ach.second,
                reviews = d.reviews,
                status = d.status,
                collections = listOf("Juegos de prueba"),
                ttbHastily = d.ttb.first,
                ttbNormally = d.ttb.second,
                ttbCompletely = d.ttb.third,
            )
        )
        n++
        // Sesiones de ejemplo repartidas por los últimos meses
        if (d.hours > 0) {
            val rnd = java.util.Random(d.steamId.toLong())
            val list = (0 until 8).map {
                val daysBack = rnd.nextInt(150)
                GameSession(id, now - daysBack * 86_400_000L - rnd.nextInt(40_000_000), 1800L + rnd.nextInt(9000))
            } + (0 until 3).map { GameSession(id, now - it * 86_400_000L - 3_600_000L, 2400L + rnd.nextInt(5000)) }
            importSessions(list)
        }
    }
    return n
}

fun Library.demoCount() = games.count { it.id.startsWith(DEMO_PREFIX) }

fun Library.removeDemoGames(): Int {
    val ids = games.filter { it.id.startsWith(DEMO_PREFIX) }.map { it.id }
    ids.forEach { remove(it); LaunchAlts.set(it, emptyList()); LaunchPrefs.set(it, null) }
    return ids.size
}

/** Crea juegos repetidos de varios launchers (ids "demo-dup-*") para probar la detección y la fusión. */
fun Library.addDuplicateDemos(): Int {
    fun g(id: String, name: String, src: GameSource, steam: Int? = null, secs: Long = 0, exe: String? = null) =
        Game(id = "demo-dup-$id", name = name, source = src, steamAppId = steam, playSeconds = secs, exePath = exe,
            tags = listOf("Demo"), collections = listOf("Juegos de prueba"), lastPlayed = if (secs > 0) System.currentTimeMillis() - 86_400_000L else null)
    val list = listOf(
        g("alpha-steam", "Prueba Alpha", GameSource.steam, steam = 620, secs = 3600 * 5),
        g("alpha-epic", "Prueba Alpha™", GameSource.epic, secs = 3600 * 2, exe = "C:\\Falso\\Epic\\alpha.exe"),
        g("alpha-manual", "prueba alpha", GameSource.manual, secs = 1800, exe = "C:\\Falso\\Manual\\alpha.exe"),
        g("beta-epic", "Prueba Beta Deluxe Edition", GameSource.epic, secs = 3600 * 8, exe = "C:\\Falso\\Epic\\beta.exe"),
        g("beta-gog", "Prueba Beta", GameSource.gog, secs = 3600, exe = "C:\\Falso\\GOG\\beta.exe"),
    )
    var n = 0
    list.forEach { if (byId(it.id) == null) { add(it); n++ } }
    return n
}

/** Crea un juego ya fusionado con 3 launchers (Epic, GOG y manual) para probar el diálogo de "¿Dónde quieres jugar?". */
fun Library.addMultiLauncherDemo(): String {
    val id = "demo-multi"
    if (byId(id) == null) add(Game(id = id, name = "Prueba Multi-launcher", source = GameSource.epic, exePath = "C:\\Falso\\Epic\\multi.exe",
        steamAppId = 1145360, tags = listOf("Demo"), collections = listOf("Juegos de prueba")))
    LaunchAlts.set(id, listOf(
        LaunchOpt(GameSource.gog, "C:\\Falso\\GOG\\multi.exe", null, null, ""),
        LaunchOpt(GameSource.manual, "C:\\Falso\\Manual\\multi.exe", null, null, ""),
    ))
    return id
}
