#include "vp_engine.h"
#include "viterbi_segmenter.h"
#include "syntax_rewriter.h"
#include "utf8_utils.h"

#include <mutex>
#include <sstream>
#include <unordered_map>

namespace vp {

bool VietPhraseEngine::loadLayers(
    const std::string& vpVpdPath,
    const std::string& globalNamesVpdPath,
    const std::string& phienAmVpdPath
) {
    std::unique_lock<std::shared_mutex> lock(mutex_);
    bool okVp = vpVpdPath.empty() ? false : vietPhrase_.load(vpVpdPath);
    bool okGn = globalNamesVpdPath.empty() ? false : globalNames_.load(globalNamesVpdPath);
    bool okPa = phienAmVpdPath.empty() ? false : phienAm_.load(phienAmVpdPath);
    (void)okGn;
    return okVp || okPa || okGn;
}

int VietPhraseEngine::loadLuatNhan(const std::string& txtPath) {
    std::unique_lock<std::shared_mutex> lock(mutex_);
    if (txtPath.empty()) {
        luatNhan_.clear();
        return 0;
    }
    return luatNhan_.loadFromFile(txtPath);
}

int VietPhraseEngine::loadT2S(const std::string& txtPath) {
    std::unique_lock<std::shared_mutex> lock(mutex_);
    if (txtPath.empty()) {
        t2s_.clear();
        return 0;
    }
    return t2s_.loadFromFile(txtPath);
}

int VietPhraseEngine::setStoryNames(const std::vector<std::pair<std::string, std::string>>& pairs) {
    std::unique_lock<std::shared_mutex> lock(mutex_);
    storyNames_.clear();
    for (const auto& kv : pairs) {
        if (!kv.first.empty() && !kv.second.empty()) {
            storyNames_.put(kv.first, kv.second);
        }
    }
    return static_cast<int>(storyNames_.entryCount());
}

void VietPhraseEngine::clearStoryNames() {
    std::unique_lock<std::shared_mutex> lock(mutex_);
    storyNames_.clear();
}

RenderResult VietPhraseEngine::convertAlignedLocked(const std::string& inputUtf8, uint32_t modeFlags) const {
    std::string simp = t2s_.convert(inputUtf8);
    DictLayers layers;
    layers.vietPhrase = &vietPhrase_;
    layers.globalNames = &globalNames_;
    layers.phienAm = &phienAm_;
    layers.storyNames = &storyNames_;

    bool useViterbi = (modeFlags & ENGINE_USE_V2_VITERBI) != 0;
    bool useDisambig = (modeFlags & ENGINE_DISAMBIGUATION) != 0;
    bool useRewrite = (modeFlags & ENGINE_SYNTAX_REWRITE) != 0;

    std::vector<ConvertToken> tokens = segmentText(simp, layers, useViterbi);
    if (useDisambig) {
        applyDisambiguation(tokens);
    }
    if (useRewrite) {
        applySafeClauseRewrite(tokens);
    }
    return renderTokens(simp, tokens, true);
}

std::string VietPhraseEngine::convertBaseLocked(const std::string& inputUtf8, uint32_t modeFlags, bool capitalizeStart) const {
    DictLayers layers;
    layers.vietPhrase = &vietPhrase_;
    layers.globalNames = &globalNames_;
    layers.phienAm = &phienAm_;
    layers.storyNames = &storyNames_;

    bool useViterbi = (modeFlags & ENGINE_USE_V2_VITERBI) != 0;
    bool useDisambig = (modeFlags & ENGINE_DISAMBIGUATION) != 0;
    bool useRewrite = (modeFlags & ENGINE_SYNTAX_REWRITE) != 0;

    std::vector<ConvertToken> tokens = segmentText(inputUtf8, layers, useViterbi);
    if (useDisambig) {
        applyDisambiguation(tokens);
    }
    if (useRewrite) {
        applySafeClauseRewrite(tokens);
    }
    return renderTokens(inputUtf8, tokens, false, capitalizeStart).text;
}

std::string VietPhraseEngine::convertLocked(const std::string& inputUtf8, uint32_t modeFlags) const {
    std::string simp = t2s_.convert(inputUtf8);
    bool useLuatNhan = (modeFlags & ENGINE_LUAT_NHAN) != 0;
    bool capStart = (modeFlags & ENGINE_NO_CAP_START) == 0;
    if (useLuatNhan && luatNhan_.ruleCount() > 0) {
        return luatNhan_.apply(
            simp,
            [this, modeFlags](const std::string& piece) {
                return convertBaseLocked(piece, modeFlags & ~ENGINE_LUAT_NHAN, false);
            },
            [this, modeFlags, capStart](const std::string& full) {
                return convertBaseLocked(full, modeFlags & ~ENGINE_LUAT_NHAN, capStart);
            },
            capStart
        );
    }
    return convertBaseLocked(simp, modeFlags, capStart);
}

std::string VietPhraseEngine::convertText(const std::string& inputUtf8, uint32_t modeFlags) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    return convertLocked(inputUtf8, modeFlags);
}

std::vector<std::string> VietPhraseEngine::convertBatch(
    const std::vector<std::string>& inputs,
    uint32_t modeFlags
) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    std::vector<std::string> out;
    out.reserve(inputs.size());
    for (const auto& s : inputs) {
        out.push_back(convertLocked(s, modeFlags));
    }
    return out;
}

RenderResult VietPhraseEngine::convertAligned(const std::string& inputUtf8, uint32_t modeFlags) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    return convertAlignedLocked(inputUtf8, modeFlags);
}

LockedTextResult VietPhraseEngine::lockNames(const std::string& inputUtf8) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    std::string simp = t2s_.convert(inputUtf8);
    DictLayers layers;
    layers.vietPhrase = &vietPhrase_;
    layers.globalNames = &globalNames_;
    layers.phienAm = &phienAm_;
    layers.storyNames = &storyNames_;

    std::vector<ConvertToken> tokens = segmentText(simp, layers, true);
    applyDisambiguation(tokens);

    LockedTextResult res;
    std::unordered_map<std::string, std::string> zhToToken;

    for (auto& tok : tokens) {
        bool shouldLock = (tok.layer == LAYER_STORY_NAME) ||
                          (tok.layer == LAYER_GLOBAL_NAME && countUtf8Codepoints(tok.zhText) >= 2);
        if (!shouldLock) continue;

        auto it = zhToToken.find(tok.zhText);
        if (it != zhToToken.end()) {
            tok.viText = it->second;
            // Mark as global/story name so capitalization preserves placeholder
            continue;
        }
        std::string placeholder = "[VP_N" + std::to_string(res.bindings.size()) + "]";
        zhToToken.emplace(tok.zhText, placeholder);
        res.bindings.push_back({placeholder, tok.zhText, tok.viText});
        tok.viText = placeholder;
    }

    applySafeClauseRewrite(tokens);
    res.lockedText = renderTokens(inputUtf8, tokens, false).text;
    return res;
}

std::string VietPhraseEngine::toSimplified(const std::string& inputUtf8) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    return t2s_.convert(inputUtf8);
}

std::string VietPhraseEngine::toHanViet(const std::string& inputUtf8) const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    if (inputUtf8.empty() || !phienAm_.isLoaded()) return "";
    std::string simp = t2s_.convert(inputUtf8);
    const auto* bytes = reinterpret_cast<const uint8_t*>(simp.data());
    size_t len = simp.size();
    size_t pos = 0;
    std::string out;
    out.reserve(simp.size() * 2);

    while (pos < len) {
        size_t start = pos;
        uint32_t cp = nextCodepoint(bytes, len, pos);
        size_t charLen = pos - start;
        bool isHanzi = (cp >= 0x4E00 && cp <= 0x9FFF) ||
                       (cp >= 0x3400 && cp <= 0x4DBF) ||
                       (cp >= 0xF900 && cp <= 0xFAFF);
        if (!isHanzi) {
            if ((cp >= 'a' && cp <= 'z') || (cp >= 'A' && cp <= 'Z') || (cp >= '0' && cp <= '9')) {
                out.push_back(static_cast<char>(cp));
            }
            continue;
        }
        std::string found;
        phienAm_.commonPrefixSearch(bytes + start, charLen, [&](size_t matchLen, const SenseView& view) {
            if (matchLen == charLen && view.senseCount > 0) {
                found = view.sense(0);
            }
        });
        if (!found.empty()) {
            // Strip any secondary slash-separated meanings just in case
            size_t slash = found.find('/');
            if (slash != std::string::npos) {
                found.resize(slash);
            }
            if (!out.empty() && out.back() != ' ') out.push_back(' ');
            out.append(found);
        }
    }
    return out;
}

std::string VietPhraseEngine::getStatsJson() const {
    std::shared_lock<std::shared_mutex> lock(mutex_);
    std::ostringstream oss;
    oss << "{"
        << "\"vpEntries\":" << vietPhrase_.entryCount() << ","
        << "\"vpBytes\":" << vietPhrase_.fileSizeBytes() << ","
        << "\"vpDatUnits\":" << vietPhrase_.datUnitCount() << ","
        << "\"vpPoolBytes\":" << vietPhrase_.poolByteSize() << ","
        << "\"globalNameEntries\":" << globalNames_.entryCount() << ","
        << "\"globalNameBytes\":" << globalNames_.fileSizeBytes() << ","
        << "\"phienAmEntries\":" << phienAm_.entryCount() << ","
        << "\"phienAmBytes\":" << phienAm_.fileSizeBytes() << ","
        << "\"storyNameEntries\":" << storyNames_.entryCount() << ","
        << "\"luatNhanRules\":" << luatNhan_.ruleCount() << ","
        << "\"t2sEntries\":" << t2s_.entryCount() << ","
        << "\"totalMmapBytes\":" << (vietPhrase_.fileSizeBytes() + globalNames_.fileSizeBytes() + phienAm_.fileSizeBytes())
        << "}";
    return oss.str();
}

} // namespace vp
