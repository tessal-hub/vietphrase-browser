package com.vietphrase.browser

import com.vietphrase.browser.browser.BatchChapterDownloader
import com.vietphrase.browser.browser.ChapterPreloader
import com.vietphrase.browser.browser.ReaderTextCleaner
import com.vietphrase.browser.browser.SiteRule
import com.vietphrase.browser.browser.SiteRuleRegistry
import com.vietphrase.browser.data.BrowserRepository
import com.vietphrase.browser.data.ReadingStatsStore
import com.vietphrase.browser.data.WebDavSyncManager
import com.vietphrase.browser.engine.AiGenrePreset
import com.vietphrase.browser.engine.AiPolishConfig
import com.vietphrase.browser.engine.AutoNerExtractor
import com.vietphrase.browser.engine.ChapterExporter
import com.vietphrase.browser.engine.DictionaryManager
import com.vietphrase.browser.engine.ExportChapter
import com.vietphrase.browser.engine.LocalAiPolisher
import com.vietphrase.browser.engine.LocalLlamaEngine
import com.vietphrase.browser.engine.LocalModelManager
import com.vietphrase.browser.engine.NameBinding
import com.vietphrase.browser.engine.NativeVietPhraseEngine
import com.vietphrase.browser.engine.OnlineAiPresets
import com.vietphrase.browser.engine.RemoteAiPolisher
import com.vietphrase.browser.engine.ReverseDictionary
import com.vietphrase.browser.engine.SecretStore
import com.vietphrase.browser.engine.ThermalGuard
import com.vietphrase.browser.engine.ThermalLevel
import com.vietphrase.browser.engine.UpdateManager
import com.vietphrase.browser.service.TtsPronunciationStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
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

    @Test
    fun offlineModelCatalog_hasUniqueIdsAndValidUrls() {
        val ids = LocalModelManager.CATALOG.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(LocalModelManager.CATALOG.size >= 6)
        assertTrue(LocalModelManager.CATALOG.all { it.downloadUrl.startsWith("https://") })
        assertTrue(OnlineAiPresets.ALL.any { it.model == "deepseek-chat" })
    }

    @Test
    fun remotePrompt_locksNamesInChineseAndSupportsGemma() {
        val locked = RemoteAiPolisher.lockChineseWithBindings(
            "林动与牧风在青云宗。",
            listOf(NameBinding("[VP_N0]", "林动", "Lâm Động"), NameBinding("[VP_N1]", "青云宗", "Thanh Vân Tông"))
        )
        assertEquals("[VP_N0]与牧风在[VP_N1]。", locked)

        val dummy = LocalAiPolisher(LocalLlamaEngine(), AiPolishConfig())
        val (gemmaSys, gemmaUser) = dummy.buildTranslateGemmaPrompt(
            "牧风继续挑衅。",
            AiGenrePreset.URBAN,
            mapOf("牧风" to "Mục Phong"),
            "Vân Hiên khẽ gật đầu."
        )
        assertTrue(gemmaSys.contains("Vietnamese"))
        assertTrue(gemmaUser.contains("Vân Hiên khẽ gật đầu."))
        assertTrue(gemmaUser.contains("牧风 -> Mục Phong"))
    }

    @Test
    fun autoBookshelf_detectsStoriesAndExtractsCleanTitles() {
        assertFalse(BrowserRepository.isAutoTrackableStoryUrl("vp://home"))
        assertFalse(BrowserRepository.isAutoTrackableStoryUrl("https://www.google.com/search?q=novel"))
        assertFalse(BrowserRepository.isAutoTrackableStoryUrl("https://m.baidu.com/s?word=test"))
        assertFalse(BrowserRepository.isAutoTrackableStoryUrl("https://m.qidian.com/", "起点中文网"))
        assertTrue(BrowserRepository.isAutoTrackableStoryUrl("https://m.qidian.com/chapter/1050625634/940009923/"))
        assertTrue(BrowserRepository.isAutoTrackableStoryUrl("https://m.qidian.com/book/1050625634"))

        assertEquals(
            "https://qidian.com/book/1050625634/",
            BrowserRepository.deriveUrlPrefix("https://m.qidian.com/book/1050625634")
        )
        assertEquals(
            "https://qidian.com/chapter/1050625634/",
            BrowserRepository.deriveUrlPrefix("https://m.qidian.com/chapter/1050625634/940009923/")
        )

        val qidianTitle = BrowserRepository.extractCleanBookTitle(
            url = "https://m.qidian.com/chapter/1050625634/940009923/",
            rawTitle = "《全职法师：无界空痕，天赋海克斯》第29章 老叟戏顽童，空间律动！ _小说在线阅读 - 起点中文网手机版",
            convertTitle = { if (it.startsWith("全职法师")) "Toàn chức pháp sư: Vô giới không ngân" else it }
        )
        assertEquals("Toàn chức pháp sư: Vô giới không ngân", qidianTitle)

        val simpleTitle = BrowserRepository.extractCleanBookTitle(
            url = "https://czbooks.net/n/cpg9f1/abc123",
            rawTitle = "Đấu Phá Thương Khung - Chương 1: Vẫn Lạc Tâm Viêm - Czbooks"
        )
        assertEquals("Đấu Phá Thương Khung", simpleTitle)

        val convertedQuoteTitle = BrowserRepository.extractCleanBookTitle(
            url = "https://m.qidian.com/chapter/1050625634/940009923/",
            rawTitle = "\" Toàn chức pháp sư: Vô giới không ngân\" Chương 29 già tẩu diễn ngoan đồng"
        )
        assertEquals("Toàn chức pháp sư: Vô giới không ngân", convertedQuoteTitle)
        assertTrue(BrowserRepository.looksLikeChapterTitle("Chương 29 già tẩu diễn ngoan đồng"))
        assertFalse(BrowserRepository.looksLikeChapterTitle("Toàn chức pháp sư"))
    }

    @Test
    fun updateManager_comparesVersionsNumerically() {
        assertTrue(UpdateManager.isNewerVersion("2.5.0", "2.4.0"))
        assertTrue(UpdateManager.isNewerVersion("2.4.10", "2.4.9"))
        assertTrue(UpdateManager.isNewerVersion("v2.10.0", "2.9.9"))
        assertFalse(UpdateManager.isNewerVersion("2.4.0", "2.4.0"))
        assertFalse(UpdateManager.isNewerVersion("2.4.0", "2.4.1"))
        assertFalse(UpdateManager.isNewerVersion("abc", "2.4.0"))
    }

    @Test
    fun updateManager_parsesReleasesAndPicksMatchingFlavorAsset() {
        val json = """
            [
              {
                "tag_name": "dict-pack-v6",
                "draft": false,
                "prerelease": false,
                "assets": [
                  {"name": "full_pack.zip", "browser_download_url": "https://example.com/full_pack.zip"}
                ]
              },
              {
                "tag_name": "v2.6.0",
                "draft": false,
                "prerelease": true,
                "body": "beta",
                "assets": [
                  {"name": "VietPhrase-Browser-v2.6.0-arm64-v8a.apk", "browser_download_url": "https://example.com/beta-lite.apk"}
                ]
              },
              {
                "tag_name": "v2.5.0",
                "draft": false,
                "prerelease": false,
                "body": "Bản mới",
                "assets": [
                  {
                    "name": "VietPhrase-Browser-v2.5.0-arm64-v8a.apk",
                    "size": 7800000,
                    "digest": "sha256:aaaa",
                    "browser_download_url": "https://example.com/lite.apk"
                  },
                  {
                    "name": "VietPhrase-Browser-v2.5.0-full-arm64-v8a.apk",
                    "size": 15900000,
                    "digest": "sha256:bbbb",
                    "browser_download_url": "https://example.com/full.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        val lite = UpdateManager.findUpdate(json, "2.4.0", isFullFlavor = false)
        assertNotNull(lite)
        assertEquals("2.5.0", lite!!.version)
        assertEquals("https://example.com/lite.apk", lite.downloadUrl)
        assertEquals(7800000L, lite.sizeBytes)
        assertEquals("sha256:aaaa", lite.digest)
        assertEquals("Bản mới", lite.releaseNotes)

        val full = UpdateManager.findUpdate(json, "2.4.0", isFullFlavor = true)
        assertNotNull(full)
        assertEquals("https://example.com/full.apk", full!!.downloadUrl)
        assertEquals(15900000L, full.sizeBytes)

        assertNull(UpdateManager.findUpdate(json, "2.5.0", isFullFlavor = false))
        assertNull(UpdateManager.findUpdate("not json", "2.4.0", isFullFlavor = false))
    }

    @Test
    fun updateManager_verifiesSha256Digest() {
        val file = File.createTempFile("vp_update_test", ".apk")
        try {
            file.writeText("abc")
            assertTrue(
                UpdateManager.verifySha256(
                    file,
                    "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
                )
            )
            assertTrue(
                UpdateManager.verifySha256(
                    file,
                    "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"
                )
            )
            assertFalse(UpdateManager.verifySha256(file, "sha256:deadbeef"))
            assertTrue(UpdateManager.verifySha256(file, null))
        } finally {
            file.delete()
        }
    }

    @Test
    fun secretStore_detectsEncryptedFormatAndLegacyPlaintext() {
        val iv = ByteArray(12) { it.toByte() }
        val ct = "ciphertext".toByteArray(Charsets.UTF_8)
        val stored = "ks1:" + java.util.Base64.getEncoder().encodeToString(iv) +
            "." + java.util.Base64.getEncoder().encodeToString(ct)
        assertTrue(SecretStore.isEncrypted(stored))
        val parsed = SecretStore.parseStored(stored)
        assertNotNull(parsed)
        assertEquals(12, parsed!!.first.size)
        assertEquals("ciphertext", String(parsed.second, Charsets.UTF_8))

        assertFalse(SecretStore.isEncrypted("plain-secret"))
        assertNull(SecretStore.parseStored("plain-secret"))
        assertNull(SecretStore.parseStored("ks1:not-valid"))
    }

    @Test
    fun reverseDictionary_normalizesDiacriticsAndSearches() {
        assertEquals("lam dong", ReverseDictionary.normalizeVi("Lâm Động"))
        assertEquals("muc phong", ReverseDictionary.normalizeVi("MỤC  PHONG"))
        val parsed = ReverseDictionary.parseNamesLines(
            listOf("# comment", "林动=Lâm Động", "牧风=Mục Phong", "badline", "=novalue")
        )
        assertEquals(2, parsed.size)
        val index = ReverseDictionary.buildIndex(parsed + ("青云门" to "Thanh Vân Môn"))
        assertEquals("林动", index.search("lam dong").firstOrNull()?.zh)
        assertEquals("林动", index.search("Lâm Động").firstOrNull()?.zh)
        assertTrue(index.search("thanh van").any { it.zh == "青云门" })
        assertTrue(index.search("").isEmpty())
        assertTrue(index.search("khong co").isEmpty())
    }

    @Test
    fun chapterPreloader_extractsTocLinksAndDedupes() {
        val html = """
            <html><body>
              <a href="/chapter/1">第一章 开始</a>
              <a href="/chapter/2">第二章 继续</a>
              <a href="/chapter/1">第一章 开始</a>
              <a href="/catalog">目录</a>
              <a href="/about">关于我们</a>
            </body></html>
        """.trimIndent()
        val toc = ChapterPreloader.extractTocChapters(html, "https://example.com/book/9/") { fragment ->
            fragment.replace(Regex("<[^>]+>"), "").trim()
        }
        assertEquals(2, toc.size)
        assertEquals("https://example.com/chapter/1", toc[0].url)
        assertEquals("第一章 开始", toc[0].title)
        assertEquals("https://example.com/chapter/2", toc[1].url)
    }

    @Test
    fun siteRuleRegistry_parsesTocSelector() {
        val rules = SiteRuleRegistry.parseRulesJson(
            """[{"name":"X","hostPatterns":["x.com"],"tocSelector":".chapter-list"}]"""
        )
        assertEquals(1, rules.size)
        assertEquals(".chapter-list", rules[0].tocSelector)
    }

    @Test
    fun batchDownloader_countsChaptersInJson() {
        assertEquals(2, BatchChapterDownloader.countChaptersInJson("""[{"a":1},{"b":2}]"""))
        assertEquals(0, BatchChapterDownloader.countChaptersInJson("not json"))
        assertEquals(0, BatchChapterDownloader.countChaptersInJson("[]"))
    }

    @Test
    fun reverseDictionary_titleCasesProperNames() {
        assertEquals("Triệu Vô Lượng", ReverseDictionary.titleCaseProperName("triệu vô lượng"))
        assertEquals("Triệu Vô Lượng", ReverseDictionary.titleCaseProperName("TRIỆU VÔ LƯỢNG"))
        assertEquals("Âm Dương", ReverseDictionary.titleCaseProperName("âm dương"))
        assertEquals("Lâm Động", ReverseDictionary.titleCaseProperName("  lâm   động "))
        assertEquals("", ReverseDictionary.titleCaseProperName(""))
        assertEquals("", ReverseDictionary.titleCaseProperName("   "))
    }

    @Test
    fun searchUrl_usesDuckDuckGoNotBing() {
        val url = BrowserRepository.buildSearchUrl("斗破苍穹 免费阅读")
        assertTrue(url.startsWith("https://html.duckduckgo.com/html/?q="))
        assertFalse(url.contains("bing", ignoreCase = true))
        assertTrue(url.contains("%"))
    }

    @Test
    fun reverseDictionary_matchesQueryFiltersNames() {
        assertTrue(ReverseDictionary.matchesQuery("林动", "Lâm Động", "lam"))
        assertTrue(ReverseDictionary.matchesQuery("林动", "Lâm Động", "林"))
        assertTrue(ReverseDictionary.matchesQuery("林动", "Lâm Động", ""))
        assertFalse(ReverseDictionary.matchesQuery("林动", "Lâm Động", "牧风"))
    }

    @Test
    fun chapterPreloader_applies69ShubaRuleAndMirrors() {
        val html = """
            <html><head><title>ignored</title></head><body>
            <div class="txtnav"><h1>第一章 开始</h1><div class="txtad">广告垃圾文案</div><p>林动站在山峰前。</p><p>他有一头黑发。</p></div>
            <div class="page1"><a href="/txt/123/1.html">上一章</a><a href="/txt/123/3.html">下一章</a></div>
            </body></html>
        """.trimIndent()
        val rule = SiteRule(
            name = "69Shuba",
            hostPatterns = listOf("69shuba.com"),
            titleSelector = ".txtnav h1, h1",
            contentSelector = ".txtnav",
            removeSelectors = listOf(".txtad"),
            prevSelector = ".page1 a:first-child",
            nextSelector = ".page1 a:last-child"
        )
        val clean: (String) -> String = { fragment ->
            fragment.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
        }
        val result = ChapterPreloader.extractFromHtmlInternal(
            html,
            "https://www.69shuba.com/txt/123/456.html",
            rule,
            clean
        )
        assertNotNull(result)
        assertEquals("第一章 开始", result!!.titleOrig)
        assertTrue(result.origParagraphs.any { it.contains("林动站在山峰前") })
        assertFalse(result.origParagraphs.any { it.contains("广告垃圾文案") })
        assertEquals("https://www.69shuba.com/txt/123/1.html", result.prevUrl)
        assertEquals("https://www.69shuba.com/txt/123/3.html", result.nextUrl)

        val mirrors = ChapterPreloader.mirrorCandidates("https://www.69shuba.com/read/1/2.html?x=1")
        assertEquals(4, mirrors.size)
        assertTrue(mirrors[0].contains("69yuedu.net"))
        assertTrue(mirrors[1].contains("69shuba.cx"))
        assertTrue(mirrors[2].contains("69shuba.pro"))
        assertTrue(mirrors[3].contains("69shuba.tw"))
        assertEquals(
            "https://69shuba.com/read/398329/2199653",
            ChapterPreloader.mirrorCandidates("https://69shuba.tw/read/398329/2199653").first()
        )
        assertTrue(ChapterPreloader.mirrorCandidates("https://czbooks.net/n/abc").isEmpty())
        // Icon-only nav anchors still resolve via numeric-neighbor URL scheme.
        val iconNavHtml = """
            <html><head><title>x</title></head><body>
            <h1>第十七章 测试</h1><p>林动站在山峰前。</p>
            <a href="https://www.69shuba.tw/read/398329/2199652.html"></a><a href="/read/398329/2199654.html"></a>
            </body></html>
        """.trimIndent()
        val iconNavResult = ChapterPreloader.extractFromHtmlInternal(
            iconNavHtml,
            "https://69shuba.tw/read/398329/2199653",
            null,
            clean
        )
        assertNotNull(iconNavResult)
        assertTrue(iconNavResult!!.prevUrl.endsWith("/read/398329/2199652.html"))
        assertTrue(iconNavResult.nextUrl.endsWith("/read/398329/2199654.html"))

        // ParkLogic redirect interstitial (69yuedu.net): build the router POST from the page blob.
        assertTrue(ChapterPreloader.isRedirectInterstitial("<script>\"https://router.parklogic.com/x\"</script>"))
        assertFalse(ChapterPreloader.isRedirectInterstitial("<div class=\"txtnav\"><p>正文</p></div>"))
        assertEquals(
            "/read/398329/2199654",
            ChapterPreloader.extractMetaRefreshUrl("<meta http-equiv=\"refresh\" content=\"0;url=/read/398329/2199654\">")
        )
        assertTrue(ChapterPreloader.isBotChallengePage("<div class=\"cf-turnstile\"></div>"))
        assertTrue(ChapterPreloader.isBotChallengePage("<title>Just a moment...</title>"))
        assertFalse(ChapterPreloader.isBotChallengePage("<div class=\"txtnav\"><h1>第一章</h1><p>正文</p></div>"))
    }

    @Test
    fun dictionaryManager_backsUpAndRestoresDictFiles() {
        val dir = java.nio.file.Files.createTempDirectory("vp_dict_backup_test").toFile()
        try {
            val vp = File(dir, "vietphrase.vpd").apply { writeText("old-vp") }
            val gn = File(dir, "global_names.vpd").apply { writeText("old-gn") }
            assertFalse(DictionaryManager.hasDictBackup(dir))
            DictionaryManager.backupDictFiles(dir, null)
            assertTrue(DictionaryManager.hasDictBackup(dir))
            vp.writeText("new-vp")
            gn.writeText("new-gn")
            assertTrue(DictionaryManager.restoreDictBackup(dir))
            assertEquals("old-vp", vp.readText())
            assertEquals("old-gn", gn.readText())

            // Selective backup only snapshots the requested layer.
            gn.writeText("newer-gn")
            DictionaryManager.backupDictFiles(dir, setOf("vietphrase.vpd"))
            vp.writeText("newer-vp")
            assertTrue(DictionaryManager.restoreDictBackup(dir))
            assertEquals("old-vp", vp.readText())
            assertEquals("newer-gn", gn.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun storyFileParsing_splitsTxtChaptersAndReadsEpubSpine() {
        val txt = "序言第一行。\n\n第一章 开始\n林动站在山峰前。\n他有一头黑发。\n\n第二章 继续\n第二段文字。\n"
        val txtChapters = BatchChapterDownloader.parseTxtChapters(txt.toByteArray(Charsets.UTF_8), "测试书")
        assertEquals(3, txtChapters.size)
        assertEquals("测试书", txtChapters[0].titleOrig)
        assertEquals("第一章 开始", txtChapters[1].titleOrig)
        assertTrue(txtChapters[2].origParagraphs.any { it.contains("第二段") })

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { z ->
            fun add(name: String, content: String) {
                z.putNextEntry(ZipEntry(name))
                z.write(content.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
            add(
                "META-INF/container.xml",
                """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
            )
            add(
                "OEBPS/content.opf",
                """<package><manifest><item id="c1" href="c1.xhtml"/><item id="c2" href="c2.xhtml"/><item id="cover" href="cover.xhtml"/></manifest><spine><itemref idref="cover"/><itemref idref="c1"/><itemref idref="c2"/></spine></package>"""
            )
            add("OEBPS/cover.xhtml", "<html><head><title>Cover</title></head><body><p>封面</p></body></html>")
            add(
                "OEBPS/c1.xhtml",
                "<html><head><title>第一章 开始</title></head><body><p>林动站在山峰前。</p><p>他有一头黑发。</p></body></html>"
            )
            add(
                "OEBPS/c2.xhtml",
                "<html><body><h2>第二章 继续</h2><p>第二段文字内容在这里。</p><p>另一段文字继续。</p></body></html>"
            )
        }
        val epubChapters = BatchChapterDownloader.parseEpubChapters(baos.toByteArray(), "测试书")
        assertEquals(2, epubChapters.size)
        assertEquals("第一章 开始", epubChapters[0].titleOrig)
        assertTrue(epubChapters[0].origParagraphs.any { it.contains("林动") })
        assertEquals("第二章 继续", epubChapters[1].titleOrig)
    }

    @Test
    fun chapterPreloader_mapsChapterUrlToAlternateSource() {
        assertEquals(
            "https://69shuba.cx/2199654",
            ChapterPreloader.mapToSourceUrl(
                "https://69shuba.tw/read/398329/2199654",
                "https://69shuba.tw/read/398329",
                "https://69shuba.cx"
            )
        )
        assertEquals(
            "https://czbooks.net/n/book1/2199654",
            ChapterPreloader.mapToSourceUrl(
                "https://69shuba.tw/read/398329/2199654",
                "https://69shuba.tw/read/398329",
                "https://czbooks.net/n/book1"
            )
        )
        assertEquals(
            "https://example.com/other",
            ChapterPreloader.mapToSourceUrl(
                "https://unrelated.com/x",
                "https://69shuba.tw/read/398329",
                "https://example.com/other"
            )
        )
    }

    @Test
    fun readingStatsStore_formatsMinutes() {
        assertEquals("0 phút", ReadingStatsStore.formatMinutes(0))
        assertEquals("45 phút", ReadingStatsStore.formatMinutes(45))
        assertEquals("1 giờ", ReadingStatsStore.formatMinutes(60))
        assertEquals("2 giờ 5 phút", ReadingStatsStore.formatMinutes(125))
    }
}
