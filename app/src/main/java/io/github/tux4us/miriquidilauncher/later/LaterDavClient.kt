// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import io.github.tux4us.miriquidilauncher.chat.ChatApi
import io.github.tux4us.miriquidilauncher.feed.NewsApi
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Der Server hat mit dem Statuscode [code] geantwortet, der keinen Erfolg bedeutet. */
class LaterDavException(val code: Int) : IOException("HTTP $code")

/**
 * WebDAV-Zugriff auf den Ordner `MiriquidiLauncher/Later` der eigenen Nextcloud mit Basic-Auth (Benutzer und
 * App-Passwort), ausschließlich über HTTPS. Weiterleitungen werden nur innerhalb desselben Hosts befolgt.
 *
 * `HttpURLConnection` kennt PROPFIND und MKCOL nicht; dann wird das geschützte Feld `method` gesetzt (wie im Chat für
 * den Dateiversand). Auf Geräten, auf denen das scheitert, meldet [list] einen Fehler und es wird nichts verändert.
 */
class LaterDavClient(
    private val baseUrl: String,
    private val user: String,
    private val password: String,
) : LaterSyncRemote {
    private var userId: String? = null

    /** Prüft Adresse und Zugang (Benutzer-Kennung über die OCS-Schnittstelle, ersatzweise der Anmeldename). */
    suspend fun check(): String {
        userId?.let { return it }
        val id = try {
            ChatApi.parseUserId(String(call("GET", ChatApi.userUrl(baseUrl), null, TIMEOUT_MS, ocs = true), Charsets.UTF_8))
        } catch (e: LaterDavException) {
            if (e.code == 401 || e.code == 403) throw e
            null
        }
        return (id ?: user).also { userId = it }
    }

    private suspend fun folderUrl(folder: String): String = ChatApi.davFolderUrl(baseUrl, check(), "$ROOT/$folder")

    private suspend fun fileUrl(folder: String, name: String): String = ChatApi.davFileUrl(baseUrl, check(), "$ROOT/$folder", name)

    override suspend fun list(): RemoteListing {
        val items = listFolder(ITEMS)
        val files = listFolder(FILES)
        val tombstones = listFolder(DELETED)
        return LaterSync.listing(items, files, tombstones)
    }

    override suspend fun itemEtags(): Map<String, String> = LaterSync.listing(listFolder(ITEMS), emptyList(), emptyList()).items

    /** Dateien eines Ordners; fehlt er (404), wird die ganze Ordnerkette angelegt und der Ordner gilt als leer. */
    private suspend fun listFolder(folder: String): List<DavEntry> {
        val url = folderUrl(folder)
        val body = try {
            call("PROPFIND", url, PROPFIND_BODY, TIMEOUT_MS, headers = mapOf("Depth" to "1"), contentType = "application/xml; charset=utf-8")
        } catch (e: LaterDavException) {
            if (e.code != 404) throw e
            createFolders()
            return emptyList()
        }
        return LaterSync.parseListing(String(body, Charsets.UTF_8))
    }

    private suspend fun createFolders() {
        for (dir in ChatApi.folderChain("$ROOT/$ITEMS") + ChatApi.folderChain("$ROOT/$FILES") + ChatApi.folderChain("$ROOT/$DELETED")) {
            try {
                call("MKCOL", ChatApi.davFolderUrl(baseUrl, check(), dir), null, TIMEOUT_MS)
            } catch (e: LaterDavException) {
                if (e.code != 405) throw e // 405: Ordner ist schon da
            }
        }
    }

    override suspend fun getItem(id: String): String =
        String(call("GET", fileUrl(ITEMS, LaterSync.itemFileName(id)), null, TIMEOUT_MS, maxBytes = MAX_ITEM_BYTES), Charsets.UTF_8)

    override suspend fun putItem(id: String, json: String) {
        call("PUT", fileUrl(ITEMS, LaterSync.itemFileName(id)), json.toByteArray(Charsets.UTF_8), TIMEOUT_MS, contentType = "application/json; charset=utf-8")
    }

    override suspend fun deleteItem(id: String) = delete(fileUrl(ITEMS, LaterSync.itemFileName(id)))

    override suspend fun getFile(name: String): ByteArray {
        require(LaterLogic.isSafeFileName(name))
        return call("GET", fileUrl(FILES, name), null, FILE_TIMEOUT_MS, maxBytes = LaterSync.MAX_FILE_BYTES + 1)
    }

    override suspend fun putFile(name: String, bytes: ByteArray) {
        require(LaterLogic.isSafeFileName(name))
        call("PUT", fileUrl(FILES, name), bytes, FILE_TIMEOUT_MS, contentType = "application/octet-stream")
    }

    override suspend fun deleteFile(name: String) {
        require(LaterLogic.isSafeFileName(name))
        delete(fileUrl(FILES, name))
    }

    override suspend fun putTombstone(id: String, at: Long) {
        call("PUT", fileUrl(DELETED, LaterSync.tombstoneFileName(id, at)), ByteArray(0), TIMEOUT_MS, contentType = "application/octet-stream")
    }

    override suspend fun deleteTombstone(id: String, at: Long) = delete(fileUrl(DELETED, LaterSync.tombstoneFileName(id, at)))

    /** Eine bereits gelöschte Datei (404) gilt als erfolgreich gelöscht. */
    private suspend fun delete(url: String) {
        try {
            call("DELETE", url, null, TIMEOUT_MS)
        } catch (e: LaterDavException) {
            if (e.code != 404) throw e
        }
    }

    private suspend fun call(
        method: String,
        url: String,
        body: ByteArray?,
        timeoutMs: Int,
        headers: Map<String, String> = emptyMap(),
        contentType: String = "application/octet-stream",
        ocs: Boolean = false,
        maxBytes: Long = MAX_RESPONSE_BYTES,
    ): ByteArray = withContext(Dispatchers.IO) {
        var target = URL(url)
        val host = target.host
        for (hop in 0..MAX_REDIRECTS) {
            val connection = target.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                setMethod(connection, method)
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = timeoutMs
                connection.setRequestProperty("Authorization", NewsApi.basicAuth(user, password))
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (ocs) {
                    connection.setRequestProperty("OCS-APIRequest", "true")
                    connection.setRequestProperty("Accept", "application/json")
                }
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", contentType)
                    connection.setFixedLengthStreamingMode(body.size)
                    connection.outputStream.use { it.write(body) }
                }
                val code = connection.responseCode
                if (code in REDIRECTS && hop < MAX_REDIRECTS) {
                    val next = connection.getHeaderField("Location")
                        ?.let { runCatching { URI(target.toString()).resolve(it).toURL() }.getOrNull() }
                    if (next != null && next.protocol == "https" && next.host.equals(host, ignoreCase = true)) {
                        target = next
                        continue
                    }
                }
                if (code !in 200..299) throw LaterDavException(code)
                return@withContext if (method == "GET" || method == "PROPFIND") readBody(connection, maxBytes) else ByteArray(0)
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Zu viele Weiterleitungen")
    }

    private fun readBody(connection: HttpURLConnection, maxBytes: Long): ByteArray =
        connection.inputStream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > maxBytes) throw IOException("Antwort zu groß")
            }
            out.toByteArray()
        }

    /** `HttpURLConnection` kennt WebDAV-Methoden nicht; dann wird das (geschützte) Feld `method` gesetzt. */
    private fun setMethod(connection: HttpURLConnection, method: String) {
        try {
            connection.requestMethod = method
        } catch (e: ProtocolException) {
            try {
                forceMethod(connection, method)
            } catch (t: ReflectiveOperationException) {
                throw IOException("Methode $method nicht unterstützt", t)
            } catch (t: RuntimeException) {
                throw IOException("Methode $method nicht unterstützt", t)
            }
        }
    }

    private fun forceMethod(connection: HttpURLConnection, method: String) {
        val field = HttpURLConnection::class.java.getDeclaredField("method")
        field.isAccessible = true
        field.set(connection, method)
        // Android: HTTPS-Verbindungen leiten an eine innere Verbindung weiter, die das Feld selbst liest.
        var type: Class<*>? = connection.javaClass
        while (type != null) {
            val inner = try {
                type.getDeclaredField("delegate").also { it.isAccessible = true }.get(connection) as? HttpURLConnection
            } catch (e: ReflectiveOperationException) {
                null
            } catch (e: RuntimeException) {
                null
            }
            if (inner != null) {
                field.set(inner, method)
                break
            }
            type = type.superclass
        }
    }

    private companion object {
        const val ROOT = "MiriquidiLauncher/Later"
        const val ITEMS = "items"
        const val FILES = "files"
        const val DELETED = "deleted"
        const val TIMEOUT_MS = 20_000
        const val FILE_TIMEOUT_MS = 120_000
        const val MAX_RESPONSE_BYTES = 8L * 1024 * 1024
        const val MAX_ITEM_BYTES = 256L * 1024
        const val MAX_REDIRECTS = 3
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
        const val USER_AGENT = "MiriquidiLauncher/1.0 (FOSS Android launcher; https://github.com/tux4us)"
        val PROPFIND_BODY = (
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop>" +
                "<d:getetag/><d:getcontentlength/><d:resourcetype/></d:prop></d:propfind>"
            ).toByteArray(Charsets.UTF_8)
    }
}
