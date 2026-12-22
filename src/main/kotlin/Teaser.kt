import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Modo teaser (Modo desarrollador): oculta tu biblioteca real y muestra juegos populares de ejemplo (PC y emulados).
 * No escribe nada en la base de datos mientras está activo, así que tus juegos reales no se tocan.
 */
object Teaser {
    private var state by mutableStateOf(Prefs.bool("teaser", false))
    var enabled: Boolean
        get() = state
        set(v) { state = v; Prefs.put("teaser", v) }

    private fun libretro(system: String, name: String): String =
        "https://thumbnails.libretro.com/" + (system + "/Named_Boxarts/" + name + ".png").replace(" ", "%20")

    private const val DAY = 86_400_000L
    private const val H = 3600L

    private fun pc(
        id: Int, name: String, dev: String, genres: List<String>, hours: Int, ago: Int?, year: Int,
        source: GameSource = GameSource.steam, ach: Pair<Int, Int> = 0 to 0, fav: Boolean = false,
        status: PlayStatus = PlayStatus.none, rating: Int = 0, desc: String = "",
    ): Game {
        val now = System.currentTimeMillis()
        return Game(
            id = "teaser-$id", name = name, source = source, steamAppId = id,
            developer = dev, publisher = dev, genres = genres, tags = genres,
            description = desc, favorite = fav, playSeconds = hours * H,
            lastPlayed = ago?.let { now - it * DAY }, achievementsDone = ach.first, achievementsTotal = ach.second,
            status = status, rating = rating,
            releaseDate = java.time.LocalDate.of(year, 6, 1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            installed = true,
        )
    }

    private fun emu(
        key: String, name: String, system: String, platform: String, box: String, hours: Int, ago: Int?, year: Int,
        genres: List<String>, fav: Boolean = false, status: PlayStatus = PlayStatus.none, rating: Int = 0,
    ): Game {
        val now = System.currentTimeMillis()
        return Game(
            id = "teaser-emu-$key", name = name, source = GameSource.manual,
            coverPath = libretro(system, box), category = platform,
            genres = genres, tags = listOf(platform) + genres, favorite = fav,
            playSeconds = hours * H, lastPlayed = ago?.let { now - it * DAY },
            status = status, rating = rating, installed = true,
            releaseDate = java.time.LocalDate.of(year, 6, 1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
    }

    fun games(): List<Game> = listOf(
        pc(1245620, "ELDEN RING", "FromSoftware", listOf("RPG", "Acción"), 186, 0, 2022, ach = 38 to 42, fav = true, status = PlayStatus.playing, rating = 5),
        pc(1091500, "Cyberpunk 2077", "CD PROJEKT RED", listOf("RPG", "Mundo abierto"), 94, 1, 2020, ach = 31 to 44, fav = true, rating = 4),
        pc(292030, "The Witcher 3: Wild Hunt", "CD PROJEKT RED", listOf("RPG", "Mundo abierto"), 212, 6, 2015, GameSource.gog, 78 to 78, true, PlayStatus.completed, 5),
        pc(1086940, "Baldur's Gate 3", "Larian Studios", listOf("RPG", "Estrategia"), 143, 2, 2023, ach = 52 to 54, fav = true, status = PlayStatus.playing, rating = 5),
        pc(1145360, "Hades", "Supergiant Games", listOf("Roguelike", "Acción"), 71, 4, 2020, ach = 49 to 49, status = PlayStatus.completed, rating = 5),
        pc(367520, "Hollow Knight", "Team Cherry", listOf("Metroidvania", "Indie"), 58, 9, 2017, ach = 63 to 63, fav = true, status = PlayStatus.completed, rating = 5),
        pc(782330, "DOOM Eternal", "id Software", listOf("Shooter", "Acción"), 36, 3, 2020, ach = 40 to 50, rating = 4),
        pc(379720, "DOOM", "id Software", listOf("Shooter", "Acción"), 22, 12, 2016, ach = 30 to 54, rating = 4),
        pc(1174180, "Red Dead Redemption 2", "Rockstar Games", listOf("Acción", "Mundo abierto"), 118, 15, 2019, GameSource.epic, 36 to 52, status = PlayStatus.backlog, rating = 5),
        pc(413150, "Stardew Valley", "ConcernedApe", listOf("Simulación", "Indie"), 240, 1, 2016, ach = 40 to 49, fav = true, status = PlayStatus.playing, rating = 5),
        pc(620, "Portal 2", "Valve", listOf("Puzles", "Aventura"), 19, 30, 2011, ach = 51 to 51, status = PlayStatus.completed, rating = 5),
        pc(220, "Half-Life 2", "Valve", listOf("Shooter", "Aventura"), 24, 45, 2004, ach = 33 to 33, status = PlayStatus.completed, rating = 5),
        pc(730, "Counter-Strike 2", "Valve", listOf("Shooter", "Multijugador"), 640, 0, 2012, ach = 0 to 0, rating = 4),
        pc(374320, "DARK SOULS III", "FromSoftware", listOf("RPG", "Acción"), 88, 20, 2016, ach = 25 to 43, rating = 5),
        pc(814380, "Sekiro: Shadows Die Twice", "FromSoftware", listOf("Acción", "Aventura"), 64, 18, 2019, ach = 28 to 34, status = PlayStatus.dropped, rating = 4),
        pc(504230, "Celeste", "Maddy Makes Games", listOf("Plataformas", "Indie"), 31, 25, 2018, ach = 32 to 32, status = PlayStatus.completed, rating = 5),
        pc(632470, "Disco Elysium", "ZA/UM", listOf("RPG", "Narrativa"), 46, 40, 2019, GameSource.gog, 20 to 26, rating = 5),
        pc(105600, "Terraria", "Re-Logic", listOf("Aventura", "Sandbox"), 130, 8, 2011, ach = 66 to 115, rating = 5),
        pc(1593500, "God of War", "Santa Monica Studio", listOf("Acción", "Aventura"), 41, 10, 2018, ach = 37 to 41, status = PlayStatus.completed, rating = 5),
        pc(2050650, "Resident Evil 4", "CAPCOM", listOf("Terror", "Acción"), 28, 5, 2023, ach = 22 to 43, status = PlayStatus.playing, rating = 4),
        // Emulados
        emu("smw", "Super Mario World", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Super Mario World (USA)", 17, 2, 1990, listOf("Plataformas"), fav = true, status = PlayStatus.completed, rating = 5),
        emu("alttp", "The Legend of Zelda: A Link to the Past", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Legend of Zelda, The - A Link to the Past (USA)", 22, 7, 1991, listOf("Aventura"), fav = true, rating = 5),
        emu("smetroid", "Super Metroid", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Super Metroid (Japan, USA) (En,Ja)", 11, 14, 1994, listOf("Metroidvania"), status = PlayStatus.completed, rating = 5),
        emu("ct", "Chrono Trigger", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Chrono Trigger (USA)", 29, 3, 1995, listOf("RPG"), status = PlayStatus.playing, rating = 5),
        emu("sm64", "Super Mario 64", "Nintendo - Nintendo 64", "Nintendo 64", "Super Mario 64 (USA)", 14, 11, 1996, listOf("Plataformas"), rating = 5),
        emu("ff7", "Final Fantasy VII", "Sony - PlayStation", "PlayStation", "Final Fantasy VII (USA) (Disc 1)", 52, 4, 1997, listOf("RPG"), status = PlayStatus.backlog, rating = 5),
        emu("sotn", "Castlevania: Symphony of the Night", "Sony - PlayStation", "PlayStation", "Castlevania - Symphony of the Night (USA)", 18, 16, 1997, listOf("Metroidvania"), rating = 5),
        emu("emerald", "Pokémon Emerald", "Nintendo - Game Boy Advance", "Game Boy Advance", "Pokemon - Emerald Version (USA, Europe)", 76, 1, 2004, listOf("RPG"), fav = true, status = PlayStatus.playing, rating = 5),
        emu("sonic", "Sonic the Hedgehog", "Sega - Mega Drive - Genesis", "Mega Drive", "Sonic the Hedgehog (USA, Europe)", 6, 33, 1991, listOf("Plataformas"), rating = 4),
    )

    fun sessions(): List<GameSession> {
        val now = System.currentTimeMillis()
        val g = games().filter { it.lastPlayed != null }
        return (0 until 60).map { i ->
            val game = g[(i * 7) % g.size]
            GameSession(game.id, now - (i % 28) * DAY - (i % 5) * 3_600_000L, 1800L + (i * 937L) % 7200L)
        }
    }
}
