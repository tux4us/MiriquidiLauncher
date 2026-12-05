// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.later

import io.github.tux4us.miriquidilauncher.search.LaterSearchProvider
import io.github.tux4us.miriquidilauncher.search.SearchQuery
import io.github.tux4us.miriquidilauncher.search.TextNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LaterSearchProviderTest {
    private val items = listOf(
        LaterItem("a", LaterKind.TEXT, "Brennholz bestellen", "x", createdAt = 0),
        LaterItem("b", LaterKind.TEXT, "Anfrage", "x", note = "Brennholz", createdAt = 0),
        LaterItem("c", LaterKind.TEXT, "Brennholz alt", "x", createdAt = 0, doneAt = 1),
    )

    @Test fun findsOpenItemsByTitleAndNote() = runBlocking {
        val hits = LaterSearchProvider { items }.search(SearchQuery("brennholz", TextNormalizer.normalize("brennholz")))
        assertEquals(setOf("later:a", "later:b"), hits.map { it.id }.toSet())
    }
}
