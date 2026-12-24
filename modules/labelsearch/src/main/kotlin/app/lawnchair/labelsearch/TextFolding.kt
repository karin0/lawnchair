package app.lawnchair.labelsearch

import java.text.Normalizer
import java.util.Locale

private val LATIN_DIACRITICS = Regex("[\\u0300-\\u036F]+")
private val HYPHENS = Regex("\\p{Pd}")
private val APOSTROPHES = Regex("[‘’ʼ]")

// Unicode does not decompose these into a letter and a diacritic.
private val UNDECOMPOSED_LETTERS = "ĐđØøŁłıĦħŦŧ".toList().zip("DdOoLliHhTt".toList()).toMap()
private const val HIRAGANA_TO_KATAKANA = 'ァ' - 'ぁ'

/**
 * Unifies the forms of a character that a reader considers the same: width variants, Latin letters
 * with diacritics, hyphens, apostrophes, and the two kana scripts. The voicing marks of kana survive, since カ and ガ are
 * different letters. The case survives too, since it marks word boundaries.
 */
internal fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD)
    .replace(LATIN_DIACRITICS, "")
    .replace(HYPHENS, "-")
    .replace(APOSTROPHES, "'")
    .let { Normalizer.normalize(it, Normalizer.Form.NFC) }
    .map { if (it in 'ぁ'..'ゖ') it + HIRAGANA_TO_KATAKANA else UNDECOMPOSED_LETTERS[it] ?: it }
    .joinToString("")

internal fun String.foldCase(): String = lowercase(Locale.ROOT)
