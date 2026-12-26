import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Un logro recién desbloqueado, tal como se muestra en el aviso. */
class RaToast(val id: String, val title: String, val desc: String, val points: Int, val badge: String, val game: String)

/**
 * Estado y diagnóstico de la vigilancia en vivo. La detección de RetroAchievements, Newgrounds y Steam la hace
 * `AchWatcher` en un único bucle sobre IO (con línea base persistente y avisos inmediatos).
 */
object RaLive {
    val toasts = mutableStateListOf<RaToast>()
    /** Qué está pasando con la vigilancia, para poder diagnosticar desde Integraciones → RetroAchievements. */
    var status by mutableStateOf("Vigilando logros en tiempo real (Steam, RetroAchievements y Newgrounds).")

    fun test() = AchToast.test()
}

/** Avisos de logros: uno cada vez, cada uno unos segundos. */
@Composable
fun RaToastHost(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val current = RaLive.toasts.firstOrNull()
    var shown by remember { mutableStateOf<RaToast?>(null) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current?.id) {
        if (current == null) return@LaunchedEffect
        shown = current; visible = true
        kotlinx.coroutines.delay(6500)
        visible = false
        kotlinx.coroutines.delay(350)
        RaLive.toasts.remove(current)
    }
    AnimatedVisibility(
        visible && shown != null, modifier,
        enter = fadeIn() + slideInHorizontally { it / 2 }, exit = fadeOut() + slideOutHorizontally { it / 2 },
    ) {
        val t = shown ?: return@AnimatedVisibility
        Surface(color = cs.primaryContainer, shape = RoundedCornerShape(24.dp), shadowElevation = 6.dp) {
            Row(Modifier.widthIn(max = 380.dp).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                GameImage(t.badge, t.title, 128, Modifier.size(56.dp), RoundedCornerShape(14.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f, fill = false)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.EmojiEvents, null, Modifier.size(16.dp), tint = cs.onPrimaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text("Logro desbloqueado" + if (t.points > 0) " · ${t.points} pts" else "", style = MaterialTheme.typography.labelMedium, color = cs.onPrimaryContainer)
                    }
                    Text(t.title, style = MaterialTheme.typography.titleMedium, color = cs.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (t.desc.isNotBlank()) Text(t.desc, style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
