package app.lawnchair.labelsearch

import net.sourceforge.pinyin4j.PinyinHelper

/**
 * Every reading of a Chinese character without its tone, since the reading that a word selects, as
 * in 银行 (yin hang), cannot be told from the character alone. The vowel ü is spelled as v and as u.
 */
internal fun pinyinOf(han: Char): List<String> = PinyinHelper.toHanyuPinyinStringArray(han).orEmpty()
    .map { it.trimEnd { tone -> tone.isDigit() } }
    .flatMap { listOf(it.replace("u:", "v"), it.replace("u:", "u")) }
    .distinct()
