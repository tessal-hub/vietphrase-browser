#include "syntax_rewriter.h"
#include "utf8_utils.h"

#include <algorithm>
#include <cstring>

namespace vp {

namespace {

bool containsSubstr(const std::string& hay, const char* needle) {
    return hay.find(needle) != std::string::npos;
}

std::string pickSenseContaining(const ConvertToken& tok, const char* needle, const char* fallback) {
    std::string lowerNeedle = toLowerAscii(needle);
    for (uint8_t i = 0; i < tok.senseCount && i < 3; ++i) {
        std::string lowerSense = toLowerAscii(tok.altSenses[i]);
        if (lowerSense.find(lowerNeedle) != std::string::npos) {
            return tok.altSenses[i];
        }
    }
    return fallback;
}

bool isPrevHairCue(const ConvertToken& prev) {
    static const char* kCues[] = {
        "\xE9\xBB\x91", "\xE7\x99\xBD", "\xE9\x95\xBF", "\xE7\x9F\xAD",
        "\xE6\xBB\xA1\xE5\xA4\xB4", "\xE4\xB8\x80\xE5\xA4\xB4",
        "\xE9\x9D\x92", "\xE9\x93\xB6", "\xE9\x87\x91", "\xE7\xBA\xA2",
        "\xE7\xA7\x80", "\xE4\xB9\x8C", "\xE5\xA4\xB4"
    }; // 黑 白 长 短 满头 一头 青 银 金 红 秀 乌 头
    for (const char* c : kCues) {
        if (containsSubstr(prev.zhText, c)) return true;
    }
    return false;
}

bool isHairWordOrPair(const std::vector<ConvertToken>& tokens, size_t idx) {
    if (idx >= tokens.size()) return false;
    const std::string& z = tokens[idx].zhText;
    if (z == "\xE5\x8F\x91" ||
        z == "\xE9\xBB\x91\xE5\x8F\x91" ||
        z == "\xE7\x99\xBD\xE5\x8F\x91" ||
        z == "\xE9\x95\xBF\xE5\x8F\x91" ||
        z == "\xE7\x9F\xAD\xE5\x8F\x91" ||
        z == "\xE5\xA4\xB4\xE5\x8F\x91") {
        return true;
    }
    if (idx + 1 < tokens.size() && tokens[idx + 1].zhText == "\xE5\x8F\x91" && isPrevHairCue(tokens[idx])) {
        return true;
    }
    return false;
}

bool isSpeechPunctNext(const std::vector<ConvertToken>& tokens, size_t idx) {
    for (size_t j = idx + 1; j < tokens.size(); ++j) {
        if (tokens[j].isWhitespace) continue;
        const std::string& z = tokens[j].zhText;
        return z == "\xEF\xBC\x9A" || z == ":" ||
               z == "\xE2\x80\x9C" || z == "\"" ||
               z == "\xE3\x80\x8C"; // ： : “ " 「
    }
    return false;
}

bool isColorModifier(const ConvertToken& tok) {
    if (tok.posFlags & POS_COLOR_ADJ) return true;
    static const char* kColors[] = {
        "\xE7\x99\xBD", "\xE9\xBB\x91", "\xE7\xBA\xA2", "\xE8\x93\x9D",
        "\xE7\xBB\xBF", "\xE9\x87\x91", "\xE9\x93\xB6", "\xE9\x9D\x92",
        "\xE7\xB4\xAB", "\xE9\xBB\x84", "\xE7\x81\xB0",
        "\xE7\x99\xBD\xE8\x89\xB2", "\xE9\xBB\x91\xE8\x89\xB2",
        "\xE7\xBA\xA2\xE8\x89\xB2", "\xE8\x93\x9D\xE8\x89\xB2",
        "\xE7\xBB\xBF\xE8\x89\xB2", "\xE9\x87\x91\xE8\x89\xB2",
        "\xE9\x93\xB6\xE8\x89\xB2", "\xE9\x9D\x92\xE8\x89\xB2",
        "\xE7\xB4\xAB\xE8\x89\xB2", "\xE9\xBB\x84\xE8\x89\xB2",
        "\xE7\x81\xB0\xE8\x89\xB2"
    };
    for (const char* c : kColors) {
        if (tok.zhText == c) return true;
    }
    return false;
}

bool endsWithUtf8(const std::string& s, const char* suffix) {
    size_t sl = std::strlen(suffix);
    return s.size() >= sl && s.compare(s.size() - sl, sl, suffix) == 0;
}

bool startsWithUtf8(const std::string& s, const char* prefix) {
    size_t pl = std::strlen(prefix);
    return s.size() >= pl && s.compare(0, pl, prefix) == 0;
}

bool isReduplicatedAA(const std::string& zh) {
    CodepointIndex idx = indexUtf8(zh);
    return idx.codepoints.size() == 2 &&
           idx.codepoints[0] == idx.codepoints[1] &&
           isCjk(idx.codepoints[0]);
}

bool isDeVerbBlocker(const ConvertToken& tok) {
    if (tok.isPunct || tok.isWhitespace || !tok.isCjk) return true;
    static const char* kBlockers[] = {
        "是", "有", "没有", "手持", "拿", "看", "说", "道", "在", "与",
        "和", "比", "把", "被", "给", "去", "来", "做", "研究", "发现",
        "知道", "觉得", "穿", "戴", "带",
        "看着", "望着", "盯着", "听着", "拿着", "握着", "笑着", "说着",
        "站在", "坐在", "成为", "变成", "化作", "发出", "露出", "充满",
        "拥有", "散发", "出现", "看到", "看见", "听到", "感到", "感觉",
        "认为", "相信", "面对", "看向", "望向", "指向", "走向", "冲向",
        "飞向", "来到", "进入", "离开", "走出", "走入", "低头", "抬头",
        "望着", "瞧着", "盯着", "低头看着", "抬头看着", "听到", "见到",
        "过头", "撕裂", "挑衅", "产生", "凝聚", "释放", "使用", "施展",
        "形成", "爆发", "袭来", "炸开", "合拢", "消散"
    };
    for (const char* b : kBlockers) {
        if (tok.zhText == b) return true;
    }
    if (countUtf8Codepoints(tok.zhText) >= 2) {
        if (endsWithUtf8(tok.zhText, "着") ||
            endsWithUtf8(tok.zhText, "了") ||
            endsWithUtf8(tok.zhText, "过") ||
            endsWithUtf8(tok.zhText, "向") ||
            endsWithUtf8(tok.zhText, "到")) {
            return true;
        }
    }
    return false;
}

bool isDescriptiveAdjective(const ConvertToken& tok) {
    static const char* kAdjs[] = {
        "古老", "强大", "真正", "恐怖", "美丽", "巨大", "神秘", "重要",
        "危险", "简单", "困难", "冰冷", "炽热", "锋利", "温和", "淡淡",
        "剧烈", "狂暴", "熟悉", "陌生", "奇怪", "诡异", "惊人", "可怕",
        "庞大", "浩瀚", "无尽", "漆黑", "雪白", "血红", "璀璨", "耀眼",
        "苍白", "阴冷", "沉重", "轻柔", "特殊", "独特", "绝世", "普通",
        "平凡", "完整", "残破", "破碎", "崭新", "破旧", "遥远", "宽阔",
        "狭窄", "深邃", "浓郁", "精纯", "稀薄", "尖锐", "柔和", "疯狂",
        "冷静", "平静", "虚弱", "强横", "凶猛", "霸道", "凌厉", "年轻",
        "年老", "高大", "瘦小", "清澈", "浑浊", "微弱", "强烈", "剧痛",
        "温暖", "寒冷", "黑暗", "明亮", "修长", "娇小", "英俊", "绝美",
        "冰凉", "滚烫", "无穷", "无限", "微小", "锋锐", "沉稳", "阴沉",
        "灿烂", "华丽", "朴素", "惊恐", "绝望", "刺眼", "惨白", "蔚蓝",
        "翠绿", "金黄", "暗红", "深蓝", "乌黑", "浅蓝", "雪亮", "幽暗",
        "绝世", "无上", "至高", "顶级", "巅峰", "寻常", "纯粹", "纯正",
        "残缺", "奇异", "骇人", "弱小", "炙热", "光明", "渺小", "年迈",
        "轻盈", "关键", "安全", "复杂", "容易", "古代", "现代", "上古",
        "远古", "太古", "荒古",
        "半透明", "透明", "十足", "细微", "浑厚", "凌厉", "隐约", "凝实",
        "无形", "沉稳", "锐利", "刺骨", "炽烈", "惊骇", "淡然", "平淡",
        "冰寒", "阴森", "凄厉", "狂乱"
    };
    for (const char* a : kAdjs) {
        if (tok.zhText == a) return true;
    }
    return false;
}

bool isLocativeOrDescriptor(const ConvertToken& tok) {
    if (isDescriptiveAdjective(tok)) return true;
    static const char* kLocs[] = {
        "远方", "远处", "近处", "眼前", "面前", "四周", "周围", "身后",
        "身前", "头顶", "脚下", "上方", "下方", "前方", "后方", "深处",
        "内部", "外部", "表面", "底部", "顶部", "中央", "中心", "边缘",
        "尽头", "左侧", "右侧", "背后", "胸前", "耳边", "天边"
    };
    for (const char* l : kLocs) {
        if (tok.zhText == l) return true;
    }
    return false;
}

bool isDeHeadBlocker(const ConvertToken& tok) {
    if (tok.isPunct || tok.isWhitespace || !tok.isCjk) return true;
    static const char* kHeadBlockers[] = {
        "很", "非常", "太", "真", "最", "都", "也", "就",
        "才", "已经", "正在", "立刻", "不", "没有", "可以", "能够",
        "应该", "必须", "了", "着", "过", "来", "去", "的",
        "是", "在", "有", "比", "更", "还", "特别",
        "刚", "刚刚", "才刚刚", "才刚刚开始", "却", "将", "正", "并",
        "仍", "依然", "依旧", "马上", "突然", "忽然", "终于", "仿佛",
        "似乎", "好像", "已经开始", "正要", "刚要", "就要", "将要"
    };
    for (const char* b : kHeadBlockers) {
        if (tok.zhText == b) return true;
    }
    static const char* kBlockerPrefixes[] = {
        "才", "刚", "已", "正", "很", "太", "最", "更", "不", "没",
        "就", "便", "却", "将", "把", "被", "在", "是", "有"
    };
    for (const char* p : kBlockerPrefixes) {
        if (startsWithUtf8(tok.zhText, p)) return true;
    }
    return false;
}

bool isSuperlativeTemporalSkip(const std::string& zh) {
    return zh == "近" || zh == "初" || zh == "后" || zh == "终" ||
           zh == "先" || zh == "早" || zh == "晚" || zh == "终究";
}

bool isDemoNounBlocker(const ConvertToken& tok) {
    if (isDeHeadBlocker(tok) || isDeVerbBlocker(tok)) return true;
    static const char* kSkip[] = { "都", "也", "却", "还", "又", "只", "竟", "竟然", "居然", "甚至" };
    for (const char* s : kSkip) {
        if (tok.zhText == s) return true;
    }
    return false;
}

std::string stripLeadingNhungThu(const std::string& vi) {
    const std::string p = "những thứ ";
    if (vi.rfind(p, 0) == 0) return vi.substr(p.size());
    return vi;
}

bool isIfTrigger(const std::string& zh) {
    return zh == "\xE5\xA6\x82\xE6\x9E\x9C" || // 如果
           zh == "\xE8\x8B\xA5\xE6\x98\xAF" || // 若是
           zh == "\xE5\x81\x87\xE5\xA6\x82" || // 假如
           zh == "\xE5\x80\x98\xE8\x8B\xA5" || // 倘若
           zh == "\xE8\x8B\xA5";               // 若
}

bool isDeHua(const std::vector<ConvertToken>& tokens, size_t idx, size_t& spanLen) {
    if (tokens[idx].zhText == "\xE7\x9A\x84\xE8\xAF\x9D") { // 的话
        spanLen = 1;
        return true;
    }
    if (idx + 1 < tokens.size() &&
        tokens[idx].zhText == "\xE7\x9A\x84" &&
        tokens[idx + 1].zhText == "\xE8\xAF\x9D") {
        spanLen = 2;
        return true;
    }
    return false;
}

bool isWhenSuffix(const std::vector<ConvertToken>& tokens, size_t idx, size_t& spanLen) {
    const std::string& z = tokens[idx].zhText;
    if (z == "\xE7\x9A\x84\xE6\x97\xB6\xE5\x80\x99" || // 的时候
        z == "\xE4\xB9\x8B\xE6\x97\xB6") {             // 之时
        spanLen = 1;
        return true;
    }
    if (idx + 1 < tokens.size() &&
        tokens[idx].zhText == "\xE7\x9A\x84" &&
        tokens[idx + 1].zhText == "\xE6\x97\xB6\xE5\x80\x99") { // 的 + 时候
        spanLen = 2;
        return true;
    }
    return false;
}

int cjkDigitValue(uint32_t cp) {
    switch (cp) {
        case 0x96F6: case 0x3007: return 0;
        case 0x4E00: return 1;
        case 0x4E8C: case 0x4E24: return 2;
        case 0x4E09: return 3;
        case 0x56DB: return 4;
        case 0x4E94: return 5;
        case 0x516D: return 6;
        case 0x4E03: return 7;
        case 0x516B: return 8;
        case 0x4E5D: return 9;
        default: return -1;
    }
}

bool parseSimpleCjkNumber(const std::string& s, int64_t& outVal) {
    // Handles simple Arabic digits or Chinese numerals up to 亿
    bool allAscii = !s.empty();
    for (unsigned char c : s) {
        if (c < '0' || c > '9') { allAscii = false; break; }
    }
    if (allAscii) {
        outVal = std::stoll(s);
        return true;
    }

    CodepointIndex idx = indexUtf8(s);
    if (idx.codepoints.empty()) return false;
    int64_t total = 0;
    int64_t section = 0;
    int64_t number = 0;
    for (uint32_t cp : idx.codepoints) {
        int d = cjkDigitValue(cp);
        if (d >= 0) {
            number = d;
        } else if (cp == 0x5341) { // 十
            section += (number == 0 ? 1 : number) * 10;
            number = 0;
        } else if (cp == 0x767E) { // 百
            section += (number == 0 ? 1 : number) * 100;
            number = 0;
        } else if (cp == 0x5343) { // 千
            section += (number == 0 ? 1 : number) * 1000;
            number = 0;
        } else if (cp == 0x4E07) { // 万
            total += (section + number) * 10000;
            section = 0;
            number = 0;
        } else {
            return false;
        }
    }
    outVal = total + section + number;
    return outVal >= 0;
}

std::string stripLeadingMau(const std::string& vi) {
    if (vi.rfind("màu ", 0) == 0) return vi.substr(5);
    return vi;
}

void rewriteClause(std::vector<ConvertToken>& tokens, size_t start, size_t end) {
    if (start >= end) return;

    // 1. 如果 / 若是 / 假如 ... 的话 -> nếu ...
    if (isIfTrigger(tokens[start].zhText)) {
        for (size_t i = start + 1; i < end; ++i) {
            size_t dhLen = 0;
            if (isDeHua(tokens, i, dhLen) && i + dhLen <= end) {
                tokens[start].viText = "nếu";
                for (size_t k = 0; k < dhLen; ++k) {
                    tokens[i + k].suppressed = true;
                }
                break;
            }
        }
    }

    // 2. [X (1..12 tokens)] + 的时候 / 之时 -> khi [X]
    //    Also handles compound VP tokens ending in 的时候/之时 (e.g. 回来的时候="khi trở về")
    {
        for (size_t i = start + 1; i < end; ++i) {
            size_t wLen = 0;
            if (isWhenSuffix(tokens, i, wLen) && i + wLen <= end && (i - start) <= 12) {
                // Move suffix token to the front of clause with text "khi"
                ConvertToken khiTok = tokens[i];
                khiTok.zhEndByte = tokens[i + wLen - 1].zhEndByte;
                if (wLen == 2) {
                    khiTok.zhText = tokens[i].zhText + tokens[i + 1].zhText;
                }
                khiTok.viText = "khi";
                khiTok.suppressed = false;
                khiTok.prefixConnector.clear();
                khiTok.suffixConnector.clear();

                // Erase the suffix range [i, i + wLen)
                tokens.erase(tokens.begin() + static_cast<ptrdiff_t>(i),
                             tokens.begin() + static_cast<ptrdiff_t>(i + wLen));
                // Insert "khi" at start
                tokens.insert(tokens.begin() + static_cast<ptrdiff_t>(start), std::move(khiTok));
                // Adjust end because we erased wLen and inserted 1
                end = end - wLen + 1;
                break;
            }
            if ((i - start) <= 10 &&
                (endsWithUtf8(tokens[i].zhText, "\xE7\x9A\x84\xE6\x97\xB6\xE5\x80\x99") ||
                 endsWithUtf8(tokens[i].zhText, "\xE4\xB9\x8B\xE6\x97\xB6"))) {
                std::string stripped;
                if (startsWithUtf8(tokens[i].viText, "khi ")) {
                    stripped = tokens[i].viText.substr(4);
                } else if (startsWithUtf8(tokens[i].viText, "l\xC3\xBA""c ")) { // "lúc "
                    stripped = tokens[i].viText.substr(5);
                }
                if (!stripped.empty()) {
                    ConvertToken khiTok = tokens[i];
                    khiTok.viText = "khi";
                    khiTok.suppressed = false;
                    khiTok.prefixConnector.clear();
                    khiTok.suffixConnector.clear();
                    tokens[i].viText = std::move(stripped);
                    tokens.insert(tokens.begin() + static_cast<ptrdiff_t>(start), std::move(khiTok));
                    end += 1;
                    break;
                }
            }
        }
    }

    // 3. [Subj] 比 [A (1..5)] (更|更加|还要|还)? [Adj (1..3)] -> [Subj] [Adj] hơn [A]
    {
        size_t biPos = end;
        for (size_t i = start; i < end; ++i) {
            if (tokens[i].zhText == "\xE6\xAF\x94" && tokens[i].isCjk) { // 比
                biPos = i;
                break;
            }
        }
        if (biPos < end) {
            size_t cmpPos = end;
            for (size_t i = biPos + 1; i < end && (i - biPos) <= 6; ++i) {
                const std::string& z = tokens[i].zhText;
                if (z == "更加" || z == "更" || z == "还要" || z == "还") {
                    cmpPos = i;
                    break;
                }
            }
            if (cmpPos < end && cmpPos > biPos + 1 && cmpPos + 1 < end) {
                size_t adjStart = cmpPos + 1;
                size_t adjEnd = std::min(end, adjStart + static_cast<size_t>(3));
                if (adjStart < adjEnd) {
                    // Build reordered segment: [Adj] + "hơn" + [A]
                    std::vector<ConvertToken> reordered;
                    reordered.reserve(end - biPos);

                    for (size_t k = adjStart; k < adjEnd; ++k) {
                        reordered.push_back(tokens[k]);
                    }

                    ConvertToken honTok = tokens[cmpPos];
                    honTok.viText = "hơn";
                    honTok.suppressed = false;
                    reordered.push_back(std::move(honTok));

                    for (size_t k = biPos + 1; k < cmpPos; ++k) {
                        reordered.push_back(tokens[k]);
                    }

                    // Keep anything after adjEnd
                    for (size_t k = adjEnd; k < end; ++k) {
                        reordered.push_back(tokens[k]);
                    }

                    // Replace [biPos, end)
                    tokens.erase(tokens.begin() + static_cast<ptrdiff_t>(biPos),
                                 tokens.begin() + static_cast<ptrdiff_t>(end));
                    tokens.insert(tokens.begin() + static_cast<ptrdiff_t>(biPos),
                                  std::make_move_iterator(reordered.begin()),
                                  std::make_move_iterator(reordered.end()));
                    end = biPos + reordered.size();
                }
            }
        }
    }

    // 4. Controlled 的 inversion inside the clause
    for (size_t i = start + 1; i + 1 < end; ++i) {
        if (tokens[i].suppressed || tokens[i].zhText != "\xE7\x9A\x84") continue; // 的

        // Determine compact modifier boundary [modStart, i)
        size_t modStart = i;
        while (modStart > start && (i - modStart) < 4) {
            if (tokens[modStart - 1].suppressed || isDeVerbBlocker(tokens[modStart - 1])) {
                break;
            }
            modStart--;
        }
        if (modStart == i) continue;

        // Fallback snap: if an unseen verb sat before the modifier, keep just the immediate modifier token
        if (i - modStart > 1) {
            const ConvertToken& immediate = tokens[i - 1];
            if (!immediate.suppressed && immediate.isCjk &&
                (isColorModifier(immediate) ||
                 isLocativeOrDescriptor(immediate) ||
                 immediate.layer == LAYER_STORY_NAME ||
                 immediate.layer == LAYER_GLOBAL_NAME ||
                 countUtf8Codepoints(immediate.zhText) >= 2)) {
                modStart = i - 1;
            }
        }

        // Determine compact head noun boundary (i, headEnd)
        size_t headStart = i + 1;
        size_t headEnd = headStart;
        if (headStart < end && !tokens[headStart].suppressed && !isDeHeadBlocker(tokens[headStart])) {
            headEnd = headStart + 1;
            // Only extend to a 2nd token when the first head token is a single CJK char
            if (countUtf8Codepoints(tokens[headStart].zhText) == 1 && headEnd < end) {
                const ConvertToken& nextTok = tokens[headEnd];
                if (!nextTok.suppressed && !isDeHeadBlocker(nextTok) &&
                    countUtf8Codepoints(nextTok.zhText) <= 2) {
                    headEnd++;
                }
            }
        }
        if (headEnd == headStart) continue;

        size_t modLen = i - modStart;
        bool singleColorMod = (modLen == 1 && isColorModifier(tokens[modStart]));
        bool singleDescOrLoc = (modLen == 1 && isLocativeOrDescriptor(tokens[modStart]));
        bool possessorMod = (modLen == 1 &&
                             ((tokens[modStart].posFlags & POS_PRONOUN) ||
                              tokens[modStart].layer == LAYER_STORY_NAME ||
                              tokens[modStart].layer == LAYER_GLOBAL_NAME));
        bool modHasTightPrefix = false;
        if (modStart > start) {
            const std::string& prevZ = tokens[modStart - 1].zhText;
            modHasTightPrefix = (prevZ == "被" || prevZ == "半" || prevZ == "把" || prevZ == "将" ||
                                 prevZ == "很" || prevZ == "太" || prevZ == "最" || prevZ == "更" ||
                                 prevZ == "非常" || prevZ == "十分" || prevZ == "极为" || prevZ == "极其" ||
                                 prevZ == "有点" || prevZ == "有些" || prevZ == "颇为");
        }
        bool nounOfNoun = (modLen == 1 && tokens[modStart].isCjk &&
                           !modHasTightPrefix &&
                           !isDeVerbBlocker(tokens[modStart]) &&
                           !isDescriptiveAdjective(tokens[headStart]) &&
                           countUtf8Codepoints(tokens[modStart].zhText) >= 2 &&
                           countUtf8Codepoints(tokens[headStart].zhText) >= 2);

        if (!singleColorMod && !singleDescOrLoc && !possessorMod && !nounOfNoun) {
            continue;
        }

        std::vector<ConvertToken> swapped;
        swapped.reserve(headEnd - modStart);

        for (size_t k = headStart; k < headEnd; ++k) {
            swapped.push_back(tokens[k]);
        }

        if (singleColorMod) {
            ConvertToken modTok = tokens[modStart];
            std::string colorWord = stripLeadingMau(modTok.viText);
            modTok.viText = "màu " + colorWord;
            swapped.push_back(std::move(modTok));
        } else if (singleDescOrLoc) {
            // Descriptive adjectives & locatives invert cleanly without redundant "của":
            // 古老的山峰 -> ngọn núi cổ xưa, 远方的天空 -> bầu trời phương xa
            swapped.push_back(tokens[modStart]);
        } else {
            ConvertToken deTok = tokens[i];
            deTok.viText = "của";
            deTok.suppressed = false;
            swapped.push_back(std::move(deTok));
            for (size_t k = modStart; k < i; ++k) {
                swapped.push_back(tokens[k]);
            }
        }

        size_t oldLen = headEnd - modStart;
        size_t newLen = swapped.size();
        tokens.erase(tokens.begin() + static_cast<ptrdiff_t>(modStart),
                     tokens.begin() + static_cast<ptrdiff_t>(headEnd));
        tokens.insert(tokens.begin() + static_cast<ptrdiff_t>(modStart),
                      std::make_move_iterator(swapped.begin()),
                      std::make_move_iterator(swapped.end()));
        // Adjust clause end accurately when token count shrinks (e.g., color + 的 + head)
        end = end - oldLen + newLen;
        // Skip past newly swapped region
        i = modStart + newLen - 1;
    }

    // 5. Superlative 最 + [1-2 char CJK adj] -> [adj] nhất
    for (size_t i = start; i + 1 < end; ++i) {
        if (tokens[i].suppressed || tokens[i].zhText != "最") continue;
        ConvertToken& next = tokens[i + 1];
        if (next.suppressed || !next.isCjk || next.isPunct) continue;
        size_t cpLen = countUtf8Codepoints(next.zhText);
        if (cpLen < 1 || cpLen > 2 || isSuperlativeTemporalSkip(next.zhText) || isDeHeadBlocker(next)) {
            continue;
        }
        tokens[i].viText = "nhất";
        std::swap(tokens[i], tokens[i + 1]);
        ++i;
    }

    // 6. Demonstrative 这些/那些 + [1-2 char CJK noun] -> những [noun] này/đó
    for (size_t i = start; i + 1 < end; ++i) {
        if (tokens[i].suppressed) continue;
        bool isThese = (tokens[i].zhText == "这些");
        bool isThose = (tokens[i].zhText == "那些");
        if (!isThese && !isThose) continue;
        ConvertToken& noun = tokens[i + 1];
        if (noun.suppressed || !noun.isCjk || noun.isPunct || isDemoNounBlocker(noun)) continue;
        size_t cpLen = countUtf8Codepoints(noun.zhText);
        if (cpLen < 1 || cpLen > 2) continue;

        ConvertToken nhungTok = tokens[i];
        nhungTok.viText = "những";
        ConvertToken demTok = tokens[i];
        demTok.viText = isThese ? "này" : "đó";
        noun.viText = stripLeadingNhungThu(noun.viText);

        ConvertToken movedNoun = noun;
        tokens[i] = std::move(nhungTok);
        tokens[i + 1] = std::move(movedNoun);
        tokens.insert(tokens.begin() + static_cast<ptrdiff_t>(i + 2), std::move(demTok));
        end += 1;
        i += 2;
    }

    // 7. Demonstrative 此 + [1-2 char CJK noun] -> [noun] này (此人 -> người này, 此事 -> việc này)
    for (size_t i = start; i + 1 < end; ++i) {
        if (tokens[i].suppressed || tokens[i].zhText != "此") continue;
        ConvertToken& noun = tokens[i + 1];
        if (noun.suppressed || !noun.isCjk || noun.isPunct || isDemoNounBlocker(noun)) continue;
        size_t cpLen = countUtf8Codepoints(noun.zhText);
        if (cpLen < 1 || cpLen > 2) continue;
        // Skip temporal compounds like 此刻, 此时, 此后, 此前
        if (noun.zhText == "刻" || noun.zhText == "时" || noun.zhText == "后" ||
            noun.zhText == "前" || noun.zhText == "外" || noun.zhText == "处") {
            continue;
        }
        tokens[i].viText = "này";
        std::swap(tokens[i], tokens[i + 1]);
        ++i;
    }
}

} // namespace

void applyDisambiguation(std::vector<ConvertToken>& tokens) {
    // 1. Universal chapter/section normalization: 第[num]章/回/节/卷 (handles single or split tokens)
    for (size_t i = 0; i < tokens.size(); ++i) {
        if (!startsWithUtf8(tokens[i].zhText, "第")) continue;
        std::string combined;
        size_t j = i;
        std::string unitLabel;
        size_t unitLen = 0;
        while (j < tokens.size() && (j - i) < 8) {
            combined += tokens[j].zhText;
            if (endsWithUtf8(combined, "章")) { unitLabel = "Chương"; unitLen = std::strlen("章"); break; }
            if (endsWithUtf8(combined, "回")) { unitLabel = "Hồi"; unitLen = std::strlen("回"); break; }
            if (endsWithUtf8(combined, "节")) { unitLabel = "Tiết"; unitLen = std::strlen("节"); break; }
            if (endsWithUtf8(combined, "卷")) { unitLabel = "Quyển"; unitLen = std::strlen("卷"); break; }
            if (tokens[j].isPunct) break;
            ++j;
        }
        if (unitLabel.empty()) continue;
        size_t diLen = std::strlen("第");
        if (combined.size() <= diLen + unitLen) continue;
        std::string numStr = combined.substr(diLen, combined.size() - diLen - unitLen);
        int64_t numVal = 0;
        if (!parseSimpleCjkNumber(numStr, numVal)) continue;

        if (j == i) {
            tokens[i].viText = unitLabel + " " + std::to_string(numVal);
            tokens[i].zhText = combined;
        } else {
            tokens[i].viText = unitLabel;
            tokens[i + 1].viText = std::to_string(numVal);
            tokens[i + 1].zhEndByte = tokens[j].zhEndByte;
            tokens[i + 1].zhText = numStr;
            tokens[i + 1].suppressed = false;
            for (size_t k = i + 2; k <= j; ++k) {
                tokens[k].suppressed = true;
            }
            i = j;
        }
    }

    // 2. Context-aware multi-sense selection
    for (size_t i = 0; i < tokens.size(); ++i) {
        ConvertToken& tok = tokens[i];
        if (tok.suppressed || !tok.isCjk) continue;

        // 道: speech verb vs Dao/road
        // Note: LuatNhan splits clauses on '：', stripping the trailing colon from the clause;
        // a clause-final 道 after a 2+ char CJK verb/action (e.g. 挑衅道, 扬手道) is also speech.
        if (tok.zhText == "\xE9\x81\x93") {
            bool prevActor = false;
            bool clauseFinalAfterVerb = false;
            if (i > 0) {
                const ConvertToken& prev = tokens[i - 1];
                prevActor = (prev.posFlags & POS_PRONOUN) ||
                            (prev.posFlags & POS_VERB_SAY) ||
                            prev.layer == LAYER_STORY_NAME ||
                            prev.layer == LAYER_GLOBAL_NAME;
                if (i + 1 == tokens.size() && prev.isCjk && !prev.isPunct &&
                    countUtf8Codepoints(prev.zhText) >= 2 &&
                    !endsWithUtf8(prev.zhText, "之")) {
                    clauseFinalAfterVerb = true;
                }
            }
            if (isSpeechPunctNext(tokens, i) || prevActor || clauseFinalAfterVerb) {
                tok.viText = pickSenseContaining(tok, "nói", "nói");
            }
            continue;
        }

        // 米 after a Chinese/Arabic numeral (e.g. 五六米, 十米, 10米) -> "mét" (never "gạo")
        if (tok.zhText == "\xE7\xB1\xB3" && i > 0 && !tokens[i - 1].suppressed) {
            const std::string& prevZ = tokens[i - 1].zhText;
            if (!prevZ.empty()) {
                CodepointIndex pidx = indexUtf8(prevZ);
                if (!pidx.codepoints.empty()) {
                    uint32_t lastCp = pidx.codepoints.back();
                    if (isAsciiDigit(lastCp) || isCjkDigitOrUnit(lastCp) ||
                        lastCp == 0x534A || lastCp == 0x51E0 || lastCp == 0x6570) { // 半 几 数
                        tok.viText = "mét";
                        continue;
                    }
                }
            }
        }

        // 发: hair vs emit/send (and swap color + 发 -> tóc + color)
        if (tok.zhText == "\xE5\x8F\x91") {
            if (i > 0 && isPrevHairCue(tokens[i - 1])) {
                tok.viText = pickSenseContaining(tok, "tóc", "tóc");
                if (isColorModifier(tokens[i - 1])) {
                    std::swap(tokens[i - 1], tokens[i]);
                }
            }
            continue;
        }

        // 一头 before hair word/pair -> "một mái"
        if (tok.zhText == "\xE4\xB8\x80\xE5\xA4\xB4" && isHairWordOrPair(tokens, i + 1)) {
            tok.viText = pickSenseContaining(tok, "mái", "một mái");
            continue;
        }

        // 地 adverbial marker after modifier or reduplicated AA token (轻轻地/慢慢地/狠狠地...)
        if (tok.zhText == "\xE5\x9C\xB0" && i > 0 &&
            ((tokens[i - 1].posFlags & POS_ADV_MOD) || isReduplicatedAA(tokens[i - 1].zhText))) {
            if (i + 1 < tokens.size() && tokens[i + 1].isCjk && !tokens[i + 1].isPunct) {
                tok.suppressed = true;
            }
            continue;
        }

        // 得 complement marker between CJK verb and adj/adv
        if (tok.zhText == "\xE5\xBE\x97" && i > 0 && i + 1 < tokens.size() &&
            tokens[i - 1].isCjk && tokens[i + 1].isCjk) {
            tok.suppressed = true;
            continue;
        }

        // 了 at end of clause/sentence -> "rồi"; suppress noisy mid-clause "liễu"/"rồi"
        if (tok.zhText == "\xE4\xBA\x86" && i > 0 && tokens[i - 1].isCjk) {
            bool atEnd = (i + 1 >= tokens.size()) || tokens[i + 1].isPunct;
            if (atEnd) {
                tok.viText = "rồi";
            } else {
                tok.suppressed = true;
            }
            continue;
        }

        // 着 progressive marker after CJK verb -> suppress noisy "trứ"/"đang"
        if (tok.zhText == "\xE7\x9D\x80" && i > 0 && tokens[i - 1].isCjk) {
            tok.suppressed = true;
            continue;
        }

        // Replace archaic "đích" for standalone 的 with natural Vietnamese "của"
        if (tok.zhText == "\xE7\x9A\x84" &&
            (tok.viText == "đích" || tok.viText == "Đích")) {
            tok.viText = "của";
            continue;
        }

        // Context-aware 却: "nhưng" at clause start, "lại" mid-clause after subject/noun
        if (tok.zhText == "却") {
            bool atClauseStart = true;
            for (size_t p = i; p > 0; --p) {
                const ConvertToken& prev = tokens[p - 1];
                if (prev.suppressed || prev.isWhitespace) continue;
                if (prev.isPunct) {
                    atClauseStart = true;
                } else {
                    atClauseStart = false;
                }
                break;
            }
            tok.viText = atClauseStart ? "nhưng" : "lại";
            continue;
        }

        // List marker 等: avoid "chờ" after enumerated nouns (e.g. 仙、佛等道法 -> tiên, phật cùng các đạo pháp)
        if (tok.zhText == "等" && i > 0) {
            bool hasPrevCjk = false;
            for (size_t p = i; p > 0; --p) {
                const ConvertToken& prev = tokens[p - 1];
                if (prev.suppressed || prev.isWhitespace) continue;
                hasPrevCjk = prev.isCjk && !prev.isPunct;
                break;
            }
            if (hasPrevCjk) {
                bool seenListPunct = false;
                for (size_t p = i; p > 0 && (i - p) <= 6; --p) {
                    const std::string& pz = tokens[p - 1].zhText;
                    if (pz == "。" || pz == "！" || pz == "？" || pz == "." || pz == "!" || pz == "?") break;
                    if (pz == "、" || pz == "，" || pz == ",") { seenListPunct = true; break; }
                }
                bool nextIsClauseEnd = (i + 1 >= tokens.size()) || tokens[i + 1].isPunct;
                bool nextIsNoun = (i + 1 < tokens.size()) && tokens[i + 1].isCjk &&
                                  !tokens[i + 1].isPunct && !isDeHeadBlocker(tokens[i + 1]) &&
                                  countUtf8Codepoints(tokens[i + 1].zhText) >= 2;
                if (seenListPunct || (tok.viText == "chờ" && nextIsNoun)) {
                    if (nextIsClauseEnd) {
                        tok.viText = "vân vân";
                    } else if (nextIsNoun) {
                        tok.viText = "cùng các";
                    }
                }
            }
            continue;
        }
    }
}

void applySafeClauseRewrite(std::vector<ConvertToken>& tokens) {
    size_t i = 0;
    while (i < tokens.size()) {
        if (tokens[i].isPunct) {
            ++i;
            continue;
        }
        size_t start = i;
        while (i < tokens.size() && !tokens[i].isPunct) {
            ++i;
        }
        size_t end = i;
        size_t beforeSize = tokens.size();
        rewriteClause(tokens, start, end);
        // Re-align cursor if clause length changed
        ptrdiff_t delta = static_cast<ptrdiff_t>(tokens.size()) - static_cast<ptrdiff_t>(beforeSize);
        i = static_cast<size_t>(static_cast<ptrdiff_t>(end) + delta);
    }
}

} // namespace vp
