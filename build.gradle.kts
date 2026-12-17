import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
}

// La versión del instalador la pone GitHub Actions con -PappVersion=1.2.3. En local se usa 1.0.0.
// Windows exige el formato numérico mayor.menor.parche (con mayor ≥ 1).
val appVersion = (findProperty("appVersion") as String?)?.takeIf { Regex("""\d+\.\d+\.\d+""").matches(it) } ?: "1.0.0"

group = "librashelf"
version = appVersion

dependencies {
    implementation(compose.desktop.currentOs)
    // Material 3 Expressive (experimental) para Compose Multiplatform.
    implementation("org.jetbrains.compose.material3:material3:1.9.0-alpha04")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.xerial:sqlite-jdbc:3.46.1.3")
    implementation("org.json:json:20250107")
    implementation("com.materialkolor:material-color-utilities:4.0.5")
    // Lectura de mandos (GLFW): xinput, DualShock/DualSense, Switch Pro, genéricos.
    val lwjgl = "3.3.4"
    implementation("org.lwjgl:lwjgl:$lwjgl")
    implementation("org.lwjgl:lwjgl-glfw:$lwjgl")
    runtimeOnly("org.lwjgl:lwjgl:$lwjgl:natives-windows")
    runtimeOnly("org.lwjgl:lwjgl-glfw:$lwjgl:natives-windows")
}

compose.desktop {
    application {
        mainClass = "MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "LibraShelf"
            packageVersion = appVersion
            description = "Biblioteca de juegos"
            vendor = "mdipazzz"
            // Incluye todos los módulos de Java: evita errores de "falta un módulo" al abrir la app instalada.
            includeAllModules = true
            windows {
                // Usa el icono de recursos si existe y, si no, el de la raíz del proyecto.
                val ico = listOf("src/main/resources/icons/app.ico", "icon.ico").map { project.file(it) }.firstOrNull { it.isFile }
                if (ico != null) iconFile.set(ico)
                menu = true            // acceso en el menú Inicio
                shortcut = true        // acceso directo en el escritorio
                dirChooser = true
                perUserInstall = true  // se instala sin pedir permisos de administrador
                menuGroup = "LibraShelf"
                // NO cambiar nunca: es lo que hace que una versión nueva ACTUALICE a la instalada en vez de duplicarla.
                upgradeUuid = "6b1d2f3a-7c4e-4b8a-9e51-3a0c5d7f2e91"
            }
        }
    }
}
