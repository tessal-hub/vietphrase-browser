#include "vpd_format.h"
#include "utf8_utils.h"

#include <fcntl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstring>
#include <fstream>
#include <unordered_map>
#include <unordered_set>
#ifdef __ANDROID__
#include <android/log.h>
#else
#include <cstdio>
#endif

namespace vp {

namespace {

uint8_t inferPosFlags(const std::string& key) {
    uint8_t flags = POS_NONE;
    if (key == "\xE9\x81\x93" || key == "\xE8\xAF\xB4" || key == "\xE9\x97\xAE" ||
        key == "\xE5\x96\x9D" || key == "\xE5\x8F\xAB" || key == "\xE7\xAC\x91" ||
        key == "\xE5\x8F\xB9") { // 道 说 问 喝 叫 笑 叹
        flags |= POS_VERB_SAY;
    }
    if (key == "\xE5\x8F\x91") { // 发
        flags |= POS_HAIR_CTX;
    }
    if (key == "\xE6\x88\x91" || key == "\xE4\xBD\xA0" || key == "\xE4\xBB\x96" ||
        key == "\xE5\xA5\xB9" || key == "\xE5\xAE\x83" ||
        key == "\xE6\x88\x91\xE4\xBB\xAC" || key == "\xE4\xBD\xA0\xE4\xBB\xAC" ||
        key == "\xE4\xBB\x96\xE4\xBB\xAC" || key == "\xE5\xA5\xB9\xE4\xBB\xAC") { // 我 你 他 她 它 我们 你们 他们 她们
        flags |= POS_PRONOUN;
    }
    if (key == "\xE5\x9C\xB0" || key == "\xE6\x85\xA2\xE6\x85\xA2" || key == "\xE8\xBD\xBB\xE8\xBD\xBB") { // 地 慢慢 轻轻
        flags |= POS_ADV_MOD;
    }
    if (key == "\xE7\x99\xBD" || key == "\xE9\xBB\x91" || key == "\xE7\xBA\xA2" ||
        key == "\xE8\x93\x9D" || key == "\xE7\xBB\xBF" || key == "\xE9\x87\x91" ||
        key == "\xE9\x93\xB6" || key == "\xE9\x9D\x92" ||
        key == "\xE7\x99\xBD\xE8\x89\xB2" || key == "\xE9\xBB\x91\xE8\x89\xB2" ||
        key == "\xE7\xBA\xA2\xE8\x89\xB2" || key == "\xE8\x93\x9D\xE8\x89\xB2" ||
        key == "\xE7\xBB\xBF\xE8\x89\xB2" || key == "\xE9\x87\x91\xE8\x89\xB2" ||
        key == "\xE9\x93\xB6\xE8\x89\xB2" || key == "\xE9\x9D\x92\xE8\x89\xB2") {
        flags |= POS_COLOR_ADJ;
    }
    if (key == "\xE7\x9A\x84") { // 的
        flags |= POS_DE_PART;
    }
    if (key == "\xE4\xBA\x86" || key == "\xE7\x9D\x80" || key == "\xE8\xBF\x87") { // 了 着 过
        flags |= POS_ASPECT;
    }
    return flags;
}

bool readFileAsUtf8(const std::string& path, std::string& out) {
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

    // Check UTF-16LE BOM (FF FE)
    if (raw.size() >= 2 && raw[0] == 0xFF && raw[1] == 0xFE) {
        out.reserve(raw.size());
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

    // Check UTF-8 BOM (EF BB BF)
    size_t start = 0;
    if (raw.size() >= 3 && raw[0] == 0xEF && raw[1] == 0xBB && raw[2] == 0xBF) {
        start = 3;
    }
    out.assign(reinterpret_cast<const char*>(raw.data() + start), raw.size() - start);
    return true;
}

std::vector<std::string> splitSenses(const std::string& rawVal, size_t maxSenses) {
    std::vector<std::string> senses;
    size_t pos = 0;
    const std::string kBrokenBar = "\xC2\xA6"; // U+00A6 '¦' used in some QT forks
    while (pos <= rawVal.size() && senses.size() < maxSenses) {
        size_t slash = rawVal.find('/', pos);
        size_t pipe = rawVal.find('|', pos);
        size_t bar = rawVal.find(kBrokenBar, pos);
        size_t sep = std::string::npos;
        size_t sepLen = 1;
        if (slash != std::string::npos) {
            sep = slash;
            sepLen = 1;
        }
        if (pipe != std::string::npos && (sep == std::string::npos || pipe < sep)) {
            sep = pipe;
            sepLen = 1;
        }
        if (bar != std::string::npos && (sep == std::string::npos || bar < sep)) {
            sep = bar;
            sepLen = kBrokenBar.size();
        }
        std::string part = (sep == std::string::npos)
            ? rawVal.substr(pos)
            : rawVal.substr(pos, sep - pos);
        part = trimUtf8(part);
        if (!part.empty()) {
            if (std::find(senses.begin(), senses.end(), part) == senses.end()) {
                senses.push_back(std::move(part));
            }
        }
        if (sep == std::string::npos) break;
        pos = sep + sepLen;
    }
    if (senses.empty()) {
        std::string t = trimUtf8(rawVal);
        if (!t.empty()) senses.push_back(std::move(t));
    }
    return senses;
}

} // namespace

MmapVpdDictionary::~MmapVpdDictionary() {
    unload();
}

void MmapVpdDictionary::unload() {
    if (mappedData_ && mappedSize_ > 0) {
        munmap(mappedData_, mappedSize_);
    }
    if (fd_ >= 0) {
        close(fd_);
    }
    fd_ = -1;
    mappedData_ = nullptr;
    mappedSize_ = 0;
    header_ = {};
    datNodes_ = nullptr;
    poolData_ = nullptr;
}

bool MmapVpdDictionary::load(const std::string& vpdPath) {
    unload();

    int fd = open(vpdPath.c_str(), O_RDONLY);
    if (fd < 0) return false;

    struct stat st{};
    if (fstat(fd, &st) != 0 || st.st_size < static_cast<off_t>(sizeof(VpdHeader))) {
        close(fd);
        return false;
    }

    size_t fileSize = static_cast<size_t>(st.st_size);
    void* addr = mmap(nullptr, fileSize, PROT_READ, MAP_PRIVATE, fd, 0);
    if (addr == MAP_FAILED) {
        close(fd);
        return false;
    }

    VpdHeader hdr{};
    std::memcpy(&hdr, addr, sizeof(VpdHeader));

    if (std::memcmp(hdr.magic, "VPD3", 4) != 0 || hdr.version != 3) {
        munmap(addr, fileSize);
        close(fd);
        return false;
    }

    size_t datBytes = static_cast<size_t>(hdr.datUnitCount) * sizeof(DatNode);
    size_t expectedSize = sizeof(VpdHeader) + datBytes + hdr.poolByteSize;
    if (fileSize < expectedSize) {
        munmap(addr, fileSize);
        close(fd);
        return false;
    }

    fd_ = fd;
    mappedData_ = addr;
    mappedSize_ = fileSize;
    header_ = hdr;
    const auto* base = static_cast<const uint8_t*>(addr);
    datNodes_ = reinterpret_cast<const DatNode*>(base + sizeof(VpdHeader));
    poolData_ = base + sizeof(VpdHeader) + datBytes;
    return true;
}

SenseView MmapVpdDictionary::decodePoolOffset(uint32_t poolOffset) const noexcept {
    SenseView sv;
    if (!poolData_ || poolOffset + 2 > header_.poolByteSize) return sv;

    const uint8_t* p = poolData_ + poolOffset;
    size_t remaining = header_.poolByteSize - poolOffset;

    sv.posFlags = p[0];
    uint8_t count = p[1];
    if (count > 3) count = 3;
    size_t cursor = 2;
    uint8_t parsed = 0;
    for (uint8_t i = 0; i < count; ++i) {
        if (cursor + 2 > remaining) break;
        uint16_t len = 0;
        std::memcpy(&len, p + cursor, sizeof(uint16_t));
        cursor += 2;
        if (cursor + len > remaining) break;
        sv.ptrs[parsed] = reinterpret_cast<const char*>(p + cursor);
        sv.lens[parsed] = len;
        cursor += len;
        parsed++;
    }
    sv.senseCount = parsed;
    return sv;
}

int64_t compileTxtToVpd(const std::string& txtPath, const std::string& vpdPath, bool preserveMultiSense) {
    auto t0 = std::chrono::steady_clock::now();
    std::string content;
    if (!readFileAsUtf8(txtPath, content)) {
        return -1;
    }

    // Stream-parse directly into a compact vector (far lower peak RAM than unordered_map for 600k+ lines)
    struct RawEntry {
        std::string key;
        uint32_t poolOffset;
        uint32_t order;
    };

    std::vector<RawEntry> entries;
    entries.reserve(std::min<size_t>(content.size() / 24 + 64, 700000));
    std::unordered_set<std::string> seen;
    seen.reserve(std::min<size_t>(content.size() / 24 + 64, 700000));

    std::vector<uint8_t> pool;
    pool.reserve(content.size());

    size_t pos = 0;
    uint32_t order = 0;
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

        std::string key = trimUtf8(line.substr(0, eq));
        std::string rawVal = trimUtf8(line.substr(eq + 1));
        if (key.empty() || rawVal.empty()) continue;
        if (key.find('\0') != std::string::npos) continue;

        // First occurrence wins (matching QuickTranslator convention)
        if (!seen.insert(key).second) continue;

        size_t cpLen = countUtf8Codepoints(key);
        // Balanced RAM vs accuracy:
        // Long phrases (>2 CJK chars) keep only the primary sense; short words (<=2) keep up to 3 senses.
        size_t maxSenses = (preserveMultiSense && cpLen <= 2) ? 3 : 1;
        std::vector<std::string> senses = splitSenses(rawVal, maxSenses);
        if (senses.empty()) continue;

        uint32_t poolOffset = static_cast<uint32_t>(pool.size());
        uint8_t posFlags = inferPosFlags(key);
        uint8_t count = static_cast<uint8_t>(std::min<size_t>(senses.size(), 3));
        pool.push_back(posFlags);
        pool.push_back(count);
        for (uint8_t i = 0; i < count; ++i) {
            uint16_t sLen = static_cast<uint16_t>(std::min<size_t>(senses[i].size(), 65535));
            const auto* lenBytes = reinterpret_cast<const uint8_t*>(&sLen);
            pool.push_back(lenBytes[0]);
            pool.push_back(lenBytes[1]);
            pool.insert(pool.end(), senses[i].begin(), senses[i].begin() + sLen);
        }

        entries.push_back({std::move(key), poolOffset, order++});
    }

    // Release raw text buffer & hash set BEFORE building DAT to slash peak RAM!
    { std::string().swap(content); }
    { std::unordered_set<std::string>().swap(seen); }

    std::sort(entries.begin(), entries.end(),
              [](const RawEntry& a, const RawEntry& b) { return a.key < b.key; });

    std::vector<std::pair<std::string, uint32_t>> sortedKeys;
    sortedKeys.reserve(entries.size());
    for (auto& e : entries) {
        sortedKeys.emplace_back(std::move(e.key), e.poolOffset);
    }
    { std::vector<RawEntry>().swap(entries); }

    std::vector<DatNode> datNodes;
    if (!DartsTrie::build(sortedKeys, datNodes)) {
        return -3;
    }
    uint32_t entryCount = static_cast<uint32_t>(sortedKeys.size());
    { std::vector<std::pair<std::string, uint32_t>>().swap(sortedKeys); }

    VpdHeader hdr{};
    std::memcpy(hdr.magic, "VPD3", 4);
    hdr.version = 3;
    hdr.flags = preserveMultiSense ? 1u : 0u;
    hdr.entryCount = entryCount;
    hdr.datUnitCount = static_cast<uint32_t>(datNodes.size());
    hdr.poolByteSize = static_cast<uint32_t>(pool.size());

    std::string tmpPath = vpdPath + ".tmp";
    std::ofstream ofs(tmpPath, std::ios::binary | std::ios::trunc);
    if (!ofs.is_open()) return -4;

    ofs.write(reinterpret_cast<const char*>(&hdr), sizeof(hdr));
    if (!datNodes.empty()) {
        ofs.write(reinterpret_cast<const char*>(datNodes.data()),
                  static_cast<std::streamsize>(datNodes.size() * sizeof(DatNode)));
    }
    if (!pool.empty()) {
        ofs.write(reinterpret_cast<const char*>(pool.data()),
                  static_cast<std::streamsize>(pool.size()));
    }
    ofs.flush();
    if (!ofs.good()) {
        ofs.close();
        unlink(tmpPath.c_str());
        return -5;
    }
    ofs.close();

    if (rename(tmpPath.c_str(), vpdPath.c_str()) != 0) {
        unlink(tmpPath.c_str());
        return -6;
    }

    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0).count();
#ifdef __ANDROID__
    __android_log_print(
        ANDROID_LOG_INFO, "VP2Compiler",
        "COMPILED %s entries=%u nodes=%u datMB=%.2f poolMB=%.2f ms=%lld",
        vpdPath.c_str(), entryCount, hdr.datUnitCount,
        (hdr.datUnitCount * sizeof(DatNode)) / (1024.0 * 1024.0),
        hdr.poolByteSize / (1024.0 * 1024.0),
        static_cast<long long>(ms)
    );
#else
    std::fprintf(
        stderr,
        "[VP2Compiler] COMPILED %s entries=%u nodes=%u datMB=%.2f poolMB=%.2f ms=%lld\n",
        vpdPath.c_str(), entryCount, hdr.datUnitCount,
        (hdr.datUnitCount * sizeof(DatNode)) / (1024.0 * 1024.0),
        hdr.poolByteSize / (1024.0 * 1024.0),
        static_cast<long long>(ms)
    );
#endif

    return static_cast<int64_t>(entryCount);
}

} // namespace vp
