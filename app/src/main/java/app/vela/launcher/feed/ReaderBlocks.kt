/**
 * An article turned into blocks (headings, paragraphs, quotes, pictures, lists) that the reader
 * draws natively.
 */
package app.vela.launcher.feed

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** A piece of an article, rendered natively instead of in a web view. */
sealed interface ReaderBlock {
    data class Paragraph(val text: AnnotatedString) : ReaderBlock
    data class Heading(val level: Int, val text: AnnotatedString) : ReaderBlock
    data class Image(val url: String, val alt: String?, val caption: AnnotatedString?) : ReaderBlock
    data class Quote(val text: AnnotatedString) : ReaderBlock
    data class ListItem(val marker: String, val depth: Int, val text: AnnotatedString) : ReaderBlock
    data class Code(val text: String) : ReaderBlock
    data class Table(val rows: List<List<AnnotatedString>>) : ReaderBlock
    data class Embed(val url: String) : ReaderBlock
    data object Divider : ReaderBlock
}

/**
 * Turns extracted article HTML into [ReaderBlock]s, keeping what a reader must not lose: headings,
 * bold and italic runs, links, lists, quotes with their pictures, captions and alt text, code,
 * tables and dividers. This is how Loom's reader builds its article too.
 */
class ArticleHtml(private val linkColor: Color) {

    private val out = mutableListOf<ReaderBlock>()
    private var line = AnnotatedString.Builder()
    private var lastWasSpace = true
    private val seenImages = HashSet<String>()

    fun parse(
        html: String,
        baseUrl: String?,
        skipImage: String?,
        title: String? = null,
    ): List<ReaderBlock> {
        skipImage?.let { seenImages += it }
        val body = Jsoup.parse(html, baseUrl ?: "").body()
        blocks(body)
        flushParagraph()
        // Pages usually repeat the headline at the top of the article; it's already shown.
        val norm = { text: String -> text.lowercase().filter { it.isLetterOrDigit() } }
        if (title != null) {
            val index = out.take(3).indexOfFirst {
                it is ReaderBlock.Heading && norm(it.text.text) == norm(title)
            }
            if (index >= 0) out.removeAt(index)
        }
        return out
    }

    private fun blocks(el: Element) {
        for (node in el.childNodes()) block(node)
    }

    private fun block(node: Node) {
        if (node is TextNode) {
            appendText(node.text())
            return
        }
        if (node !is Element) return
        when (val tag = node.tagLc()) {
            "script", "style", "noscript", "svg", "form", "button", "input", "select",
            "textarea", "nav", "template" -> Unit

            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                flushParagraph()
                val text = inlineOf(node)
                if (text.isNotBlank()) out += ReaderBlock.Heading(tag[1] - '0', text)
            }

            "p", "div", "section", "article", "main", "header", "footer", "aside", "center",
            "details", "summary", "dl", "dd", "dt" -> {
                flushParagraph()
                blocks(node)
                flushParagraph()
            }

            "br" -> newline()
            "hr" -> {
                flushParagraph()
                out += ReaderBlock.Divider
            }

            "img" -> image(node, null)
            "picture" -> node.selectFirst("img")?.let { image(it, null) }

            "figure" -> {
                flushParagraph()
                val caption = node.selectFirst("figcaption")?.let { inlineOf(it) }
                val img = node.selectFirst("img")
                if (img != null) {
                    image(img, caption)
                } else {
                    node.selectFirst("figcaption")?.remove()
                    blocks(node)
                    flushParagraph()
                    caption?.let { if (it.isNotBlank()) out += ReaderBlock.Paragraph(it) }
                }
            }

            "blockquote" -> {
                flushParagraph()
                val text = inlineOf(node, blockBreaks = true)
                if (text.isNotBlank()) out += ReaderBlock.Quote(text)
                node.select("img").forEach { image(it, null) }
            }

            "ul", "ol" -> list(node, 0)

            "pre" -> {
                flushParagraph()
                out += ReaderBlock.Code(node.wholeText().trimEnd())
            }

            "table" -> table(node)

            "iframe", "video", "audio", "embed", "object" -> {
                flushParagraph()
                val src = node.absUrl("src").ifEmpty {
                    node.selectFirst("source[src]")?.absUrl("src").orEmpty()
                }
                if (src.startsWith("http")) out += ReaderBlock.Embed(src)
            }

            else -> inline(node, line)
        }
    }

    private fun list(listEl: Element, depth: Int) {
        flushParagraph()
        var number = listEl.attr("start").toIntOrNull() ?: 1
        val ordered = listEl.tagLc() == "ol"
        for (li in listEl.children()) {
            if (li.tagLc() != "li") continue
            val nested = li.children().filter { it.tagLc() == "ul" || it.tagLc() == "ol" }
            nested.forEach { it.remove() }
            val text = inlineOf(li, blockBreaks = true)
            if (text.isNotBlank()) {
                out += ReaderBlock.ListItem(if (ordered) "$number." else "•", depth, text)
            }
            number++
            nested.forEach { list(it, depth + 1) }
        }
    }

    private fun table(t: Element) {
        flushParagraph()
        val rows = t.select("tr").map { tr ->
            tr.children().filter { it.tagLc() == "td" || it.tagLc() == "th" }
                .map { inlineOf(it) }
        }.filter { it.isNotEmpty() }
        if (rows.isNotEmpty()) out += ReaderBlock.Table(rows)
    }

    private fun image(img: Element, caption: AnnotatedString?) {
        val url = img.absUrl("src").ifEmpty { img.attr("src") }
        if (!url.startsWith("http") || !seenImages.add(url)) return
        val width = img.attr("width").toIntOrNull()
        val height = img.attr("height").toIntOrNull()
        if ((width != null && width <= 2) || (height != null && height <= 2)) return
        flushParagraph()
        out += ReaderBlock.Image(
            url,
            img.attr("alt").takeIf { it.isNotBlank() },
            caption?.takeIf { it.isNotBlank() },
        )
    }

    private fun inlineOf(el: Element, blockBreaks: Boolean = false): AnnotatedString {
        val saved = line
        val savedSpace = lastWasSpace
        line = AnnotatedString.Builder()
        lastWasSpace = true
        for (node in el.childNodes()) inlineNode(node, line, blockBreaks)
        val result = trim(line.toAnnotatedString())
        line = saved
        lastWasSpace = savedSpace
        return result
    }

    private fun inline(el: Element, builder: AnnotatedString.Builder) =
        inlineNode(el, builder, false)

    private fun inlineNode(node: Node, builder: AnnotatedString.Builder, blockBreaks: Boolean) {
        if (node is TextNode) {
            appendText(node.text(), builder)
            return
        }
        if (node !is Element) return
        val style: SpanStyle? = when (node.tagLc()) {
            "b", "strong" -> SpanStyle(fontWeight = FontWeight.Bold)
            "i", "em", "cite", "dfn" -> SpanStyle(fontStyle = FontStyle.Italic)
            "u", "ins" -> SpanStyle(textDecoration = TextDecoration.Underline)
            "s", "del", "strike" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            "code", "kbd", "samp", "tt" -> SpanStyle(
                fontFamily = FontFamily.Monospace,
                background = linkColor.copy(alpha = 0.08f),
            )
            "sup" -> SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 0.75.em)
            "sub" -> SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 0.75.em)
            "mark" -> SpanStyle(background = linkColor.copy(alpha = 0.2f))
            else -> null
        }
        when (node.tagLc()) {
            "script", "style", "noscript", "svg", "img", "picture", "figure", "iframe",
            "video", "audio", "button", "form" -> return

            "br" -> {
                builder.append('\n')
                lastWasSpace = true
                return
            }

            "p", "div", "li", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6" ->
                if (blockBreaks && builder.length > 0) {
                    builder.append("\n\n")
                    lastWasSpace = true
                }
        }
        val href = if (node.tagLc() == "a") node.absUrl("href") else ""
        val pushed = mutableListOf<Int>()
        if (href.startsWith("http") || href.startsWith("mailto:")) {
            pushed += builder.pushLink(
                LinkAnnotation.Url(
                    href,
                    TextLinkStyles(
                        SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
                    ),
                ),
            )
        }
        style?.let { pushed += builder.pushStyle(it) }
        for (child in node.childNodes()) inlineNode(child, builder, blockBreaks)
        repeat(pushed.size) { builder.pop() }
    }

    private fun appendText(raw: String, builder: AnnotatedString.Builder = line) {
        val collapsed = raw.replace(Regex("\\s+"), " ")
        if (collapsed.isEmpty()) return
        val text = if (lastWasSpace) collapsed.trimStart() else collapsed
        if (text.isEmpty()) return
        builder.append(text)
        lastWasSpace = text.endsWith(' ')
    }

    private fun newline() {
        line.append('\n')
        lastWasSpace = true
    }

    private fun flushParagraph() {
        val text = trim(line.toAnnotatedString())
        if (text.isNotBlank()) out += ReaderBlock.Paragraph(text)
        line = AnnotatedString.Builder()
        lastWasSpace = true
    }

    private fun trim(value: AnnotatedString): AnnotatedString {
        val start = value.text.indexOfFirst { !it.isWhitespace() }
        if (start < 0) return AnnotatedString("")
        val end = value.text.indexOfLast { !it.isWhitespace() } + 1
        return value.subSequence(start, end)
    }

    /** Lower-case tag name (the jsoup Readability4J uses has no normalName()). */
    private fun Element.tagLc(): String = tagName().lowercase()
}
