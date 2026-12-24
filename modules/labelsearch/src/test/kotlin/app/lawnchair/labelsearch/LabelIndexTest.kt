package app.lawnchair.labelsearch

import com.atilika.kuromoji.ipadic.Tokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelIndexTest {

    private val openDictionary = { name: String -> checkNotNull(Tokenizer::class.java.getResourceAsStream(name)) }
    private val index = LabelIndex({ it.run() }, openDictionary)

    private fun search(query: String, vararg names: String) = index.search(query, names.asIterable()) { Label(it) }

    private fun assertFinds(name: String, vararg queries: String) = queries.forEach {
        assertEquals("$it finds $name", listOf(name), search(it, name))
    }

    private fun assertMisses(name: String, vararg queries: String) = queries.forEach {
        assertEquals("$it finds $name", emptyList<String>(), search(it, name))
    }

    @Test
    fun nameMatchesAnywhereAsWritten() {
        assertFinds("PayPayカード", "カード", "かーど", "ｶｰﾄﾞ", "pay", "PAYPAY", "yカ")
        assertFinds("Pokémon", "pokemon", "Pokémon")
        assertFinds("Đồng hồ Złoty Øre", "dong ho", "zloty", "ore")
        assertMisses("PayPayカード", "line", "")
        assertMisses("ガチャ", "カチャ")
    }

    @Test
    fun wordsMatchWhenJoinedAbbreviatedOrReordered() {
        assertFinds("Google Maps", "googlemaps", "gm", "maps", "goo map", "maps google")
        assertFinds("Wi‑Fi", "wifi", "wi-fi")
        assertFinds("McDonald’s", "mcdonald's")
        assertFinds("YouTube", "yt", "tube")
        assertFinds("PDFViewer", "pv", "viewer")
    }

    @Test
    fun kanaMatchesInRomaji() {
        assertFinds("カメラ", "kamera", "kame", "kmr")
        assertFinds("メール", "meeru", "meru", "mr")
        assertFinds("サッカー", "sakkaa", "sakka", "sk")
        assertFinds("マッチ", "matchi", "machi", "mc")
        assertFinds("ニュース", "nyuusu", "nyusu", "ns")
        assertFinds("ウォレット", "woretto")
        assertFinds("ファイル", "fairu")
        assertFinds("チェック", "chekku")
        assertFinds("シャッター", "shattaa")
        assertFinds("ジョルテ", "jorute")
        assertFinds("ひらがな", "hiragana", "hrgn")
        assertFinds("メルカリ", "merukari", "meru", "mrkr")
    }

    @Test
    fun kanaMatchesInTheLettersOfItsOrigin() {
        assertFinds("メルカリ", "melukali", "mrkl", "mrcl")
        assertFinds("カメラ", "camera", "cmr")
        assertFinds("リョウ", "lyo")
        assertFinds("サッカー", "saccaa")
    }

    @Test
    fun kanjiMatchesByJapaneseReading() {
        assertFinds("設定", "settei", "せってい", "st")
        assertFinds("カメラ設定", "kamerasettei", "settei", "kmrst")
        assertFinds("PayPay銀行", "ginkou", "ginko", "paypayginkou", "ppg")
        assertFinds("東京メトロ", "toukyou", "tokyo")
        assertFinds("大阪", "oosaka", "osaka")
        assertFinds("日本郵便", "nihon", "nippon", "nihonyuubin")
    }

    @Test
    fun hanMatchesByEveryChineseReading() {
        assertFinds("银行", "yinhang", "yinh", "yh", "yin hang", "银hang")
        assertFinds("网易云音乐", "yinyue", "wyyyy", "yunyin")
        assertFinds("绿洲", "lvzhou", "luzhou")
        assertFinds("設定", "sheding", "sd")
    }

    @Test
    fun betterMatchesComeFirst() {
        assertEquals(
            listOf("Map", "Maps", "マップ", "Google Maps", "Mark and Pen", "Bitmap"),
            search("map", "Bitmap", "Mark and Pen", "Google Maps", "マップ", "Maps", "Map"),
        )
    }

    @Test
    fun identifierMatchesLast() {
        val apps = mapOf("Compass" to "org.example.north", "Gmail" to "com.google.android.gm", "カメラ" to "com.android.camera2", "メルカリ" to "com.kouzoh.mercari", "Google" to "com.google.android.googlequicksearchbox")
        fun find(query: String) = index.search(query, apps.keys) { Label(it, apps.getValue(it)) }

        assertEquals(listOf("Google", "Gmail"), find("goog"))
        assertEquals(listOf("カメラ"), find("camera"))
        assertEquals(listOf("メルカリ"), find("mercari"))
        assertEquals(listOf("Google"), find("go"))
        assertEquals(listOf("Compass"), find("com"))
        assertEquals(listOf("カメラ"), find("com.android"))
    }

    @Test
    fun namesAreSearchableBeforeTheirJapaneseReadingIsKnown() {
        val pending = ArrayDeque<Runnable>()
        var batchesRead = 0
        val lazyIndex = LabelIndex(pending::add, openDictionary) { batchesRead++ }
        fun finds(query: String) = lazyIndex.search(query, listOf("設定")) { Label(it) }.isNotEmpty()

        assertTrue(finds("設"))
        assertTrue(finds("sheding"))
        assertFalse(finds("settei"))
        while (pending.isNotEmpty()) pending.removeFirst().run()
        assertEquals(1, batchesRead)
        assertTrue(finds("settei"))
        assertTrue(pending.isEmpty())
    }

    @Test
    fun overlongQueryMatchesNothing() {
        assertMisses("a".repeat(10), "a".repeat(5000))
    }
}
