#pragma once

#include <cstdint>
#include <cstddef>
#include <string>
#include <vector>
#include <unordered_map>

namespace vp {

// Dynamic in-memory UTF-8 Prefix Trie for per-story StoryNames.
// Updates instantaneously in O(L) without ever rebuilding static .vpd files.
class DynamicTrie {
public:
    DynamicTrie() {
        nodes_.emplace_back();
    }

    void clear() {
        nodes_.clear();
        nodes_.emplace_back();
        entryCount_ = 0;
    }

    void put(const std::string& key, const std::string& value) {
        if (key.empty() || value.empty()) return;
        size_t nodeIdx = 0;
        for (unsigned char b : key) {
            auto& children = nodes_[nodeIdx].children;
            auto it = children.find(b);
            if (it == children.end()) {
                size_t nextIdx = nodes_.size();
                nodes_[nodeIdx].children.emplace(b, nextIdx);
                nodes_.emplace_back();
                nodeIdx = nextIdx;
            } else {
                nodeIdx = it->second;
            }
        }
        if (!nodes_[nodeIdx].hasValue) {
            entryCount_++;
        }
        nodes_[nodeIdx].hasValue = true;
        nodes_[nodeIdx].value = value;
    }

    bool remove(const std::string& key) {
        if (key.empty()) return false;
        size_t nodeIdx = 0;
        for (unsigned char b : key) {
            auto it = nodes_[nodeIdx].children.find(b);
            if (it == nodes_[nodeIdx].children.end()) return false;
            nodeIdx = it->second;
        }
        if (!nodes_[nodeIdx].hasValue) return false;
        nodes_[nodeIdx].hasValue = false;
        nodes_[nodeIdx].value.clear();
        if (entryCount_ > 0) entryCount_--;
        return true;
    }

    size_t entryCount() const noexcept { return entryCount_; }

    // Callback: void(size_t matchByteLen, const std::string& value)
    template <typename Callback>
    void commonPrefixSearch(const uint8_t* bytes, size_t maxLen, Callback&& cb) const {
        if (entryCount_ == 0 || maxLen == 0) return;
        size_t nodeIdx = 0;
        for (size_t i = 0; i < maxLen; ++i) {
            auto it = nodes_[nodeIdx].children.find(bytes[i]);
            if (it == nodes_[nodeIdx].children.end()) break;
            nodeIdx = it->second;
            if (nodes_[nodeIdx].hasValue) {
                cb(i + 1, nodes_[nodeIdx].value);
            }
        }
    }

private:
    struct Node {
        std::unordered_map<uint8_t, size_t> children;
        bool hasValue = false;
        std::string value;
    };

    std::vector<Node> nodes_;
    size_t entryCount_ = 0;
};

} // namespace vp
