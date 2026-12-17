import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
}

group = "librashelf"
version = "0.1.0"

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
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "LibraShelf"
            packageVersion = "1.0.0"
            description = "Biblioteca de juegos"
            // Incluye todos los módulos de Java: evita errores de "falta un módulo" al abrir la app instalada.
            includeAllModules = true
            windows {
                iconFile.set(project.file("src/main/resources/icons/app.ico"))
                menu = true            // acceso en el menú Inicio
                shortcut = true        // acceso directo en el escritorio
                dirChooser = true
                perUserInstall = true  // se instala sin pedir permisos de administrador
                menuGroup = "LibraShelf"
                upgradeUuid = "6b1d2f3a-7c4e-4b8a-9e51-3a0c5d7f2e91"
compose.desktop {
    application {
        mainClass = "MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Msi, org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe)
            packageName = "LibraShelf"
            packageVersion = "1.0.0"
            windows {
                menu = true
                shortcut = true
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
            }
        }
    }
}
