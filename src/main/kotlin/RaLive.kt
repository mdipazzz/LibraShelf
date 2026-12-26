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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Un logro recién desbloqueado, tal como se muestra en el aviso. */
class RaToast(val id: String, val title: String, val desc: String, val points: Int, val badge: String, val game: String)

/**
 * Logros de RetroAchievements en vivo: mientras un juego vinculado está en marcha se consulta tu actividad reciente
 * cada pocos segundos; cada logro nuevo de ese juego saca un aviso y actualiza el contador del juego.
 */
object RaLive {
    val toasts = mutableStateListOf<RaToast>()
    /** Qué está pasando con la vigilancia, para poder diagnosticar desde Integraciones → RetroAchievements. */
    var status by mutableStateOf("Sin vigilar: abre un juego vinculado a RetroAchievements.")

    fun test() = AchToast.test()
    private val seen = HashSet<String>()
    private val started = HashMap<String, Long>()   // gameId → inicio de la sesión (ms)
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private fun parse(s: String?): Long? = s?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDateTime.parse(it.take(19), fmt).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull() }

    private val baseline = HashMap<String, Set<String>>()  // gameId → logros que ya tenías al empezar la partida

    /**
     * Una pasada: por cada juego vinculado en ejecución se pide tu progreso en ese juego (cuenta también los logros
     * en modo normal, no solo hardcore) y se compara con lo que ya tenías al empezar. Lo nuevo saca un aviso.
     */
    private val lastOther = HashMap<String, Long>()

    // Steam lo vigila AchWatcher (emuladores y cliente); aquí solo RetroAchievements y Newgrounds.
    private fun hasSource(g: Game) = RaLinks.get(g.id) != null || (g.newgroundsAppId.isNotBlank() && NgPrefs.user.isNotBlank())

    suspend fun poll(lib: Library) {
        val running = lib.games.filter { lib.isRunning(it.id) && hasSource(it) }
        val ids = running.map { it.id }.toSet()
        started.keys.retainAll(ids); baseline.keys.retainAll(ids); lastOther.keys.retainAll(ids)
        if (running.isEmpty()) {
            val anyRunning = lib.games.any { lib.isRunning(it.id) }
            status = if (anyRunning) "Hay un juego abierto, pero sin logros enlazados (Steam, RetroAchievements o Newgrounds)." else "Sin vigilar: abre un juego con logros."
            return
        }
        val notes = mutableListOf<String>()
        for (g in running) {
            val link = RaLinks.get(g.id)
            val res: Result<List<Achievement>?> = if (link != null) {
                if (!RaPrefs.ready) { notes += "${g.name}: falta tu usuario o clave de RetroAchievements"; continue }
                runCatching { Ra.achievements(g.id, link.raId) }
            } else {
                // Steam, Newgrounds…: se refresca la caché con el método de siempre, como máximo cada 20 s.
                val now = System.currentTimeMillis()
                if (now - (lastOther[g.id] ?: 0L) < 12_000L) { continue }
                lastOther[g.id] = now
                runCatching {
                    if (g.newgroundsAppId.isNotBlank()) Ng.medals(g.id, g.newgroundsAppId).also { l ->
                        lib.byId(g.id)?.let { lib.update(it.copy(achievementsDone = l.count { a -> a.unlocked }, achievementsTotal = l.size)) }
                    } else { lib.fetchAchievements(g.id); Achievements.readCache(g.id) }
                }
            }
            val list = res.getOrNull()
            if (list == null) { notes += "${g.name}: ${res.exceptionOrNull()?.message ?: "sin datos"}"; continue }
            val earned = list.filter { it.unlocked }.map { it.apiName }.toSet()
            val before = baseline[g.id]
            if (before == null) {
                baseline[g.id] = earned
                notes += "${g.name}: ${earned.size}/${list.size} logros al empezar"
                continue
            }
            val fresh = list.filter { it.unlocked && it.apiName !in before && seen.add(g.id + "|" + it.apiName) }
            baseline[g.id] = before + earned
            var n = before.size
            fresh.forEach { a ->
                n++
                // Mismo aviso que el resto de logros (overlay, sonido y personalización). RA mete los puntos tras «  ·  ».
                val pts = if (link != null) a.description.substringAfter("  ·  ", "").substringBefore(' ').toIntOrNull() else null
                val desc = a.description.substringBefore("  ·  ") + if (pts != null) "  ·  $pts pts" else ""
                AchToast.push(ToastData(g.name, a.copy(unlocked = true, description = desc), n, list.size))
            }
            if (fresh.isNotEmpty() && link != null) runCatching { lib.fetchAchievements(g.id) }
            notes += "${g.name}: ${earned.size}/${list.size} logros" + if (fresh.isNotEmpty()) " · ¡${fresh.size} nuevo(s)!" else ""
        }
        if (notes.isNotEmpty()) status = "Vigilando · " + notes.joinToString(" · ")
    }
}

/** Bucle de consulta: se monta una sola vez en la aplicación. */
@Composable
fun RaLiveEffect(lib: Library) {
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            runCatching { RaLive.poll(lib) }
        }
    }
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
        delay(6500)
        visible = false
        delay(350)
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
