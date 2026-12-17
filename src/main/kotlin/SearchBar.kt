import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Barra de búsqueda con el aspecto de la de Metrolist: píldora fina con borde, lupa, indicación y la insignia «Ctrl+K». */
@Composable
fun MetroSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, focusRequester: FocusRequester = remember { FocusRequester() }) {
    val cs = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (focused) 416.dp else 380.dp, spring(dampingRatio = 0.75f, stiffness = 350f))
    val container by animateColorAsState(if (focused) cs.surfaceContainerHigh else cs.surfaceContainerHigh.copy(alpha = 0.65f), spring(dampingRatio = 0.8f, stiffness = 400f))
    val border by animateColorAsState(cs.outlineVariant.copy(alpha = if (focused) 0.5f else 0.25f), spring(dampingRatio = 0.8f, stiffness = 400f))
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        modifier = modifier.width(width).height(36.dp)
            .background(container, CircleShape).border(BorderStroke(1.dp, border), CircleShape)
            .focusRequester(focusRequester).onFocusChanged { focused = it.isFocused },
        decorationBox = { inner ->
            Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, Modifier.size(18.dp), tint = if (focused) cs.primary else cs.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = cs.onSurfaceVariant.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    inner()
                }
                if (value.isNotEmpty()) {
                    Icon(Icons.Rounded.Close, null, Modifier.size(28.dp).clip(CircleShape).clickable { onValueChange("") }.padding(6.dp), tint = cs.onSurfaceVariant)
                } else {
                    Surface(shape = RoundedCornerShape(6.dp), color = cs.surfaceContainerHighest.copy(alpha = 0.7f), modifier = Modifier.padding(start = 6.dp)) {
                        Text(
                            "Ctrl+K", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 11.sp),
                            color = cs.onSurfaceVariant.copy(alpha = 0.75f), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
    )
}
