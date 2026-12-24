package app.lawnchair.labelsearch

import com.atilika.kuromoji.dict.CharacterDefinitions
import com.atilika.kuromoji.dict.ConnectionCosts
import com.atilika.kuromoji.dict.InsertedDictionary
import com.atilika.kuromoji.dict.TokenInfoDictionary
import com.atilika.kuromoji.dict.UnknownDictionary
import com.atilika.kuromoji.ipadic.Tokenizer
import com.atilika.kuromoji.trie.DoubleArrayTrie
import com.atilika.kuromoji.util.ResourceResolver
import java.io.InputStream

/** Reads kanji with a dictionary that takes tens of megabytes of memory while the reader exists. */
internal class JapaneseReader(openDictionary: (String) -> InputStream) {

    private val tokenizer = DictionaryBuilder(openDictionary).build()

    /** Replaces the words of [text] with their katakana readings, and keeps the unknown ones. */
    fun read(text: String): List<String> {
        val reading = tokenizer.tokenize(text).joinToString("") { token ->
            token.reading.takeUnless { it == UNKNOWN_READING } ?: token.surface
        }
        // The dictionary gives one reading for 日本, although names use either.
        return listOf(reading, reading.replace("ニッポン", "ニホン")).distinct()
    }

    /** Loads what the base class loads, which insists on Java resources beside its own class. */
    private class DictionaryBuilder(private val openDictionary: (String) -> InputStream) : Tokenizer.Builder() {
        override fun loadDictionaries() {
            val dictionary = ResourceResolver(openDictionary)
            penalties = emptyList()
            doubleArrayTrie = DoubleArrayTrie.newInstance(dictionary)
            connectionCosts = ConnectionCosts.newInstance(dictionary)
            tokenInfoDictionary = TokenInfoDictionary.newInstance(dictionary)
            characterDefinitions = CharacterDefinitions.newInstance(dictionary)
            unknownDictionary = UnknownDictionary.newInstance(dictionary, characterDefinitions, totalFeatures)
            insertedDictionary = InsertedDictionary(totalFeatures)
        }
    }

    private companion object {
        const val UNKNOWN_READING = "*"
    }
}
