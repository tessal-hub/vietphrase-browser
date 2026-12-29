package com.vietphrase.browser.engine

import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ExportChapter(
    val titleOrig: String,
    val titleVi: String,
    val origParagraphs: List<String>,
    val viParagraphs: List<String>
)

/**
 * Pure JVM EPUB 3 & UTF-8 TXT exporter for offline reading & bilingual study.
 * Compatible with Moon+ Reader, KOReader, Apple Books, Kindle (Send-to-Kindle), and Calibre.
 */
object ChapterExporter {

    fun writeTxt(
        bookTitle: String,
        chapters: List<ExportChapter>,
        includeBilingual: Boolean,
        outputStream: OutputStream
    ) {
        val writer = outputStream.bufferedWriter(Charsets.UTF_8)
        writer.append(bookTitle).append("\n")
        writer.append("=".repeat(bookTitle.length.coerceIn(12, 48))).append("\n\n")
        for (ch in chapters) {
            writer.append(ch.titleVi.ifBlank { ch.titleOrig }).append("\n")
            if (includeBilingual && ch.titleOrig.isNotBlank() && ch.titleOrig != ch.titleVi) {
                writer.append(ch.titleOrig).append("\n")
            }
            writer.append("\n")
            for (i in ch.viParagraphs.indices) {
                val orig = ch.origParagraphs.getOrNull(i).orEmpty()
                if (includeBilingual && orig.isNotBlank()) {
                    writer.append(orig).append("\n")
                }
                writer.append(ch.viParagraphs[i]).append("\n\n")
            }
            writer.append("\n")
        }
        writer.flush()
    }

    fun writeEpub(
        bookTitle: String,
        author: String = "VietPhrase Browser",
        chapters: List<ExportChapter>,
        includeBilingual: Boolean,
        outputStream: OutputStream
    ) {
        val safeTitle = bookTitle.ifBlank { "VietPhrase Export" }
        val bookId = "urn:uuid:${UUID.randomUUID()}"
        ZipOutputStream(outputStream).use { zos ->
            // 1. EPUB spec requires `mimetype` as the VERY FIRST entry, uncompressed (STORED)
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply { update(mimeBytes) }
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                this.crc = crc.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()

            // 2. META-INF/container.xml
            putUtf8Entry(
                zos,
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""
            )

            // 3. OEBPS/style.css
            putUtf8Entry(
                zos,
                "OEBPS/style.css",
                """body { font-family: serif; line-height: 1.65; margin: 1.2em; }
h1 { font-size: 1.35em; margin-bottom: 0.8em; }
.orig { color: #5c6368; font-size: 0.88em; margin-bottom: 0.15em; }
.vi { margin-top: 0; margin-bottom: 0.9em; }"""
            )

            // 4. Chapter XHTML files + manifest/spine/nav builders
            val manifestItems = StringBuilder()
            val spineItems = StringBuilder()
            val navItems = StringBuilder()

            chapters.forEachIndexed { idx, ch ->
                val num = "%03d".format(idx + 1)
                val fileName = "ch_$num.xhtml"
                val id = "ch_$num"
                val chTitle = escapeXml(ch.titleVi.ifBlank { ch.titleOrig.ifBlank { "Chương ${idx + 1}" } })
                manifestItems.append("    <item id=\"$id\" href=\"$fileName\" media-type=\"application/xhtml+xml\"/>\n")
                spineItems.append("    <itemref idref=\"$id\"/>\n")
                navItems.append("      <li><a href=\"$fileName\">$chTitle</a></li>\n")

                val body = StringBuilder()
                body.append("<h1>$chTitle</h1>\n")
                for (i in ch.viParagraphs.indices) {
                    val orig = ch.origParagraphs.getOrNull(i).orEmpty()
                    if (includeBilingual && orig.isNotBlank()) {
                        body.append("<p class=\"orig\">${escapeXml(orig)}</p>\n")
                    }
                    body.append("<p class=\"vi\">${escapeXml(ch.viParagraphs[i])}</p>\n")
                }

                val xhtml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="vi" lang="vi">
<head>
  <meta charset="utf-8"/>
  <title>$chTitle</title>
  <link rel="stylesheet" type="text/css" href="style.css"/>
</head>
<body>
$body</body>
</html>"""
                putUtf8Entry(zos, "OEBPS/$fileName", xhtml)
            }

            // 5. OEBPS/nav.xhtml
            val navXhtml = """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="vi" lang="vi">
<head>
  <meta charset="utf-8"/>
  <title>Mục lục</title>
</head>
<body>
  <nav epub:type="toc" id="toc">
    <h1>${escapeXml(safeTitle)}</h1>
    <ol>
$navItems    </ol>
  </nav>
</body>
</html>"""
            putUtf8Entry(zos, "OEBPS/nav.xhtml", navXhtml)

            // 6. OEBPS/content.opf
            val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">${escapeXml(bookId)}</dc:identifier>
    <dc:title>${escapeXml(safeTitle)}</dc:title>
    <dc:creator>${escapeXml(author)}</dc:creator>
    <dc:language>vi</dc:language>
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="css" href="style.css" media-type="text/css"/>
$manifestItems  </manifest>
  <spine>
$spineItems  </spine>
</package>"""
            putUtf8Entry(zos, "OEBPS/content.opf", opf)
        }
    }

    private fun putUtf8Entry(zos: ZipOutputStream, name: String, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        zos.putNextEntry(ZipEntry(name))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
