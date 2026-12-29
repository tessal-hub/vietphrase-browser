#pragma once

#include <cstdint>
#include <cstddef>
#include <string>
#include <vector>

namespace vp {

inline uint32_t nextCodepoint(const uint8_t* data, size_t len, size_t& pos) {
    if (pos >= len) return 0;
    uint8_t c0 = data[pos];
    if (c0 < 0x80) {
        pos += 1;
        return c0;
    } else if ((c0 & 0xE0) == 0xC0 && pos + 1 < len) {
        uint32_t cp = ((c0 & 0x1F) << 6) | (data[pos + 1] & 0x3F);
        pos += 2;
        return cp;
    } else if ((c0 & 0xF0) == 0xE0 && pos + 2 < len) {
        uint32_t cp = ((c0 & 0x0F) << 12) |
                      ((data[pos + 1] & 0x3F) << 6) |
                      (data[pos + 2] & 0x3F);
        pos += 3;
        return cp;
    } else if ((c0 & 0xF8) == 0xF0 && pos + 3 < len) {
        uint32_t cp = ((c0 & 0x07) << 18) |
                      ((data[pos + 1] & 0x3F) << 12) |
                      ((data[pos + 2] & 0x3F) << 6) |
                      (data[pos + 3] & 0x3F);
        pos += 4;
        return cp;
    }
    // Invalid byte fallback: advance 1 byte
    pos += 1;
    return 0xFFFD;
}

inline void appendUtf8(uint32_t cp, std::string& out) {
    if (cp <= 0x7F) {
        out.push_back(static_cast<char>(cp));
    } else if (cp <= 0x7FF) {
        out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp <= 0xFFFF) {
        out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
        out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
        out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
}

struct CodepointIndex {
    std::vector<size_t> byteOffsets;   // size = count + 1
    std::vector<uint32_t> codepoints;  // size = count
    std::vector<size_t> utf16Offsets;  // size = count + 1
};

inline CodepointIndex indexUtf8(const std::string& s) {
    CodepointIndex idx;
    const auto* data = reinterpret_cast<const uint8_t*>(s.data());
    size_t len = s.size();
    idx.byteOffsets.reserve(len / 2 + 2);
    idx.codepoints.reserve(len / 2 + 1);
    idx.utf16Offsets.reserve(len / 2 + 2);

    size_t pos = 0;
    size_t u16 = 0;
    while (pos < len) {
        idx.byteOffsets.push_back(pos);
        idx.utf16Offsets.push_back(u16);
        uint32_t cp = nextCodepoint(data, len, pos);
        idx.codepoints.push_back(cp);
        u16 += (cp > 0xFFFF) ? 2 : 1;
    }
    idx.byteOffsets.push_back(len);
    idx.utf16Offsets.push_back(u16);
    return idx;
}

inline size_t utf8LengthInUtf16(const std::string& s, size_t startByte, size_t endByte) {
    const auto* data = reinterpret_cast<const uint8_t*>(s.data());
    size_t pos = startByte;
    size_t u16 = 0;
    while (pos < endByte && pos < s.size()) {
        uint32_t cp = nextCodepoint(data, endByte, pos);
        u16 += (cp > 0xFFFF) ? 2 : 1;
    }
    return u16;
}

inline size_t countUtf8Codepoints(const std::string& s) {
    const auto* data = reinterpret_cast<const uint8_t*>(s.data());
    size_t len = s.size();
    size_t pos = 0;
    size_t count = 0;
    while (pos < len) {
        nextCodepoint(data, len, pos);
        count++;
    }
    return count;
}

inline bool isCjk(uint32_t cp) {
    return (cp >= 0x4E00 && cp <= 0x9FFF) ||
           (cp >= 0x3400 && cp <= 0x4DBF) ||
           (cp >= 0xF900 && cp <= 0xFAFF) ||
           (cp >= 0x20000 && cp <= 0x2A6DF);
}

inline bool isCjkPunct(uint32_t cp) {
    return (cp >= 0x3000 && cp <= 0x303F) ||
           (cp >= 0xFF00 && cp <= 0xFFEF) ||
           cp == 0x201C || cp == 0x201D || // “ ”
           cp == 0x2018 || cp == 0x2019 || // ‘ ’
           cp == 0x2026 || cp == 0x2014 || // … —
           cp == 0x00B7;                   // ·
}

inline bool isClauseBoundary(uint32_t cp) {
    switch (cp) {
        case 0x3002: // 。
        case 0xFF0C: // ，
        case 0xFF01: // ！
        case 0xFF1F: // ？
        case 0xFF1B: // ；
        case 0xFF1A: // ：
        case 0x3001: // 、
        case 0x201C: // “
        case 0x201D: // ”
        case 0x2018: // ‘
        case 0x2019: // ’
        case 0x300C: // 「
        case 0x300D: // 」
        case 0x300E: // 『
        case 0x300F: // 』
        case 0x300A: // 《
        case 0x300B: // 》
        case 0xFF08: // （
        case 0xFF09: // ）
        case 0x2026: // …
        case 0x2014: // —
        case '\n':
        case '\r':
        case ',':
        case '.':
        case '!':
        case '?':
        case ';':
        case ':':
        case '"':
        case '(':
        case ')':
            return true;
        default:
            return false;
    }
}

inline bool isOpenQuote(uint32_t cp) {
    return cp == 0x201C || cp == 0x300C || cp == 0x300E || cp == '"';
}

inline bool isCloseQuote(uint32_t cp) {
    return cp == 0x201D || cp == 0x300D || cp == 0x300F;
}

inline bool isWhitespace(uint32_t cp) {
    return cp == ' ' || cp == '\t' || cp == '\r' || cp == '\n' ||
           cp == 0x3000 || cp == 0x00A0;
}

inline bool isAsciiDigit(uint32_t cp) {
    return cp >= '0' && cp <= '9';
}

inline bool isAsciiLetter(uint32_t cp) {
    return (cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z');
}

inline bool isCjkDigitOrUnit(uint32_t cp) {
    switch (cp) {
        case 0x96F6: case 0x3007: // 零 〇
        case 0x4E00: case 0x4E8C: case 0x4E09: case 0x56DB: case 0x4E94: // 一二三四五
        case 0x516D: case 0x4E03: case 0x516B: case 0x4E5D: case 0x5341: // 六七八九十
        case 0x767E: case 0x5343: case 0x4E07: case 0x4EBF: case 0x4E24: // 百千万亿两
            return true;
        default:
            return false;
    }
}

inline std::string toLowerAscii(const std::string& s) {
    std::string out = s;
    for (char& c : out) {
        if (c >= 'A' && c <= 'Z') c = static_cast<char>(c + ('a' - 'A'));
    }
    return out;
}

// Capitalize the first UTF-8 letter (supports Vietnamese diacritics in common Latin Extended ranges).
inline std::string capitalizeFirstLetter(const std::string& s) {
    if (s.empty()) return s;
    const auto* data = reinterpret_cast<const uint8_t*>(s.data());
    size_t pos = 0;
    uint32_t cp = nextCodepoint(data, s.size(), pos);
    uint32_t upper = cp;

    if (cp >= 'a' && cp <= 'z') {
        upper = cp - ('a' - 'A');
    } else if (cp >= 0x00E0 && cp <= 0x00F6) {
        upper = cp - 0x20; // à..ö -> À..Ö
    } else if (cp >= 0x00F8 && cp <= 0x00FE) {
        upper = cp - 0x20;
    } else if (cp == 0x0111) {
        upper = 0x0110; // đ -> Đ
    } else if (cp == 0x0103) {
        upper = 0x0102; // ă -> Ă
    } else if (cp == 0x0129) {
        upper = 0x0128; // ĩ -> Ĩ
    } else if (cp == 0x0169) {
        upper = 0x0168; // ũ -> Ũ
    } else if (cp == 0x01A1) {
        upper = 0x01A0; // ơ -> Ơ
    } else if (cp == 0x01B0) {
        upper = 0x01AF; // ư -> Ư
    } else if (cp >= 0x1EA1 && cp <= 0x1EF9 && (cp % 2 == 1)) {
        // Vietnamese Latin Extended Additional: odd codepoints are lowercase!
        upper = cp - 1;
    }

    if (upper == cp) return s;
    std::string out;
    out.reserve(s.size() + 2);
    appendUtf8(upper, out);
    out.append(s, pos, std::string::npos);
    return out;
}

inline std::string trimUtf8(const std::string& s) {
    size_t start = 0;
    size_t end = s.size();
    while (start < end && (s[start] == ' ' || s[start] == '\t' || s[start] == '\r' || s[start] == '\n')) {
        start++;
    }
    while (end > start && (s[end - 1] == ' ' || s[end - 1] == '\t' || s[end - 1] == '\r' || s[end - 1] == '\n')) {
        end--;
    }
    return s.substr(start, end - start);
}

inline std::string jsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
            case '"':  out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

} // namespace vp
