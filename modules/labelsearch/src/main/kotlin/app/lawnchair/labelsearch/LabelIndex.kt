package app.lawnchair.labelsearch

import java.io.InputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/**
 * The name that an item shows on the screen, and an identifier such as its package name, which
 * matches a query only when the name does not.
 */
data class Label(val name: String, val identifier: String = "")

/**
 * Finds items by their labels as written, by Japanese and Chinese readings in Latin letters, and by
 * initials.
 *
 * A name with kanji becomes searchable by its Japanese reading only after [executor] has read it,
 * which takes about a second since the dictionary is loaded for each batch of new names and released
 * afterwards. [executor] must run its tasks one at a time, and calls [onNamesRead] after each batch.
 */
class LabelIndex(
    private val executor: Executor,
    private val openDictionary: (String) -> InputStream,
    private val onNamesRead: () -> Unit = {},
) {
    private val names: MutableMap<String, IndexedName> = Collections.synchronizedMap(
        object : LinkedHashMap<String, IndexedName>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, IndexedName>) = size > MAX_NAMES
        },
    )
    private val unread = ConcurrentHashMap.newKeySet<String>()

    /** Indexes [newNames] ahead of the first search for them. */
    fun prepare(newNames: Iterable<String>) {
        newNames.forEach(::indexed)
        if (unread.isNotEmpty()) executor.execute(::readJapanese)
    }

    /** Returns the matching [items] from the best match to the worst. */
    fun <T> search(query: String, items: Iterable<T>, labelOf: (T) -> Label): List<T> {
        val folded = normalize(query).foldCase().trim().take(MAX_QUERY_LENGTH)
        if (folded.isEmpty()) return emptyList()
        val words = folded.split(WHITESPACE)
        val labels = items.map { it to labelOf(it) }
        prepare(labels.map { (_, label) -> label.name })
        return labels
            .mapNotNull { (item, label) -> rank(folded, words, label)?.let { Match(item, it, label.name.length) } }
            .sortedWith(compareBy({ it.rank }, { it.nameLength }))
            .map { it.item }
    }

    private class Match<T>(val item: T, val rank: Rank, val nameLength: Int)

    private fun rank(query: String, words: List<String>, label: Label): Rank? {
        val name = indexed(label.name)
        return name.rank(query)
            ?: words.map { name.rank(it) ?: return rankIdentifier(query, label) }.max()
    }

    // A match has to reach past the top-level domain, since com would match most package names.
    private fun rankIdentifier(query: String, label: Label): Rank? {
        val identifier = label.identifier.foldCase()
        val match = identifier.lastIndexOf(query)
        return Rank.IDENTIFIER.takeIf {
            query.length >= MIN_IDENTIFIER_QUERY && match >= 0 && match + query.length > identifier.indexOf('.')
        }
    }

    private fun indexed(name: String): IndexedName {
        names[name]?.let { return it }
        val new = IndexedName(name)
        // Another thread may have added the name, along with its reading, in the meantime.
        names.putIfAbsent(name, new)?.let { return it }
        if (new.needsJapaneseReading) unread += name
        return new
    }

    private fun readJapanese() {
        val batch = unread.toList().ifEmpty { return }
        val reader = JapaneseReader(openDictionary)
        batch.forEach { name -> names[name] = IndexedName(name, reader) }
        unread -= batch.toSet()
        onNamesRead()
    }

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val MAX_NAMES = 4096

        // The matcher keeps one bit for each letter of the query in a Long.
        const val MAX_QUERY_LENGTH = 62

        // Two letters occur in most package names.
        const val MIN_IDENTIFIER_QUERY = 3
    }
}
