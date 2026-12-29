package com.vietphrase.browser

import com.vietphrase.browser.browser.ReaderTextCleaner
import com.vietphrase.browser.browser.SiteRuleRegistry
import com.vietphrase.browser.data.WebDavSyncManager
import com.vietphrase.browser.engine.AutoNerExtractor
import com.vietphrase.browser.engine.ChapterExporter
import com.vietphrase.browser.engine.ExportChapter
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import com.vietphrase.browser.engine.ThermalGuard
import com.vietphrase.browser.engine.ThermalLevel
import com.vietphrase.browser.service.TtsPronunciationStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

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

    @Test
    fun siteRuleRegistry_parsesAndMatchesSubdomains() {
        val json = """
            [
              {
                "name": "69Shuba",
                "hostPatterns": ["69shuba.com", "69yuedu.net"],
                "titleSelector": ".txtnav h1",
                "contentSelector": ".txtnav",
                "removeSelectors": [".txtad"],
                "prevSelector": ".page1 a:first-child",
                "nextSelector": ".page1 a:last-child",
                "extraCss": ".txtad { display: none; }"
              }
            ]
        """.trimIndent()
        val rules = SiteRuleRegistry.parseRulesJson(json)
        assertEquals(1, rules.size)
        assertNotNull(SiteRuleRegistry.matchHost("www.69shuba.com", rules))
        assertNotNull(SiteRuleRegistry.matchHost("m.69yuedu.net", rules))
        assertNull(SiteRuleRegistry.matchHost("example.org", rules))
    }

    @Test
    fun autoNerExtractor_findsEntitiesAndSkipsExisting() {
        val paras = listOf(
            "林动来到青云宗，遇到天剑门的人。",
            "青云宗的弟子都很强，他们听说过青云宗的传说。"
        )
        val mapHv = mapOf("青云宗" to "thanh vân tông", "天剑门" to "thiên kiếm môn")
        val cands = AutoNerExtractor.extractCandidates(
            origParagraphs = paras,
            toSimplified = { it },
            toHanViet = { mapHv[it] ?: "" },
            existingNames = setOf("天剑门")
        )
        assertTrue(cands.any { it.zh == "青云宗" && it.suggestedVi == "Thanh Vân Tông" && it.count == 3 })
        assertFalse(cands.any { it.zh == "天剑门" })
    }

    @Test
    fun chapterExporter_writesValidEpub3Container() {
        val out = ByteArrayOutputStream()
        ChapterExporter.writeEpub(
            bookTitle = "Truyện Kiểm Thử",
            chapters = listOf(
                ExportChapter(
                    titleOrig = "第1章",
                    titleVi = "Chương 1",
                    origParagraphs = listOf("林中风声。"),
                    viParagraphs = listOf("Tiếng gió trong rừng.")
                )
            ),
            includeBilingual = true,
            outputStream = out
        )
        val entries = LinkedHashMap<String, Int>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = e.method
                e = zis.nextEntry
            }
        }
        assertEquals("mimetype", entries.keys.first())
        assertEquals(ZipEntry.STORED, entries["mimetype"])
        assertTrue(entries.containsKey("META-INF/container.xml"))
        assertTrue(entries.containsKey("OEBPS/content.opf"))
        assertTrue(entries.containsKey("OEBPS/nav.xhtml"))
        assertTrue(entries.containsKey("OEBPS/ch_001.xhtml"))
    }

    @Test
    fun chapterExporter_writesBilingualTxt() {
        val out = ByteArrayOutputStream()
        ChapterExporter.writeTxt(
            bookTitle = "Sách Song Ngữ",
            chapters = listOf(
                ExportChapter("第1章", "Chương 1", listOf("你好"), listOf("Xin chào"))
            ),
            includeBilingual = true,
            outputStream = out
        )
        val text = out.toString("UTF-8")
        assertTrue(text.contains("Sách Song Ngữ"))
        assertTrue(text.contains("你好"))
        assertTrue(text.contains("Xin chào"))
    }

    @Test
    fun ttsPronunciation_appliesLongestKeyFirst() {
        val rules = mapOf("Trường" to "Trừơng", "Trường An" to "Trường An Cổ Đô", "VP" to "Vê Pê")
        val out = TtsPronunciationStore.applyRules("Ở Trường An đọc bằng VP", rules)
        assertEquals("Ở Trường An Cổ Đô đọc bằng Vê Pê", out)
    }

    @Test
    fun thermalGuard_scalesCooldownAndThreads() {
        assertEquals(0L, ThermalGuard.recommendedCooldownMs(ThermalLevel.NORMAL))
        assertEquals(650L, ThermalGuard.recommendedCooldownMs(ThermalLevel.MODERATE))
        assertEquals(2500L, ThermalGuard.recommendedCooldownMs(ThermalLevel.SEVERE))
        assertEquals(4, ThermalGuard.recommendedThreads(4, ThermalLevel.NORMAL))
        assertEquals(3, ThermalGuard.recommendedThreads(4, ThermalLevel.MODERATE))
        assertEquals(2, ThermalGuard.recommendedThreads(4, ThermalLevel.SEVERE))
    }

    @Test
    fun webDavSync_buildsCleanTargetUrl() {
        assertEquals(
            "https://cloud.example.com/dav/vietphrase_sync.json",
            WebDavSyncManager.buildTargetUrl("https://cloud.example.com/dav/", "vietphrase_sync.json")
        )
        assertEquals(
            "https://cloud.example.com/dav/custom.json",
            WebDavSyncManager.buildTargetUrl("https://cloud.example.com/dav/custom.json", "ignored.json")
        )
    }
}
