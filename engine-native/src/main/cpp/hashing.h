// Stable hashing for seeds and cache keys (same values as com.lolaspeak.engine.util.Hashing).
#pragma once

#include <cstdint>
#include <initializer_list>

#include "text.h"

namespace lola {

inline int64_t fnv64(const U& text) {
    uint64_t h = 0xcbf29ce484222325ull;
    for (char16_t ch : text) {
        h ^= static_cast<uint64_t>(ch);
        h *= 0x100000001b3ull;
    }
    return static_cast<int64_t>(h);
}

/** SplitMix64 finalizer. */
inline int64_t mix(int64_t value) {
    uint64_t z = static_cast<uint64_t>(value) + 0x9e3779b97f4a7c15ull;
    z = (z ^ (z >> 30)) * 0xbf58476d1ce4e5b9ull;
    z = (z ^ (z >> 27)) * 0x94d049bb133111ebull;
    return static_cast<int64_t>(z ^ (z >> 31));
}

inline int64_t combine(std::initializer_list<int64_t> parts) {
    int64_t acc = 0x5DEECE66DLL;
    for (int64_t p : parts) acc = mix(acc ^ p);
    return acc;
}

/** Deterministic value in [0, 1). */
inline double unitHash(std::initializer_list<int64_t> parts) {
    uint64_t c = static_cast<uint64_t>(combine(parts));
    return static_cast<double>(static_cast<int64_t>(c >> 11)) / static_cast<double>(int64_t(1) << 53);
}

}  // namespace lola
