package app.lawnchair.labelsearch

/** How well a query matches a label, from the best to the worst. */
internal enum class Rank {
    EXACT,
    PREFIX,
    READING_PREFIX,
    WORD,
    INITIALS_PREFIX,
    SUBSTRING,
    INITIALS,
    IDENTIFIER,
}

/**
 * A name in the forms that a query is compared with. Without a [reader], the kanji of the name can
 * be found only by their Chinese readings.
 */
internal class IndexedName(name: String, reader: JapaneseReader? = null) {

    private val normalized = normalize(name)
    private val literal = normalized.foldCase()
    private val readings: List<List<Segment>> = listOf(segment(normalized, ::pinyinOf)) +
        reader?.read(normalized).orEmpty().map { reading -> segment(reading) { emptyList() } }

    val needsJapaneseReading: Boolean get() = containsHan(normalized)

    fun rank(query: String): Rank? = when {
        literal == query -> Rank.EXACT
        literal.startsWith(query) -> Rank.PREFIX
        readings.any { it.matchesAt(0, query, initials = false) } -> Rank.READING_PREFIX
        readings.any { it.matchesInside(query, initials = false) } -> Rank.WORD
        readings.any { it.matchesAt(0, query, initials = true) } -> Rank.INITIALS_PREFIX
        query in literal -> Rank.SUBSTRING
        readings.any { it.matchesInside(query, initials = true) } -> Rank.INITIALS
        else -> null
    }
}

private fun List<Segment>.matchesInside(query: String, initials: Boolean) = (1..lastIndex).any { matchesAt(it, query, initials) }

/**
 * Whether [query] spells consecutive segments from [start] on, where the last one may be incomplete.
 * With [initials], the first letter of a segment can stand for the whole segment.
 */
private fun List<Segment>.matchesAt(start: Int, query: String, initials: Boolean): Boolean {
    // The bit at index i is set when the segments so far can spell the first i letters of the query.
    var reached = 1L
    for (index in start..lastIndex) {
        var next = 0L
        for (offset in query.indices) {
            if (reached and (1L shl offset) == 0L) continue
            for (spelling in this[index]) {
                val rest = query.length - offset
                if (spelling.length >= rest && spelling.startsWith(query.substring(offset))) return true
                if (query.startsWith(spelling, offset)) next = next or (1L shl offset + spelling.length)
                if (initials && query[offset] == spelling.firstOrNull()) next = next or (1L shl offset + 1)
            }
        }
        if (next == 0L) return false
        reached = next
    }
    return false
}
