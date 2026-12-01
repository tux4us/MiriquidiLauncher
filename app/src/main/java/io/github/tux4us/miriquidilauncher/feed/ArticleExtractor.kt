// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.feed

import java.net.URI
import java.nio.charset.Charset

/**
 * Ergebnis der Volltext-Extraktion: [html] ist bereinigtes Artikel-HTML mit absoluten HTTPS-Adressen,
 * [textLength] die Länge des sichtbaren Textes.
 */
data class ExtractedArticle(val html: String, val textLength: Int)

/**
 * Holt den Haupttext eines Artikels samt Medien (Bilder, Video, Audio) aus dem HTML einer Webseite. Reine
 * Textverarbeitung ohne Android-Bezug, ohne Bibliothek und ohne Auswertung von JavaScript.
 *
 * Ablauf: [HtmlTree] liest das (oft fehlerhafte) HTML in einen Baum, [findContainer] wählt den Knoten mit dem
 * Artikeltext (`<article>`, `itemprop="articleBody"`, typische Klassen, sonst Absatz-Bewertung nach dem Vorbild
 * von Readability), [render] gibt ihn mit einer festen Liste erlaubter Tags und Attribute wieder aus. Medien
 * werden dabei auf eine einfache Form gebracht: ein `<img>` mit einer absoluten HTTPS-Adresse (aus `src`,
 * Lazy-Load-Attributen oder `srcset`), `<video>`/`<audio>` mit Bedienelementen, eingebettete Videos
 * (`<iframe>`) als Link zur Abspielseite.
 */
object ArticleExtractor {
    /** Mindestlänge des Textes, ab der eine Extraktion als Artikel gilt. */
    const val MIN_TEXT = 200

    /** Der Text einer Seite wird nur bis zu dieser Zahl an Knoten ausgewertet (Schutz vor manipulierten Seiten). */
    private const val MAX_NODES = 150_000
    private const val MAX_OUTPUT_CHARS = NewsApi.MAX_BODY_CHARS

    /**
     * @param page HTML der Seite
     * @param pageUrl Adresse der Seite nach Weiterleitungen; Grundlage für relative Adressen
     * @param title Titel des Artikels; eine gleichlautende Überschrift am Anfang wird entfernt, weil die
     *   Leseansicht den Titel selbst zeigt
     * @return `null`, wenn kein Artikeltext von mindestens [MIN_TEXT] Zeichen gefunden wurde
     */
    fun extract(page: String, pageUrl: String, title: String = ""): ExtractedArticle? {
        val tree = HtmlTree.parse(page) ?: return null
        val container = findContainer(tree.root) ?: return null
        val context = RenderContext(pageUrl)
        val out = StringBuilder()
        render(container, context, out, dropTitle = title)
        var html = out.toString().trim()
        if (html.length > MAX_OUTPUT_CHARS) html = FeedText.head(html, MAX_OUTPUT_CHARS)
        val length = FeedText.plainText(html).length
        if (length < MIN_TEXT) return null
        if (!html.contains("<img", ignoreCase = true)) {
            // Titelbild steht oft im Seitenkopf statt im Artikel.
            ogImage(tree.root, pageUrl)?.let { html = "<p><img src=\"${FeedText.escapeHtml(it)}\" alt=\"\"></p>\n$html" }
        }
        return ExtractedArticle(html, length)
    }

    /**
     * Entscheidet, ob der extrahierte Text den Feed-Text ersetzen soll: nur, wenn er deutlich länger ist. So bleibt ein
     * vollständiger Feed-Text erhalten, falls die Extraktion den falschen Teil der Seite erwischt hat.
     */
    fun isFuller(feedHtml: String, extracted: ExtractedArticle): Boolean {
        val feedLength = FeedText.plainText(feedHtml).length
        return extracted.textLength >= maxOf(feedLength * 5 / 4, feedLength + 150)
    }

    /** Wirkt der Feed-Text wie eine Kurzfassung (kurz, endet mit „…“ oder „Weiterlesen“, bricht mitten im Satz ab)? */
    fun looksTruncated(feedHtml: String): Boolean {
        val text = FeedText.plainText(feedHtml)
        if (text.length < 400) return true
        val tail = text.takeLast(200).lowercase()
        if (TRUNCATION_MARKERS.any { tail.contains(it) }) return true
        val last = text.trimEnd().lastOrNull() ?: return true
        return text.length < 1_500 && last !in SENTENCE_END
    }

    private val TRUNCATION_MARKERS = listOf(
        "[…]", "[...]", "weiterlesen", "read more", "continue reading", "mehr lesen", "mehr erfahren",
        "lire la suite", "leer más", "appeared first on", "erschien zuerst auf", "weiter lesen",
    )
    private val SENTENCE_END = setOf('.', '!', '?', '"', '“', '”', '»', '«', ')', '\'', '’', '…')

    // region Seitenerkennung -----------------------------------------------------------------------

    private val NOISE_TAGS = setOf(
        "script", "style", "noscript", "template", "form", "nav", "aside", "footer", "button", "input", "select",
        "textarea", "svg", "canvas", "dialog", "object", "embed", "link", "meta", "base", "head", "menu", "map",
        "label", "fieldset", "datalist", "optgroup", "option", "applet", "frame", "frameset",
    )

    private val UNLIKELY = Regex(
        "(^|[^a-z])(comment|comments|disqus|sidebar|side-bar|share|sharing|social|related|recommend|newsletter|" +
            "cookie|consent|banner|advert|adverts|ad|ads|sponsor|promo|popup|modal|breadcrumb|breadcrumbs|menu|" +
            "subscribe|subscription|author-box|authorbox|widget|toolbar|pagination|pager|print|skip|sr-only|" +
            "screen-reader|visually-hidden|taboola|outbrain|byline-share|tags|tag-list)([^a-z]|$)",
        RegexOption.IGNORE_CASE,
    )
    private val LIKELY = Regex(
        "(^|[^a-z])(article|articlebody|article-body|article-content|content|entry|entry-content|post|post-content|" +
            "post-body|story|story-body|main|text|body|blog|page-content|rich-text|prose)([^a-z]|$)",
        RegexOption.IGNORE_CASE,
    )
    private val CONTENT_CLASS = Regex(
        "(entry-content|post-content|article-body|article__body|article-content|article__content|story-body|post-body|" +
            "td-post-content|c-article|content__article-body|rich-text|articlebody|single-content|post__content|" +
            "article-text|articletext|text-block|wysiwyg|prose)",
        RegexOption.IGNORE_CASE,
    )

    private fun hints(node: HtmlElement): String = (node.attr("class").orEmpty() + " " + node.attr("id").orEmpty()).trim()

    private fun isHidden(node: HtmlElement): Boolean {
        if (node.attr("hidden") != null) return true
        if (node.attr("aria-hidden").equals("true", ignoreCase = true) && node.name != "img") return true
        val style = node.attr("style")?.replace(" ", "")?.lowercase() ?: return false
        return style.contains("display:none") || style.contains("visibility:hidden")
    }

    /** Knoten mit dem Artikeltext oder `null`, wenn die Seite keinen Absatztext enthält. */
    internal fun findContainer(root: HtmlElement): HtmlElement? {
        // 1. Ausdrückliche Auszeichnung: itemprop="articleBody", <article>, typische Klassen.
        val explicit = ArrayList<HtmlElement>()
        walk(root) { el ->
            val marked = el.attr("itemprop")?.contains("articleBody", ignoreCase = true) == true ||
                el.name == "article" || el.attr("role") == "article" ||
                CONTENT_CLASS.containsMatchIn(hints(el))
            if (marked) explicit.add(el)
        }
        val bestExplicit = explicit
            .filter { !isHidden(it) }
            .map { it to paragraphScore(it) }
            .maxByOrNull { it.second }
        if (bestExplicit != null && bestExplicit.second >= MIN_TEXT) {
            // Mehrere verschachtelte Treffer (article > div.entry-content): der innerste mit fast demselben Text ist genauer.
            return tighten(bestExplicit.first, bestExplicit.second)
        }

        // 2. Absatz-Bewertung: jeder Absatz erhöht die Punkte seines Elternknotens (voll) und Großelternknotens (halb).
        val scores = LinkedHashMap<HtmlElement, Double>()
        walk(root) { el ->
            if (el.name != "p" && el.name != "pre" && el.name != "td" && el.name != "blockquote") return@walk
            if (isHidden(el)) return@walk
            val text = el.textContent()
            if (text.length < 25) return@walk
            val points = 1.0 + text.count { it == ',' || it == '，' } + minOf(text.length / 100, 3)
            val parent = el.parent ?: return@walk
            scores[parent] = (scores[parent] ?: 0.0) + points
            parent.parent?.let { scores[it] = (scores[it] ?: 0.0) + points / 2 }
        }
        var best: HtmlElement? = null
        var bestScore = 0.0
        for ((el, raw) in scores) {
            val h = hints(el)
            var score = raw
            if (el.name == "main") score += 10
            if (UNLIKELY.containsMatchIn(h) && !LIKELY.containsMatchIn(h)) score -= 25
            if (LIKELY.containsMatchIn(h)) score += 15
            score *= (1.0 - linkDensity(el)).coerceIn(0.0, 1.0)
            if (score > bestScore) {
                bestScore = score
                best = el
            }
        }
        val chosen = best ?: return null
        return if (paragraphScore(chosen) >= MIN_TEXT) chosen else null
    }

    /** Geht in einen einzelnen Kindknoten, der fast den ganzen Absatztext enthält (z. B. `div.entry-content`). */
    private fun tighten(node: HtmlElement, score: Int): HtmlElement {
        var current = node
        var currentScore = score
        while (true) {
            val child = current.children.filterIsInstance<HtmlElement>()
                .maxByOrNull { paragraphScore(it) } ?: return current
            val childScore = paragraphScore(child)
            if (childScore >= currentScore * 9 / 10 && childScore >= MIN_TEXT && !isHidden(child) && child.name in CONTAINER_TAGS) {
                current = child
                currentScore = childScore
            } else {
                return current
            }
        }
    }

    private val CONTAINER_TAGS = setOf("div", "section", "article", "main")

    /** Länge des Absatztextes unterhalb des Knotens ohne Navigation, Fußzeilen und verborgene Teile. */
    private fun paragraphScore(node: HtmlElement): Int {
        var total = 0
        walk(node, skip = { it.name in NOISE_TAGS || isHidden(it) }) { el ->
            if (el.name == "p" || el.name == "li" || el.name == "pre") total += el.textContent().length
        }
        return total
    }

    private fun linkDensity(node: HtmlElement): Double {
        val all = node.textContent().length
        if (all == 0) return 1.0
        var linked = 0
        walk(node) { if (it.name == "a" && it.attr("href")?.startsWith("#") != true) linked += it.textContent().length }
        return linked.toDouble() / all
    }

    private fun walk(node: HtmlElement, skip: (HtmlElement) -> Boolean = { false }, visit: (HtmlElement) -> Unit) {
        val stack = ArrayDeque<HtmlElement>()
        stack.addLast(node)
        while (stack.isNotEmpty()) {
            val el = stack.removeLast()
            if (el !== node && skip(el)) continue
            visit(el)
            for (i in el.children.indices.reversed()) (el.children[i] as? HtmlElement)?.let { stack.addLast(it) }
        }
    }

    // endregion

    // region Ausgabe -------------------------------------------------------------------------------

    private class RenderContext(val pageUrl: String) {
        var titleDropped = false
        var nodes = 0
    }

    private val KEEP = setOf(
        "p", "br", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote", "pre", "code", "em",
        "strong", "b", "i", "u", "s", "sub", "sup", "small", "mark", "del", "ins", "abbr", "a", "figure", "figcaption",
        "table", "thead", "tbody", "tfoot", "tr", "td", "th", "caption", "dl", "dt", "dd", "div", "cite", "q", "kbd",
        "time", "address",
    )
    private val ALLOWED_ATTRIBUTES = mapOf(
        "abbr" to setOf("title"),
        "td" to setOf("colspan", "rowspan"),
        "th" to setOf("colspan", "rowspan"),
        "ol" to setOf("start"),
    )
    private val NUMERIC_ATTRIBUTES = setOf("colspan", "rowspan", "start")
    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val TRACKER_HINT = Regex("(/pixel\\.(gif|png)|beacon|/tracking|/tracker|1x1\\.|spacer\\.gif|blank\\.gif|doubleclick)", RegexOption.IGNORE_CASE)

    private fun render(node: HtmlElement, ctx: RenderContext, out: StringBuilder, dropTitle: String) {
        if (++ctx.nodes > MAX_NODES || out.length > MAX_OUTPUT_CHARS) return
        for (child in node.children) {
            when (child) {
                is HtmlText -> if (child.text.isNotBlank() || out.isNotEmpty()) out.append(escapeText(child.text))
                is HtmlElement -> renderElement(child, ctx, out, dropTitle)
            }
        }
    }

    private fun renderElement(el: HtmlElement, ctx: RenderContext, out: StringBuilder, dropTitle: String) {
        if (++ctx.nodes > MAX_NODES || out.length > MAX_OUTPUT_CHARS) return
        val name = el.name
        if (name in NOISE_TAGS || isHidden(el)) return
        val h = hints(el)
        if (h.isNotEmpty() && UNLIKELY.containsMatchIn(h) && !LIKELY.containsMatchIn(h)) return
        when (name) {
            "img" -> return renderImage(el, ctx, out)
            "picture" -> return renderPicture(el, ctx, out)
            "video" -> return renderMedia(el, ctx, out, video = true)
            "audio" -> return renderMedia(el, ctx, out, video = false)
            "iframe" -> return renderEmbed(el, ctx, out)
            "source", "track", "param" -> return
        }
        if (name in HEADINGS && !ctx.titleDropped && dropTitle.isNotBlank() && sameTitle(el.textContent(), dropTitle)) {
            ctx.titleDropped = true
            return
        }
        // Links, die nur aus Wegweisern bestehen (lange Linklisten ohne Text), gehören nicht zum Artikel.
        if (name in LINK_LISTS && el.textContent().length in 1..400 && linkDensity(el) > 0.8 && !hasMedia(el)) return
        if (name !in KEEP) {
            // Unbekannte Tags (span, section, font, picture-Reste, …): Inhalt bleiben, Tag entfällt.
            render(el, ctx, out, dropTitle)
            return
        }
        if (name == "p" && el.children.isEmpty()) return
        if (name == "br" || name == "hr") {
            out.append('<').append(name).append('>')
            return
        }
        val inner = StringBuilder()
        render(el, ctx, inner, dropTitle)
        val content = inner.toString()
        if (content.isBlank()) return
        if (name == "p" && FeedText.plainText(content).isEmpty() && !content.contains("<img") && !content.contains("<video") && !content.contains("<audio")) return
        out.append('<').append(name)
        if (name == "a") {
            val href = el.attr("href")?.let { absolute(it, ctx.pageUrl, upgrade = false, allowMail = true) }
            if (href != null) out.append(" href=\"").append(FeedText.escapeHtml(href)).append('"')
        } else {
            ALLOWED_ATTRIBUTES[name]?.forEach { attribute ->
                val value = el.attr(attribute)?.trim()
                if (value != null && (attribute !in NUMERIC_ATTRIBUTES || value.toIntOrNull() != null)) {
                    out.append(' ').append(attribute).append("=\"").append(FeedText.escapeHtml(value)).append('"')
                }
            }
        }
        out.append('>').append(content).append("</").append(name).append('>')
        if (name in BLOCK_BREAK) out.append('\n')
    }

    private val LINK_LISTS = setOf("ul", "ol", "div", "section")
    private val BLOCK_BREAK = setOf("p", "div", "li", "ul", "ol", "blockquote", "figure", "table", "h1", "h2", "h3", "h4", "h5", "h6", "pre")

    private fun hasMedia(el: HtmlElement): Boolean {
        var found = false
        walk(el) { if (it.name == "img" || it.name == "video" || it.name == "audio" || it.name == "iframe") found = true }
        return found
    }

    private fun sameTitle(heading: String, title: String): Boolean {
        fun norm(s: String) = FeedText.plainText(s).lowercase().filter { it.isLetterOrDigit() }
        val a = norm(heading)
        val b = norm(title)
        return a.isNotEmpty() && (a == b || (a.length > 12 && (b.startsWith(a) || a.startsWith(b))))
    }

    private fun renderImage(el: HtmlElement, ctx: RenderContext, out: StringBuilder, fallbackSrcset: String? = null) {
        if (isTiny(el)) return
        val src = imageSource(el, fallbackSrcset, ctx.pageUrl) ?: return
        if (TRACKER_HINT.containsMatchIn(src)) return
        out.append("<img src=\"").append(FeedText.escapeHtml(src)).append('"')
        val alt = el.attr("alt")
        out.append(" alt=\"").append(FeedText.escapeHtml(alt.orEmpty())).append('"')
        val titleAttr = el.attr("title")
        if (!titleAttr.isNullOrBlank()) out.append(" title=\"").append(FeedText.escapeHtml(titleAttr)).append('"')
        out.append('>')
    }

    private fun renderPicture(el: HtmlElement, ctx: RenderContext, out: StringBuilder) {
        var img: HtmlElement? = null
        var sourceSet: String? = null
        for (child in el.children) {
            val c = child as? HtmlElement ?: continue
            if (c.name == "img") img = c
            if (c.name == "source" && sourceSet == null) sourceSet = c.attr("srcset") ?: c.attr("data-srcset")
        }
        if (img != null) renderImage(img, ctx, out, sourceSet)
    }

    private fun isTiny(el: HtmlElement): Boolean {
        fun small(attribute: String): Boolean = el.attr(attribute)?.trim()?.removeSuffix("px")?.toIntOrNull()?.let { it in 0..2 } == true
        return small("width") || small("height")
    }

    private val SRCSET_SEPARATOR = Regex(",\\s+|(?<=\\d[wx]),")
    private val LAZY_SOURCES = listOf("data-src", "data-lazy-src", "data-original", "data-lazy", "data-full-src", "data-orig-file", "src")
    private val LAZY_SETS = listOf("data-srcset", "data-lazy-srcset", "srcset")

    private fun imageSource(el: HtmlElement, fallbackSet: String?, pageUrl: String): String? {
        val sets = LAZY_SETS.mapNotNull { el.attr(it) } + listOfNotNull(fallbackSet)
        for (set in sets) bestFromSrcset(set)?.let { candidate -> absolute(candidate, pageUrl, upgrade = true)?.let { return it } }
        for (attribute in LAZY_SOURCES) {
            val value = el.attr(attribute)?.trim() ?: continue
            if (value.isEmpty() || value.startsWith("data:", ignoreCase = true)) continue
            absolute(value, pageUrl, upgrade = true)?.let { return it }
        }
        return null
    }

    /** Wählt aus einem `srcset` das größte Bild bis 1600 Pixel Breite, sonst das kleinste größere. */
    internal fun bestFromSrcset(srcset: String): String? {
        data class Candidate(val url: String, val width: Int)
        if (srcset.trimStart().startsWith("data:", ignoreCase = true)) return null
        // Kommas gehören auch zu Adressen (z. B. `w_300,h_200`); getrennt wird nur nach Leerraum oder einer Größenangabe.
        val candidates = srcset.split(SRCSET_SEPARATOR).mapNotNull { part ->
            val pieces = part.trim().split(Regex("\\s+"))
            val url = pieces.firstOrNull()?.takeIf { it.isNotEmpty() && !it.startsWith("data:", ignoreCase = true) } ?: return@mapNotNull null
            val descriptor = pieces.getOrNull(1).orEmpty()
            val width = when {
                descriptor.endsWith("w") -> descriptor.dropLast(1).toIntOrNull() ?: 0
                descriptor.endsWith("x") -> ((descriptor.dropLast(1).toDoubleOrNull() ?: 1.0) * 800).toInt()
                else -> 0
            }
            Candidate(url, width)
        }
        if (candidates.isEmpty()) return null
        val within = candidates.filter { it.width in 1..1600 }.maxByOrNull { it.width }
        return (within ?: candidates.minByOrNull { if (it.width == 0) Int.MAX_VALUE else it.width } ?: candidates.first()).url
    }

    private fun renderMedia(el: HtmlElement, ctx: RenderContext, out: StringBuilder, video: Boolean) {
        val sources = ArrayList<Pair<String, String?>>()
        el.attr("src")?.let { s -> absolute(s, ctx.pageUrl, upgrade = true)?.let { sources += it to el.attr("type") } }
        for (child in el.children) {
            val c = child as? HtmlElement ?: continue
            if (c.name != "source") continue
            val s = c.attr("src") ?: continue
            absolute(s, ctx.pageUrl, upgrade = true)?.let { sources += it to c.attr("type") }
        }
        if (sources.isEmpty()) return
        val tag = if (video) "video" else "audio"
        out.append('<').append(tag).append(" controls preload=\"none\"")
        if (video) {
            el.attr("poster")?.let { absolute(it, ctx.pageUrl, upgrade = true) }?.let {
                out.append(" poster=\"").append(FeedText.escapeHtml(it)).append('"')
            }
        }
        out.append('>')
        for ((url, type) in sources) {
            out.append("<source src=\"").append(FeedText.escapeHtml(url)).append('"')
            if (!type.isNullOrBlank() && type.length < 80 && type.all { it.isLetterOrDigit() || it in "/;=+.- " }) {
                out.append(" type=\"").append(FeedText.escapeHtml(type)).append('"')
            }
            out.append('>')
        }
        // Wiedergabe-Link als Rückfall, falls die Ansicht das Format nicht abspielt.
        out.append("<a href=\"").append(FeedText.escapeHtml(sources.first().first)).append("\">").append(hostOf(sources.first().first)).append("</a>")
        out.append("</").append(tag).append(">\n")
    }

    /** Eingebettete Seiten (YouTube, Vimeo, …) laufen ohne JavaScript nicht; sie erscheinen als Link zur Abspielseite. */
    private fun renderEmbed(el: HtmlElement, ctx: RenderContext, out: StringBuilder) {
        val raw = el.attr("src") ?: el.attr("data-src") ?: return
        val url = absolute(raw, ctx.pageUrl, upgrade = true, allowMail = false) ?: return
        val watch = watchUrl(url) ?: url
        val label = hostOf(watch)
        out.append("<p><a href=\"").append(FeedText.escapeHtml(watch)).append("\">▶ ").append(FeedText.escapeHtml(label)).append("</a></p>\n")
    }

    internal fun watchUrl(url: String): String? {
        val uri = try { URI(url) } catch (ignored: Exception) { return null }
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val segments = (uri.rawPath ?: "").split('/').filter { it.isNotEmpty() }
        return when {
            host == "youtube.com" || host == "youtube-nocookie.com" || host == "m.youtube.com" ->
                segments.getOrNull(1)?.takeIf { segments.firstOrNull() == "embed" && it.matches(ID) }?.let { "https://www.youtube.com/watch?v=$it" }
            host == "player.vimeo.com" ->
                segments.getOrNull(1)?.takeIf { segments.firstOrNull() == "video" && it.all(Char::isDigit) }?.let { "https://vimeo.com/$it" }
            else -> null
        }
    }

    private val ID = Regex("[A-Za-z0-9_-]{6,20}")

    private fun hostOf(url: String): String = try {
        URI(url).host?.removePrefix("www.").orEmpty().ifEmpty { url }
    } catch (ignored: Exception) {
        url
    }

    private fun ogImage(root: HtmlElement, pageUrl: String): String? {
        var found: String? = null
        walk(root) { el ->
            if (found == null && el.name == "meta") {
                val key = (el.attr("property") ?: el.attr("name"))?.lowercase()
                if (key == "og:image" || key == "og:image:secure_url" || key == "twitter:image") {
                    found = el.attr("content")?.let { absolute(it, pageUrl, upgrade = true) }
                }
            }
        }
        return found
    }

    private fun escapeText(text: String): String = text.replace("<", "&lt;").replace(">", "&gt;")

    /**
     * Löst [raw] gegen [base] auf. Ergebnis nur mit `https://` (bei [upgrade] wird `http://` hochgestuft, für Medien) oder,
     * mit [allowMail], `mailto:`. Alles andere (`javascript:`, `data:`, `blob:`, Adressen mit Benutzerangaben) ergibt `null`.
     */
    internal fun absolute(raw: String, base: String, upgrade: Boolean, allowMail: Boolean = false): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        if (value.startsWith("#")) return if (allowMail) "#" else null
        if (allowMail && value.startsWith("mailto:", ignoreCase = true)) return value.takeIf { it.length < 300 }
        val resolved = try {
            URI(base).resolve(value.replace(" ", "%20")).toString()
        } catch (ignored: Exception) {
            return null
        }
        val uri = try { URI(resolved) } catch (ignored: Exception) { return null }
        if (uri.host.isNullOrBlank() || uri.userInfo != null) return null
        return when {
            resolved.startsWith("https://", ignoreCase = true) -> resolved
            resolved.startsWith("http://", ignoreCase = true) -> if (upgrade) "https://" + resolved.substring(7) else resolved
            else -> null
        }
    }

    // endregion

    // region Zeichenkodierung ----------------------------------------------------------------------

    private val META_CHARSET = Regex("<meta[^>]+charset\\s*=\\s*[\"']?\\s*([A-Za-z0-9_.:-]+)", RegexOption.IGNORE_CASE)

    /** Dekodiert eine HTML-Antwort: Byte-Order-Marke und HTTP-Kopf haben Vorrang, dann `<meta charset>`, sonst UTF-8. */
    fun decode(bytes: ByteArray, contentType: String?): String {
        val headerHasCharset = contentType?.contains("charset", ignoreCase = true) == true
        if (headerHasCharset) return FeedParser.decode(bytes, contentType)
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
        val declared = META_CHARSET.find(head)?.groupValues?.get(1)
        val charset = declared?.let {
            try {
                Charset.forName(it)
            } catch (ignored: IllegalArgumentException) {
                null
            }
        }
        return if (charset != null) String(bytes, charset) else FeedParser.decode(bytes, null)
    }

    // endregion
}

// region HTML-Baum -----------------------------------------------------------------------------------

/** Knoten des vereinfachten HTML-Baums. */
sealed interface HtmlNode

class HtmlText(val text: String) : HtmlNode

class HtmlElement(val name: String, private val attributes: Map<String, String>, val parent: HtmlElement?) : HtmlNode {
    val children = ArrayList<HtmlNode>()

    fun attr(key: String): String? = attributes[key]

    /** Sichtbarer Text unterhalb des Knotens, ohne Skripte und Formularelemente. */
    fun textContent(): String {
        val sb = StringBuilder()
        collect(this, sb)
        return sb.toString().replace(WHITESPACE, " ").trim()
    }

    private fun collect(node: HtmlElement, sb: StringBuilder) {
        for (child in node.children) {
            when (child) {
                is HtmlText -> sb.append(FeedText.decodeEntities(child.text))
                is HtmlElement -> if (child.name != "script" && child.name != "style") {
                    if (child.name == "br" || child.name == "p" || child.name == "div" || child.name == "li") sb.append(' ')
                    collect(child, sb)
                }
            }
        }
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * Fehlertoleranter HTML-Leser: kennt leere Elemente, Rohtext-Elemente (`script`, `style`), Kommentare, schließt
 * `p`/`li`/`td` & Co. implizit und ignoriert Endtags ohne passendes Starttag. Er prüft nichts und führt nichts aus.
 */
class HtmlTree private constructor(val root: HtmlElement) {
    companion object {
        private const val MAX_NODES = 400_000
        private const val MAX_DEPTH = 256

        private val VOID = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
        private val RAW_TEXT = setOf("script", "style", "textarea", "title", "noscript", "template")

        /** Tags, deren Start ein offenes `<p>` beendet. */
        private val CLOSES_P = setOf(
            "p", "div", "ul", "ol", "li", "table", "blockquote", "pre", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "figure",
            "section", "article", "aside", "header", "footer", "nav", "form", "dl", "main", "address", "fieldset",
        )
        private val IMPLICIT_CLOSE: Map<String, Set<String>> = mapOf(
            "li" to setOf("li"), "dt" to setOf("dt", "dd"), "dd" to setOf("dt", "dd"),
            "tr" to setOf("tr", "td", "th"), "td" to setOf("td", "th"), "th" to setOf("td", "th"),
            "option" to setOf("option"), "thead" to setOf("tbody", "tfoot"), "tbody" to setOf("thead", "tbody", "tfoot"),
        )
        private val TAG_NAME = Regex("[a-zA-Z][a-zA-Z0-9:-]*")
        private val ATTRIBUTE = Regex(
            "([^\\s=/>\"'<]+)(?:\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>\"'=<`]+)))?",
        )

        /** @return `null`, wenn die Eingabe kein Element enthält */
        fun parse(html: String): HtmlTree? {
            val root = HtmlElement("#root", emptyMap(), null)
            var current = root
            var depth = 0
            var nodes = 0
            var i = 0
            val n = html.length
            val text = StringBuilder()

            fun flushText() {
                if (text.isNotEmpty()) {
                    current.children += HtmlText(text.toString())
                    text.setLength(0)
                    nodes++
                }
            }

            fun closeTo(name: String): Boolean {
                var el: HtmlElement? = current
                var steps = 0
                while (el != null && el !== root) {
                    if (el.name == name) {
                        repeat(steps + 1) {
                            current = current.parent ?: root
                            depth--
                        }
                        return true
                    }
                    el = el.parent
                    steps++
                }
                return false
            }

            while (i < n && nodes < MAX_NODES) {
                val lt = html.indexOf('<', i)
                if (lt < 0) {
                    text.append(html, i, n)
                    break
                }
                if (lt > i) text.append(html, i, lt)
                i = lt
                if (html.startsWith("<!--", i)) {
                    val end = html.indexOf("-->", i + 4)
                    i = if (end < 0) n else end + 3
                    continue
                }
                if (html.startsWith("<![CDATA[", i)) {
                    val end = html.indexOf("]]>", i + 9)
                    text.append(html, i + 9, if (end < 0) n else end)
                    i = if (end < 0) n else end + 3
                    continue
                }
                if (html.startsWith("<!", i) || html.startsWith("<?", i)) {
                    val end = html.indexOf('>', i + 2)
                    i = if (end < 0) n else end + 1
                    continue
                }
                if (html.startsWith("</", i)) {
                    val end = html.indexOf('>', i + 2)
                    if (end < 0) break
                    val name = TAG_NAME.find(html.substring(i + 2, end))?.value?.lowercase()
                    i = end + 1
                    if (name != null) {
                        flushText()
                        closeTo(name)
                    }
                    continue
                }
                val nameMatch = TAG_NAME.matchAt(html, i + 1)
                if (nameMatch == null) {
                    // Ein einzelnes „<“ im Text.
                    text.append('<')
                    i++
                    continue
                }
                val name = nameMatch.value.lowercase()
                var j = nameMatch.range.last + 1
                // Ende des Tags unter Beachtung von Anführungszeichen suchen.
                var quote = 0.toChar()
                while (j < n) {
                    val c = html[j]
                    if (quote != 0.toChar()) {
                        if (c == quote) quote = 0.toChar()
                    } else if (c == '"' || c == '\'') {
                        quote = c
                    } else if (c == '>') {
                        break
                    }
                    j++
                }
                if (j >= n) break
                val rawAttributes = html.substring(nameMatch.range.last + 1, j)
                val selfClosing = rawAttributes.trimEnd().endsWith("/")
                i = j + 1
                flushText()

                if (name in RAW_TEXT) {
                    // Inhalt wird verworfen (Skripte, Stile, Titel; bei noscript tragen Lazy-Load-Bilder ihre Adresse ohnehin in Attributen).
                    val close = Regex("</$name\\s*>", RegexOption.IGNORE_CASE).find(html, i)
                    i = close?.let { it.range.last + 1 } ?: n
                    continue
                }

                if (name in CLOSES_P && current.name == "p") {
                    current = current.parent ?: root
                    depth--
                }
                IMPLICIT_CLOSE[name]?.let { closes ->
                    var el: HtmlElement? = current
                    while (el != null && el !== root) {
                        if (el.name in closes) {
                            while (current !== el) {
                                current = current.parent ?: root
                                depth--
                            }
                            current = current.parent ?: root
                            depth--
                            break
                        }
                        if (el.name == "ul" || el.name == "ol" || el.name == "table" || el.name == "dl") break
                        el = el.parent
                    }
                }

                val attributes = LinkedHashMap<String, String>()
                for (m in ATTRIBUTE.findAll(rawAttributes)) {
                    val key = m.groupValues[1].lowercase()
                    if (key == "/" || key.isEmpty()) continue
                    val value = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
                    if (key !in attributes) attributes[key] = FeedText.decodeEntities(value)
                }
                val element = HtmlElement(name, attributes, current)
                current.children += element
                nodes++
                if (name !in VOID && !selfClosing) {
                    if (depth >= MAX_DEPTH) continue
                    current = element
                    depth++
                }
            }
            flushText()
            return if (root.children.isEmpty()) null else HtmlTree(root)
        }
    }
}

// endregion
