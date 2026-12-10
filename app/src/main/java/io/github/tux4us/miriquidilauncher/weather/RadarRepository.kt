// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.weather

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Fehlerarten beim Kachelabruf; die Oberfläche zeigt dazu einen Text. */
enum class RadarError { KEY_REJECTED, LIMIT_REACHED, NETWORK, SERVER }

class RadarException(val kind: RadarError) : IOException(kind.name)

/** Lädt Kacheln der Niederschlagskarte (nur HTTPS, Größenlimit, Zeitlimits, keine Cookies). */
class RadarRepository {

    /** PNG-Bytes einer Kachel. @throws RadarException */
    fun fetchTile(url: String): ByteArray {
        val connection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw RadarException(RadarError.NETWORK)
        }
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "image/png")
            val code = try {
                connection.responseCode
            } catch (e: IOException) {
                throw RadarException(RadarError.NETWORK)
            }
            when {
                code == 401 || code == 403 -> throw RadarException(RadarError.KEY_REJECTED)
                code == 429 -> throw RadarException(RadarError.LIMIT_REACHED)
                code != 200 -> throw RadarException(RadarError.SERVER)
            }
            return try {
                connection.inputStream.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > MAX_BYTES) throw RadarException(RadarError.SERVER)
                    }
                    out.toByteArray()
                }
            } catch (e: RadarException) {
                throw e
            } catch (e: IOException) {
                throw RadarException(RadarError.NETWORK)
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 12_000
        const val MAX_BYTES = 512 * 1024
        const val USER_AGENT = "MiriquidiLauncher/1.0 (FOSS Android launcher; https://github.com/tux4us)"
    }
}
