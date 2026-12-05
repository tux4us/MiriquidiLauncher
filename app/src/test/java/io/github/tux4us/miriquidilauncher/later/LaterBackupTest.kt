// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import io.github.tux4us.miriquidilauncher.backup.BackupCodec
import io.github.tux4us.miriquidilauncher.backup.BackupData
import io.github.tux4us.miriquidilauncher.home.HomeCardsSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaterBackupTest {
    private val base = BackupData(
        appFavorites = emptyList(),
        contactFavorites = null,
        weatherFavorites = emptyList(),
        selectedPlace = null,
        shadowHeights = null,
    )

    @Test fun backupKeepsTextsAndLinksOnly() {
        val data = LaterData(
            listOf(
                LaterItem("t", LaterKind.TEXT, "Titel", "Zeile 1\nZeile 2", createdAt = 1, dueAt = 2),
                LaterItem("p", LaterKind.PDF, "Datei", fileName = "p.pdf", createdAt = 1),
            ),
            LaterSettings(1200, 360),
        )
        val decoded = BackupCodec.decode(BackupCodec.encode(base.copy(later = data), "2026-12-05T00:00:00Z"))
        assertEquals(listOf(data.items[0]), decoded.later!!.items)
        assertEquals(data.settings, decoded.later!!.settings)
    }

    @Test fun homeCardSwitchSurvivesAndDefaultsToOn() {
        val off = base.copy(homeCards = HomeCardsSettings(later = false))
        val text = BackupCodec.encode(off, "2026-12-05T00:00:00Z")
        assertEquals(false, BackupCodec.decode(text).homeCards!!.later)
        assertEquals(true, BackupCodec.decode(text.replace(", \"later\": false}", "}")).homeCards!!.later)
    }

    @Test fun missingSectionStaysNull() =
        assertNull(BackupCodec.decode(BackupCodec.encode(base, "2026-12-05T00:00:00Z")).later)
}
