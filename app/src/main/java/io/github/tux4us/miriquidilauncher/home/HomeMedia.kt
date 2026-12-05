// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.home

/** Wiedergabequellen, für die die Startseite eine Card zeigen kann. */
enum class MediaSource { Podcast, Music }

/** Auswahl der Wiedergabe-Cards; frei von Android-Klassen und damit auf der JVM testbar. */
object HomeMedia {
    /**
     * Quellen, deren Card erscheint. Läuft etwas, zählt nur das Laufende; sind alle pausiert, erscheint jede
     * geladene Quelle, damit jede fortgesetzt oder beendet werden kann.
     */
    fun cards(
        podcastLoaded: Boolean,
        podcastPlaying: Boolean,
        musicLoaded: Boolean,
        musicPlaying: Boolean,
    ): List<MediaSource> {
        val loaded = listOfNotNull(
            MediaSource.Podcast.takeIf { podcastLoaded },
            MediaSource.Music.takeIf { musicLoaded },
        )
        val playing = loaded.filter { if (it == MediaSource.Podcast) podcastPlaying else musicPlaying }
        return playing.ifEmpty { loaded }
    }
}
