import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private object SegBreakData
private class SegBreakModifier : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = SegBreakData
}

/** Marca un elemento (título, nota…) que NO es parte de la lista partida: corta el grupo. */
fun Modifier.segBreak(): Modifier = this.then(SegBreakModifier())

/**
 * Columna de "lista partida": los elementos seguidos forman un grupo con poca separación; el primero y el último
 * tienen las esquinas exteriores muy redondeadas y los del medio casi rectas. Los marcados con [segBreak] separan grupos.
 */
@Composable
fun SegmentedColumn(
    modifier: Modifier = Modifier, gap: Dp = 3.dp, outer: Dp = 28.dp, inner: Dp = 6.dp, breakGap: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { measurables, constraints ->
        val c = constraints.copy(minHeight = 0)
        val items = measurables.map { it.measure(c) to (it.parentData === SegBreakData) }
        val gapPx = gap.roundToPx(); val breakPx = breakGap.roundToPx()
        val ys = IntArray(items.size)
        var y = 0
        items.forEachIndexed { i, (p, _) ->
            if (i > 0) y += if (items[i - 1].second || items[i].second) breakPx else gapPx
            ys[i] = y; y += p.height
        }
        val o = outer.toPx(); val n = inner.toPx()
        layout(constraints.maxWidth, y) {
            items.forEachIndexed { i, (p, brk) ->
                if (brk) p.place(0, ys[i]) else {
                    val first = i == 0 || items[i - 1].second
                    val last = i == items.lastIndex || items[i + 1].second
                    val top = if (first) o else n; val bottom = if (last) o else n
                    p.placeWithLayer(0, ys[i]) {
                        clip = true
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(
                            topStart = androidx.compose.foundation.shape.CornerSize(top), topEnd = androidx.compose.foundation.shape.CornerSize(top),
                            bottomEnd = androidx.compose.foundation.shape.CornerSize(bottom), bottomStart = androidx.compose.foundation.shape.CornerSize(bottom))
                    }
                }
            }
        }
    }
}
