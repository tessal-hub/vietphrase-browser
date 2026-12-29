#pragma once

#include <cstdint>
#include <cstddef>
#include <vector>
#include <string>
#include <algorithm>
#include <utility>

namespace vp {

// Compact, mathematically bulletproof Double-Array Trie (8 bytes/node: base + check).
// Uses monotonic addition (child = base + byte) — zero XOR alignment explosions even at 1M+ entries.
// Layout per node:
//   check == 0           => unused / free slot
//   check == parent + 1  => slot belongs to parent node
//   For terminal edge (byte == 0): nodes[nodes[p].base].check == p + 1, value = nodes[nodes[p].base].base
//   For byte edge b (1..255):      nodes[nodes[p].base + b].check == p + 1, next node = nodes[p].base + b
struct DatNode {
    uint32_t base;   // child base offset for internal nodes, or full 32-bit value for leaf slots
    uint32_t check;  // parentIdx + 1 (0 = empty)
};

static_assert(sizeof(DatNode) == 8, "DatNode must be 8 bytes");

class DartsTrie {
public:
    static constexpr uint32_t kNoValue = 0xFFFFFFFFu;

    // Zero-copy search directly on mmap'd DatNode array.
    // Callback signature: void(size_t matchByteLen, uint32_t value)
    template <typename Callback>
    static void commonPrefixSearch(
        const DatNode* nodes,
        size_t nodeCount,
        const uint8_t* bytes,
        size_t maxLen,
        Callback&& cb
    ) noexcept {
        if (!nodes || nodeCount == 0 || maxLen == 0) return;

        uint32_t cur = 0;
        for (size_t i = 0; i < maxLen; ++i) {
            uint32_t b = bytes[i];
            if (b == 0) break;
            uint32_t base = nodes[cur].base;
            if (base == 0 && cur != 0) break;
            uint32_t next = base + b;
            if (next >= nodeCount || nodes[next].check != cur + 1) break;
            cur = next;

            // Check terminal edge (byte 0)
            uint32_t curBase = nodes[cur].base;
            if (curBase > 0 && curBase < nodeCount && nodes[curBase].check == cur + 1) {
                cb(i + 1, nodes[curBase].base);
            }
        }
    }

    // Builds compact DAT from sorted, unique UTF-8 keys.
    // Keys must NOT contain byte 0x00.
    static bool build(
        const std::vector<std::pair<std::string, uint32_t>>& sortedEntries,
        std::vector<DatNode>& outNodes
    ) {
        outNodes.clear();
        if (sortedEntries.empty()) return true;

        Builder builder(sortedEntries, outNodes);
        return builder.run();
    }

private:
    class Builder {
    public:
        Builder(const std::vector<std::pair<std::string, uint32_t>>& entries,
                std::vector<DatNode>& nodes)
            : entries_(entries), nodes_(nodes) {}

        bool run() {
            ensureSize(256);
            // Reserve root node 0 so check[0] is non-zero
            nodes_[0].base = 1;
            nodes_[0].check = 1;
            blockUsed_[0] = 1;
            maxUsed_ = 1;

            struct Frame {
                uint32_t nodeId;
                size_t begin;
                size_t end;
                size_t depth;
            };

            std::vector<Frame> stack;
            stack.reserve(2048);
            stack.push_back({0, 0, entries_.size(), 0});

            std::vector<uint8_t> labels;
            std::vector<size_t> childBegins;
            std::vector<size_t> childEnds;
            labels.reserve(256);
            childBegins.reserve(256);
            childEnds.reserve(256);

            while (!stack.empty()) {
                Frame f = stack.back();
                stack.pop_back();

                labels.clear();
                childBegins.clear();
                childEnds.clear();

                bool hasTerm = false;
                uint32_t termVal = 0;
                size_t i = f.begin;

                if (i < f.end && entries_[i].first.size() == f.depth) {
                    hasTerm = true;
                    termVal = entries_[i].second;
                    labels.push_back(0);
                    ++i;
                }

                while (i < f.end) {
                    uint8_t b = static_cast<uint8_t>(entries_[i].first[f.depth]);
                    if (b == 0) return false;
                    size_t start = i;
                    ++i;
                    while (i < f.end && static_cast<uint8_t>(entries_[i].first[f.depth]) == b) {
                        ++i;
                    }
                    labels.push_back(b);
                    childBegins.push_back(start);
                    childEnds.push_back(i);
                }

                if (labels.empty()) {
                    nodes_[f.nodeId].base = 0;
                    continue;
                }

                uint32_t base = findValidBase(labels);
                if (base == UINT32_MAX) return false;

                nodes_[f.nodeId].base = base;
                uint32_t ownerTag = f.nodeId + 1;

                // Mark all child slots immediately so no sibling claims them
                size_t maxLabel = labels.back();
                ensureSize(static_cast<size_t>(base) + maxLabel + 2);
                for (uint8_t b : labels) {
                    uint32_t slot = base + b;
                    nodes_[slot].check = ownerTag;
                    blockUsed_[slot >> 8]++;
                    if (slot > maxUsed_) maxUsed_ = slot;
                }

                if (hasTerm) {
                    nodes_[base].base = termVal;
                }

                // Push non-terminal child frames in reverse order
                size_t startIdx = hasTerm ? 1 : 0;
                for (size_t k = labels.size(); k-- > startIdx;) {
                    uint32_t childId = base + labels[k];
                    size_t entryIdx = k - startIdx;
                    stack.push_back({childId, childBegins[entryIdx], childEnds[entryIdx], f.depth + 1});
                }
            }

            // Trim unused trailing slots
            nodes_.resize(maxUsed_ + 1);
            return true;
        }

    private:
        const std::vector<std::pair<std::string, uint32_t>>& entries_;
        std::vector<DatNode>& nodes_;
        std::vector<uint16_t> blockUsed_;
        uint32_t nextFree_ = 1;
        uint32_t maxUsed_ = 1;

        void ensureSize(size_t needed) {
            if (needed <= nodes_.size()) return;
            size_t grown = nodes_.size() + std::max<size_t>(nodes_.size() / 2, 1024);
            size_t newSize = std::max(needed, grown);
            newSize = (newSize + 255u) & ~static_cast<size_t>(255u);
            nodes_.resize(newSize, DatNode{0, 0});
            blockUsed_.resize(newSize >> 8, 0);
        }

        bool fitsAt(uint32_t base, const std::vector<uint8_t>& labels) const noexcept {
            if (base == 0) return false;
            for (uint8_t b : labels) {
                size_t slot = static_cast<size_t>(base) + b;
                if (slot < nodes_.size() && nodes_[slot].check != 0) {
                    return false;
                }
            }
            return true;
        }

        uint32_t findValidBase(const std::vector<uint8_t>& labels) {
            uint8_t first = labels[0];
            // Advance cursor past saturated blocks (>= 236/256 used)
            while (nextFree_ < nodes_.size()) {
                size_t blk = nextFree_ >> 8;
                if (blk < blockUsed_.size() && blockUsed_[blk] >= 236) {
                    nextFree_ = static_cast<uint32_t>((blk + 1) << 8);
                    continue;
                }
                if (nodes_[nextFree_].check != 0) {
                    ++nextFree_;
                    continue;
                }
                break;
            }

            uint32_t scan = std::max<uint32_t>(nextFree_, static_cast<uint32_t>(first) + 1u);
            size_t checked = 0;

            while (true) {
                ensureSize(static_cast<size_t>(scan) + 257);
                size_t blk = scan >> 8;
                if (blk < blockUsed_.size() && blockUsed_[blk] >= 236) {
                    scan = static_cast<uint32_t>((blk + 1) << 8);
                    continue;
                }
                if (nodes_[scan].check == 0) {
                    uint32_t base = scan - first;
                    if (fitsAt(base, labels)) {
                        return base;
                    }
                    ++checked;
                    if (checked > 64) {
                        // Linear tail placement: guaranteed O(1), strictly bounded memory!
                        uint32_t tailBase = (maxUsed_ + 1u > first) ? (maxUsed_ + 1u - first) : 1u;
                        if (tailBase == 0) tailBase = 1u;
                        ensureSize(static_cast<size_t>(tailBase) + labels.back() + 2);
                        return tailBase;
                    }
                }
                ++scan;
            }
        }
    };
};

} // namespace vp
