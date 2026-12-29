#pragma once

#include <cstddef>
#include <cstdint>
#include <functional>
#include <string>
#include <vector>

namespace vp {

struct LuatNhanRule {
    std::string prefix;  // literal before {0}
    std::string mid;     // literal between {0} and {1} (if slotCount == 2)
    std::string suffix;  // literal after last placeholder
    std::string target;  // Vietnamese template with {0} (and optional {1})
    uint8_t slotCount = 1;
};

// Clause-bounded QuickTranslator LuatNhan rule engine supporting {0} and {1} patterns.
// Example: 在{0}里=ở trong {0}, 对{0}说=nói với {0}, 把{0}拿出=lấy {0} ra
class LuatNhanEngine {
public:
    int loadFromFile(const std::string& txtPath);
    void clear();
    size_t ruleCount() const noexcept { return rules_.size(); }

    // Applies matching rules inside each clause (never crossing punctuation/newlines).
    // Calls translateFn to convert captured Chinese slots {0} / {1} cleanly via the main engine.
    std::string apply(
        const std::string& inputUtf8,
        const std::function<std::string(const std::string&)>& translateFn,
        const std::function<std::string(const std::string&)>& translateFullFn = nullptr,
        bool capitalizeStart = true
    ) const;

private:
    std::string applyToClause(
        const std::string& clause,
        const std::function<std::string(const std::string&)>& translateFn
    ) const;

    std::vector<LuatNhanRule> rules_;
};

} // namespace vp
