// Regular expressions with the behaviour the Kotlin engine relies on (java.util.regex), on
// UTF-16 strings, backed by SRELL (ECMAScript syntax with lookbehind and \p{..}).
#pragma once

#include <functional>
#include <memory>
#include <optional>

#include "text.h"

namespace lola {

struct Match {
    U value;
    size_t start = 0;
    size_t end = 0;
    /** groups[0] is the whole match; unmatched groups are empty (Kotlin groupValues). */
    Strings groups;
};

class Rx {
public:
    /** A leading "(?i)" is accepted and turned into the icase flag. */
    explicit Rx(const U& pattern, bool icase = false);
    explicit Rx(const char16_t* pattern, bool icase = false) : Rx(U(pattern), icase) {}
    Rx(const Rx&) = delete;
    Rx& operator=(const Rx&) = delete;
    Rx(Rx&&) noexcept;
    ~Rx();

    bool containsMatchIn(const U& s) const;
    /** Whole-string match (Kotlin Regex.matches). */
    bool matches(const U& s) const;
    std::optional<Match> find(const U& s, size_t from = 0) const;
    std::vector<Match> findAll(const U& s) const;
    U replace(const U& s, const std::function<U(const Match&)>& f) const;
    /** Replacement text with $n group references (java.util.regex.Matcher.replaceAll). */
    U replace(const U& s, const U& replacement) const;

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
};

/** Pattern text matching [s] literally (Kotlin Regex.escape). */
U rxEscape(const U& s);

}  // namespace lola
