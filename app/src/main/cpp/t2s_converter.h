#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <unordered_map>

namespace vp {

// Fast 1-to-1 codepoint Traditional -> Simplified Chinese converter loaded from OpenCC TSCharacters.txt.
// Because every mapping is 1 codepoint -> 1 codepoint, UTF-16 string lengths and alignment spans
// remain strictly identical between original Traditional text and converted Simplified text.
class T2SConverter {
public:
    int loadFromFile(const std::string& path);
    void clear();
    size_t entryCount() const noexcept { return map_.size(); }

    // Returns a simplified UTF-8 string. If no Traditional character is found, returns input unchanged.
    std::string convert(const std::string& inputUtf8) const;

private:
    std::unordered_map<uint32_t, uint32_t> map_;
};

} // namespace vp
