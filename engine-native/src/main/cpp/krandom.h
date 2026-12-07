// kotlin.random.Random(seed): the XorWow generator, bit for bit, so the C++ engine makes the
// same choices as the Kotlin engine for the same session seed.
#pragma once

#include <cstdint>
#include <stdexcept>
#include <utility>
#include <vector>

namespace lola {

class KRandom {
public:
    explicit KRandom(int64_t seed)
        : x_(static_cast<int32_t>(seed)),
          y_(static_cast<int32_t>(seed >> 32)),
          z_(0),
          w_(0),
          v_(~static_cast<int32_t>(seed)),
          addend_(static_cast<int32_t>((static_cast<uint32_t>(x_) << 10) ^ (static_cast<uint32_t>(y_) >> 4))) {
        for (int i = 0; i < 64; i++) nextInt();
    }

    int32_t nextInt() {
        uint32_t t = static_cast<uint32_t>(x_);
        t ^= t >> 2;
        x_ = y_;
        y_ = z_;
        z_ = w_;
        uint32_t v0 = static_cast<uint32_t>(v_);
        w_ = static_cast<int32_t>(v0);
        t = (t ^ (t << 1)) ^ v0 ^ (v0 << 4);
        v_ = static_cast<int32_t>(t);
        addend_ = static_cast<int32_t>(static_cast<uint32_t>(addend_) + 362437u);
        return static_cast<int32_t>(t + static_cast<uint32_t>(addend_));
    }

    int32_t nextBits(int bitCount) {
        if (bitCount == 0) return 0;
        return static_cast<int32_t>(static_cast<uint32_t>(nextInt()) >> (32 - bitCount));
    }

    /** Uniform in [0, until). */
    int32_t nextInt(int32_t until) {
        if (until <= 0) throw std::invalid_argument("bound must be positive");
        int32_t n = until;
        if ((n & -n) == n) {
            int log2 = 31 - __builtin_clz(static_cast<uint32_t>(n));
            return nextBits(log2);
        }
        int32_t v;
        int32_t bits;
        do {
            bits = static_cast<int32_t>(static_cast<uint32_t>(nextInt()) >> 1);
            v = bits % n;
        } while (static_cast<int32_t>(static_cast<uint32_t>(bits) - static_cast<uint32_t>(v) + static_cast<uint32_t>(n - 1)) < 0);
        return v;
    }

    double nextDouble() {
        int64_t hi = nextBits(26);
        int64_t lo = nextBits(27);
        return static_cast<double>((hi << 27) + lo) / static_cast<double>(int64_t(1) << 53);
    }

    bool nextBoolean() { return nextBits(1) != 0; }

    /** MutableList.shuffle(random). */
    template <class T>
    void shuffle(std::vector<T>& list) {
        for (size_t i = list.size(); i-- > 1;) {
            size_t j = static_cast<size_t>(nextInt(static_cast<int32_t>(i + 1)));
            std::swap(list[i], list[j]);
        }
    }

    /** list.random(random) */
    template <class T>
    const T& pick(const std::vector<T>& list) {
        if (list.empty()) throw std::runtime_error("Collection is empty.");
        return list[static_cast<size_t>(nextInt(static_cast<int32_t>(list.size())))];
    }

private:
    int32_t x_, y_, z_, w_, v_, addend_;
};

}  // namespace lola
