#include "text.h"

#include <algorithm>
#include <cstdio>
#include <unordered_map>

namespace lola {
namespace {
#include "unicode_tables.inc"

template <size_t N>
bool inRanges(const char16_t (&ranges)[N][2], char16_t c) {
    size_t lo = 0, hi = N;
    while (lo < hi) {
        size_t mid = (lo + hi) / 2;
        if (c < ranges[mid][0]) hi = mid;
        else if (c > ranges[mid][1]) lo = mid + 1;
        else return true;
    }
    return false;
}

template <size_t N>
char16_t mapChar(const char16_t (&pairs)[N][2], char16_t c) {
    size_t lo = 0, hi = N;
    while (lo < hi) {
        size_t mid = (lo + hi) / 2;
        if (c < pairs[mid][0]) hi = mid;
        else if (c > pairs[mid][0]) lo = mid + 1;
        else return pairs[mid][1];
    }
    return c;
}

template <size_t N>
const char16_t* lookup(const CharMapping (&table)[N], char16_t c) {
    size_t lo = 0, hi = N;
    while (lo < hi) {
        size_t mid = (lo + hi) / 2;
        if (c < table[mid].key) hi = mid;
        else if (c > table[mid].key) lo = mid + 1;
        else return table[mid].value;
    }
    return nullptr;
}

const std::unordered_map<uint32_t, char16_t>& compositions() {
    static const std::unordered_map<uint32_t, char16_t> map = [] {
        std::unordered_map<uint32_t, char16_t> m;
        for (const auto& c : kCompositions) m[(uint32_t(c.first) << 16) | c.second] = c.composed;
        return m;
    }();
    return map;
}

constexpr int S_BASE = 0xAC00, L_BASE = 0x1100, V_BASE = 0x1161, T_BASE = 0x11A7;
constexpr int T_COUNT = 28, N_COUNT = 588, S_COUNT = 11172;
}  // namespace

// ------------------------------------------------------------------ encoding

U fromUtf8(const std::string& s) {
    U out;
    out.reserve(s.size());
    size_t i = 0;
    while (i < s.size()) {
        unsigned char c = s[i];
        uint32_t cp;
        int extra;
        if (c < 0x80) { cp = c; extra = 0; }
        else if ((c >> 5) == 6) { cp = c & 0x1F; extra = 1; }
        else if ((c >> 4) == 14) { cp = c & 0x0F; extra = 2; }
        else if ((c >> 3) == 30) { cp = c & 0x07; extra = 3; }
        else { out.push_back(0xFFFD); i++; continue; }
        bool ok = true;
        for (int k = 1; k <= extra; k++) {
            if (i + k >= s.size() || (static_cast<unsigned char>(s[i + k]) >> 6) != 2) { ok = false; break; }
            cp = (cp << 6) | (static_cast<unsigned char>(s[i + k]) & 0x3F);
        }
        if (!ok) { out.push_back(0xFFFD); i++; continue; }
        i += extra + 1;
        if (cp >= 0x10000) {
            cp -= 0x10000;
            out.push_back(static_cast<char16_t>(0xD800 + (cp >> 10)));
            out.push_back(static_cast<char16_t>(0xDC00 + (cp & 0x3FF)));
        } else {
            out.push_back(static_cast<char16_t>(cp));
        }
    }
    return out;
}

std::string toUtf8(const U& s) {
    std::string out;
    out.reserve(s.size());
    for (size_t i = 0; i < s.size(); i++) {
        uint32_t cp = s[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < s.size() && s[i + 1] >= 0xDC00 && s[i + 1] <= 0xDFFF) {
            cp = 0x10000 + ((cp - 0xD800) << 10) + (s[i + 1] - 0xDC00);
            i++;
        } else if (cp >= 0xD800 && cp <= 0xDFFF) {
            cp = 0xFFFD;
        }
        if (cp < 0x80) out.push_back(static_cast<char>(cp));
        else if (cp < 0x800) { out.push_back(static_cast<char>(0xC0 | (cp >> 6))); out.push_back(static_cast<char>(0x80 | (cp & 0x3F))); }
        else if (cp < 0x10000) {
            out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        } else {
            out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
            out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
        }
    }
    return out;
}

// ------------------------------------------------------------------ characters

bool isLetter(char16_t c) { return c < 0x80 ? ((c | 0x20) >= 'a' && (c | 0x20) <= 'z') : inRanges(kLetters, c); }
bool isDigit(char16_t c) { return c < 0x80 ? (c >= '0' && c <= '9') : inRanges(kDigits, c); }
bool isUpper(char16_t c) { return c < 0x80 ? (c >= 'A' && c <= 'Z') : inRanges(kUpper, c); }
bool isLower(char16_t c) { return c < 0x80 ? (c >= 'a' && c <= 'z') : inRanges(kLower, c); }
bool isWhitespace(char16_t c) { return inRanges(kWhitespace, c); }
bool isPunctuationCategory(char16_t c) { return inRanges(kPunctuation, c); }
bool isNonSpacingMark(char16_t c) { return inRanges(kNonspacingMarks, c); }
char16_t toLowerChar(char16_t c) {
    if (c < 0x80) return (c >= 'A' && c <= 'Z') ? c + 32 : c;
    if (c == 0x0130) return 'i';  // simple mapping (Char.lowercaseChar)
    return mapChar(kToLower, c);
}
char16_t toUpperChar(char16_t c) { return c < 0x80 ? ((c >= 'a' && c <= 'z') ? c - 32 : c) : mapChar(kToUpper, c); }

// ------------------------------------------------------------------ normalization

U nfd(const U& s) {
    U out;
    out.reserve(s.size() + 8);
    for (char16_t c : s) {
        int si = int(c) - S_BASE;
        if (si >= 0 && si < S_COUNT) {
            out.push_back(static_cast<char16_t>(L_BASE + si / N_COUNT));
            out.push_back(static_cast<char16_t>(V_BASE + (si % N_COUNT) / T_COUNT));
            if (si % T_COUNT != 0) out.push_back(static_cast<char16_t>(T_BASE + si % T_COUNT));
        } else if (const char16_t* d = lookup(kNfd, c)) {
            out += d;
        } else {
            out.push_back(c);
        }
    }
    return out;
}

U stripAccents(const U& s) {
    U d = nfd(s), out;
    out.reserve(d.size());
    for (char16_t c : d) if (!isNonSpacingMark(c)) out.push_back(c);
    return out;
}

U nfkc(const U& s) {
    U mapped;
    for (char16_t c : s) {
        if (const char16_t* m = lookup(kNfkc, c)) mapped += m;
        else mapped.push_back(c);
    }
    U out;
    const auto& comp = compositions();
    for (char16_t c : mapped) {
        if (!out.empty()) {
            char16_t last = out.back();
            auto it = comp.find((uint32_t(last) << 16) | c);
            if (it != comp.end()) { out.back() = it->second; continue; }
            int l = int(last) - L_BASE, v = int(c) - V_BASE;
            if (l >= 0 && l < 19 && v >= 0 && v < 21) { out.back() = static_cast<char16_t>(S_BASE + (l * 21 + v) * T_COUNT); continue; }
            int ls = int(last) - S_BASE, t = int(c) - T_BASE;
            if (ls >= 0 && ls < S_COUNT && ls % T_COUNT == 0 && t > 0 && t < T_COUNT) { out.back() = static_cast<char16_t>(last + t); continue; }
        }
        out.push_back(c);
    }
    return out;
}

// ------------------------------------------------------------------ strings

U lower(const U& s) {
    U out;
    out.reserve(s.size());
    for (char16_t c : s) {
        if (c == 0x0130) out += u"i̇";  // String.lowercase(): full mapping of dotted capital I
        else out.push_back(toLowerChar(c));
    }
    return out;
}

U upper(const U& s) {
    U out(s);
    for (auto& c : out) c = toUpperChar(c);
    return out;
}

U capitalize(const U& s) {
    if (s.empty()) return s;
    U out(s);
    out[0] = toUpperChar(out[0]);
    return out;
}

U trim(const U& s) {
    size_t a = 0, b = s.size();
    while (a < b && isWhitespace(s[a])) a++;
    while (b > a && isWhitespace(s[b - 1])) b--;
    return s.substr(a, b - a);
}

U trimStart(const U& s) {
    size_t a = 0;
    while (a < s.size() && isWhitespace(s[a])) a++;
    return s.substr(a);
}

U trimEnd(const U& s) {
    size_t b = s.size();
    while (b > 0 && isWhitespace(s[b - 1])) b--;
    return s.substr(0, b);
}

U trimChars(const U& s, const U& chars) {
    size_t a = 0, b = s.size();
    while (a < b && chars.find(s[a]) != U::npos) a++;
    while (b > a && chars.find(s[b - 1]) != U::npos) b--;
    return s.substr(a, b - a);
}

U trimEndChars(const U& s, const U& chars) {
    size_t b = s.size();
    while (b > 0 && chars.find(s[b - 1]) != U::npos) b--;
    return s.substr(0, b);
}

bool isBlank(const U& s) {
    for (char16_t c : s) if (!isWhitespace(c)) return false;
    return true;
}

bool startsWith(const U& s, const U& p) { return s.size() >= p.size() && s.compare(0, p.size(), p) == 0; }
bool endsWith(const U& s, const U& p) { return s.size() >= p.size() && s.compare(s.size() - p.size(), p.size(), p) == 0; }
bool contains(const U& s, const U& part) { return s.find(part) != U::npos; }
bool containsChar(const U& s, char16_t c) { return s.find(c) != U::npos; }
bool containsIgnoreCase(const U& s, const U& part) { return lower(s).find(lower(part)) != U::npos; }

U replaceAll(const U& s, const U& from, const U& to) {
    if (from.empty()) return s;
    U out;
    size_t pos = 0;
    while (true) {
        size_t k = s.find(from, pos);
        if (k == U::npos) break;
        out.append(s, pos, k - pos);
        out += to;
        pos = k + from.size();
    }
    out.append(s, pos, U::npos);
    return out;
}

U replaceChar(const U& s, char16_t from, char16_t to) {
    U out(s);
    for (auto& c : out) if (c == from) c = to;
    return out;
}

U removeSuffix(const U& s, const U& suffix) { return endsWith(s, suffix) ? s.substr(0, s.size() - suffix.size()) : s; }
U removePrefix(const U& s, const U& prefix) { return startsWith(s, prefix) ? s.substr(prefix.size()) : s; }
U dropLast(const U& s, size_t n) { return n >= s.size() ? U() : s.substr(0, s.size() - n); }
U drop(const U& s, size_t n) { return n >= s.size() ? U() : s.substr(n); }
U take(const U& s, size_t n) { return s.substr(0, std::min(n, s.size())); }

U substringBefore(const U& s, char16_t c) {
    size_t k = s.find(c);
    return k == U::npos ? s : s.substr(0, k);
}

U substringAfterLast(const U& s, char16_t c) {
    size_t k = s.rfind(c);
    return k == U::npos ? s : s.substr(k + 1);
}

U substringBeforeLast(const U& s, const U& delim) {
    size_t k = s.rfind(delim);
    return k == U::npos ? s : s.substr(0, k);
}

Strings split(const U& s, const U& delim, size_t limit) {
    Strings out;
    size_t pos = 0;
    while (true) {
        if (limit != 0 && out.size() == limit - 1) break;
        size_t k = s.find(delim, pos);
        if (k == U::npos) break;
        out.push_back(s.substr(pos, k - pos));
        pos = k + delim.size();
    }
    out.push_back(s.substr(pos));
    return out;
}

Strings splitAny(const U& s, const Strings& delims) {
    Strings out;
    size_t pos = 0, start = 0;
    while (pos < s.size()) {
        bool hit = false;
        for (const auto& d : delims) {
            if (!d.empty() && s.compare(pos, d.size(), d) == 0) {
                out.push_back(s.substr(start, pos - start));
                pos += d.size();
                start = pos;
                hit = true;
                break;
            }
        }
        if (!hit) pos++;
    }
    out.push_back(s.substr(start));
    return out;
}

U join(const Strings& parts, const U& sep) {
    U out;
    for (size_t i = 0; i < parts.size(); i++) {
        if (i) out += sep;
        out += parts[i];
    }
    return out;
}

std::optional<int64_t> toLongOrNull(const U& s) {
    if (s.empty()) return std::nullopt;
    size_t i = 0;
    bool neg = false;
    if (s[0] == '-' || s[0] == '+') {
        if (s.size() == 1) return std::nullopt;
        neg = s[0] == '-';
        i = 1;
    }
    int64_t v = 0;
    for (; i < s.size(); i++) {
        if (s[i] < '0' || s[i] > '9') return std::nullopt;
        if (v > (INT64_MAX - (s[i] - '0')) / 10) return std::nullopt;
        v = v * 10 + (s[i] - '0');
    }
    return neg ? -v : v;
}

U fromInt(int64_t v) { return fromUtf8(std::to_string(v)); }

std::string num(double v) {
    char buf[32];
    std::snprintf(buf, sizeof buf, "%.4f", v);
    return buf;
}

}  // namespace lola
