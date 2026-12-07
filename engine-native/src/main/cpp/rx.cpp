#include "rx.h"

#include <stdexcept>

#include "third_party/srell/srell.hpp"

namespace lola {

struct Rx::Impl {
    srell::u16regex re;
};

/** java.util.regex's \s is ASCII whitespace only; ECMAScript's includes Unicode spaces. */
static U javaWhitespace(const U& p) {
    U out;
    bool inClass = false;
    for (size_t i = 0; i < p.size(); i++) {
        char16_t c = p[i];
        if (c == '\\' && i + 1 < p.size()) {
            char16_t n = p[i + 1];
            if (n == 's') out += inClass ? u"\\t\\n\\v\\f\\r " : u"[\\t\\n\\v\\f\\r ]";
            else if (n == 'S' && !inClass) out += u"[^\\t\\n\\v\\f\\r ]";
            else { out.push_back(c); out.push_back(n); }
            i++;
            continue;
        }
        if (c == '[' && !inClass) inClass = true;
        else if (c == ']' && inClass) inClass = false;
        out.push_back(c);
    }
    return out;
}

Rx::Rx(const U& pattern, bool icase) : impl_(new Impl) {
    U p = pattern;
    if (startsWith(p, u"(?i)")) {
        p = p.substr(4);
        icase = true;
    }
    p = javaWhitespace(p);
    auto flags = srell::regex_constants::ECMAScript;
    if (icase) flags |= srell::regex_constants::icase;
    try {
        impl_->re.assign(p, flags);
    } catch (const std::exception& e) {
        throw std::runtime_error("Bad regex '" + toUtf8(pattern) + "': " + e.what());
    }
}

Rx::Rx(Rx&&) noexcept = default;
Rx::~Rx() = default;

static Match toMatch(const srell::u16smatch& m, const U& s) {
    Match out;
    out.start = static_cast<size_t>(m[0].first - s.begin());
    out.end = static_cast<size_t>(m[0].second - s.begin());
    out.value = s.substr(out.start, out.end - out.start);
    out.groups.reserve(m.size());
    for (size_t i = 0; i < m.size(); i++) out.groups.push_back(m[i].matched ? U(m[i].first, m[i].second) : U());
    return out;
}

bool Rx::containsMatchIn(const U& s) const { return srell::regex_search(s, impl_->re); }

bool Rx::matches(const U& s) const { return srell::regex_match(s, impl_->re); }

std::optional<Match> Rx::find(const U& s, size_t from) const {
    if (from > s.size()) return std::nullopt;
    srell::u16smatch m;
    auto flags = from > 0 ? srell::regex_constants::match_prev_avail : srell::regex_constants::match_default;
    if (!srell::regex_search(s.cbegin() + static_cast<std::ptrdiff_t>(from), s.cend(), m, impl_->re, flags)) return std::nullopt;
    return toMatch(m, s);
}

std::vector<Match> Rx::findAll(const U& s) const {
    std::vector<Match> out;
    size_t pos = 0;
    while (pos <= s.size()) {
        auto m = find(s, pos);
        if (!m) break;
        pos = m->end == m->start ? m->end + 1 : m->end;
        out.push_back(std::move(*m));
    }
    return out;
}

U Rx::replace(const U& s, const std::function<U(const Match&)>& f) const {
    U out;
    size_t last = 0;
    for (const auto& m : findAll(s)) {
        out.append(s, last, m.start - last);
        out += f(m);
        last = m.end;
    }
    out.append(s, last, U::npos);
    return out;
}

U Rx::replace(const U& s, const U& replacement) const {
    return replace(s, [&](const Match& m) {
        U r;
        for (size_t i = 0; i < replacement.size(); i++) {
            char16_t c = replacement[i];
            if (c == '\\' && i + 1 < replacement.size()) {
                r.push_back(replacement[++i]);
            } else if (c == '$' && i + 1 < replacement.size() && isDigit(replacement[i + 1])) {
                size_t g = replacement[++i] - '0';
                // Java takes more digits while they still name an existing group.
                while (i + 1 < replacement.size() && isDigit(replacement[i + 1]) && g * 10 + (replacement[i + 1] - '0') < m.groups.size()) {
                    g = g * 10 + (replacement[++i] - '0');
                }
                if (g >= m.groups.size()) throw std::runtime_error("No group " + std::to_string(g));
                r += m.groups[g];
            } else {
                r.push_back(c);
            }
        }
        return r;
    });
}

U rxEscape(const U& s) {
    U out;
    for (char16_t c : s) {
        if (oneOf(c, u"\\^$.|?*+()[]{}/")) out.push_back('\\');
        out.push_back(c);
    }
    return out;
}

}  // namespace lola
