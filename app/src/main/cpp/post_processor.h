#pragma once

#include "viterbi_segmenter.h"
#include <string>
#include <vector>

namespace vp {

struct AlignedSpan {
    size_t zhStartUtf16 = 0;
    size_t zhEndUtf16 = 0;
    std::string zhText;
    size_t viStartUtf16 = 0;
    size_t viEndUtf16 = 0;
    std::string viText;
    uint8_t layer = LAYER_FALLBACK;
};

struct RenderResult {
    std::string text;
    std::vector<AlignedSpan> spans;
};

// Renders tokens into clean Vietnamese prose with normalized punctuation,
// proper spacing, and sentence/dialogue capitalization.
// When recordSpans is true, populates UTF-16 alignment spans for interactive Name editing.
RenderResult renderTokens(
    const std::string& originalUtf8,
    const std::vector<ConvertToken>& tokens,
    bool recordSpans,
    bool capitalizeStart = true
);

} // namespace vp
