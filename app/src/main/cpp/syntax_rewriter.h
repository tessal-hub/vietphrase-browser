#pragma once

#include "viterbi_segmenter.h"
#include <vector>

namespace vp {

// Cleans up multi-sense word choice using local context (DAO, FA, DE, LE, ZHE, titles)
// and reorders safe, high-confidence clause structures without crossing punctuation boundaries.
void applyDisambiguation(std::vector<ConvertToken>& tokens);
void applySafeClauseRewrite(std::vector<ConvertToken>& tokens);

} // namespace vp
