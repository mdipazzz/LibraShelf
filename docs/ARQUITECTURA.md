# Arquitectura de LibraShelf

Cómo está organizado el proyecto y cómo se conectan sus piezas.

```
LibraShelfCompose/
├── build.gradle.kts / settings.gradle.kts   Configuración de Gradle (versión del instalador, icono, dependencias)
├── icon.ico                                 Icono de la app y del instalador
├── README.md
├── .gitignore
├── .github/workflows/release.yml            Publicación automática (nightly) y manual (estable)
├── autopush.ps1                             Sube los cambios a GitHub cada 15 min (tarea programada de Windows)
├── instalar_auto.bat / quitar_auto.bat      Crean / borran esa tarea programada
└── src/main/kotlin/                         Todo el código (un solo paquete)
```

## Código (`src/main/kotlin`)

**Arranque y ventana**
| Archivo | Qué hace |
|---|---|
| `Main.kt` | Punto de entrada: ventana, navegación entre pestañas, diálogos globales, modo pantalla completa y cierre a la bandeja. |
| `WindowChrome.kt` | Barra de título propia (botones de ventana, arrastre, hueco para el chip de descargas). |
| `SettingsMenu.kt` | Menú del engranaje con secciones que se abren al pasar el mouse. |
| `CommandPalette.kt` | Paleta de comandos (`Ctrl + K`). |
| `SearchBar.kt` | Campo de búsqueda de la barra superior. |

**Datos de la biblioteca**
| Archivo | Qué hace |
|---|---|
| `Model.kt` | Modelo: `Game`, orígenes (Steam, Epic, GOG, MS Store, manual), sesiones, filtros y formatos de horas. |
| `Db.kt` | Base de datos SQLite (juegos y sesiones), migraciones y restauración. |
| `Library.kt` | Estado central de la app: lista de juegos, filtros, orden, lanzamiento y diálogos abiertos. |
| `Scanner.kt` | Búsqueda de juegos en carpetas y selector de carpetas. |
| `Importers.kt` | Importa los juegos instalados de Ubisoft y EA desde el registro de Windows. |
| `Duplicates.kt` | Detecta juegos repetidos y permite fusionarlos. |
| `Collections.kt` | Colecciones y filtros guardados. |
| `GameNotes.kt` | Notas y capturas por juego. |
| `Compat.kt` | Compatibilidad por juego: administrador, capa de Windows o ejecutor tipo Wine. |
| `Metadata.kt` | Metadatos automáticos (SteamGridDB e IGDB). |
| `SaveBackups.kt` | Copias de guardado: guardar y restaurar. |

**Pantallas principales**
| Archivo | Qué hace |
|---|---|
| `Screens.kt` | Pantalla de biblioteca, barra lateral, barra de filtros e inicio. |
| `Detail.kt` | Detalle de un juego (portada, horas, logros, descripción, acciones). |
| `HomeRecent.kt` | Estante de juegos recientes en el inicio. |
| `GameMenu.kt` | Menú contextual de un juego (clic derecho). |
| `StatsUi.kt` | Estadísticas: horas por mes, más jugados y sesiones recientes. |
| `SettingsScreen.kt` | Pantalla de configuración e integraciones. |
| `TvHome.kt` | Modo pantalla completa (TV): banner, logros, selector y fondo Aurora. |
| `PadNav.kt` | Navegación con mando en el modo TV. |
| `Gamepad.kt` | Lectura de mandos con GLFW (LWJGL) y pantalla de mandos conectados. |

**Mods**
| Archivo | Qué hace |
|---|---|
| `Mods.kt` | Explorador de mods de GameBanana. |
| `Workshop.kt` | Explorador del Workshop de Steam. |
| `SteamCmd.kt` | Descarga de elementos del Workshop con SteamCMD. |
| `ModDownloads.kt` | Descarga, instalación, activación/desactivación y copia de seguridad de mods. |
| `InstalledMods.kt` | Pantalla de mods instalados de un juego. |
| `Downloads.kt` | Pantalla de descargas (Steam y mods). |
| `DownloadsChip.kt` | Chip de descargas en curso en la barra de título. |

**Integraciones**
| Archivo | Qué hace |
|---|---|
| `Discord.kt` | Rich Presence de Discord y subida de imágenes para mostrarlas. |
| `RetroAchievements.kt` | Logros de juegos emulados. |
| `RaLive.kt` | Avisos de logros en vivo mientras juegas (RetroAchievements, Steam y Newgrounds). |
| `Updater.kt` / `BuildInfo.kt` | Actualizador desde GitHub y número de versión actual. |
| `Setup.kt` | Asistente de primer arranque (idioma, tema, biblioteca, tiendas). |
| `Backdrop.kt` | Fondo de las pantallas: desenfoque, sólido, degradado o aurora. |

**Aspecto y componentes**
| Archivo | Qué hace |
|---|---|
| `Theme.kt` / `Hct.kt` | Tema Material 3 Expressive y colores a partir de la portada. |
| `Components.kt` | Componentes comunes: grupos de botones, tarjetas, imagen de juego, animaciones de entrada. |
| `HRow.kt`, `SelectMenu.kt`, `Switch.kt` | Fila horizontal, menú de selección e interruptor propios. |
| `Images.kt` | Carga y caché de imágenes; rutas de portada, héroe, logo e icono de cada juego. |
| `NativeDialogs.kt` | Diálogos nativos de Windows para elegir carpetas y archivos. |
| `TextTr.kt` | `Text` propio que traduce los textos de la interfaz. |

> Si cambias qué hace un archivo o añades uno nuevo, actualiza esta tabla.

## Cómo se conectan las piezas

1. `Main.kt` crea una única `Library`, que carga los juegos desde la base de datos (`Db.kt`).
2. Las pantallas (`Screens.kt`, `Detail.kt`, `TvHome.kt`…) leen y cambian esa `Library`, y esta guarda los cambios.
3. Al lanzar un juego, `Library` arranca el proceso y registra la sesión. Las integraciones (Discord, logros) observan el juego en marcha.
4. Los diálogos globales (colecciones, metadatos, notas, compatibilidad, copias, actualizaciones) se abren con banderas de `Library` y se dibujan desde `Main.kt`.

## Publicación

```
Tú editas  →  autopush.ps1 sube a GitHub (cada 15 min)
           →  GitHub Actions espera 60 min sin cambios  →  nightly (pre-release)
Tú lanzas "Run workflow" en Actions  →  versión estable (parche, menor o mayor)
La app instalada consulta GitHub Releases y se actualiza sola
```
