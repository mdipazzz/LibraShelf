import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.text.Normalizer

/** Clave de comparación de nombres y detección de juegos repetidos. */
object Duplicates {
    /** Nombre sin acentos, mayúsculas, símbolos ni espacios: «The Witcher® 3» y «the witcher 3» dan la misma clave. */
    fun key(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
            .lowercase().replace(Regex("[^a-z0-9]+"), "")

    /** Grupos de juegos con la misma clave (dos o más), ordenados por nombre. */
    fun find(games: List<Game>): List<List<Game>> =
        games.filter { key(it.name).isNotEmpty() }.groupBy { key(it.name) }.values
            .filter { it.size > 1 }
            .map { g -> g.sortedByDescending { it.playSeconds } }
            .sortedBy { it.first().name.lowercase() }
}

@Composable
fun DuplicatesDialog(lib: Library, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val groups = Duplicates.find(lib.games)
    Dialog(onDismissRequest = onClose) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 640.dp).heightIn(max = 640.dp)) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Juegos duplicados", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Cerrar") }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (groups.isEmpty()) "No se encontraron duplicados." else "${groups.size} grupo(s). Fusionar suma las horas y deja el juego con más tiempo.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(groups, key = { g -> g.joinToString { it.id } }) { grp ->
                        Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                grp.forEach { g ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(g.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${g.source.label} · ${g.playSeconds / 3600} h" + (g.exePath?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(onClick = { lib.remove(g.id) }) { Icon(Icons.Rounded.Delete, "Quitar de la biblioteca") }
                                    }
                                }
                                Button(onClick = { lib.mergeGames(grp.first().id, grp.drop(1).map { it.id }) }, modifier = Modifier.align(Alignment.End)) {
                                    Icon(Icons.Rounded.MergeType, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Fusionar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
