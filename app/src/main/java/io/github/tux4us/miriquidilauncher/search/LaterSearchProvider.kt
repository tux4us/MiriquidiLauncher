// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.search

import io.github.tux4us.miriquidilauncher.later.LaterItem
import io.github.tux4us.miriquidilauncher.later.LaterLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LaterResult(val item: LaterItem, override val score: Int) : SearchResult {
    override val id: String = "later:${item.id}"
    override val title: String = item.title
}

/** Durchsucht die offenen Einträge der Scope „Später“ nach Titel und Notiz. */
class LaterSearchProvider(private val items: suspend () -> List<LaterItem>) : SearchProvider {
    override suspend fun search(query: SearchQuery): List<SearchResult> {
        val list = items()
        return withContext(Dispatchers.Default) {
            list.filter(LaterLogic::isOpen).mapNotNull { item ->
                val score = maxOf(
                    Matcher.score(query.normalized, TextNormalizer.normalize(item.title)),
                    Matcher.score(query.normalized, TextNormalizer.normalize(item.note)),
                )
                if (score > Matcher.NO_MATCH) LaterResult(item, score) else null
            }
        }
    }
}
