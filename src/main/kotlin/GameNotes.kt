import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Notas y capturas propias de un juego. Las capturas se copian a la carpeta de datos para que no dependan del archivo original. */
@Composable
fun GameNotesDialog(lib: Library, game: Game, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var notes by remember(game.id) { mutableStateOf(game.notes) }
    var msg by remember { mutableStateOf<String?>(null) }
    // Siempre se lee la lista actual del juego, para que añadir/quitar se vea al instante.
    val current = lib.byId(game.id) ?: game
    fun dir() = File(AppPaths.dataDir, "screenshots/${game.id.replace(Regex("[^A-Za-z0-9_-]"), "_")}").also { it.mkdirs() }
    fun save() { lib.byId(game.id)?.let { g -> if (g.notes != notes) lib.update(g.copy(notes = notes)) } }
    fun addShots(paths: List<String>) {
        val added = paths.mapNotNull { p -> runCatching {
            val src = File(p); val dst = File(dir(), "${System.currentTimeMillis()}_${src.name}"); src.copyTo(dst); dst.absolutePath }.getOrNull() }
        if (added.isNotEmpty()) lib.byId(game.id)?.let { g -> lib.update(g.copy(screenshots = (g.screenshots + added).distinct())) }
    }

    Dialog(onDismissRequest = { save(); onClose() }) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 640.dp).heightIn(max = 700.dp)) {
            Column(Modifier.padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.StickyNote2, null, tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Notas y capturas · ${game.name}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = { save(); onClose() }) { Icon(Icons.Rounded.Check, "Guardar y cerrar") }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp), shape = RoundedCornerShape(18.dp))
                Text("Capturas (${current.screenshots.size})", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = {
                        addShots(nativePickFiles("Elegir capturas", listOf("png", "jpg", "jpeg", "webp", "bmp"), true))
                    }) { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Añadir") }
                    OutlinedButton(onClick = {
                        msg = runCatching {
                            val cb = Toolkit.getDefaultToolkit().systemClipboard
                            if (!cb.isDataFlavorAvailable(DataFlavor.imageFlavor)) "No hay ninguna imagen en el portapapeles."
                            else {
                                val img = cb.getData(DataFlavor.imageFlavor) as java.awt.Image
                                val bi = BufferedImage(img.getWidth(null), img.getHeight(null), BufferedImage.TYPE_INT_ARGB)
                                bi.graphics.also { it.drawImage(img, 0, 0, null); it.dispose() }
                                val f = File(dir(), "${System.currentTimeMillis()}_portapapeles.png"); ImageIO.write(bi, "png", f)
                                lib.byId(game.id)?.let { g -> lib.update(g.copy(screenshots = g.screenshots + f.absolutePath)) }
                                null
                            }
                        }.getOrElse { "No se pudo leer el portapapeles." }
                    }) { Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Pegar") }
                }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
                if (current.screenshots.isEmpty()) Text("Aún no hay capturas.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(current.screenshots, key = { it }) { path ->
                        Box {
                            GameImage(path.takeIf { File(it).exists() }, "", 400, Modifier.width(220.dp).height(124.dp), RoundedCornerShape(14.dp))
                            FilledTonalIconButton(
                                onClick = { lib.byId(game.id)?.let { g -> lib.update(g.copy(screenshots = g.screenshots - path)) } },
                                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(30.dp),
                            ) { Icon(Icons.Rounded.Close, "Quitar", Modifier.size(16.dp)) }
                        }
                    }
                }
            }
        }
    }
}
