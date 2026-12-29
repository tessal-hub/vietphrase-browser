#pragma once

#include "vpd_format.h"
#include "dynamic_trie.h"
#include "luatnhan_engine.h"
#include "t2s_converter.h"
#include "post_processor.h"

#include <cstdint>
#include <shared_mutex>
#include <string>
#include <utility>
#include <vector>

namespace vp {

enum EngineModeFlags : uint32_t {
    ENGINE_CLASSIC_FMM    = 0,
    ENGINE_USE_V2_VITERBI = 1u << 0,
    ENGINE_SYNTAX_REWRITE = 1u << 1,
    ENGINE_DISAMBIGUATION = 1u << 2,
    ENGINE_LUAT_NHAN      = 1u << 3,
    ENGINE_NO_CAP_START   = 1u << 4
};

struct NameBinding {
    std::string placeholder; // e.g. "[VP_N0]"
    std::string zh;
    std::string vi;
};

struct LockedTextResult {
    std::string lockedText;
    std::vector<NameBinding> bindings;
};

class VietPhraseEngine {
public:
    bool loadLayers(
        const std::string& vpVpdPath,
        const std::string& globalNamesVpdPath,
        const std::string& phienAmVpdPath
    );

    int loadLuatNhan(const std::string& txtPath);
    int loadT2S(const std::string& txtPath);
    std::string toSimplified(const std::string& inputUtf8) const;
    std::string toHanViet(const std::string& inputUtf8) const;
    int setStoryNames(const std::vector<std::pair<std::string, std::string>>& pairs);
    void clearStoryNames();

    std::string convertText(const std::string& inputUtf8, uint32_t modeFlags) const;
    std::vector<std::string> convertBatch(const std::vector<std::string>& inputs, uint32_t modeFlags) const;
    RenderResult convertAligned(const std::string& inputUtf8, uint32_t modeFlags) const;

    // Tier C hook: replaces StoryNames & multi-char GlobalNames with stable placeholders [VP_N0], ...
    // so an optional LLM/NMT polisher can never corrupt proper nouns.
    LockedTextResult lockNames(const std::string& inputUtf8) const;

    std::string getStatsJson() const;

private:
    std::string convertLocked(const std::string& inputUtf8, uint32_t modeFlags) const;
    std::string convertBaseLocked(const std::string& inputUtf8, uint32_t modeFlags, bool capitalizeStart = true) const;
    RenderResult convertAlignedLocked(const std::string& inputUtf8, uint32_t modeFlags) const;

    mutable std::shared_mutex mutex_;
    MmapVpdDictionary vietPhrase_;
    MmapVpdDictionary globalNames_;
    MmapVpdDictionary phienAm_;
    DynamicTrie storyNames_;
    LuatNhanEngine luatNhan_;
    T2SConverter t2s_;
};

} // namespace vp
