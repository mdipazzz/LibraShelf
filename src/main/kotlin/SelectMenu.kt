import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

/**
 * Menú de selección única: la opción elegida es una píldora de color con un check, el resto se resalta al pasar el ratón.
 * `options` son pares (valor, texto).
 */
@Composable
fun <T> SelectMenu(
    expanded: Boolean, onDismiss: () -> Unit, options: List<Pair<T, String>>, selected: T?, onSelect: (T) -> Unit,
    offset: DpOffset = DpOffset.Zero, minWidth: androidx.compose.ui.unit.Dp = 200.dp,
) {
    val cs = MaterialTheme.colorScheme
    DropdownMenu(
        expanded, onDismiss, offset = offset, shape = RoundedCornerShape(24.dp),
        containerColor = cs.surfaceContainerLow, tonalElevation = 0.dp,
    ) {
        Column(Modifier.widthIn(min = minWidth).heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEach { (value, label) ->
                val sel = value == selected
                val src = remember { MutableInteractionSource() }
                val hover by src.collectIsHoveredAsState()
                val bg by animateColorAsState(
                    when { sel -> cs.primary; hover -> cs.surfaceContainerHighest; else -> cs.surfaceContainerHighest.copy(alpha = 0f) }, tween(120),
                )
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).hoverable(src)
                        .clickable(interactionSource = src, indication = null) { onSelect(value); onDismiss() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (sel) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = cs.onPrimary) else Spacer(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge, color = if (sel) cs.onPrimary else cs.onSurface, maxLines = 1)
                }
            }
        }
    }
}
