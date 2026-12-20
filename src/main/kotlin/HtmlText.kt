import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Convierte el HTML sencillo de las descripciones (como el de Playnite) en texto con formato. Sin HTML, devuelve el texto tal cual. */
object Html {
    private val TAG = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)([^>]*)>|<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val HREF = Regex("""href\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val ENT = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "hellip" to "…",
        "ndash" to "–", "mdash" to "—", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "copy" to "©", "reg" to "®", "trade" to "™", "bull" to "•")

    fun looksLikeHtml(s: String) = TAG.containsMatchIn(s) || Regex("&(#\\d+|[a-z]+);").containsMatchIn(s)

    fun decode(s: String): String = Regex("&(#x?[0-9a-fA-F]+|[a-zA-Z]+);").replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x", true) -> e.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
            else -> ENT[e.lowercase()] ?: m.value
        }
    }

    fun plain(s: String): String = if (!looksLikeHtml(s)) s else toAnnotated(s, Color.Unspecified).text

    fun toAnnotated(src: String, linkColor: Color): AnnotatedString {
        if (!looksLikeHtml(src)) return AnnotatedString(src.trim())
        return buildAnnotatedString {
            var pos = 0
            var skip = 0                     // dentro de <script>/<style>
            var pushed = ArrayDeque<Pair<String, Int>>() // etiqueta → cuántos estilos/enlaces abrió
            var listDepth = 0
            fun nl(n: Int) {
                if (length == 0) return
                var have = 0
                while (have < n && length - 1 - have >= 0 && this.toAnnotatedString().text[length - 1 - have] == '\n') have++
                repeat(n - have) { append('\n') }
            }
            fun text(t: String) {
                if (skip > 0) return
                val d = decode(t.replace(Regex("[\\r\\n\\t ]+"), " "))
                append(if (length == 0 || this.toAnnotatedString().text.endsWith("\n")) d.trimStart() else d)
            }
            for (m in TAG.findAll(src)) {
                text(src.substring(pos, m.range.first)); pos = m.range.last + 1
                val name = m.groupValues[2].lowercase()
                if (name.isEmpty()) continue
                val closing = m.groupValues[1] == "/"
                val attrs = m.groupValues[3]
                when (name) {
                    "script", "style" -> if (closing) skip = (skip - 1).coerceAtLeast(0) else if (!attrs.trimEnd().endsWith("/")) skip++
                    "br" -> if (skip == 0) append('\n')
                    "hr" -> nl(1)
                    "p", "div", "section", "article", "table", "tr", "blockquote" -> if (closing) nl(2) else nl(2)
                    "ul", "ol" -> { if (closing) { listDepth = (listDepth - 1).coerceAtLeast(0); nl(1) } else { listDepth++; nl(1) } }
                    "li" -> if (!closing) { nl(1); append("  ".repeat((listDepth - 1).coerceAtLeast(0)) + "• ") } else nl(1)
                    "h1", "h2", "h3", "h4", "h5", "h6" -> if (closing) { pop(); nl(2) } else { nl(2); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)) }
                    "b", "strong" -> if (closing) { if (pushed.any { it.first == "b" }) { pop(); pushed.removeLast() } } else { pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); pushed.addLast("b" to 1) }
                    "i", "em" -> if (closing) { if (pushed.any { it.first == "i" }) { pop(); pushed.removeLast() } } else { pushStyle(SpanStyle(fontStyle = FontStyle.Italic)); pushed.addLast("i" to 1) }
                    "u" -> if (closing) { if (pushed.any { it.first == "u" }) { pop(); pushed.removeLast() } } else { pushStyle(SpanStyle(textDecoration = TextDecoration.Underline)); pushed.addLast("u" to 1) }
                    "a" -> if (closing) { if (pushed.any { it.first == "a" }) { pop(); pushed.removeLast() } } else {
                        val href = HREF.find(attrs)?.groupValues?.get(1)?.let { decode(it) }
                        if (href != null && href.startsWith("http", true)) {
                            pushLink(LinkAnnotation.Url(href, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))))
                            pushed.addLast("a" to 1)
                        }
                    }
                    else -> {}
                }
            }
            text(src.substring(pos))
            // Cierra lo que haya quedado abierto.
            repeat(pushed.size) { pop() }
        }.let { a ->
            // Quita saltos de línea sobrantes al principio y al final y reduce 3+ saltos a 2.
            val t = a.text
            val start = t.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
            val end = t.indexOfLast { !it.isWhitespace() }.let { if (it < 0) 0 else it + 1 }
            if (start == 0 && end == t.length) a else a.subSequence(start, end)
        }
    }
}

/** Descripción con HTML y «Leer más» cuando es larga. */
@Composable
fun ExpandableText(text: String, style: TextStyle, color: Color, key: Any? = null, collapsedLines: Int = 7) {
    val cs = MaterialTheme.colorScheme
    val ann = remember(text, cs.primary) { Html.toAnnotated(text, cs.primary) }
    var expanded by remember(key, text) { mutableStateOf(false) }
    var overflow by remember(key, text) { mutableStateOf(false) }
    Column {
        androidx.compose.material3.Text(
            ann, style = style, color = color,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow },
        )
        if (overflow || expanded) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (expanded) "Mostrar menos" else "Leer más")
        }
    }
}

/** Desplazamiento horizontal que además responde a la rueda del ratón (solo cuando la fila se puede desplazar). */
fun Modifier.hScroll(state: ScrollState): Modifier = this
    .pointerInput(state) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type == PointerEventType.Scroll && state.maxValue > 0) {
                    val c = e.changes.firstOrNull() ?: continue
                    val d = if (c.scrollDelta.x != 0f) c.scrollDelta.x else c.scrollDelta.y
                    val atStart = state.value == 0 && d < 0
                    val atEnd = state.value >= state.maxValue && d > 0
                    if (!atStart && !atEnd) {
                        state.dispatchRawDelta(d * 60f)
                        e.changes.forEach { it.consume() }
                    }
                }
            }
        }
    }
    .horizontalScroll(state)
