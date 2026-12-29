package com.vietphrase.browser

import com.vietphrase.browser.browser.ReaderTextCleaner
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreUtilsUnitTest {

    @Test
    fun encodeDecodeBatch_preservesUtf8RoundTrip() {
        val input = listOf(
            "林动站在古老的山峰前。",
            "Trong rừng, tiếng gió nhẹ nhàng thổi qua!",
            "",
            "Tiếng Việt có dấu: ă â đ ê ô ơ ư"
        )
        val encoded = NativeVietPhraseEngine.encodeBatch(input)
        val decoded = NativeVietPhraseEngine.decodeBatch(encoded)
        assertEquals(input, decoded)
    }

    @Test
    fun encodeDecodeBatch_handlesEmptyList() {
        val encoded = NativeVietPhraseEngine.encodeBatch(emptyList())
        val decoded = NativeVietPhraseEngine.decodeBatch(encoded)
        assertTrue(decoded.isEmpty())
    }

    @Test
    fun readerTextCleaner_removesJunkAndKeepsRealProse() {
        val raw = listOf(
            "记住网址 www.example.com",
            "林中，风声轻轻吹过。林动站在古老的山峰前。",
            "本章未完，请点击下一页继续阅读",
            "https://spam.example.org/ad",
            "他有一头黑发，脸色平静。"
        )
        val cleaned = ReaderTextCleaner.filterJunkParagraphs(raw) { it }
        assertEquals(2, cleaned.size)
        assertTrue(cleaned.any { it.contains("林中") })
        assertTrue(cleaned.any { it.contains("黑发") })
        assertFalse(cleaned.any { it.contains("记住网址") })
        assertFalse(cleaned.any { it.contains("本章未完") })
    }
}
