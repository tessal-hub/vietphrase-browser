#pragma once

#include <cstdint>
#include <cstddef>
#include <string>
#include <vector>

namespace vp {

// POS / semantic hint bitmask stored in 1 byte per VPD2 entry.
enum PosFlags : uint8_t {
    POS_NONE      = 0,
    POS_VERB_SAY  = 1 << 0, // 道, 说, 问, 喝, 叫...
    POS_HAIR_CTX  = 1 << 1, // 发 (头发/黑发)
    POS_PRONOUN   = 1 << 2, // 我, 你, 他, 她, 它, 他们...
    POS_ADV_MOD   = 1 << 3, // 地 / 慢慢 / 轻轻
    POS_COLOR_ADJ = 1 << 4, // 白, 黑, 红, 蓝, 绿, 金, 银, 白色, 黑色...
    POS_DE_PART   = 1 << 5, // 的
    POS_ASPECT    = 1 << 6, // 了, 着, 过
    POS_TITLE_KW  = 1 << 7  // 第...章/回/节
};

enum DictLayer : uint8_t {
    LAYER_FALLBACK     = 0,
    LAYER_PHIENAM      = 1,
    LAYER_VIETPHRASE   = 2,
    LAYER_GLOBAL_NAME  = 3,
    LAYER_STORY_NAME   = 4
};

#pragma pack(push, 1)
struct VpdHeader {
    char magic[4];            // "VPD3"
    uint32_t version;         // 3
    uint32_t flags;           // reserved (bit 0 = multi-sense enabled)
    uint32_t entryCount;      // number of dictionary entries
    uint32_t datUnitCount;    // number of DatNode (8-byte) units
    uint32_t poolByteSize;    // size of UTF-8 value pool in bytes
    uint32_t reserved0;
    uint32_t reserved1;
};
#pragma pack(pop)

static_assert(sizeof(VpdHeader) == 32, "VpdHeader must be exactly 32 bytes");

struct SenseView {
    uint8_t posFlags = 0;
    uint8_t senseCount = 0;
    const char* ptrs[3] = {nullptr, nullptr, nullptr};
    uint16_t lens[3] = {0, 0, 0};

    std::string sense(size_t idx) const {
        if (idx >= senseCount || !ptrs[idx]) return "";
        return std::string(ptrs[idx], lens[idx]);
    }
};

// Reads a VPD2 file via mmap(PROT_READ, MAP_PRIVATE) — zero-copy, near-instant load.
class MmapVpdDictionary {
public:
    MmapVpdDictionary() = default;
    ~MmapVpdDictionary();

    MmapVpdDictionary(const MmapVpdDictionary&) = delete;
    MmapVpdDictionary& operator=(const MmapVpdDictionary&) = delete;

    bool load(const std::string& vpdPath);
    void unload();

    bool isLoaded() const noexcept { return mappedData_ != nullptr; }
    uint32_t entryCount() const noexcept { return header_.entryCount; }
    size_t fileSizeBytes() const noexcept { return mappedSize_; }
    uint32_t datUnitCount() const noexcept { return header_.datUnitCount; }
    uint32_t poolByteSize() const noexcept { return header_.poolByteSize; }

    // Finds all prefixes matching bytes[0..maxLen).
    // Callback: void(size_t matchByteLen, const SenseView& view)
    template <typename Callback>
    void commonPrefixSearch(const uint8_t* bytes, size_t maxLen, Callback&& cb) const noexcept;

    SenseView decodePoolOffset(uint32_t poolOffset) const noexcept;

private:
    int fd_ = -1;
    void* mappedData_ = nullptr;
    size_t mappedSize_ = 0;
    VpdHeader header_{};
    const struct DatNode* datNodes_ = nullptr;
    const uint8_t* poolData_ = nullptr;
};

// Compiles a QuickTranslator-format .txt file (UTF-8 or UTF-16LE BOM) to .vpd (Version 2).
// Returns number of unique entries written, or negative error code on failure.
int64_t compileTxtToVpd(const std::string& txtPath, const std::string& vpdPath, bool preserveMultiSense);

} // namespace vp

#include "darts_trie.h"

namespace vp {

template <typename Callback>
inline void MmapVpdDictionary::commonPrefixSearch(
    const uint8_t* bytes,
    size_t maxLen,
    Callback&& cb
) const noexcept {
    if (!datNodes_ || header_.datUnitCount == 0 || maxLen == 0) return;
    DartsTrie::commonPrefixSearch(
        datNodes_,
        header_.datUnitCount,
        bytes,
        maxLen,
        [this, &cb](size_t matchByteLen, uint32_t poolOffset) {
            SenseView sv = decodePoolOffset(poolOffset);
            if (sv.senseCount > 0) {
                cb(matchByteLen, sv);
            }
        }
    );
}

} // namespace vp
