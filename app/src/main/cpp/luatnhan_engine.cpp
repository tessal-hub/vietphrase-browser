#include "luatnhan_engine.h"
#include "utf8_utils.h"

#include <algorithm>
#include <fstream>

namespace vp {

namespace {

constexpr size_t kMaxSlotCodepoints = 8;

bool readTextFileUtf8(const std::string& path, std::string& out) {
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs.is_open()) return false;
    std::streamsize sz = ifs.tellg();
    if (sz < 0) return false;
    ifs.seekg(0, std::ios::beg);

    std::vector<uint8_t> raw(static_cast<size_t>(sz));
    if (sz > 0 && !ifs.read(reinterpret_cast<char*>(raw.data()), sz)) {
        return false;
    }

    out.clear();
    if (raw.empty()) return true;

    if (raw.size() >= 2 && raw[0] == 0xFF && raw[1] == 0xFE) {
        for (size_t i = 2; i + 1 < raw.size(); i += 2) {
            uint32_t w1 = raw[i] | (static_cast<uint32_t>(raw[i + 1]) << 8);
            if (w1 >= 0xD800 && w1 <= 0xDBFF && i + 3 < raw.size()) {
                uint32_t w2 = raw[i + 2] | (static_cast<uint32_t>(raw[i + 3]) << 8);
                if (w2 >= 0xDC00 && w2 <= 0xDFFF) {
                    uint32_t cp = 0x10000 + (((w1 - 0xD800) << 10) | (w2 - 0xDC00));
                    appendUtf8(cp, out);
                    i += 2;
                    continue;
                }
            }
            appendUtf8(w1, out);
        }
        return true;
    }

    size_t start = 0;
    if (raw.size() >= 3 && raw[0] == 0xEF && raw[1] == 0xBB && raw[2] == 0xBF) {
        start = 3;
    }
    out.assign(reinterpret_cast<const char*>(raw.data() + start), raw.size() - start);
    return true;
}

std::string replaceAll(std::string s, const std::string& from, const std::string& to) {
    if (from.empty()) return s;
    size_t pos = 0;
    while ((pos = s.find(from, pos)) != std::string::npos) {
        s.replace(pos, from.size(), to);
        pos += to.size();
    }
    return s;
}

std::string trimTrailingPunct(const std::string& s) {
    std::string out = trimUtf8(s);
    while (!out.empty() && (out.back() == '.' || out.back() == ',' || out.back() == ';')) {
        out.pop_back();
    }
    return trimUtf8(out);
}

std::string lowercaseFirstIfNotName(const std::string& s) {
    // Keep capitalized proper nouns intact; no mutation needed for normal phrases.
    return s;
}

uint32_t prevCodepointBefore(const std::string& s, size_t bytePos) {
    if (bytePos == 0) return 0;
    size_t start = bytePos;
    while (start > 0 && (static_cast<uint8_t>(s[start - 1]) & 0xC0) == 0x80) {
        --start;
    }
    if (start > 0) --start;
    size_t cursor = start;
    return nextCodepoint(reinterpret_cast<const uint8_t*>(s.data()), bytePos, cursor);
}

bool isInseparableBeforeZai(uint32_t cp) {
    switch (cp) {
        case 0x6B63: // 正 (正在)
        case 0x73B0: // 现 (现在)
        case 0x5B58: // 存 (存在)
        case 0x6240: // 所 (所在)
        case 0x5B9E: // 实 (实在)
        case 0x81EA: // 自 (自在)
        case 0x5185: // 内 (内在)
        case 0x5916: // 外 (外在)
        case 0x6F5C: // 潜 (潜在)
        case 0x5065: // 健 (健在)
            return true;
        default:
            return false;
    }
}

bool isPostureVerbBeforeZai(uint32_t cp) {
    switch (cp) {
        case 0x7AD9: // 站
        case 0x5750: // 坐
        case 0x8EBA: // 躺
        case 0x843D: // 落
        case 0x505C: // 停
        case 0x8DEA: // 跪
        case 0x9760: // 靠
        case 0x8DB4: // 趴
        case 0x8D34: // 贴
        case 0x8E29: // 踩
        case 0x8E0F: // 踏
        case 0x653E: // 放
        case 0x6446: // 摆
        case 0x85CF: // 藏
        case 0x8EB2: // 躲
        case 0x6302: // 挂
        case 0x6D6E: // 浮
        case 0x60AC: // 悬
        case 0x98D8: // 飘
        case 0x56F0: // 困
        case 0x7559: // 留
        case 0x4F4F: // 住
        case 0x7ACB: // 立
        case 0x5012: // 倒
            return true;
        default:
            return false;
    }
}

bool isZaiLocativeRule(const LuatNhanRule& rule) {
    if (rule.slotCount != 1) return false;
    if (rule.prefix != "\xE5\x9C\xA8") return false; // 在
    const std::string& sf = rule.suffix;
    return sf == "\xE4\xB8\xAD" || // 中
           sf == "\xE9\x87\x8C" || // 里
           sf == "\xE4\xB8\x8A" || // 上
           sf == "\xE4\xB8\x8B" || // 下
           sf == "\xE5\x89\x8D" || // 前
           sf == "\xE5\x90\x8E" || // 后
           sf == "\xE5\x86\x85";   // 内
}

bool isTrailingMotionVerb(const std::string& zh) {
    static const char* kVerbs[] = {
        "回荡", "飞扬", "飘荡", "闪烁", "弥漫", "响起", "浮现", "消失",
        "游走", "飞舞", "燃烧", "翻涌", "涌动", "流淌", "爆发", "扩散",
        "蔓延", "盘旋", "激荡", "震荡", "回响", "荡漾", "流转", "凝聚",
        "汇聚", "绽放", "闪耀", "矗立", "屹立", "悬浮", "飘浮", "穿梭",
        "咆哮", "嘶吼"
    };
    for (const char* v : kVerbs) {
        if (zh == v) return true;
    }
    return false;
}

std::string stripLeadingO(const std::string& vi) {
    // "ở " in UTF-8 is E1 BB 9F 20
    const std::string prefix = "\xE1\xBB\x9F ";
    if (vi.rfind(prefix, 0) == 0) {
        return vi.substr(prefix.size());
    }
    return vi;
}

bool matchRuleAt(
    const std::string& clause,
    size_t startPos,
    const LuatNhanRule& rule,
    size_t& matchEnd,
    std::string& slot0,
    std::string& slot1
) {
    if (rule.prefix.empty() && rule.suffix.empty()) return false;
    if (!rule.prefix.empty()) {
        if (clause.compare(startPos, rule.prefix.size(), rule.prefix) != 0) {
            return false;
        }
    }

    size_t s0Start = startPos + rule.prefix.size();
    if (rule.slotCount == 1) {
        if (rule.suffix.empty()) return false;
        size_t s0End = clause.find(rule.suffix, s0Start);
        while (s0End != std::string::npos) {
            if (s0End > s0Start) {
                std::string cand0 = clause.substr(s0Start, s0End - s0Start);
                size_t cp0 = countUtf8Codepoints(cand0);
                if (cp0 >= 1 && cp0 <= kMaxSlotCodepoints) {
                    slot0 = std::move(cand0);
                    slot1.clear();
                    matchEnd = s0End + rule.suffix.size();
                    return true;
                }
            }
            s0End = clause.find(rule.suffix, s0End + 1);
        }
        return false;
    }

    // 2-slot rule: prefix {0} mid {1} suffix
    if (rule.mid.empty()) return false;
    size_t s0End = clause.find(rule.mid, s0Start);
    while (s0End != std::string::npos) {
        if (s0End > s0Start) {
            std::string cand0 = clause.substr(s0Start, s0End - s0Start);
            size_t cp0 = countUtf8Codepoints(cand0);
            if (cp0 >= 1 && cp0 <= kMaxSlotCodepoints) {
                size_t s1Start = s0End + rule.mid.size();
                size_t s1End = rule.suffix.empty() ? clause.size() : clause.find(rule.suffix, s1Start);
                if (s1End != std::string::npos && s1End > s1Start) {
                    std::string cand1 = clause.substr(s1Start, s1End - s1Start);
                    size_t cp1 = countUtf8Codepoints(cand1);
                    if (cp1 >= 1 && cp1 <= kMaxSlotCodepoints) {
                        slot0 = std::move(cand0);
                        slot1 = std::move(cand1);
                        matchEnd = s1End + rule.suffix.size();
                        return true;
                    }
                }
            }
        }
        s0End = clause.find(rule.mid, s0End + 1);
    }
    return false;
}

} // namespace

void LuatNhanEngine::clear() {
    rules_.clear();
}

int LuatNhanEngine::loadFromFile(const std::string& txtPath) {
    rules_.clear();
    std::string content;
    if (!readTextFileUtf8(txtPath, content)) {
        return 0;
    }

    size_t pos = 0;
    while (pos < content.size()) {
        size_t eol = content.find('\n', pos);
        size_t lineEnd = (eol == std::string::npos) ? content.size() : eol;
        std::string line = content.substr(pos, lineEnd - pos);
        pos = (eol == std::string::npos) ? content.size() : eol + 1;

        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        if (line[0] == '#' || (line.size() >= 2 && line[0] == '/' && line[1] == '/')) continue;

        size_t eq = line.find('=');
        if (eq == std::string::npos || eq == 0) continue;

        std::string pat = trimUtf8(line.substr(0, eq));
        std::string target = trimUtf8(line.substr(eq + 1));
        if (pat.empty() || target.empty()) continue;

        size_t slash = target.find('/');
        if (slash != std::string::npos) {
            target = trimUtf8(target.substr(0, slash));
        }

        size_t p0 = pat.find("{0}");
        if (p0 == std::string::npos) continue;

        LuatNhanRule rule;
        rule.prefix = pat.substr(0, p0);
        size_t p1 = pat.find("{1}", p0 + 3);
        if (p1 != std::string::npos) {
            rule.slotCount = 2;
            rule.mid = pat.substr(p0 + 3, p1 - (p0 + 3));
            rule.suffix = pat.substr(p1 + 3);
        } else {
            rule.slotCount = 1;
            rule.suffix = pat.substr(p0 + 3);
        }
        rule.target = std::move(target);

        if (rule.prefix.empty() && rule.suffix.empty()) continue;
        rules_.push_back(std::move(rule));
    }

    // Longer literal anchors first for deterministic precision
    std::sort(rules_.begin(), rules_.end(), [](const LuatNhanRule& a, const LuatNhanRule& b) {
        size_t la = a.prefix.size() + a.mid.size() + a.suffix.size();
        size_t lb = b.prefix.size() + b.mid.size() + b.suffix.size();
        if (la != lb) return la > lb;
        return a.slotCount > b.slotCount;
    });

    return static_cast<int>(rules_.size());
}

std::string LuatNhanEngine::applyToClause(
    const std::string& clause,
    const std::function<std::string(const std::string&)>& translateFn
) const {
    if (clause.empty() || rules_.empty()) {
        return translateFn(clause);
    }

    // Try finding the earliest match inside this clause
    size_t bestPos = std::string::npos;
    size_t bestEnd = 0;
    const LuatNhanRule* bestRule = nullptr;
    std::string bestSlot0;
    std::string bestSlot1;

    for (const auto& rule : rules_) {
        size_t searchStart = 0;
        bool startsWithZai = (rule.prefix.rfind("\xE5\x9C\xA8", 0) == 0); // 在
        if (!rule.prefix.empty()) {
            while (searchStart < clause.size()) {
                size_t found = clause.find(rule.prefix, searchStart);
                if (found == std::string::npos) break;
                if (found >= bestPos) break;
                if (startsWithZai && found > 0) {
                    uint32_t prevCp = prevCodepointBefore(clause, found);
                    if (isInseparableBeforeZai(prevCp)) {
                        searchStart = found + 1;
                        continue;
                    }
                }
                size_t mEnd = 0;
                std::string s0, s1;
                if (matchRuleAt(clause, found, rule, mEnd, s0, s1)) {
                    bestPos = found;
                    bestEnd = mEnd;
                    bestRule = &rule;
                    bestSlot0 = std::move(s0);
                    bestSlot1 = std::move(s1);
                    break;
                }
                searchStart = found + 1;
            }
        }
    }

    if (!bestRule) {
        return translateFn(clause);
    }

    std::string before = clause.substr(0, bestPos);
    std::string after = clause.substr(bestEnd);

    std::string rendered = bestRule->target;
    std::string vi0 = lowercaseFirstIfNotName(trimTrailingPunct(translateFn(bestSlot0)));
    rendered = replaceAll(std::move(rendered), "{0}", vi0);
    if (bestRule->slotCount == 2) {
        std::string vi1 = lowercaseFirstIfNotName(trimTrailingPunct(translateFn(bestSlot1)));
        rendered = replaceAll(std::move(rendered), "{1}", vi1);
    }

    bool stripO = false;
    bool flipTrailingVerb = false;
    if (bestRule->prefix.rfind("\xE5\x9C\xA8", 0) == 0 && bestPos > 0) {
        uint32_t prevCp = prevCodepointBefore(clause, bestPos);
        if (isPostureVerbBeforeZai(prevCp)) {
            stripO = true;
        }
    }
    if (isZaiLocativeRule(*bestRule) && !after.empty() && isTrailingMotionVerb(trimUtf8(after))) {
        stripO = true;
        flipTrailingVerb = true;
    }
    if (stripO) {
        rendered = stripLeadingO(rendered);
    }

    std::string out;
    if (!before.empty()) {
        std::string bVi = applyToClause(before, translateFn);
        if (!bVi.empty()) {
            out += bVi;
            if (out.back() != ' ') out += ' ';
        }
    }
    if (flipTrailingVerb) {
        std::string aVi = trimUtf8(translateFn(after));
        if (!aVi.empty()) {
            out += aVi;
            out += ' ';
        }
        out += rendered;
        return out;
    }
    out += rendered;
    if (!after.empty()) {
        std::string aVi = applyToClause(after, translateFn);
        if (!aVi.empty()) {
            if (!out.empty() && out.back() != ' ') out += ' ';
            out += aVi;
        }
    }
    return out;
}

std::string LuatNhanEngine::apply(
    const std::string& inputUtf8,
    const std::function<std::string(const std::string&)>& translateFn,
    const std::function<std::string(const std::string&)>& translateFullFn,
    bool capitalizeStart
) const {
    auto fallback = [&](const std::string& s) {
        return translateFullFn ? translateFullFn(s) : translateFn(s);
    };
    if (inputUtf8.empty() || rules_.empty()) {
        return fallback(inputUtf8);
    }

    // Fast path: check if any rule prefix actually occurs in input
    bool anyHit = false;
    for (const auto& rule : rules_) {
        if (!rule.prefix.empty() && inputUtf8.find(rule.prefix) != std::string::npos) {
            anyHit = true;
            break;
        }
    }
    if (!anyHit) {
        return fallback(inputUtf8);
    }

    // Split strictly on clause boundaries so rules never cross punctuation or quotes
    CodepointIndex idx = indexUtf8(inputUtf8);
    std::string result;
    result.reserve(inputUtf8.size() * 2);

    size_t i = 0;
    const size_t total = idx.codepoints.size();
    bool needSpace = false;
    bool capNext = capitalizeStart;
    bool prevWasOpenQuote = false;

    while (i < total) {
        uint32_t cp = idx.codepoints[i];
        if (isClauseBoundary(cp) || isWhitespace(cp)) {
            size_t start = idx.byteOffsets[i];
            size_t end = idx.byteOffsets[i + 1];
            std::string pRaw = inputUtf8.substr(start, end - start);
            std::string pVi = translateFn(pRaw);

            if (pRaw == "\n" || pRaw == "\r") {
                result += "\n";
                needSpace = false;
                capNext = true;
                prevWasOpenQuote = false;
            } else if (isWhitespace(cp)) {
                if (!result.empty() && result.back() != '\n' && result.back() != ' ' &&
                    result.back() != '(' && !prevWasOpenQuote) {
                    needSpace = true;
                }
            } else if (isOpenQuote(cp) && cp != '"') {
                if (needSpace && !result.empty() && result.back() != '\n' && result.back() != ' ') {
                    result += " ";
                }
                result += "\"";
                needSpace = false;
                prevWasOpenQuote = true;
            } else if (isCloseQuote(cp)) {
                while (!result.empty() && result.back() == ' ') {
                    result.pop_back();
                }
                result += "\"";
                needSpace = true;
                prevWasOpenQuote = false;
            } else if (cp == 0xFF08 || cp == '(') {
                if (needSpace && !result.empty() && result.back() != '\n' && result.back() != ' ') {
                    result += " ";
                }
                result += "(";
                needSpace = false;
                prevWasOpenQuote = false;
            } else if (cp == '"') {
                bool openQ = result.empty() || result.back() == '\n' ||
                             result.back() == ':' || result.back() == ' ' || needSpace;
                if (openQ) {
                    if (needSpace && !result.empty() && result.back() != '\n' && result.back() != ' ') {
                        result += " ";
                    }
                    result += "\"";
                    needSpace = false;
                    prevWasOpenQuote = true;
                } else {
                    while (!result.empty() && result.back() == ' ') result.pop_back();
                    result += "\"";
                    needSpace = true;
                    prevWasOpenQuote = false;
                }
            } else {
                // Closing punctuation (., ,, ;, :, ?, !, ), ...) — never put space before it
                while (!result.empty() && result.back() == ' ') {
                    result.pop_back();
                }
                result += pVi;
                needSpace = true;
                prevWasOpenQuote = false;
                if (pVi == "." || pVi == "!" || pVi == "?" || pVi == ":") {
                    capNext = true;
                }
            }
            ++i;
            continue;
        }

        size_t cStart = i;
        while (i < total && !isClauseBoundary(idx.codepoints[i]) && !isWhitespace(idx.codepoints[i])) {
            ++i;
        }
        std::string clause = inputUtf8.substr(idx.byteOffsets[cStart], idx.byteOffsets[i] - idx.byteOffsets[cStart]);
        std::string converted = trimUtf8(applyToClause(clause, translateFn));
        if (!converted.empty()) {
            if (needSpace && !prevWasOpenQuote && !result.empty() && result.back() != '\n' &&
                result.back() != ' ' && result.back() != '(') {
                result += " ";
            }
            if (capNext) {
                converted = capitalizeFirstLetter(converted);
            }
            result += converted;
            needSpace = true;
            capNext = false;
            prevWasOpenQuote = false;
        }
    }

    return result;
}

} // namespace vp
