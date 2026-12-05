// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeMediaTest {
    @Test
    fun nothingLoadedShowsNoCard() {
        assertEquals(emptyList<MediaSource>(), HomeMedia.cards(false, false, false, false))
    }

    @Test
    fun pausedSourceKeepsItsCard() {
        assertEquals(listOf(MediaSource.Podcast), HomeMedia.cards(true, false, false, false))
        assertEquals(listOf(MediaSource.Music), HomeMedia.cards(false, false, true, false))
    }

    @Test
    fun playingSourceReplacesThePausedOne() {
        assertEquals(listOf(MediaSource.Music), HomeMedia.cards(true, false, true, true))
        assertEquals(listOf(MediaSource.Podcast), HomeMedia.cards(true, true, true, false))
    }

    @Test
    fun twoPausedSourcesBothStayReachable() {
        assertEquals(listOf(MediaSource.Podcast, MediaSource.Music), HomeMedia.cards(true, false, true, false))
    }
}
