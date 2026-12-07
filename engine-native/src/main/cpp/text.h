// UTF-16 text helpers with the semantics of the Kotlin standard library on the JVM.
//
// The engine works on std::u16string (like Kotlin/Java strings), so character offsets
// reported to the app (vocabulary highlights) are UTF-16 indices, exactly as in Kotlin.
#pragma once

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace lola {

using U = std::u16string;
using Strings = std::vector<U>;

// ---- encoding
U fromUtf8(const std::string& s);
std::string toUtf8(const U& s);

// ---- characters (Kotlin Char functions)
bool isLetter(char16_t c);
bool isDigit(char16_t c);
inline bool isLetterOrDigit(char16_t c) { return isLetter(c) || isDigit(c); }
bool isUpper(char16_t c);
bool isLower(char16_t c);
bool isWhitespace(char16_t c);
bool isPunctuationCategory(char16_t c);
bool isNonSpacingMark(char16_t c);
inline bool isIsoControl(char16_t c) { return c <= 0x1F || (c >= 0x7F && c <= 0x9F); }
inline bool isHighSurrogate(char16_t c) { return c >= 0xD800 && c <= 0xDBFF; }
char16_t toLowerChar(char16_t c);
char16_t toUpperChar(char16_t c);

// ---- normalization (tokenizers)
U nfd(const U& s);
U stripAccents(const U& s);
U nfkc(const U& s);

// ---- strings
U lower(const U& s);
U upper(const U& s);
/** replaceFirstChar { it.uppercaseChar() } */
U capitalize(const U& s);
U trim(const U& s);
U trimStart(const U& s);
U trimEnd(const U& s);
U trimChars(const U& s, const U& chars);
U trimEndChars(const U& s, const U& chars);
bool isBlank(const U& s);
bool startsWith(const U& s, const U& prefix);
bool endsWith(const U& s, const U& suffix);
bool contains(const U& s, const U& part);
bool containsChar(const U& s, char16_t c);
bool containsIgnoreCase(const U& s, const U& part);
U replaceAll(const U& s, const U& from, const U& to);
U replaceChar(const U& s, char16_t from, char16_t to);
U removeSuffix(const U& s, const U& suffix);
U removePrefix(const U& s, const U& prefix);
U dropLast(const U& s, size_t n);
U drop(const U& s, size_t n);
U take(const U& s, size_t n);
U substringBefore(const U& s, char16_t c);
U substringAfterLast(const U& s, char16_t c);
U substringBeforeLast(const U& s, const U& delim);
/** Kotlin split(delim): keeps empty parts; limit 0 = no limit. */
Strings split(const U& s, const U& delim, size_t limit = 0);
/** Split on any of several delimiters (Kotlin split(a, b)). */
Strings splitAny(const U& s, const Strings& delims);
U join(const Strings& parts, const U& sep);
std::optional<int64_t> toLongOrNull(const U& s);
U fromInt(int64_t v);
std::string num(double v);

/** Kotlin chars-in-string check: c in "aeiou". */
inline bool oneOf(char16_t c, const char16_t* chars) {
    for (const char16_t* p = chars; *p; ++p) if (*p == c) return true;
    return false;
}

}  // namespace lola
