import java.io.File
import java.util.Base64

/**
 * Selectores de archivos y carpetas nativos de Windows (los del Explorador, con barra lateral y búsqueda) en lugar del
 * de Java, que es el antiguo. Se abren con PowerShell; si algo falla, devuelven null como si se cancelara.
 */
private fun ps(s: String) = s.replace("'", "''")

private fun runPs(script: String): List<String> = try {
    val full = "[Console]::OutputEncoding=[Text.Encoding]::UTF8\n" +
        "Add-Type -AssemblyName System.Windows.Forms\n[System.Windows.Forms.Application]::EnableVisualStyles()\n" +
        "\$o=New-Object System.Windows.Forms.Form; \$o.TopMost=\$true; \$o.ShowInTaskbar=\$false; \$o.Opacity=0; \$o.StartPosition='CenterScreen'; \$o.Show()\n" +
        script + "\n\$o.Close()"
    val enc = Base64.getEncoder().encodeToString(full.toByteArray(Charsets.UTF_16LE))
    val p = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-STA", "-EncodedCommand", enc).redirectErrorStream(false).start()
    val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
    p.waitFor()
    out.lines().map { it.trim().trim('﻿') }.filter { it.isNotEmpty() }
} catch (e: Exception) { emptyList() }

/** Carpeta: el diálogo moderno del Explorador. */
fun nativePickFolder(title: String): String? {
    val r = runPs(
        "\$d=New-Object System.Windows.Forms.OpenFileDialog\n" +
            "\$d.Title='${ps(title)}'; \$d.ValidateNames=\$false; \$d.CheckFileExists=\$false; \$d.CheckPathExists=\$true; \$d.FileName='Seleccionar esta carpeta'\n" +
            "if(\$d.ShowDialog(\$o) -eq 'OK'){ if([IO.Directory]::Exists(\$d.FileName)){ \$d.FileName } else { [IO.Path]::GetDirectoryName(\$d.FileName) } }",
    )
    return r.firstOrNull()?.takeIf { File(it).isDirectory }
}

private fun filter(exts: List<String>): String {
    val e = exts.map { it.trim().trimStart('.', '*').lowercase() }.filter { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() } }
    return if (e.isEmpty()) "Todos los archivos|*.*" else "Archivos compatibles|${e.joinToString(";") { "*.$it" }}|Todos los archivos|*.*"
}

/** Un archivo (con filtro por extensiones, sin punto). */
fun nativePickFile(title: String, exts: List<String> = emptyList()): String? = nativePickFiles(title, exts, multi = false).firstOrNull()

/** Varios archivos. */
fun nativePickFiles(title: String, exts: List<String> = emptyList(), multi: Boolean = true): List<String> =
    runPs(
        "\$d=New-Object System.Windows.Forms.OpenFileDialog\n" +
            "\$d.Title='${ps(title)}'; \$d.Filter='${ps(filter(exts))}'; \$d.Multiselect=${if (multi) "\$true" else "\$false"}\n" +
            "if(\$d.ShowDialog(\$o) -eq 'OK'){ \$d.FileNames }",
    ).filter { File(it).isFile }
