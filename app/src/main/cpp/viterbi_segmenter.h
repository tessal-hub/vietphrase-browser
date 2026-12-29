#pragma once

#include "vpd_format.h"
#include "dynamic_trie.h"
#include <cstdint>
#include <string>
#include <vector>

namespace vp {

enum ModeFlags : uint32_t {
    MODE_CLASSIC_FMM      = 0,
    MODE_USE_V2_VITERBI   = 1 << 0,
    MODE_SYNTAX_REWRITE   = 1 << 1,
    MODE_DISAMBIGUATION   = 1 << 2,
    MODE_DEFAULT_V2       = MODE_USE_V2_VITERBI | MODE_SYNTAX_REWRITE | MODE_DISAMBIGUATION
};

struct ConvertToken {
    size_t zhStartByte = 0;
    size_t zhEndByte = 0;
    std::string zhText;
    std::string viText;
    std::string altSenses[3];
    uint8_t senseCount = 0;
    uint8_t posFlags = 0;
    uint8_t layer = LAYER_FALLBACK;
    bool isCjk = false;
    bool isPunct = false;
    bool isWhitespace = false;
    bool suppressed = false;
    // Extra synthetic connector injected before this token (e.g., "của", "khi", "hơn")
    std::string prefixConnector;
    // Extra synthetic connector injected after this token
    std::string suffixConnector;
};

struct DictLayers {
    const MmapVpdDictionary* vietPhrase = nullptr;
    const MmapVpdDictionary* globalNames = nullptr;
    const MmapVpdDictionary* phienAm = nullptr;
    const DynamicTrie* storyNames = nullptr;
};

// Segments input UTF-8 text into tokens using either Viterbi Lattice DP (V2)
// or greedy Forward Maximum Matching (Classic QuickTranslator mode).
std::vector<ConvertToken> segmentText(
    const std::string& inputUtf8,
    const DictLayers& layers,
    bool useViterbi
);

} // namespace vp
