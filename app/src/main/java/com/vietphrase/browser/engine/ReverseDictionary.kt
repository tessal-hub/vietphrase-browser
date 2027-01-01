package com.vietphrase.browser.engine

import java.text.Normalizer
import java.util.Locale

data class ReverseHit(val zh: String, val vi: String)

/**
 * Reverse Vietnamese -> Chinese lookup over the Names layer plus the user's
 * saved names. shortcut: covers Names + saved names only, not the full
 * 628k-entry VietPhrase layer (RAM/size); build a reverse .vpd if that is needed.
 * Matching ignores case and Vietnamese diacritics, so "lam dong" finds "Lâm Động".
 */
object ReverseDictionary {

    fun normalizeVi(text: String): String {
        val lowered = text.trim().lowercase(Locale.ROOT).replace('đ', 'd')
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{Mn}+"), "").replace(Regex("\\s+"), " ").trim()
    }

    fun parseNamesLines(lines: List<String>): List<Pair<String, String>> =
        lines.mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@mapNotNull null
            val idx = trimmed.indexOf('=')
            if (idx <= 0 || idx == trimmed.length - 1) return@mapNotNull null
            val zh = trimmed.substring(0, idx).trim()
            val vi = trimmed.substring(idx + 1).trim()
            if (zh.isEmpty() || vi.isEmpty()) null else zh to vi
        }

    class Index(entries: List<Pair<String, String>>) {
        private val pairs: List<Pair<String, String>>
        private val normalizedKeys: List<String>

        init {
            val seen = LinkedHashSet<Pair<String, String>>()
            seen.addAll(entries)
            pairs = seen.toList()
            normalizedKeys = pairs.map { normalizeVi(it.second) }
        }

        val size: Int get() = pairs.size

        fun search(query: String, limit: Int = 50): List<ReverseHit> {
            val q = normalizeVi(query)
            if (q.isEmpty() || limit <= 0) return emptyList()
            val out = ArrayList<ReverseHit>()
            val seenResults = HashSet<Pair<String, String>>()
            fun add(i: Int) {
                val p = pairs[i]
                if (seenResults.add(p)) out.add(ReverseHit(p.first, p.second))
            }
            // Exact normalized match first, then prefix, then contains.
            for (i in pairs.indices) if (normalizedKeys[i] == q) add(i)
            if (out.size < limit) {
                for (i in pairs.indices) if (normalizedKeys[i].startsWith(q)) add(i)
            }
            if (out.size < limit) {
                for (i in pairs.indices) if (normalizedKeys[i].contains(q)) add(i)
            }
            return out.take(limit)
        }
    }

    fun buildIndex(entries: List<Pair<String, String>>): Index = Index(entries)

    /** "triệu vô lượng" -> "Triệu Vô Lượng" (per-syllable capitalization for proper names). */
    fun titleCaseProperName(text: String): String =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .joinToString(" ") { token ->
                token.lowercase().replaceFirstChar { it.uppercaseChar() }
            }

    /** Name-list filter: matches Chinese text literally, Vietnamese ignoring case/diacritics. */
    fun matchesQuery(zh: String, vi: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return zh.contains(q, ignoreCase = true) || normalizeVi(vi).contains(normalizeVi(q))
    }
}
