#include "t2s_converter.h"
#include "utf8_utils.h"

#include <fstream>
#include <vector>

namespace vp {

void T2SConverter::clear() {
    map_.clear();
}

int T2SConverter::loadFromFile(const std::string& path) {
    map_.clear();
    std::ifstream ifs(path, std::ios::binary | std::ios::ate);
    if (!ifs.is_open()) return 0;
    std::streamsize sz = ifs.tellg();
    if (sz <= 0) return 0;
    ifs.seekg(0, std::ios::beg);

    std::string content(static_cast<size_t>(sz), '\0');
    if (!ifs.read(&content[0], sz)) return 0;

    map_.reserve(5000);
    size_t pos = 0;
    if (content.size() >= 3 &&
        static_cast<uint8_t>(content[0]) == 0xEF &&
        static_cast<uint8_t>(content[1]) == 0xBB &&
        static_cast<uint8_t>(content[2]) == 0xBF) {
        pos = 3;
    }

    while (pos < content.size()) {
        size_t eol = content.find('\n', pos);
        size_t lineEnd = (eol == std::string::npos) ? content.size() : eol;
        std::string line = content.substr(pos, lineEnd - pos);
        pos = (eol == std::string::npos) ? content.size() : eol + 1;

        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '#') continue;

        size_t sep = line.find('\t');
        if (sep == std::string::npos) sep = line.find('=');
        if (sep == std::string::npos || sep == 0) continue;

        const auto* kPtr = reinterpret_cast<const uint8_t*>(line.data());
        size_t kPos = 0;
        uint32_t tradCp = nextCodepoint(kPtr, sep, kPos);
        if (kPos != sep) continue; // only strict 1-codepoint keys

        size_t vStart = sep + 1;
        size_t vSpace = line.find(' ', vStart);
        size_t vEnd = (vSpace == std::string::npos) ? line.size() : vSpace;
        if (vEnd <= vStart) continue;

        const auto* vPtr = reinterpret_cast<const uint8_t*>(line.data() + vStart);
        size_t vPos = 0;
        uint32_t simpCp = nextCodepoint(vPtr, vEnd - vStart, vPos);
        if (vPos != (vEnd - vStart)) continue; // only strict 1-codepoint values

        // Keep only mappings that preserve UTF-16 code unit width (BMP<->BMP or SMP<->SMP)
        bool sameU16Width = (tradCp > 0xFFFF) == (simpCp > 0xFFFF);
        if (sameU16Width && tradCp != simpCp && map_.find(tradCp) == map_.end()) {
            map_.emplace(tradCp, simpCp);
        }
    }

    return static_cast<int>(map_.size());
}

std::string T2SConverter::convert(const std::string& inputUtf8) const {
    if (map_.empty() || inputUtf8.empty()) return inputUtf8;

    const auto* data = reinterpret_cast<const uint8_t*>(inputUtf8.data());
    const size_t len = inputUtf8.size();
    bool changed = false;

    // Fast scan to avoid allocating a copy for pure Simplified / ASCII text
    size_t pos = 0;
    while (pos < len) {
        size_t cur = pos;
        uint32_t cp = nextCodepoint(data, len, pos);
        if (cp >= 0x3400 && map_.find(cp) != map_.end()) {
            changed = true;
            std::string out;
            out.reserve(len);
            out.append(inputUtf8, 0, cur);
            appendUtf8(map_.at(cp), out);

            while (pos < len) {
                uint32_t nextCp = nextCodepoint(data, len, pos);
                if (nextCp >= 0x3400) {
                    auto it = map_.find(nextCp);
                    appendUtf8(it != map_.end() ? it->second : nextCp, out);
                } else {
                    appendUtf8(nextCp, out);
                }
            }
            return out;
        }
    }
    (void)changed;
    return inputUtf8;
}

} // namespace vp
