#include "post_processor.h"
#include "utf8_utils.h"

namespace vp {

namespace {

std::string normalizePunct(const std::string& zh, bool& isOpenQ, bool& isCloseQ,
                           bool& isOpenParen, bool& isCloseParen, bool& isSentenceEnd) {
    isOpenQ = false;
    isCloseQ = false;
    isOpenParen = false;
    isCloseParen = false;
    isSentenceEnd = false;

    if (zh == "\xE3\x80\x82") { isSentenceEnd = true; return "."; } // 。
    if (zh == "\xEF\xBC\x8C") { return ","; }                       // ，
    if (zh == "\xE3\x80\x81") { return ","; }                       // 、
    if (zh == "\xEF\xBC\x9B") { return ";"; }                       // ；
    if (zh == "\xEF\xBC\x9A") { isSentenceEnd = true; return ":"; } // ：
    if (zh == "\xEF\xBC\x9F") { isSentenceEnd = true; return "?"; } // ？
    if (zh == "\xEF\xBC\x81") { isSentenceEnd = true; return "!"; } // ！
    if (zh == "\xE2\x80\x9C" || zh == "\xE3\x80\x8C" || zh == "\xE3\x80\x8E") {
        isOpenQ = true;
        return "\"";
    }
    if (zh == "\xE2\x80\x9D" || zh == "\xE3\x80\x8D" || zh == "\xE3\x80\x8F") {
        isCloseQ = true;
        return "\"";
    }
    if (zh == "\xE2\x80\x98" || zh == "\xE2\x80\x99") { return "'"; }
    if (zh == "\xEF\xBC\x88") { isOpenParen = true; return "("; }   // （
    if (zh == "\xEF\xBC\x89") { isCloseParen = true; return ")"; }  // ）
    if (zh == "\xE3\x80\x8A") { isOpenParen = true; return "\""; }  // 《
    if (zh == "\xE3\x80\x8B") { isCloseParen = true; return "\""; } // 》
    if (zh == "\xE2\x80\xA6") { return "..."; }                     // …
    if (zh == "\xE2\x80\x94") { return "-"; }                       // —
    if (zh == ".") { isSentenceEnd = true; return "."; }
    if (zh == "!") { isSentenceEnd = true; return "!"; }
    if (zh == "?") { isSentenceEnd = true; return "?"; }
    if (zh == ":") { isSentenceEnd = true; return ":"; }
    if (zh == "(") { isOpenParen = true; return "("; }
    if (zh == ")") { isCloseParen = true; return ")"; }
    return zh;
}

bool isClosingPunctText(const std::string& p) {
    return p == "." || p == "," || p == ";" || p == ":" ||
           p == "?" || p == "!" || p == ")" || p == "...";
}

} // namespace

RenderResult renderTokens(
    const std::string& originalUtf8,
    const std::vector<ConvertToken>& tokens,
    bool recordSpans,
    bool capitalizeStart
) {
    RenderResult res;
    res.text.reserve(originalUtf8.size() * 2 + 16);
    if (recordSpans) {
        res.spans.reserve(tokens.size());
    }

    // Precompute UTF-8 byte -> UTF-16 offset lookup if recording spans
    std::vector<size_t> origByteToU16;
    if (recordSpans) {
        origByteToU16.assign(originalUtf8.size() + 1, 0);
        const auto* data = reinterpret_cast<const uint8_t*>(originalUtf8.data());
        size_t pos = 0;
        size_t u16 = 0;
        while (pos < originalUtf8.size()) {
            size_t next = pos;
            uint32_t cp = nextCodepoint(data, originalUtf8.size(), next);
            for (size_t b = pos; b < next; ++b) {
                origByteToU16[b] = u16;
            }
            u16 += (cp > 0xFFFF) ? 2 : 1;
            pos = next;
        }
        origByteToU16[originalUtf8.size()] = u16;
    }

    bool needSpace = false;
    bool capNext = capitalizeStart;
    bool prevWasOpenQuote = false;
    bool prevWasOpenParen = false;
    size_t viU16Cursor = 0;

    auto appendStr = [&](const std::string& s) {
        res.text.append(s);
        if (recordSpans) {
            viU16Cursor += utf8LengthInUtf16(s, 0, s.size());
        }
    };

    for (const auto& tok : tokens) {
        if (tok.suppressed) continue;

        if (tok.isWhitespace) {
            if (tok.viText == "\n") {
                // Trim trailing space before newline
                while (!res.text.empty() && res.text.back() == ' ') {
                    res.text.pop_back();
                    if (recordSpans && viU16Cursor > 0) viU16Cursor--;
                }
                appendStr("\n");
                needSpace = false;
                capNext = true;
                prevWasOpenQuote = false;
                prevWasOpenParen = false;
            } else {
                if (!res.text.empty() && res.text.back() != '\n' &&
                    !prevWasOpenQuote && !prevWasOpenParen) {
                    needSpace = true;
                }
            }
            continue;
        }

        if (tok.isPunct) {
            bool isOpenQ = false, isCloseQ = false, isOpenP = false, isCloseP = false, isSentEnd = false;
            std::string p = normalizePunct(tok.zhText, isOpenQ, isCloseQ, isOpenP, isCloseP, isSentEnd);

            // Handle straight ASCII quote toggling
            if (tok.zhText == "\"") {
                if (res.text.empty() || res.text.back() == '\n' ||
                    res.text.back() == ':' || res.text.back() == ' ' || needSpace) {
                    isOpenQ = true;
                } else {
                    isCloseQ = true;
                }
            }

            if (isOpenQ || isOpenP) {
                if (!res.text.empty() && res.text.back() != '\n' && res.text.back() != ' ') {
                    appendStr(" ");
                }
                appendStr(p);
                needSpace = false;
                prevWasOpenQuote = isOpenQ;
                prevWasOpenParen = isOpenP;
                // Keep capNext as-is (e.g. after ":" or start of paragraph -> capitalize quote!)
            } else if (isCloseQ || isCloseP) {
                while (!res.text.empty() && res.text.back() == ' ') {
                    res.text.pop_back();
                    if (recordSpans && viU16Cursor > 0) viU16Cursor--;
                }
                appendStr(p);
                needSpace = true;
                prevWasOpenQuote = false;
                prevWasOpenParen = false;
            } else {
                // Closing punctuation (., ,, ;, :, ?, !, ...) — never put space before it
                while (!res.text.empty() && res.text.back() == ' ') {
                    res.text.pop_back();
                    if (recordSpans && viU16Cursor > 0) viU16Cursor--;
                }
                appendStr(p);
                needSpace = true;
                prevWasOpenQuote = false;
                prevWasOpenParen = false;
                if (isSentEnd) {
                    capNext = true;
                }
            }
            continue;
        }

        // Collapse multiple spaces / trim piece
        std::string piece = trimUtf8(tok.viText);
        if (piece.empty()) continue;

        if (needSpace && !prevWasOpenQuote && !prevWasOpenParen &&
            !res.text.empty() && res.text.back() != '\n' && res.text.back() != ' ') {
            appendStr(" ");
        }

        // Capitalize first letter of sentence/dialogue (preserve already-capitalized Names)
        if (capNext && tok.layer != LAYER_STORY_NAME && tok.layer != LAYER_GLOBAL_NAME) {
            piece = capitalizeFirstLetter(piece);
        }

        size_t spanViStart = viU16Cursor;
        appendStr(piece);
        size_t spanViEnd = viU16Cursor;

        if (recordSpans) {
            AlignedSpan sp;
            size_t zb = tok.zhStartByte <= originalUtf8.size() ? tok.zhStartByte : originalUtf8.size();
            size_t ze = tok.zhEndByte <= originalUtf8.size() ? tok.zhEndByte : originalUtf8.size();
            sp.zhStartUtf16 = origByteToU16[zb];
            sp.zhEndUtf16 = origByteToU16[ze];
            sp.zhText = tok.zhText;
            sp.viStartUtf16 = spanViStart;
            sp.viEndUtf16 = spanViEnd;
            sp.viText = piece;
            sp.layer = tok.layer;
            res.spans.push_back(std::move(sp));
        }

        needSpace = !isClosingPunctText(piece);
        capNext = false;
        prevWasOpenQuote = false;
        prevWasOpenParen = false;
    }

    // Trim trailing whitespace
    while (!res.text.empty() && (res.text.back() == ' ' || res.text.back() == '\t')) {
        res.text.pop_back();
    }

    return res;
}

} // namespace vp
