@file:OptIn(ExperimentalLayoutApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
private fun <T> FilterSection(title: String, options: List<T>, selected: T?, label: (T) -> String, onSelect: (T?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = cs.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                FilterChip(selected = selected == o, onClick = { onSelect(if (selected == o) null else o) }, label = { Text(label(o)) })
            }
        }
    }
}

/** Filtros por estado, colección, género y etiqueta. */
@Composable
fun FiltersDialog(lib: Library, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val genres = lib.games.flatMap { it.genres }.distinct().sorted()
    val tags = lib.games.flatMap { it.tags }.distinct().sorted()
    val collections = lib.games.flatMap { it.collections }.distinct().sorted()

    Dialog(onDismissRequest = onDismiss) {
        Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(32.dp), modifier = Modifier.widthIn(max = 560.dp).heightIn(max = 640.dp)) {
            Column(Modifier.padding(28.dp, 24.dp, 28.dp, 20.dp)) {
                Text("Filtros", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    FilterSection("Estado", PlayStatus.entries.filter { it != PlayStatus.none }, lib.statusFilter, { it.label }) { lib.statusFilter = it }
                    if (collections.isNotEmpty()) FilterSection("Colección", collections, lib.collectionFilter, { it }) { lib.collectionFilter = it }
                    if (genres.isNotEmpty()) FilterSection("Género", genres, lib.genreFilter, { it }) { lib.genreFilter = it }
                    if (tags.isNotEmpty()) FilterSection("Etiqueta", tags, lib.tagFilter, { it }) { lib.tagFilter = it }
                    if (genres.isEmpty() && tags.isEmpty() && collections.isEmpty()) Text(
                        "Aún no hay géneros ni etiquetas. Se llenan al importar los datos de Steam o al editar un juego.",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { lib.clearExtraFilters() }, enabled = lib.hasExtraFilters) { Text("Limpiar") }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = onDismiss) { Text("Listo") }
                }
            }
        }
    }
}
