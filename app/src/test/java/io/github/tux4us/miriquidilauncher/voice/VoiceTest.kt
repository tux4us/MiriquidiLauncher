// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `Satzzeichen und Anfuehrungszeichen am Rand entfallen`() {
        assertEquals("Kamera", VoiceText.clean(" Kamera. "))
        assertEquals("Wie wird das Wetter", VoiceText.clean("„Wie wird  das\nWetter?“"))
        assertEquals("3,5 km in m", VoiceText.clean("3,5 km in m."))
    }

    @Test
    fun `Anmerkungen von Whisper ergeben keinen Text`() {
        assertEquals("", VoiceText.clean("[BLANK_AUDIO]"))
        assertEquals("", VoiceText.clean(" (Musik) "))
        assertEquals("", VoiceText.clean(null))
        assertEquals("", VoiceText.clean("..."))
    }

    @Test
    fun `ueberlange Texte werden begrenzt`() {
        assertEquals(VoiceText.MAX_LENGTH, VoiceText.clean("a".repeat(5000)).length)
    }

    @Test
    fun `Antwort von Vosk wird gelesen`() {
        assertEquals("öffne die kamera", VoiceText.fromVosk("{\n  \"text\" : \"öffne die kamera\"\n}", "text"))
        assertEquals("kam", VoiceText.fromVosk("{\"partial\":\"kam\"}", "partial"))
        assertEquals("", VoiceText.fromVosk("{\"text\":\"\"}", "text"))
        assertEquals("", VoiceText.fromVosk("{\"partial\":\"kam\"}", "text"))
        assertEquals("", VoiceText.fromVosk("kein json", "text"))
        assertEquals("", VoiceText.fromVosk(null, "text"))
    }

    @Test
    fun `Sprache folgt der Oberflaeche und wechselt bei langem Druecken`() {
        assertEquals(VoiceLanguage.GERMAN, VoiceLanguage.forUi("de"))
        assertEquals(VoiceLanguage.ENGLISH, VoiceLanguage.forUi("en"))
        assertEquals(VoiceLanguage.ENGLISH, VoiceLanguage.forUi("fr"))
        VoiceLanguage.entries.forEach { assertEquals(it, it.other.other) }
    }

    @Test
    fun `Modelle kommen nur ueber https und mit vollstaendiger Pruefsumme`() {
        VoiceLanguage.entries.forEach {
            assertTrue(it.downloadUrl.startsWith("https://alphacephei.com/vosk/models/"))
            assertTrue(it.sha256.matches(Regex("[0-9a-f]{64}")))
        }
        assertEquals(46, VoiceLanguage.GERMAN.downloadMegabytes)
        assertEquals(41, VoiceLanguage.ENGLISH.downloadMegabytes)
    }

    @Test
    fun `Aufnahme endet ohne Sprache frueher`() {
        assertFalse(VoiceTiming.shouldFinish(7_999, heardSpeech = false))
        assertTrue(VoiceTiming.shouldFinish(8_000, heardSpeech = false))
        assertFalse(VoiceTiming.shouldFinish(29_999, heardSpeech = true))
        assertTrue(VoiceTiming.shouldFinish(30_000, heardSpeech = true))
    }

    private val language = VoiceLanguage.GERMAN

    private fun zip(vararg names: String): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            names.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                if (!name.endsWith("/")) zip.write("inhalt".toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun VoiceModelStore.installBytes(
        bytes: ByteArray,
        sha: String = sha256(bytes),
        size: Long = bytes.size.toLong(),
        cancelled: () -> Boolean = { false },
        progress: (Int) -> Unit = {},
    ) = install(language, ByteArrayInputStream(bytes), cancelled, progress, size, sha)

    private fun assertEmpty(root: File) = assertEquals(emptyList<String>(), root.list()!!.toList())

    @Test
    fun `gueltiges Archiv wird installiert und laesst sich ersetzen und loeschen`() {
        val root = temp.newFolder()
        val store = VoiceModelStore(root)
        val name = language.modelName
        val bytes = zip("$name/", "$name/am/final.mdl", "$name/conf/model.conf")
        val percents = ArrayList<Int>()
        store.installBytes(bytes) { percents += it }
        assertEquals(setOf(language), store.installed())
        assertEquals("inhalt", File(store.folder(language), "am/final.mdl").readText())
        assertEquals(100, percents.last())
        // Erneut laden ersetzt den Ordner; Arbeitsdateien bleiben nicht liegen.
        store.installBytes(bytes)
        assertEquals(listOf(name), root.list()!!.toList())
        store.delete(language)
        assertTrue(store.installed().isEmpty())
        assertEmpty(root)
    }

    @Test
    fun `falsche Pruefsumme oder Groesse installiert nichts`() {
        val root = temp.newFolder()
        val store = VoiceModelStore(root)
        val bytes = zip("${language.modelName}/a")
        assertThrows(VoiceChecksumException::class.java) { store.installBytes(bytes, sha = "0".repeat(64)) }
        assertThrows(VoiceChecksumException::class.java) { store.installBytes(bytes, size = bytes.size - 1L) }
        assertThrows(VoiceChecksumException::class.java) { store.installBytes(bytes, size = bytes.size + 1L) }
        assertEmpty(root)
    }

    @Test
    fun `Archiv mit unsicheren Pfaden oder falschem Ordner wird abgelehnt`() {
        val root = temp.newFolder()
        val store = VoiceModelStore(root)
        assertThrows(IOException::class.java) { store.installBytes(zip("${language.modelName}/a", "../boese")) }
        assertThrows(IOException::class.java) { store.installBytes(zip("anderer-ordner/a")) }
        assertEmpty(root)
        assertFalse(File(root.parentFile, "boese").exists())
    }

    @Test
    fun `fehlgeschlagener oder abgebrochener Download laesst das vorhandene Modell stehen`() {
        val root = temp.newFolder()
        val store = VoiceModelStore(root)
        val bytes = zip("${language.modelName}/a")
        store.installBytes(bytes)
        assertThrows(IOException::class.java) { store.installBytes(bytes, sha = "0".repeat(64)) }
        assertThrows(IOException::class.java) { store.installBytes(bytes, cancelled = { true }) }
        assertTrue(store.isInstalled(language))
        assertEquals(listOf(language.modelName), root.list()!!.toList())
    }
}
