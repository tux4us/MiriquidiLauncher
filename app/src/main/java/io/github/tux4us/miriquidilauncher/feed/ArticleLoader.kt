// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.feed

import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lädt die Webseite eines Artikels und holt den vollständigen Text samt Medien heraus. Wie alle Abrufe des
 * FeedReaders ausschließlich über HTTPS, ohne Cookies und ohne Zugangsdaten; Adressen im lokalen Netz werden
 * nicht abgerufen (siehe [isPublicHttps]).
 */
object ArticleLoader {
    /**
     * @return den Artikel oder `null`, wenn die Seite keinen Artikeltext enthält (z. B. nur per JavaScript aufgebaut
     *   oder hinter einer Anmeldung)
     * @throws NewsHttpException bei einem Fehlerstatus, [java.io.IOException] bei Netzwerkfehlern
     */
    suspend fun load(url: String, title: String): ExtractedArticle? {
        if (!isPublicHttps(url)) return null
        val page = FeedFetcher.fetchArticlePage(url)
        // Das Zerlegen großer Seiten gehört nicht auf den Hauptfaden.
        return withContext(Dispatchers.Default) { ArticleExtractor.extract(page.text, page.finalUrl, title) }
    }

    /**
     * `true` für `https://`-Adressen auf dem Standardport mit einem Rechnernamen aus dem Internet. Abgelehnt werden
     * `localhost`, Namen ohne Punkt, typische lokale Endungen sowie IP-Adressen aus privaten, Loopback-,
     * Link-Local- und Multicast-Bereichen und alle IPv6-Adressen. Schutz davor, dass ein manipulierter Feed die App
     * Anfragen an Geräte im Heimnetz senden lässt; Namen, die erst per DNS auf lokale Adressen zeigen, erfasst das nicht.
     */
    fun isPublicHttps(url: String): Boolean {
        val uri = try {
            URI(url.trim())
        } catch (ignored: Exception) {
            return false
        }
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.userInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (host.isEmpty() || host.startsWith("[") || host.contains(':')) return false
        val ipv4 = IPV4.matchEntire(host)
        if (ipv4 != null) {
            val parts = ipv4.groupValues.drop(1).map { it.toInt() }
            if (parts.any { it > 255 }) return false
            val (a, b) = parts
            return !(a == 0 || a == 10 || a == 127 || a >= 224 ||
                (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 100 && b in 64..127))
        }
        if (!host.contains('.')) return false
        return LOCAL_SUFFIXES.none { host.endsWith(it) } && host != "localhost"
    }

    /** Prüft die Zieladresse einer Weiterleitung. */
    internal fun isPublicRedirect(url: URL): Boolean = isPublicHttps(url.toString())

    private val IPV4 = Regex("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})")
    private val LOCAL_SUFFIXES = listOf(".local", ".localdomain", ".internal", ".lan", ".home", ".home.arpa", ".intranet", ".corp", ".localhost")
}
