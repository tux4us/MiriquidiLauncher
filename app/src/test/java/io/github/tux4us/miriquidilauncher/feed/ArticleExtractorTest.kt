// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleExtractorTest {
    private val page = "https://blog.example.org/2026/12/titel/"

    private fun paragraph(n: Int) =
        "<p>Absatz $n: Dies ist ein ausreichend langer Satz, der echten Artikeltext darstellt, mit Kommas, Details und Zahlen wie $n.</p>"

    private val body = (1..6).joinToString("\n") { paragraph(it) }

    private fun wordpress(extra: String = "") = """
        <!DOCTYPE html><html><head><title>Blog</title>
        <meta property="og:image" content="/media/titel.jpg">
        <script>var x = "<p>nicht sichtbar</p>";</script></head>
        <body class="single">
        <header><nav><a href="/">Start</a><a href="/about">Über</a></nav></header>
        <main>
        <article class="post type-post">
          <h1 class="entry-title">Der Titel des Beitrags</h1>
          <div class="entry-content">
            $body
            $extra
            <div class="sharedaddy"><a href="https://twitter.com/share">Teilen</a></div>
            <div class="share-buttons"><a href="#">Teilen</a><a href="#">Mailen</a></div>
          </div>
        </article>
        <aside class="sidebar"><ul><li><a href="/a">Anderer Beitrag</a></li></ul></aside>
        </main>
        <footer>Impressum &copy; 2026</footer>
        </body></html>
    """.trimIndent()

    @Test
    fun extractsArticleBodyWithoutNavigationAndSidebar() {
        val result = ArticleExtractor.extract(wordpress(), page, "Der Titel des Beitrags")
        assertNotNull(result)
        val text = FeedText.plainText(result!!.html)
        assertTrue(text.contains("Absatz 1"))
        assertTrue(text.contains("Absatz 6"))
        assertFalse(text.contains("Impressum"))
        assertFalse(text.contains("Anderer Beitrag"))
        assertFalse(text.contains("Start Über"))
        assertFalse(text.contains("nicht sichtbar"))
        assertFalse(text.contains("Teilen"))
    }

    @Test
    fun dropsHeadingThatRepeatsTheTitle() {
        val html = "<html><body><article><h1>Der Titel des Beitrags</h1>$body</article></body></html>"
        val withTitle = ArticleExtractor.extract(html, page, "Der Titel des Beitrags")!!
        assertFalse(withTitle.html.contains("Der Titel des Beitrags"))
        val withoutTitle = ArticleExtractor.extract(html, page, "")!!
        assertTrue(withoutTitle.html.contains("<h1>Der Titel des Beitrags</h1>"))
    }

    @Test
    fun keepsImagesAndMakesAddressesAbsoluteHttps() {
        val html = wordpress(
            """<figure><img src="/media/bild.jpg" alt="Ein &quot;Bild&quot;" width="800" height="600" onerror="x()">
               <figcaption>Bildunterschrift</figcaption></figure>
               <p><img src="http://cdn.example.org/alt.png"></p>""",
        )
        val result = ArticleExtractor.extract(html, page)!!.html
        assertTrue(result.contains("<img src=\"https://blog.example.org/media/bild.jpg\" alt=\"Ein &quot;Bild&quot;\">"))
        assertTrue(result.contains("<figcaption>Bildunterschrift</figcaption>"))
        assertTrue(result.contains("src=\"https://cdn.example.org/alt.png\""))
        assertFalse(result.contains("onerror"))
        assertFalse(result.contains("http://"))
    }

    @Test
    fun resolvesLazyLoadedImagesAndSrcset() {
        val html = wordpress(
            """<img class="lazy" src="data:image/gif;base64,R0lGODlhAQABAAAAACw=" data-src="https://img.example.org/lazy.jpg">
               <img src="/small.jpg" srcset="/small.jpg 480w, /mid.jpg 1024w, /huge.jpg 4000w" sizes="100vw">
               <picture><source srcset="/pic-1200.webp 1200w, /pic-400.webp 400w" type="image/webp"><img alt="Bild"></picture>""",
        )
        val result = ArticleExtractor.extract(html, page)!!.html
        assertTrue(result.contains("https://img.example.org/lazy.jpg"))
        assertTrue(result.contains("https://blog.example.org/mid.jpg"))
        assertFalse(result.contains("huge.jpg"))
        assertTrue(result.contains("https://blog.example.org/pic-1200.webp"))
        assertFalse(result.contains("data:image"))
        assertFalse(result.contains("srcset"))
    }

    @Test
    fun dropsTrackingPixels() {
        val html = wordpress("""<img src="https://stats.example.org/x.gif" width="1" height="1"><img src="https://stats.example.org/beacon.gif">""")
        val result = ArticleExtractor.extract(html, page)!!.html
        assertFalse(result.contains("stats.example.org"))
    }

    @Test
    fun keepsVideoAndAudioWithControls() {
        val html = wordpress(
            """<video poster="/poster.jpg" autoplay onplay="x()"><source src="/clip.mp4" type="video/mp4"></video>
               <audio src="http://media.example.org/ton.mp3"></audio>
               <video src="blob:https://x/1"></video>""",
        )
        val result = ArticleExtractor.extract(html, page)!!.html
        assertTrue(result.contains("<video controls preload=\"none\" poster=\"https://blog.example.org/poster.jpg\">"))
        assertTrue(result.contains("<source src=\"https://blog.example.org/clip.mp4\" type=\"video/mp4\">"))
        assertTrue(result.contains("<audio controls preload=\"none\"><source src=\"https://media.example.org/ton.mp3\">"))
        assertFalse(result.contains("autoplay"))
        assertFalse(result.contains("onplay"))
        assertFalse(result.contains("blob:"))
    }

    @Test
    fun turnsVideoEmbedsIntoLinks() {
        val html = wordpress(
            """<iframe src="https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?rel=0" width="560"></iframe>
               <iframe src="//player.vimeo.com/video/12345"></iframe>
               <iframe src="https://maps.example.org/embed?q=1"></iframe>""",
        )
        val result = ArticleExtractor.extract(html, page)!!.html
        assertFalse(result.contains("<iframe"))
        assertTrue(result.contains("<a href=\"https://www.youtube.com/watch?v=dQw4w9WgXcQ\">▶ youtube.com</a>"))
        assertTrue(result.contains("<a href=\"https://vimeo.com/12345\">▶ vimeo.com</a>"))
        assertTrue(result.contains("▶ maps.example.org"))
    }

    @Test
    fun removesScriptsEventHandlersAndJavascriptLinks() {
        val html = wordpress(
            """<p onclick="evil()">Klick <a href="javascript:evil()">hier</a> oder <a href="/seite" target="_blank" onclick="x()">dort</a>
               und <a href="mailto:a@example.org">Mail</a>.<script>evil()</script></p>
               <form action="/x"><input name="a"><button>Senden</button></form>""",
        )
        val result = ArticleExtractor.extract(html, page)!!.html
        assertFalse(result.contains("onclick"))
        assertFalse(result.contains("javascript:"))
        assertFalse(result.contains("<script"))
        assertFalse(result.contains("<form"))
        assertFalse(result.contains("Senden"))
        assertFalse(result.contains("target="))
        assertTrue(result.contains("<a href=\"https://blog.example.org/seite\">dort</a>"))
        assertTrue(result.contains("<a href=\"mailto:a@example.org\">Mail</a>"))
    }

    @Test
    fun usesParagraphScoringWithoutArticleMarkup() {
        val html = """
            <html><body>
            <div id="top"><a href="/1">Eins</a> <a href="/2">Zwei</a> <a href="/3">Drei</a></div>
            <div id="wrapper"><div class="col-1">$body</div><div class="col-2"><p>Kurze Anzeige für etwas.</p></div></div>
            </body></html>
        """.trimIndent()
        val result = ArticleExtractor.extract(html, page)
        assertNotNull(result)
        val text = FeedText.plainText(result!!.html)
        assertTrue(text.contains("Absatz 3"))
        assertFalse(text.contains("Eins Zwei"))
    }

    @Test
    fun returnsNullForPagesWithoutArticleText() {
        assertNull(ArticleExtractor.extract("<html><body><p>Zu kurz.</p></body></html>", page))
        assertNull(ArticleExtractor.extract("<html><body><div><a href='/x'>Link</a></div></body></html>", page))
        assertNull(ArticleExtractor.extract("", page))
    }

    @Test
    fun usesOpenGraphImageWhenArticleHasNoImage() {
        val result = ArticleExtractor.extract(wordpress(), page)!!.html
        assertTrue(result.startsWith("<p><img src=\"https://blog.example.org/media/titel.jpg\""))
    }

    @Test
    fun toleratesBrokenMarkup() {
        val html = "<html><body><article><p>" + "Offener Absatz ohne Ende, mit vielen Wörtern und Kommas. ".repeat(8) +
            "<ul><li>Eins<li>Zwei</ul><p>Zweiter < Absatz & mehr</p><b>fett<i>kursiv</b></i></article>"
        val result = ArticleExtractor.extract(html, page)!!.html
        assertTrue(result.contains("<li>Eins</li>"))
        assertTrue(result.contains("<li>Zwei</li>"))
        assertTrue(result.contains("Zweiter &lt; Absatz & mehr"))
    }

    @Test
    fun survivesDeepNestingAndHugeInput() {
        val nested = "<div>".repeat(150) + paragraph(1).repeat(10) + "</div>".repeat(150)
        assertNotNull(ArticleExtractor.extract("<article>$nested</article>", page))
        // Absurd tiefe oder große Seiten dürfen nichts abstürzen lassen; ob ein Text gefunden wird, ist zweitrangig.
        ArticleExtractor.extract("<article>" + "<div>".repeat(5_000) + paragraph(1).repeat(10) + "</div>".repeat(5_000) + "</article>", page)
        ArticleExtractor.extract("<p>x</p>".repeat(200_000), page)
    }

    @Test
    fun srcsetPicksLargestImageUpTo1600() {
        assertEquals("/b.jpg", ArticleExtractor.bestFromSrcset("/a.jpg 400w, /b.jpg 1200w, /c.jpg 3000w"))
        assertEquals("/c.jpg", ArticleExtractor.bestFromSrcset("/c.jpg 3000w"))
        assertEquals("/a.jpg", ArticleExtractor.bestFromSrcset("/a.jpg"))
        assertEquals("https://c.example/w_900,h_600/x.jpg", ArticleExtractor.bestFromSrcset("https://c.example/w_300,h_200/x.jpg 300w, https://c.example/w_900,h_600/x.jpg 900w"))
        assertNull(ArticleExtractor.bestFromSrcset("data:image/gif;base64,AAAA 1x"))
    }

    @Test
    fun absoluteAcceptsOnlyHttpsAndMail() {
        assertEquals("https://a.example/x", ArticleExtractor.absolute("//a.example/x", "https://b.example/", upgrade = true))
        assertEquals("https://b.example/dir/y.png", ArticleExtractor.absolute("y.png", "https://b.example/dir/z", upgrade = true))
        assertEquals("https://a.example/x", ArticleExtractor.absolute("http://a.example/x", "https://b.example/", upgrade = true))
        assertEquals("http://a.example/x", ArticleExtractor.absolute("http://a.example/x", "https://b.example/", upgrade = false))
        assertNull(ArticleExtractor.absolute("javascript:alert(1)", "https://b.example/", upgrade = true))
        assertNull(ArticleExtractor.absolute("data:text/html,x", "https://b.example/", upgrade = true))
        assertNull(ArticleExtractor.absolute("https://user:pw@a.example/", "https://b.example/", upgrade = true))
        assertNull(ArticleExtractor.absolute("mailto:a@b.example", "https://b.example/", upgrade = true))
        assertEquals("mailto:a@b.example", ArticleExtractor.absolute("mailto:a@b.example", "https://b.example/", upgrade = false, allowMail = true))
    }

    @Test
    fun detectsTruncatedFeedText() {
        assertTrue(ArticleExtractor.looksTruncated("<p>Kurzer Anreißer.</p>"))
        assertTrue(ArticleExtractor.looksTruncated("<p>" + "Wort ".repeat(120) + "[…]</p>"))
        assertTrue(ArticleExtractor.looksTruncated("<p>" + "Wort ".repeat(120) + "Weiterlesen →</p>"))
        assertTrue(ArticleExtractor.looksTruncated("<p>" + "Satz endet hier. ".repeat(40) + "und bricht mitten im</p>"))
        assertFalse(ArticleExtractor.looksTruncated("<p>" + "Ein ganzer Satz mit Punkt. ".repeat(100) + "</p>"))
    }

    @Test
    fun replacesFeedTextOnlyWhenClearlyFuller() {
        val feed = "<p>" + "a".repeat(300) + "</p>"
        assertTrue(ArticleExtractor.isFuller(feed, ExtractedArticle("x", 2_000)))
        assertFalse(ArticleExtractor.isFuller(feed, ExtractedArticle("x", 320)))
        assertFalse(ArticleExtractor.isFuller(feed, ExtractedArticle("x", 200)))
    }

    @Test
    fun decodesHtmlWithMetaCharset() {
        val latin = "<html><head><meta charset=\"iso-8859-1\"></head><body>Grüße</body></html>".toByteArray(Charsets.ISO_8859_1)
        assertTrue(ArticleExtractor.decode(latin, "text/html").contains("Grüße"))
        assertTrue(ArticleExtractor.decode("Grüße".toByteArray(Charsets.UTF_8), "text/html").contains("Grüße"))
        assertTrue(ArticleExtractor.decode(latin, "text/html; charset=ISO-8859-1").contains("Grüße"))
    }
}

class ArticleLoaderTest {
    @Test
    fun acceptsPublicHttpsAddresses() {
        assertTrue(ArticleLoader.isPublicHttps("https://blog.example.org/2026/artikel"))
        assertTrue(ArticleLoader.isPublicHttps("https://8.8.8.8/x"))
        assertTrue(ArticleLoader.isPublicHttps("https://example.org:443/x"))
    }

    @Test
    fun rejectsInsecureAndLocalAddresses() {
        assertFalse(ArticleLoader.isPublicHttps("http://blog.example.org/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://localhost/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://nas/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://router.local/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://192.168.0.1/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://10.0.0.5/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://172.20.1.1/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://127.0.0.1/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://169.254.169.254/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://100.64.0.1/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://[::1]/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://example.org:8443/x"))
        assertFalse(ArticleLoader.isPublicHttps("https://user:pw@example.org/x"))
        assertFalse(ArticleLoader.isPublicHttps("file:///etc/passwd"))
        assertFalse(ArticleLoader.isPublicHttps(""))
    }
}
