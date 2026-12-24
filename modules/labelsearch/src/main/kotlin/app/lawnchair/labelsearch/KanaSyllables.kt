package app.lawnchair.labelsearch

/**
 * Splits katakana into syllables, each spelled in Hepburn romaji and in kana. A query may skip the
 * second half of a long vowel, so that both toukyou and tokyo find トウキョウ. It may also write l for
 * r, and c for k where the sound stays the same, since a loanword such as メルカリ (Mercari) or
 * カメラ (camera) is often remembered by its original spelling.
 */
internal object KanaSyllables {

    private val romaji: Map<Char, String> = listOf(
        "アイウエオ" to "a i u e o",
        "カキクケコ" to "ka ki ku ke ko",
        "サシスセソ" to "sa shi su se so",
        "タチツテト" to "ta chi tsu te to",
        "ナニヌネノ" to "na ni nu ne no",
        "ハヒフヘホ" to "ha hi fu he ho",
        "マミムメモ" to "ma mi mu me mo",
        "ヤユヨ" to "ya yu yo",
        "ラリルレロ" to "ra ri ru re ro",
        "ワヰヱヲン" to "wa wi we wo n",
        "ガギグゲゴ" to "ga gi gu ge go",
        "ザジズゼゾ" to "za ji zu ze zo",
        "ダヂヅデド" to "da ji zu de do",
        "バビブベボ" to "ba bi bu be bo",
        "パピプペポ" to "pa pi pu pe po",
        "ヴヵヶヮ" to "vu ka ke wa",
        "ァィゥェォ" to "a i u e o",
        "ャュョ" to "ya yu yo",
    ).flatMap { (kana, spellings) -> kana.toList().zip(spellings.split(' ')) }.toMap()

    private const val SMALL_VOWELS = "ァィゥェォ"
    private const val SMALL_GLIDES = "ャュョ"
    private const val GEMINATION = 'ッ'
    private const val PROLONGATION = 'ー'

    // The vowel of these becomes a glide before a small vowel, as in ウォ (wo).
    private val glides = mapOf('ウ' to "w", 'イ' to "y", 'ク' to "kw", 'グ' to "gw")

    fun split(katakana: String): List<Segment> = buildList {
        var start = 0
        var vowel = ""
        while (start < katakana.length) {
            if (katakana[start] == PROLONGATION) {
                add(listOf(vowel, "ー", "").distinct())
                start++
                continue
            }
            val base = (start..katakana.lastIndex).firstOrNull { katakana[it] != GEMINATION } ?: return@buildList
            val next = katakana.getOrNull(base + 1)
            val contracted = next?.let { contract(katakana[base], it) }
            val end = if (contracted == null) base + 1 else base + 2
            val spelling = contracted ?: romaji[katakana[base]].orEmpty()
            val prolongs = vowel.isNotEmpty() && (spelling == vowel || vowel == "o" && spelling == "u")
            val spellings = listOfNotNull(spelling, originalSpelling(spelling))
            add(
                spellings.map(::geminate).filter { base > start } + spellings +
                    listOfNotNull(katakana.substring(start, end), "".takeIf { prolongs }),
            )
            vowel = spelling.takeLast(1).filter { it in "aiueo" }
            start = end
        }
    }

    private fun contract(base: Char, small: Char): String? {
        val syllable = romaji[base] ?: return null
        val vowel = romaji.getValue(small.takeIf { it in SMALL_VOWELS || it in SMALL_GLIDES } ?: return null)
        val consonant = syllable.dropLast(1)
        return when {
            small in SMALL_VOWELS -> (glides[base] ?: consonant) + vowel
            consonant in setOf("sh", "ch", "j") -> consonant + vowel.drop(1)
            else -> consonant + vowel
        }
    }

    private fun originalSpelling(syllable: String): String? = when {
        syllable.startsWith('r') -> syllable.replaceFirst('r', 'l')
        syllable in setOf("ka", "ku", "ko") -> syllable.replaceFirst('k', 'c')
        else -> null
    }

    private fun geminate(syllable: String): String = when {
        syllable.startsWith("ch") -> "t$syllable"
        syllable.isEmpty() || syllable.first() in "aiueo" -> syllable
        else -> syllable.first() + syllable
    }
}
