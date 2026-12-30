#include "viterbi_segmenter.h"
#include "utf8_utils.h"

#include <algorithm>
#include <limits>
#include <string_view>

namespace vp {

namespace {

struct Candidate {
    size_t endCp = 0;
    size_t charLen = 0;
    uint8_t layer = LAYER_FALLBACK;
    uint8_t posFlags = 0;
    uint8_t senseCount = 0;
    std::string senses[3];
    int32_t score = 0;
};

int32_t baseVpScore(size_t charLen) {
    switch (charLen) {
        case 1: return 10;
        case 2: return 42;
        case 3: return 66;
        case 4: return 94;
        default: return static_cast<int32_t>(24 * charLen - 2);
    }
}

int32_t scoreCandidate(uint8_t layer, size_t charLen, const char* keyPtr = nullptr, size_t keyLen = 0) {
    switch (layer) {
        case LAYER_STORY_NAME:
            if (charLen >= 2) {
                // Multi-char story names must never be split by overlapping compounds.
                return 500 + static_cast<int32_t>(charLen * 30);
            }
            // Single-char story name beats single-char VP/GlobalName/PhienAm,
            // but does NOT shatter a genuine 2+ char VietPhrase word.
            return 14;
        case LAYER_GLOBAL_NAME:
            if (charLen == 2) {
                // Beat 2-char VP (42) without shattering 3-char (66) or 4-char (94) VP phrases.
                return baseVpScore(2) + 8;
            }
            if (charLen == 3) {
                // Beat 3-char VP (66) and 2+2 accidental splits (84).
                return baseVpScore(3) + 10;
            }
            if (charLen >= 4) {
                return baseVpScore(charLen) + 12;
            }
            // Single-char global name (e.g. 林) must not break 2-char words like 林中.
            return 12;
        case LAYER_VIETPHRASE: {
            int32_t score = baseVpScore(charLen);
            // Prevent 2-char "X的" entries (e.g. 大的, 老的, 正的) from tying and shattering
            // genuine 2-char adjectives (强大+的, 古老+的, 真正+的) into 1 + X的.
            // Standalone "X的" (30) still beats 1 + 1 (20).
            if (charLen == 2 && keyPtr && keyLen == 6) {
                if (static_cast<uint8_t>(keyPtr[3]) == 0xE7 &&
                    static_cast<uint8_t>(keyPtr[4]) == 0x9A &&
                    static_cast<uint8_t>(keyPtr[5]) == 0x84) { // ends with 的
                    std::string_view k(keyPtr, keyLen);
                    if (k != "\xE7\x9B\xAE\xE7\x9A\x84" && // 目的
                        k != "\xE6\x89\x93\xE7\x9A\x84" && // 打的
                        k != "\xE6\x9C\x89\xE7\x9A\x84") { // 有的
                        score -= 12;
                    }
                }
            }
            return score;
        }
        case LAYER_PHIENAM:
            return 0;
        default:
            return -20;
    }
}

void fillFromSenseView(Candidate& c, const SenseView& sv) {
    c.posFlags = sv.posFlags;
    c.senseCount = sv.senseCount;
    for (uint8_t i = 0; i < sv.senseCount && i < 3; ++i) {
        c.senses[i] = sv.sense(i);
    }
}

bool isPureAsciiWithLetter(std::string_view val) {
    if (val.empty()) return false;
    bool hasLetter = false;
    for (char ch : val) {
        unsigned char c = static_cast<unsigned char>(ch);
        if (c >= 0x80) return false;
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
            hasLetter = true;
        }
    }
    return hasLetter;
}

bool hasGlobalNameMarkupJunk(std::string_view val) {
    for (char c : val) {
        if (c == '{' || c == '}' || c == '[' || c == ']') return true;
    }
    if (val.find("(*") != std::string_view::npos || val.find("&#") != std::string_view::npos) {
        return true;
    }
    return false;
}

bool equalsIgnoreCaseAscii(std::string_view a, std::string_view b) {
    if (a.size() != b.size()) return false;
    for (size_t i = 0; i < a.size(); ++i) {
        char ca = (a[i] >= 'A' && a[i] <= 'Z') ? static_cast<char>(a[i] + ('a' - 'A')) : a[i];
        char cb = (b[i] >= 'A' && b[i] <= 'Z') ? static_cast<char>(b[i] + ('a' - 'A')) : b[i];
        if (ca != cb) return false;
    }
    return true;
}

bool isValidAsciiViSyllable(std::string_view w) {
    if (w.empty()) return false;
    bool hasVowel = false;
    for (char raw : w) {
        char c = (raw >= 'A' && raw <= 'Z') ? static_cast<char>(raw + ('a' - 'A')) : raw;
        if (c < 'a' || c > 'z') return false;
        if (c == 'f' || c == 'j' || c == 'w' || c == 'z') return false;
        if (c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u' || c == 'y') {
            hasVowel = true;
        }
    }
    if (!hasVowel) return false;
    char last = w.back();
    if (last >= 'A' && last <= 'Z') last = static_cast<char>(last + ('a' - 'A'));
    if (last == 'a' || last == 'e' || last == 'i' || last == 'o' || last == 'u' || last == 'y' ||
        last == 'c' || last == 'm' || last == 'n' || last == 'p' || last == 't') {
        return true;
    }
    if (w.size() >= 2) {
        char prev = w[w.size() - 2];
        if (prev >= 'A' && prev <= 'Z') prev = static_cast<char>(prev + ('a' - 'A'));
        if ((prev == 'n' && (last == 'g' || last == 'h')) || (prev == 'c' && last == 'h')) {
            return true;
        }
    }
    return false;
}

// Distinguishes genuine unaccented Han-Viet names (e.g. 罗峰=La Phong) from
// English/fandom pollution (e.g. 能量=Energon, 利爪=Talon, 东区=East End).
bool looksLikeUnaccentedHanViet(
    const uint8_t* data,
    const CodepointIndex& idx,
    size_t cpPos,
    size_t charLen,
    std::string_view val,
    const MmapVpdDictionary* phienAm
) {
    if (charLen == 0 || charLen > 16) return false;
    std::string_view words[16];
    size_t wordCount = 0;
    size_t p = 0;
    while (p < val.size()) {
        while (p < val.size() && val[p] == ' ') ++p;
        if (p >= val.size()) break;
        size_t start = p;
        while (p < val.size() && val[p] != ' ') ++p;
        if (wordCount >= 16) return false;
        words[wordCount++] = val.substr(start, p - start);
    }
    if (wordCount != charLen) return false;
    for (size_t k = 0; k < wordCount; ++k) {
        if (!isValidAsciiViSyllable(words[k])) return false;
    }
    if (phienAm && phienAm->isLoaded()) {
        for (size_t k = 0; k < charLen; ++k) {
            size_t chStart = idx.byteOffsets[cpPos + k];
            size_t chBytes = idx.byteOffsets[cpPos + k + 1] - chStart;
            bool hasEntry = false;
            bool matched = false;
            phienAm->commonPrefixSearch(
                data + chStart, chBytes,
                [&](size_t matchLen, const SenseView& sv) {
                    if (matchLen != chBytes || sv.senseCount == 0) return;
                    hasEntry = true;
                    for (uint8_t s = 0; s < sv.senseCount; ++s) {
                        std::string_view reading(sv.ptrs[s], sv.lens[s]);
                        if (equalsIgnoreCaseAscii(words[k], reading)) {
                            matched = true;
                            break;
                        }
                    }
                }
            );
            if (hasEntry && !matched) {
                return false;
            }
        }
    }
    return true;
}

void gatherCandidatesAt(
    const uint8_t* data,
    size_t totalBytes,
    const CodepointIndex& idx,
    size_t cpPos,
    size_t cpEnd,
    const DictLayers& layers,
    std::vector<Candidate>& out
) {
    out.clear();
    size_t byteStart = idx.byteOffsets[cpPos];
    size_t maxBytes = idx.byteOffsets[cpEnd] - byteStart;
    if (maxBytes == 0) return;

    // Helper to map byte length back to codepoint index inside [cpPos, cpEnd]
    auto byteLenToEndCp = [&](size_t matchByteLen) -> size_t {
        size_t targetByte = byteStart + matchByteLen;
        size_t scan = cpPos + 1;
        while (scan <= cpEnd && idx.byteOffsets[scan] < targetByte) {
            scan++;
        }
        if (scan <= cpEnd && idx.byteOffsets[scan] == targetByte) {
            return scan;
        }
        return 0; // did not align on codepoint boundary
    };

    // Cap lookup window to max 16 codepoints (64 bytes) for speed
    size_t cappedCpEnd = std::min(cpEnd, cpPos + static_cast<size_t>(16));
    size_t searchMaxBytes = idx.byteOffsets[cappedCpEnd] - byteStart;

    if (layers.storyNames && layers.storyNames->entryCount() > 0) {
        layers.storyNames->commonPrefixSearch(
            data + byteStart, searchMaxBytes,
            [&](size_t matchLen, const std::string& val) {
                size_t endCp = byteLenToEndCp(matchLen);
                if (endCp == 0) return;
                Candidate c;
                c.endCp = endCp;
                c.charLen = endCp - cpPos;
                c.layer = LAYER_STORY_NAME;
                c.senseCount = 1;
                c.senses[0] = val;
                c.score = scoreCandidate(LAYER_STORY_NAME, c.charLen);
                out.push_back(std::move(c));
            }
        );
    }

    // Gather VietPhrase first so we know exact-length VP hits when filtering GlobalNames.
    uint32_t vpExactLenMask = 0;
    if (layers.vietPhrase && layers.vietPhrase->isLoaded()) {
        layers.vietPhrase->commonPrefixSearch(
            data + byteStart, searchMaxBytes,
            [&](size_t matchLen, const SenseView& sv) {
                size_t endCp = byteLenToEndCp(matchLen);
                if (endCp == 0) return;
                Candidate c;
                c.endCp = endCp;
                c.charLen = endCp - cpPos;
                c.layer = LAYER_VIETPHRASE;
                fillFromSenseView(c, sv);
                c.score = scoreCandidate(
                    LAYER_VIETPHRASE,
                    c.charLen,
                    reinterpret_cast<const char*>(data + byteStart),
                    matchLen
                );
                if (c.charLen <= 16) {
                    vpExactLenMask |= (1u << c.charLen);
                }
                out.push_back(std::move(c));
            }
        );
    }

    if (layers.globalNames && layers.globalNames->isLoaded()) {
        layers.globalNames->commonPrefixSearch(
            data + byteStart, searchMaxBytes,
            [&](size_t matchLen, const SenseView& sv) {
                size_t endCp = byteLenToEndCp(matchLen);
                if (endCp == 0) return;
                size_t charLen = endCp - cpPos;
                if (sv.senseCount == 0 || !sv.ptrs[0] || sv.lens[0] == 0) return;
                std::string_view primaryVal(sv.ptrs[0], sv.lens[0]);

                // Engine-level anti-pollution guard for GlobalNames (StoryNames is NEVER filtered):
                // 1. Reject raw community markup junk like {Bạo Quân}, [Storm City], (*note).
                if (hasGlobalNameMarkupJunk(primaryVal)) return;
                // 2. Never allow pure-ASCII English/fandom GlobalNames (e.g. Energon, Talon,
                //    Shirogane, Raven, Shadow) to hijack VietPhrase or normal Chinese words.
                //    Genuine unaccented Han-Viet names (e.g. 罗峰=La Phong) are preserved unless
                //    VietPhrase already has an exact Vietnamese entry for the same key.
                if (isPureAsciiWithLetter(primaryVal)) {
                    bool vpHasExact = (charLen <= 16) && ((vpExactLenMask & (1u << charLen)) != 0);
                    if (vpHasExact) return;
                    if (!looksLikeUnaccentedHanViet(data, idx, cpPos, charLen, primaryVal, layers.phienAm)) {
                        return;
                    }
                }

                Candidate c;
                c.endCp = endCp;
                c.charLen = charLen;
                c.layer = LAYER_GLOBAL_NAME;
                fillFromSenseView(c, sv);
                c.score = scoreCandidate(LAYER_GLOBAL_NAME, c.charLen);
                out.push_back(std::move(c));
            }
        );
    }

    // Single-codepoint PhienAm fallback
    size_t singleBytes = idx.byteOffsets[cpPos + 1] - byteStart;
    bool hasPhienAm = false;
    if (layers.phienAm && layers.phienAm->isLoaded()) {
        layers.phienAm->commonPrefixSearch(
            data + byteStart, singleBytes,
            [&](size_t matchLen, const SenseView& sv) {
                if (matchLen != singleBytes) return;
                Candidate c;
                c.endCp = cpPos + 1;
                c.charLen = 1;
                c.layer = LAYER_PHIENAM;
                fillFromSenseView(c, sv);
                c.score = scoreCandidate(LAYER_PHIENAM, 1);
                out.push_back(std::move(c));
                hasPhienAm = true;
            }
        );
    }

    if (!hasPhienAm) {
        Candidate c;
        c.endCp = cpPos + 1;
        c.charLen = 1;
        c.layer = LAYER_FALLBACK;
        c.senseCount = 1;
        c.senses[0].assign(reinterpret_cast<const char*>(data + byteStart), singleBytes);
        c.score = scoreCandidate(LAYER_FALLBACK, 1);
        out.push_back(std::move(c));
    }
}

ConvertToken makeToken(
    const std::string& inputUtf8,
    const CodepointIndex& idx,
    size_t startCp,
    const Candidate& c
) {
    ConvertToken tok;
    tok.zhStartByte = idx.byteOffsets[startCp];
    tok.zhEndByte = idx.byteOffsets[c.endCp];
    tok.zhText = inputUtf8.substr(tok.zhStartByte, tok.zhEndByte - tok.zhStartByte);
    tok.viText = (c.senseCount > 0) ? c.senses[0] : tok.zhText;
    tok.senseCount = c.senseCount;
    for (uint8_t i = 0; i < c.senseCount && i < 3; ++i) {
        tok.altSenses[i] = c.senses[i];
    }
    tok.posFlags = c.posFlags;
    tok.layer = c.layer;
    tok.isCjk = true;
    return tok;
}

void segmentCjkRunViterbi(
    const std::string& inputUtf8,
    const CodepointIndex& idx,
    size_t runStart,
    size_t runEnd,
    const DictLayers& layers,
    std::vector<ConvertToken>& outTokens
) {
    const size_t n = runEnd - runStart;
    if (n == 0) return;

    const auto* data = reinterpret_cast<const uint8_t*>(inputUtf8.data());
    constexpr int64_t kNegInf = std::numeric_limits<int64_t>::min() / 4;

    std::vector<int64_t> dp(n + 1, kNegInf);
    std::vector<Candidate> bestEdge(n + 1);
    std::vector<size_t> prevNode(n + 1, 0);
    std::vector<Candidate> cands;
    cands.reserve(24);

    dp[0] = 0;

    for (size_t i = 0; i < n; ++i) {
        if (dp[i] == kNegInf) continue;
        gatherCandidatesAt(data, inputUtf8.size(), idx, runStart + i, runEnd, layers, cands);
        for (const auto& c : cands) {
            size_t j = c.endCp - runStart;
            int64_t candScore = dp[i] + c.score;
            bool take = false;
            if (candScore > dp[j]) {
                take = true;
            } else if (candScore == dp[j]) {
                // Tie-break: higher priority layer wins, then longer match
                if (c.layer > bestEdge[j].layer ||
                    (c.layer == bestEdge[j].layer && c.charLen > bestEdge[j].charLen)) {
                    take = true;
                }
            }
            if (take) {
                dp[j] = candScore;
                prevNode[j] = i;
                bestEdge[j] = c;
            }
        }
    }

    // Backtrack optimal path
    std::vector<ConvertToken> runTokens;
    size_t cur = n;
    while (cur > 0) {
        size_t p = prevNode[cur];
        runTokens.push_back(makeToken(inputUtf8, idx, runStart + p, bestEdge[cur]));
        cur = p;
    }
    std::reverse(runTokens.begin(), runTokens.end());
    for (auto& t : runTokens) {
        outTokens.push_back(std::move(t));
    }
}

void segmentCjkRunClassicFmm(
    const std::string& inputUtf8,
    const CodepointIndex& idx,
    size_t runStart,
    size_t runEnd,
    const DictLayers& layers,
    std::vector<ConvertToken>& outTokens
) {
    const auto* data = reinterpret_cast<const uint8_t*>(inputUtf8.data());
    std::vector<Candidate> cands;
    cands.reserve(24);

    size_t pos = runStart;
    while (pos < runEnd) {
        gatherCandidatesAt(data, inputUtf8.size(), idx, pos, runEnd, layers, cands);
        // Classic greedy FMM: pick longest match; on tie pick highest layer.
        size_t bestIdx = 0;
        for (size_t k = 1; k < cands.size(); ++k) {
            if (cands[k].charLen > cands[bestIdx].charLen ||
                (cands[k].charLen == cands[bestIdx].charLen && cands[k].layer > cands[bestIdx].layer)) {
                bestIdx = k;
            }
        }
        const Candidate& chosen = cands[bestIdx];
        outTokens.push_back(makeToken(inputUtf8, idx, pos, chosen));
        pos = chosen.endCp;
    }
}

} // namespace

std::vector<ConvertToken> segmentText(
    const std::string& inputUtf8,
    const DictLayers& layers,
    bool useViterbi
) {
    std::vector<ConvertToken> tokens;
    if (inputUtf8.empty()) return tokens;

    CodepointIndex idx = indexUtf8(inputUtf8);
    const size_t totalCp = idx.codepoints.size();
    tokens.reserve(totalCp / 2 + 4);

    size_t i = 0;
    while (i < totalCp) {
        uint32_t cp = idx.codepoints[i];

        if (isCjk(cp)) {
            size_t runStart = i;
            while (i < totalCp && isCjk(idx.codepoints[i])) {
                ++i;
            }
            if (useViterbi) {
                segmentCjkRunViterbi(inputUtf8, idx, runStart, i, layers, tokens);
            } else {
                segmentCjkRunClassicFmm(inputUtf8, idx, runStart, i, layers, tokens);
            }
            continue;
        }

        if (isWhitespace(cp)) {
            size_t start = i;
            bool hasNewline = (cp == '\n' || cp == '\r');
            while (i < totalCp && isWhitespace(idx.codepoints[i])) {
                if (idx.codepoints[i] == '\n' || idx.codepoints[i] == '\r') {
                    hasNewline = true;
                }
                ++i;
            }
            ConvertToken tok;
            tok.zhStartByte = idx.byteOffsets[start];
            tok.zhEndByte = idx.byteOffsets[i];
            tok.zhText = inputUtf8.substr(tok.zhStartByte, tok.zhEndByte - tok.zhStartByte);
            tok.viText = hasNewline ? "\n" : " ";
            tok.isWhitespace = true;
            tok.isPunct = hasNewline;
            tokens.push_back(std::move(tok));
            continue;
        }

        if (isCjkPunct(cp) || isClauseBoundary(cp)) {
            ConvertToken tok;
            tok.zhStartByte = idx.byteOffsets[i];
            tok.zhEndByte = idx.byteOffsets[i + 1];
            tok.zhText = inputUtf8.substr(tok.zhStartByte, tok.zhEndByte - tok.zhStartByte);
            tok.viText = tok.zhText;
            tok.isPunct = true;
            tokens.push_back(std::move(tok));
            ++i;
            continue;
        }

        // Contiguous Latin/digit/symbol run preserved verbatim
        size_t start = i;
        while (i < totalCp && !isCjk(idx.codepoints[i]) &&
               !isWhitespace(idx.codepoints[i]) &&
               !isCjkPunct(idx.codepoints[i]) &&
               !isClauseBoundary(idx.codepoints[i])) {
            ++i;
        }
        ConvertToken tok;
        tok.zhStartByte = idx.byteOffsets[start];
        tok.zhEndByte = idx.byteOffsets[i];
        tok.zhText = inputUtf8.substr(tok.zhStartByte, tok.zhEndByte - tok.zhStartByte);
        tok.viText = tok.zhText;
        tokens.push_back(std::move(tok));
    }

    return tokens;
}

} // namespace vp
