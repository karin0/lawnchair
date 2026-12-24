package app.lawnchair.labelsearch

/**
 * A syllable or a word of a label, as the list of its alternative spellings. An empty spelling marks
 * a segment that a query may skip.
 */
internal typealias Segment = List<String>

private const val KANA = "[ァ-ヶー]+"
internal const val HAN = "[\\u3400-\\u4DBF\\u4E00-\\u9FFF々]"

// A capitalized word, an acronym that ends before the next capitalized word, or a number.
private const val WORD = "\\p{Lu}+(?!\\p{Ll})|\\p{Lu}?\\p{Ll}+|\\p{N}+|\\p{L}"

private val KANA_PATTERN = Regex(KANA)
private val HAN_PATTERN = Regex(HAN)
private val SEGMENT_PATTERN = Regex("$KANA|$HAN|$WORD")

internal fun containsHan(text: String): Boolean = HAN_PATTERN.containsMatchIn(text)

/** Splits a [normalized][normalize] text, spelling a Han character as itself or as in [readHan]. */
internal fun segment(text: String, readHan: (Char) -> List<String>): List<Segment> = SEGMENT_PATTERN.findAll(text).flatMap { match ->
    val token = match.value
    when {
        KANA_PATTERN.matches(token) -> KanaSyllables.split(token)
        HAN_PATTERN.matches(token) -> listOf(listOf(token) + readHan(token.single()))
        else -> listOf(listOf(token.foldCase()))
    }
}.toList()
