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
import org.json.JSONArray
import org.json.JSONObject

/** Filtro guardado: se guarda en las preferencias como JSON. */
class SavedFilter(val name: String, val filter: String, val genre: String?, val tag: String?, val collection: String?, val sort: String, val sortExtra: String?, val query: String)

object SavedFilters {
    private const val KEY = "saved_filters"
    fun list(): List<SavedFilter> = runCatching {
        val a = JSONArray(Prefs.str(KEY).ifBlank { "[]" })
        (0 until a.length()).map { val o = a.getJSONObject(it)
            SavedFilter(o.getString("name"), o.optString("filter"), o.optString("genre").ifBlank { null }, o.optString("tag").ifBlank { null },
                o.optString("collection").ifBlank { null }, o.optString("sort"), o.optString("sortExtra").ifBlank { null }, o.optString("query")) }
    }.getOrDefault(emptyList())
    private fun write(l: List<SavedFilter>) = Prefs.put(KEY, JSONArray(l.map {
        JSONObject().put("name", it.name).put("filter", it.filter).put("genre", it.genre ?: "").put("tag", it.tag ?: "")
            .put("collection", it.collection ?: "").put("sort", it.sort).put("sortExtra", it.sortExtra ?: "").put("query", it.query) }).toString())
    fun save(lib: Library, name: String) {
        val f = SavedFilter(name, lib.filter.name, lib.genreFilter, lib.tagFilter, lib.collectionFilter, lib.sort.name, lib.sortExtra?.name, lib.query)
        write(list().filter { it.name != name } + f)
    }
    fun delete(name: String) = write(list().filter { it.name != name })
    fun apply(lib: Library, f: SavedFilter) {
        lib.filter = LibraryFilter.values().firstOrNull { it.name == f.filter } ?: LibraryFilter.all
        lib.genreFilter = f.genre; lib.tagFilter = f.tag; lib.collectionFilter = f.collection
        lib.sort = LibrarySort.values().firstOrNull { it.name == f.sort } ?: LibrarySort.byName
        lib.sortExtra = DateSort.values().firstOrNull { it.name == f.sortExtra }
        lib.query = f.query
    }
}

@Composable
fun CollectionsDialog(lib: Library, onClose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var tab by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<String?>(null) }     // colección que se está editando
    var newName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var renameTo by remember { mutableStateOf("") }
    var filterName by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(SavedFilters.list()) }
    var search by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onClose) {
        Surface(color = cs.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.widthIn(max = 620.dp).heightIn(max = 680.dp)) {
            Column(Modifier.padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CollectionsBookmark, null, tint = cs.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(editing ?: "Colecciones y filtros", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { if (editing != null) { editing = null; search = "" } else onClose() }) {
                        Icon(if (editing != null) Icons.Rounded.Check else Icons.Rounded.Close, "Cerrar")
                    }
                }
                Spacer(Modifier.height(8.dp))
                val ed = editing
                if (ed != null) {
                    OutlinedTextField(search, { search = it }, placeholder = { Text("Buscar juego") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.height(8.dp))
                    val q = search.trim().lowercase()
                    val shown = lib.games.filter { q.isEmpty() || it.name.lowercase().contains(q) }.sortedBy { it.name.lowercase() }
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(shown, key = { it.id }) { g ->
                            val inIt = ed in g.collections
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(inIt, { on -> lib.update(g.copy(collections = if (on) (g.collections + ed).distinct() else g.collections - ed)) })
                                Text(g.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(tab == 0, { tab = 0 }, label = { Text("Colecciones") })
                        FilterChip(tab == 1, { tab = 1 }, label = { Text("Filtros guardados") })
                    }
                    Spacer(Modifier.height(12.dp))
                    if (tab == 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(newName, { newName = it }, placeholder = { Text("Nueva colección") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp))
                            FilledTonalButton(onClick = { val n = newName.trim(); if (n.isNotEmpty()) { newName = ""; editing = n } }, enabled = newName.isNotBlank()) { Text("Crear") }
                        }
                        Spacer(Modifier.height(10.dp))
                        val cols = lib.allCollections
                        if (cols.isEmpty()) Text("Aún no hay colecciones. Crea una y elige sus juegos.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(cols, key = { it }) { c ->
                                Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(18.dp)) {
                                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (renaming == c) {
                                            OutlinedTextField(renameTo, { renameTo = it }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp))
                                            IconButton(onClick = {
                                                val n = renameTo.trim()
                                                if (n.isNotEmpty() && n != c) lib.games.filter { c in it.collections }.forEach { g -> lib.update(g.copy(collections = g.collections.map { if (it == c) n else it }.distinct())) }
                                                renaming = null
                                            }) { Icon(Icons.Rounded.Check, "Guardar") }
                                        } else {
                                            Column(Modifier.weight(1f)) {
                                                Text(c, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text("${lib.games.count { c in it.collections }} juegos", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { lib.collectionFilter = c; onClose() }) { Icon(Icons.Rounded.Visibility, "Ver") }
                                            IconButton(onClick = { editing = c }) { Icon(Icons.Rounded.PlaylistAdd, "Elegir juegos") }
                                            IconButton(onClick = { renaming = c; renameTo = c }) { Icon(Icons.Rounded.Edit, "Renombrar") }
                                            IconButton(onClick = {
                                                lib.games.filter { c in it.collections }.forEach { g -> lib.update(g.copy(collections = g.collections - c)) }
                                                if (lib.collectionFilter == c) lib.collectionFilter = null
                                            }) { Icon(Icons.Rounded.Delete, "Eliminar") }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Guarda el filtro, orden y búsqueda actuales de la biblioteca para volver a ellos con un clic.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(filterName, { filterName = it }, placeholder = { Text("Nombre del filtro") }, singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp))
                            FilledTonalButton(onClick = { SavedFilters.save(lib, filterName.trim()); filterName = ""; saved = SavedFilters.list() }, enabled = filterName.isNotBlank()) { Text("Guardar actual") }
                        }
                        Spacer(Modifier.height(10.dp))
                        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(saved, key = { it.name }) { f ->
                                Surface(color = cs.surfaceContainerHighest, shape = RoundedCornerShape(18.dp)) {
                                    Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(f.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        FilledTonalButton(onClick = { SavedFilters.apply(lib, f); onClose() }) { Text("Aplicar") }
                                        IconButton(onClick = { SavedFilters.delete(f.name); saved = SavedFilters.list() }) { Icon(Icons.Rounded.Delete, "Eliminar") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
