<p align="center">
  <a href="https://github.com/mdipazzz/LibraShelf/releases/latest">
    <img src="docs/assets/icon.png" alt="LibraShelf" width="128" height="128" />
  </a>
</p>

<h1 align="center">LibraShelf</h1>

<h3 align="center">All your games, in one place</h3>

<p align="center">
  <a href="https://github.com/mdipazzz/LibraShelf/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/mdipazzz/LibraShelf?style=for-the-badge&label=Release&color=6750A4"></a>
  <a href="https://github.com/mdipazzz/LibraShelf/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/mdipazzz/LibraShelf/total?style=for-the-badge&label=Downloads&color=625B71"></a>
  <a href="https://github.com/mdipazzz/LibraShelf/releases"><img alt="Nightly" src="https://img.shields.io/github/v/release/mdipazzz/LibraShelf?include_prereleases&style=for-the-badge&label=Nightly&color=7D5260"></a>
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Compose%20Multiplatform-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white">
  <img alt="Windows" src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078D4?style=for-the-badge&logo=windows&logoColor=white">
</p>

<p align="center">
  <b><a href="#download">Download</a></b> ·
  <b><a href="#features">Features</a></b> ·
  <b><a href="#build-from-source">Build</a></b> ·
  <b><a href="#community--support">Support</a></b> ·
  <a href="README.es.md">Español</a>
</p>

> [!WARNING]
> **This project is "vibecoded":** most of the code was written by an AI (Claude) from my instructions, and I test and fix it as I go. It has not gone through a professional code review and has no automated tests, so there may be bugs, security issues or unexpected behavior. Use it at your own risk.

> [!NOTE]
> **Nightly** builds are published automatically and are not tested by hand. If you want stability, always use the **stable** release.

---

## About

LibraShelf brings your **Steam, Epic, GOG, Microsoft Store, Ubisoft and EA** games into a single app, together with emulators and any game you add by hand. It downloads covers, logos and descriptions for you, shows your achievements, installs mods, backs up your saves, and has a fullscreen mode made for playing with a controller from the couch.

The design follows **Material 3 Expressive**: the interface colors come from each game's cover art, and everything moves with smooth animations.

---

## Screenshots

<table>
<tr>
<td align="center" width="33%"><a href="docs/screenshots/inicio.png"><img src="docs/screenshots/inicio.png" alt="Home"></a><br><b>Home</b></td>
<td align="center" width="33%"><a href="docs/screenshots/biblioteca.png"><img src="docs/screenshots/biblioteca.png" alt="Library"></a><br><b>Library</b></td>
<td align="center" width="33%"><a href="docs/screenshots/detalle.png"><img src="docs/screenshots/detalle.png" alt="Game details"></a><br><b>Game details</b></td>
</tr>
<tr>
<td align="center"><a href="docs/screenshots/tv.png"><img src="docs/screenshots/tv.png" alt="TV mode"></a><br><b>Fullscreen (TV) mode</b></td>
<td align="center"><a href="docs/screenshots/mods.png"><img src="docs/screenshots/mods.png" alt="Mods"></a><br><b>Installed mods</b></td>
<td align="center"><a href="docs/screenshots/estadisticas.png"><img src="docs/screenshots/estadisticas.png" alt="Statistics"></a><br><b>Statistics</b></td>
</tr>
<tr>
<td align="center"><a href="docs/screenshots/descargas.png"><img src="docs/screenshots/descargas.png" alt="Downloads"></a><br><b>Downloads</b></td>
<td align="center"><a href="docs/screenshots/paleta.png"><img src="docs/screenshots/paleta.png" alt="Command palette"></a><br><b>Command palette</b></td>
<td align="center"><a href="docs/screenshots/ajustes.png"><img src="docs/screenshots/ajustes.png" alt="Settings"></a><br><b>Settings</b></td>
</tr>
</table>

---

## Features

<table>
<tr>
<td width="50%" valign="top">

**🎨 Expressive design**
- Material 3 Expressive with shapes and motion
- Colors taken from the game's cover
- Command palette (`Ctrl + K`)
- Background styles: blur, solid, gradient or animated

**📚 Library**
- Steam, Epic, GOG, Microsoft Store, Ubisoft and EA
- Manual and emulated games
- Collections and saved filters
- Duplicate detection and merging
- Notes and screenshots per game

**🖼️ Artwork and info**
- Covers, banners, logos and icons (SteamGridDB)
- Description, developer and genres (IGDB)
- Playtime statistics

</td>
<td width="50%" valign="top">

**🏆 Achievements**
- RetroAchievements for emulated games
- Steam and Newgrounds achievements
- Live notifications while you play

**🧩 Mods and saves**
- Install with a backup of the original files
- Enable and disable mods without uninstalling
- GameBanana browser and Steam Workshop
- Save backups: back up and restore

**🎮 Launching and TV mode**
- Launch arguments and scripts before and after playing
- Per-game compatibility (administrator, Windows compatibility layer, Wine-style runner)
- Fullscreen with banner, achievements and animated background
- Full controller navigation

**💬 Integrations and updates**
- Discord Rich Presence
- Built-in updater: stable and nightly channels

</td>
</tr>
</table>

---

## Download

| | |
|---|---|
| [![Stable](https://img.shields.io/badge/GitHub-Stable-181717?style=for-the-badge&logo=github)](https://github.com/mdipazzz/LibraShelf/releases/latest) | `.exe` installer of the latest stable version. Creates Start menu and desktop shortcuts. |
| [![Nightly](https://img.shields.io/badge/GitHub-Nightly-7D5260?style=for-the-badge&logo=github)](https://github.com/mdipazzz/LibraShelf/releases) | Published automatically after a quiet period without code changes. May be unstable. |

Once installed, the app updates itself from the gear menu → **Updates**, where you can also enable the nightly channel.

---

## Build from source

Requirements: **JDK 21** and **Gradle 8.14**.

```bash
gradle run            # run the app
gradle packageExe     # build the installer (needs WiX Toolset 3.x on Windows)
```

The code layout is described in [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md).

---

## Contributing

1. Fork the repository.
2. Create a branch: `git checkout -b my-improvement`.
3. Make your changes and commit: `git commit -m "Describe the change"`.
4. Push the branch: `git push origin my-improvement`.
5. Open a Pull Request.

---

## Privacy

- **No data is collected.** LibraShelf does not send your information to any server of its own.
- Your library, settings and backups are stored **only on your computer**.
- API keys for SteamGridDB, IGDB or RetroAchievements are entered by you and sent only to the matching service.
- No trackers, no ads.

---

## Community & Support

| | |
|---|---|
| 🐞 **Bugs** | [Open an issue](https://github.com/mdipazzz/LibraShelf/issues/new) |
| 💬 **Ideas and questions** | [Discussions](https://github.com/mdipazzz/LibraShelf/discussions) |

---

## Credits

| Project | What it provided |
|---|---|
| [Playnite](https://playnite.link/) | Library management ideas: collections, filters, duplicates and scripts. |
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | Menu and downloads panel style. |
| [VIVI Music](https://github.com/vivizzz007/vivi-music) | Reference for this README's format. |
| Google TV, CardsNX and HomeNX | References for the fullscreen mode. |

**Data and libraries**

| Project | Used for |
|---|---|
| [SteamGridDB](https://www.steamgriddb.com/) | Covers, banners, logos and icons. |
| [IGDB](https://www.igdb.com/) | Game information. |
| [RetroAchievements](https://retroachievements.org/) | Achievements for emulated games. |
| [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) | User interface. |
| [MaterialKolor](https://github.com/jordond/MaterialKolor) | Dynamic color palette. |
| [LWJGL](https://www.lwjgl.org/) | Controller input. |

---

## License

LibraShelf is released under the [MIT License](LICENSE).

---

## Disclaimer

LibraShelf is built with AI assistance ("vibecoding") and provided as is, without warranty.

LibraShelf is not affiliated with or endorsed by Valve, Epic Games, GOG, Microsoft, Ubisoft, Electronic Arts, Discord, SteamGridDB, IGDB or RetroAchievements. All names and trademarks belong to their respective owners.

---

<p align="center"><b>Thanks for trying LibraShelf.</b><br>If you like it, give the repo a ⭐</p>
