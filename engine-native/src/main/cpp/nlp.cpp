#include "nlp.h"

#include <algorithm>

namespace lola {

namespace {
USet lowerSet(const Strings& words) {
    USet out;
    for (const auto& w : words) out.insert(lower(w));
    return out;
}

std::unordered_map<U, U> lowerKeys(const OMap<U>& m) {
    std::unordered_map<U, U> out;
    for (const auto& [k, v] : m) out[lower(k)] = v;
    return out;
}

USet makeSet(std::initializer_list<const char16_t*> words) {
    USet s;
    for (auto* w : words) s.insert(w);
    return s;
}

USet unite(std::initializer_list<const USet*> sets) {
    USet out;
    for (auto* s : sets) out.insert(s->begin(), s->end());
    return out;
}
}  // namespace

// ================================================================== Lexicon

const USet& Lexicon::SUBJECT_PRONOUNS() { static const USet s = makeSet({u"i", u"you", u"he", u"she", u"it", u"we", u"they"}); return s; }
const USet& Lexicon::THIRD_SINGULAR_PRONOUNS() { static const USet s = makeSet({u"he", u"she", u"it"}); return s; }
const USet& Lexicon::OBJECT_PRONOUNS() { static const USet s = makeSet({u"me", u"him", u"her", u"us", u"them"}); return s; }
const USet& Lexicon::POSSESSIVES() { static const USet s = makeSet({u"my", u"your", u"his", u"her", u"its", u"our", u"their"}); return s; }
const USet& Lexicon::ARTICLES() { static const USet s = makeSet({u"a", u"an", u"the"}); return s; }
const USet& Lexicon::DETERMINERS() {
    static const USet s = makeSet({u"this", u"that", u"these", u"those", u"some", u"any", u"every", u"each", u"no", u"another",
                                   u"many", u"much", u"few", u"several", u"all", u"both", u"either", u"neither", u"other", u"more", u"most", u"less", u"enough"});
    return s;
}
const USet& Lexicon::PREPOSITIONS() {
    static const USet s = makeSet({u"in", u"on", u"at", u"to", u"for", u"with", u"about", u"from", u"of", u"by", u"into", u"onto", u"over", u"under",
                                   u"after", u"before", u"during", u"between", u"through", u"without", u"around", u"near", u"behind", u"across",
                                   u"against", u"along", u"among", u"since", u"until", u"till", u"toward", u"towards", u"upon", u"within", u"like"});
    return s;
}
const USet& Lexicon::CONJUNCTIONS() {
    static const USet s = makeSet({u"and", u"but", u"or", u"so", u"because", u"if", u"when", u"while", u"although", u"though", u"than", u"unless", u"since", u"as"});
    return s;
}
const USet& Lexicon::MODALS() { static const USet s = makeSet({u"can", u"could", u"will", u"would", u"shall", u"should", u"may", u"might", u"must"}); return s; }
const USet& Lexicon::BE_FORMS() { static const USet s = makeSet({u"be", u"am", u"is", u"are", u"was", u"were", u"been", u"being"}); return s; }
const USet& Lexicon::HAVE_FORMS() { static const USet s = makeSet({u"have", u"has", u"had", u"having"}); return s; }
const USet& Lexicon::DO_FORMS() { static const USet s = makeSet({u"do", u"does", u"did"}); return s; }
const USet& Lexicon::WH_WORDS() { static const USet s = makeSet({u"what", u"where", u"when", u"why", u"who", u"whom", u"whose", u"which", u"how"}); return s; }
const std::unordered_map<U, int>& Lexicon::NUMBER_WORDS() {
    static const std::unordered_map<U, int> m = {
        {u"one", 1}, {u"two", 2}, {u"three", 3}, {u"four", 4}, {u"five", 5}, {u"six", 6}, {u"seven", 7},
        {u"eight", 8}, {u"nine", 9}, {u"ten", 10}, {u"eleven", 11}, {u"twelve", 12}, {u"twenty", 20},
        {u"hundred", 100}, {u"thousand", 1000},
    };
    return m;
}

Lexicon::Lexicon(const LexiconDef& def) {
    verbs = lowerSet(def.verbs);
    for (const auto& row : def.irregular) verbs.insert(lower(row.at(0)));
    Strings countable = def.nouns;
    countable.insert(countable.end(), def.jobs.begin(), def.jobs.end());
    countableNouns = lowerSet(countable);
    uncountableNouns = lowerSet(def.uncountable);
    nouns = unite({&countableNouns, &uncountableNouns});
    adjectives = lowerSet(def.adjectives);
    positive = lowerSet(def.positive);
    negative = lowerSet(def.negative);
    static const USet extra = makeSet({u"not", u"very", u"really", u"too", u"also", u"just", u"so", u"yes", u"no", u"yeah", u"ok", u"okay", u"um", u"uh"});
    USet fw = unite({&SUBJECT_PRONOUNS(), &OBJECT_PRONOUNS(), &POSSESSIVES(), &ARTICLES(), &DETERMINERS(), &PREPOSITIONS(),
                     &CONJUNCTIONS(), &MODALS(), &BE_FORMS(), &HAVE_FORMS(), &DO_FORMS(), &extra});
    stopwords = lowerSet(def.stopwords);
    stopwords.insert(fw.begin(), fw.end());
    contractions = lowerKeys(def.contractions);
    misspellings = lowerKeys(def.misspellings);
    jobs = lowerSet(def.jobs);
    verbNouns = lowerSet(def.verbNouns);
    anExceptions = lowerSet(def.anExceptions);
    aExceptions = lowerSet(def.aExceptions);
    for (const auto& row : def.irregular) {
        Strings r;
        for (const auto& w : row) r.push_back(lower(w));
        irregular.push_back(std::move(r));
    }
    for (const auto& [k, v] : def.irregularPlurals) irregularPlurals.put(lower(k), v);
    if (auto* p = def.evaluative.get(u"positive")) evaluativePositive = lowerSet(*p);
    if (auto* n = def.evaluative.get(u"negative")) evaluativeNegative = lowerSet(*n);
}

// ================================================================== Morphology

namespace {
const USet& BE_MAP() { static const USet s = makeSet({u"am", u"is", u"are", u"was", u"were", u"been", u"being", u"be"}); return s; }
const USet& DOUBLING() {
    static const USet s = makeSet({u"begin", u"prefer", u"refer", u"occur", u"admit", u"commit", u"forget", u"permit", u"regret",
                                   u"control", u"upset", u"submit", u"equip", u"omit", u"transfer", u"compel", u"propel", u"patrol"});
    return s;
}
U lastChar(const U& s) { return s.substr(s.size() - 1); }
}  // namespace

Morphology::Morphology(const Lexicon& lexicon) : lexicon_(lexicon) {
    for (const auto& [plural, singular] : lexicon.irregularPlurals) pluralToSingular_[singular] = plural;
    for (const auto& row : lexicon.irregular) {
        if (row.size() < 3) continue;
        const U& base = row[0];
        const U& past = row[1];
        const U& pp = row[2];
        Strings pasts = split(past, u"/");
        Strings pps = split(pp, u"/");
        irregularPast_[base] = pasts.front();
        irregularPP_[base] = pps.front();
        for (const auto& p : pasts) if (!pastToBase_.count(p)) pastToBase_[p] = base;
        for (const auto& p : pps) if (!ppToBase_.count(p)) ppToBase_[p] = base;
    }
}

bool Morphology::isVowel(char16_t c) { return oneOf(toLowerChar(c), u"aeiou"); }

int Morphology::syllables(const U& word) {
    int count = 0;
    bool prevVowel = false;
    for (char16_t c : lower(word)) {
        bool v = isVowel(c) || c == 'y';
        if (v && !prevVowel) count++;
        prevVowel = v;
    }
    if (endsWith(word, u"e") && count > 1 && !endsWith(word, u"le")) count--;
    return std::max(count, 1);
}

U Morphology::thirdPerson(const U& base) const {
    if (base == u"be") return u"is";
    if (base == u"have") return u"has";
    if (base == u"do") return u"does";
    if (base == u"go") return u"goes";
    if (endsWith(base, u"y") && base.size() > 1 && !isVowel(base[base.size() - 2])) return dropLast(base, 1) + u"ies";
    if (endsWith(base, u"s") || endsWith(base, u"x") || endsWith(base, u"z") || endsWith(base, u"ch") ||
        endsWith(base, u"sh") || endsWith(base, u"o"))
        return base + u"es";
    return base + u"s";
}

U Morphology::past(const U& base) const {
    if (base == u"be") return u"was";
    auto it = irregularPast_.find(base);
    return it != irregularPast_.end() ? it->second : regularPast(base);
}

U Morphology::pastParticiple(const U& base) const {
    auto it = irregularPP_.find(base);
    return it != irregularPP_.end() ? it->second : regularPast(base);
}

U Morphology::ing(const U& base) const {
    if (base == u"be") return u"being";
    if (endsWith(base, u"ie")) return dropLast(base, 2) + u"ying";
    if (endsWith(base, u"ee") || endsWith(base, u"ye") || endsWith(base, u"oe")) return base + u"ing";
    if (endsWith(base, u"e") && base.size() > 2) return dropLast(base, 1) + u"ing";
    if (shouldDouble(base)) return base + lastChar(base) + u"ing";
    return base + u"ing";
}

U Morphology::regularPast(const U& base) const {
    if (endsWith(base, u"e")) return base + u"d";
    if (endsWith(base, u"y") && base.size() > 1 && !isVowel(base[base.size() - 2])) return dropLast(base, 1) + u"ied";
    if (shouldDouble(base)) return base + lastChar(base) + u"ed";
    return base + u"ed";
}

bool Morphology::shouldDouble(const U& base) const {
    if (DOUBLING().count(base)) return true;
    if (base.size() < 3) return false;
    char16_t c = base.back();
    if (isVowel(c) || oneOf(c, u"wxy")) return false;
    if (!isVowel(base[base.size() - 2]) || isVowel(base[base.size() - 3])) return false;
    return syllables(base) == 1;
}

U Morphology::inflectPhrase(const U& phrase, const std::function<U(const U&)>& form) const {
    Strings parts = split(trim(phrase), u" ", 2);
    return parts.size() == 1 ? form(parts[0]) : form(parts[0]) + u" " + parts[1];
}

U Morphology::plural(const U& noun) const {
    U n = lower(noun);
    if (const U* p = lexicon_.irregularPlurals.get(n)) return *p;
    if (lexicon_.uncountableNouns.count(n)) return n;
    if (endsWith(n, u"y") && n.size() > 1 && !isVowel(n[n.size() - 2])) return dropLast(n, 1) + u"ies";
    if (endsWith(n, u"s") || endsWith(n, u"x") || endsWith(n, u"z") || endsWith(n, u"ch") || endsWith(n, u"sh")) return n + u"es";
    if (endsWith(n, u"fe") && !in(n, {u"cafe", u"safe"})) return dropLast(n, 2) + u"ves";
    if (in(n, {u"leaf", u"wolf", u"half", u"shelf", u"loaf", u"thief"})) return dropLast(n, 1) + u"ves";
    if (endsWith(n, u"o") && in(n, {u"potato", u"tomato", u"hero", u"echo"})) return n + u"es";
    return n + u"s";
}

Opt Morphology::singular(const U& word) const {
    U w = lower(word);
    auto it = pluralToSingular_.find(w);
    if (it != pluralToSingular_.end()) return it->second;
    if (w.size() < 3 || !endsWith(w, u"s") || endsWith(w, u"ss") || endsWith(w, u"us") || endsWith(w, u"is")) return std::nullopt;
    Strings candidates;
    if (endsWith(w, u"ies")) candidates.push_back(dropLast(w, 3) + u"y");
    if (endsWith(w, u"ves")) {
        candidates.push_back(dropLast(w, 3) + u"f");
        candidates.push_back(dropLast(w, 3) + u"fe");
    }
    if (endsWith(w, u"es")) candidates.push_back(dropLast(w, 2));
    candidates.push_back(dropLast(w, 1));
    for (const auto& c : candidates) if (lexicon_.nouns.count(c)) return c;
    return std::nullopt;
}

Opt Morphology::verbLemma(const U& word) const {
    U w = lower(word);
    if (BE_MAP().count(w)) return U(u"be");
    if (w == u"has" || w == u"had" || w == u"having") return U(u"have");
    if (w == u"does" || w == u"did" || w == u"done") return U(u"do");
    if (lexicon_.verbs.count(w)) return w;
    if (auto it = pastToBase_.find(w); it != pastToBase_.end()) return it->second;
    if (auto it = ppToBase_.find(w); it != ppToBase_.end()) return it->second;
    Strings c;
    if (endsWith(w, u"ying")) {
        c.push_back(dropLast(w, 4) + u"ie");
        c.push_back(dropLast(w, 3));
    } else if (endsWith(w, u"ing")) {
        U stem = dropLast(w, 3);
        c.push_back(stem);
        c.push_back(stem + u"e");
        if (stem.size() > 2 && stem.back() == stem[stem.size() - 2]) c.push_back(dropLast(stem, 1));
    } else if (endsWith(w, u"ied")) {
        c.push_back(dropLast(w, 3) + u"y");
    } else if (endsWith(w, u"ed")) {
        U stem = dropLast(w, 2);
        c.push_back(stem);
        c.push_back(dropLast(w, 1));
        if (stem.size() > 2 && stem.back() == stem[stem.size() - 2]) c.push_back(dropLast(stem, 1));
    } else if (endsWith(w, u"ies")) {
        c.push_back(dropLast(w, 3) + u"y");
    } else if (endsWith(w, u"es")) {
        c.push_back(dropLast(w, 2));
        c.push_back(dropLast(w, 1));
    } else if (endsWith(w, u"s")) {
        c.push_back(dropLast(w, 1));
    }
    for (const auto& x : c) if (lexicon_.verbs.count(x)) return x;
    return std::nullopt;
}

bool Morphology::isThirdPersonForm(const U& word) const {
    U w = lower(word);
    Opt lemma = verbLemma(w);
    if (!lemma) return false;
    return *lemma != w && thirdPerson(*lemma) == w;
}

bool Morphology::isPastForm(const U& word) const {
    U w = lower(word);
    if (w == u"was" || w == u"were") return true;
    Opt lemma = verbLemma(w);
    if (!lemma) return false;
    return (*lemma != w && past(*lemma) == w) || pastToBase_.count(w);
}

bool Morphology::isPastParticipleForm(const U& word) const {
    U w = lower(word);
    Opt lemma = verbLemma(w);
    if (!lemma) return false;
    return (*lemma != w && pastParticiple(*lemma) == w) || ppToBase_.count(w);
}

bool Morphology::isIngForm(const U& word) const {
    U w = lower(word);
    if (!endsWith(w, u"ing")) return false;
    Opt lemma = verbLemma(w);
    return lemma && *lemma != w;
}

U Morphology::lemma(const U& word) const {
    U w = lower(word);
    if (lexicon_.nouns.count(w) || lexicon_.adjectives.count(w)) {
        Opt s = singular(w);
        return s ? *s : w;
    }
    if (Opt v = verbLemma(w)) return *v;
    if (Opt s = singular(w)) return *s;
    if (w.size() > 4 && endsWith(w, u"s") && !endsWith(w, u"ss") && !endsWith(w, u"us") && !endsWith(w, u"is")) {
        return endsWith(w, u"ies") ? dropLast(w, 3) + u"y" : dropLast(w, 1);
    }
    return w;
}

U Morphology::indefiniteArticle(const U& word) const {
    U w = trimStart(lower(word));
    U first;
    for (char16_t c : w) {
        if (!isLetterOrDigit(c)) break;
        first.push_back(c);
    }
    if (first.empty()) return u"a";
    for (const auto& e : lexicon_.aExceptions) if (startsWith(first, e)) return u"a";
    for (const auto& e : lexicon_.anExceptions) if (startsWith(first, e)) return u"an";
    bool allUpper = true;
    for (char16_t c : first) if (!isUpper(c)) allUpper = false;
    if (first.size() == 1 || allUpper) return oneOf(first[0], u"aefhilmnorsx") ? u"an" : u"a";
    return isVowel(first[0]) ? u"an" : u"a";
}

// ================================================================== Tokenizer

Token::Token(U t, int s, int e) : text(std::move(t)), start(s), end(e) {
    lower = lola::lower(text);
    isWord = (!text.empty() && isLetter(text[0])) || (text.size() > 1 && text[0] == '\'' && isLetter(text[1]));
    isNumber = !text.empty() && isDigit(text[0]);
    isPunct = !isWord && !isNumber;
}

namespace Tokenizer {

U cleanQuotes(const U& text) {
    U out(text);
    for (auto& c : out) {
        if (c == 0x2019 || c == 0x2018) c = '\'';
        else if (c == 0x201C || c == 0x201D) c = '"';
    }
    return out;
}

std::vector<Token> tokenize(const U& text) {
    static const Rx TOKEN(uR"([A-Za-z]+(?:'[A-Za-z]+)*|\d+(?:[.,:]\d+)*|[^\sA-Za-z\d])");
    std::vector<Token> out;
    for (const auto& m : TOKEN.findAll(text)) out.emplace_back(m.value, static_cast<int>(m.start), static_cast<int>(m.end));
    return out;
}

Strings words(const U& text) {
    Strings out;
    for (const auto& t : tokenize(text)) if (t.isWord || t.isNumber) out.push_back(t.lower);
    return out;
}

Strings sentences(const U& text) {
    Strings result;
    U sb;
    for (size_t i = 0; i < text.size(); i++) {
        char16_t c = text[i];
        sb.push_back(c);
        bool closesAfterPunct = (c == '"' || c == 0x201D || c == ')') && i > 0 && oneOf(text[i - 1], u".!?");
        if (c == '.' || c == '!' || c == '?' || closesAfterPunct) {
            if (i + 1 >= text.size() || isWhitespace(text[i + 1])) {
                if (!isBlank(sb)) result.push_back(trim(sb));
                sb.clear();
            }
        }
    }
    if (!isBlank(sb)) result.push_back(trim(sb));
    return result;
}

}  // namespace Tokenizer

U TextNormalizer::normalize(const U& text) const {
    static const Rx spaces(uR"(\s+)");
    static const Rx beforePunct(uR"(\s+([.,!?;:]))");
    U t = lower(Tokenizer::cleanQuotes(text));
    t = trim(spaces.replace(t, U(u" ")));
    Strings words;
    for (const auto& tok : Tokenizer::tokenize(t)) {
        const U& w = tok.lower;
        auto c = lexicon_.contractions.find(w);
        if (c != lexicon_.contractions.end()) words.push_back(c->second);
        else if (endsWith(w, u"n't")) words.push_back(removeSuffix(w, u"n't") + u" not");
        else if (endsWith(w, u"'re")) words.push_back(removeSuffix(w, u"'re") + u" are");
        else if (endsWith(w, u"'ve")) words.push_back(removeSuffix(w, u"'ve") + u" have");
        else if (endsWith(w, u"'ll")) words.push_back(removeSuffix(w, u"'ll") + u" will");
        else if (endsWith(w, u"'m")) words.push_back(removeSuffix(w, u"'m") + u" am");
        else if (endsWith(w, u"'d")) words.push_back(removeSuffix(w, u"'d") + u" would");
        else if (endsWith(w, u"'s")) words.push_back(removeSuffix(w, u"'s") + u" 's");
        else if (auto m = lexicon_.misspellings.find(w); m != lexicon_.misspellings.end()) words.push_back(m->second);
        else words.push_back(w);
    }
    U joined = replaceAll(join(words, u" "), u" 's", u"'s");
    return trim(beforePunct.replace(joined, U(u"$1")));
}

// ================================================================== Sentiment

Sentiment SentimentAnalyzer::analyze(const Strings& w) const {
    static const USet negators = makeSet({u"not", u"never", u"no", u"nothing", u"hardly", u"cannot"});
    static const USet intensifiers = makeSet({u"very", u"really", u"so", u"super", u"extremely", u"totally", u"absolutely", u"incredibly", u"quite"});
    double score = 0;
    int hits = 0;
    for (size_t i = 0; i < w.size(); i++) {
        U lemma = morph_.lemma(w[i]);
        double base;
        if (lexicon_.positive.count(w[i]) || lexicon_.positive.count(lemma)) base = 1.0;
        else if (lexicon_.negative.count(w[i]) || lexicon_.negative.count(lemma)) base = -1.0;
        else continue;
        double value = base;
        size_t from = i >= 3 ? i - 3 : 0;
        bool negated = false;
        for (size_t k = from; k < i; k++) if (negators.count(w[k])) negated = true;
        if (negated) value = -value * 0.7;
        if (i > from && intensifiers.count(w[i - 1])) value *= 1.5;
        score += value;
        hits++;
    }
    Sentiment s;
    s.score = score;
    s.mood = score >= 0.5 ? Mood::POSITIVE : score <= -0.5 ? Mood::NEGATIVE : Mood::NEUTRAL;
    s.intensity = hits == 0 ? 0.0 : std::abs(score) / hits;
    return s;
}

// ================================================================== POS tagger

namespace {
const USet& ADVERBS() {
    static const USet s = makeSet({
        u"very", u"really", u"so", u"too", u"also", u"just", u"always", u"usually", u"often", u"sometimes", u"rarely",
        u"seldom", u"ever", u"already", u"still", u"yet", u"soon", u"now", u"then", u"today", u"tonight", u"tomorrow",
        u"yesterday", u"here", u"there", u"again", u"almost", u"quite", u"pretty", u"rather", u"maybe", u"perhaps",
        u"together", u"alone", u"abroad", u"home", u"away", u"back", u"later", u"once", u"twice", u"much", u"well", u"even",
        u"only", u"actually", u"probably", u"definitely", u"especially", u"recently", u"lately",
    });
    return s;
}
}  // namespace

std::vector<TaggedToken> PosTagger::tag(const std::vector<Token>& tokens) const {
    std::vector<TaggedToken> out;
    out.reserve(tokens.size());
    for (size_t i = 0; i < tokens.size(); i++) {
        const TaggedToken* prev = out.empty() ? nullptr : &out.back();
        const Token* next = i + 1 < tokens.size() ? &tokens[i + 1] : nullptr;
        TaggedToken t = tagOne(tokens[i], prev, next, i == 0 || tokens[i - 1].isPunct);
        out.push_back(std::move(t));
    }
    return out;
}

std::vector<Token> PosTagger::splitClitics(const std::vector<Token>& tokens) const {
    static const Rx clitic(uR"(.+'(m|re|s|ve|ll|d)$)");
    std::vector<Token> out;
    out.reserve(tokens.size() + 4);
    for (const auto& t : tokens) {
        const U& w = t.lower;
        int cut = -1;
        if (endsWith(w, u"n't") && w.size() > 3) cut = static_cast<int>(t.text.size()) - 3;
        else if (clitic.matches(w)) cut = static_cast<int>(w.rfind('\''));
        if (cut <= 0) {
            out.push_back(t);
            continue;
        }
        out.emplace_back(t.text.substr(0, cut), t.start, t.start + cut);
        out.emplace_back(t.text.substr(cut), t.start + cut, t.end);
    }
    return out;
}

TaggedToken PosTagger::tagOne(const Token& tok, const TaggedToken* prev, const Token* next, bool sentenceStart) const {
    const U& w = tok.lower;
    auto T = [&](Pos p, const U& lemma, VerbForm f = VerbForm::NONE) { return TaggedToken{tok, p, lemma, f}; };
    if (tok.isPunct) return T(Pos::PUNCT, w);
    if (tok.isNumber || Lexicon::NUMBER_WORDS().count(w)) return T(Pos::NUM, w);
    bool nextIsNt = next && next->lower == u"n't";
    if (w == u"n't") return T(Pos::NEG, u"not");
    if (w == u"'m") return T(Pos::BE, u"be", VerbForm::BASE);
    if (w == u"'re") return T(Pos::BE, u"be", VerbForm::BASE);
    if (w == u"'ve") return T(Pos::HAVE, u"have", VerbForm::BASE);
    if (w == u"'ll") return T(Pos::MODAL, u"will");
    if (w == u"'d") return T(Pos::MODAL, u"would");
    if (w == u"'s") {
        if (prev && in(prev->lower(), {u"he", u"she", u"it", u"that", u"what", u"there", u"where", u"who", u"how", u"here"}))
            return T(Pos::BE, u"be", VerbForm::THIRD);
        return T(Pos::POSS, u"'s");
    }
    if (w == u"ca" && nextIsNt) return T(Pos::MODAL, u"can");
    if (w == u"wo" && nextIsNt) return T(Pos::MODAL, u"will");
    if (w == u"sha" && nextIsNt) return T(Pos::MODAL, u"shall");

    if (endsWith(w, u"n't")) {
        U head = removeSuffix(w, u"n't");
        if (head == u"ca") head = u"can";
        else if (head == u"wo") head = u"will";
        if (Lexicon::MODALS().count(head)) return T(Pos::MODAL, head);
        if (Lexicon::DO_FORMS().count(head)) return T(Pos::DO, u"do", formOfAux(head));
        if (Lexicon::HAVE_FORMS().count(head)) return T(Pos::HAVE, u"have", formOfAux(head));
        return T(Pos::BE, u"be", formOfAux(head));
    }
    if (in(w, {u"i'm", u"you're", u"we're", u"they're", u"he's", u"she's", u"it's", u"that's"})) return T(Pos::PRON, substringBefore(w, '\''));
    if (w == u"to") return T(Pos::TO, w);
    if (w == u"not" || w == u"never") return T(Pos::NEG, w);
    if (in(w, {u"yes", u"no", u"yeah", u"ok", u"okay", u"oh", u"wow", u"hi", u"hello", u"hey", u"well", u"um", u"uh"})) {
        if (!(w == u"no" && next && next->isWord && !sentenceStart)) return T(Pos::INTERJ, w);
    }
    if (w == u"her") {
        bool nextIsNominal = next && next->isWord && (lexicon_.nouns.count(next->lower) || lexicon_.adjectives.count(next->lower));
        return T(nextIsNominal ? Pos::POSS : Pos::PRON, w);
    }
    if (Lexicon::SUBJECT_PRONOUNS().count(w) || Lexicon::OBJECT_PRONOUNS().count(w) ||
        (in(w, {u"this", u"that"}) && (!next || next->isPunct || Lexicon::BE_FORMS().count(next->lower) || Lexicon::MODALS().count(next->lower))))
        return T(Pos::PRON, w);
    if (Lexicon::POSSESSIVES().count(w)) return T(Pos::POSS, w);
    if (Lexicon::ARTICLES().count(w)) return T(Pos::ART, w);
    if (Lexicon::WH_WORDS().count(w)) return T(Pos::WH, w);
    if (Lexicon::MODALS().count(w) && !(w == u"may" && isUpper(tok.text[0]) && !sentenceStart)) return T(Pos::MODAL, w);
    if (Lexicon::BE_FORMS().count(w)) return T(Pos::BE, u"be", formOfAux(w));
    if (Lexicon::HAVE_FORMS().count(w)) return T(Pos::HAVE, u"have", formOfAux(w));
    if (Lexicon::DO_FORMS().count(w)) return T(Pos::DO, u"do", formOfAux(w));
    if (Lexicon::DETERMINERS().count(w)) return T(Pos::DET, w);
    if (Lexicon::PREPOSITIONS().count(w) && w != u"like") return T(Pos::PREP, w);
    if (Lexicon::CONJUNCTIONS().count(w)) return T(Pos::CONJ, w);

    Opt verbLemma = morph_.verbLemma(w);
    Opt singular = morph_.singular(w);
    bool isNounWord = lexicon_.nouns.count(w) || singular.has_value();
    bool isAdj = lexicon_.adjectives.count(w) != 0;
    bool hasPrev = prev != nullptr;
    Pos prevPos = hasPrev ? prev->pos : Pos::PUNCT;

    bool nominalContext = hasPrev && (prevPos == Pos::ART || prevPos == Pos::DET || prevPos == Pos::POSS || prevPos == Pos::NUM ||
                                      (prevPos == Pos::ADJ && prev->lemma != u"like"));
    bool verbalContext = hasPrev && ((prevPos == Pos::PRON && (Lexicon::SUBJECT_PRONOUNS().count(prev->lower()) || prev->lower() == u"i'm")) ||
                                     prevPos == Pos::MODAL || prevPos == Pos::TO || prevPos == Pos::DO || prevPos == Pos::NEG);

    if (verbLemma && (verbalContext || (!nominalContext && !isNounWord && !isAdj))) return T(Pos::VERB, *verbLemma, verbForm(w, *verbLemma));
    if (isAdj && !(nominalContext && isNounWord && !(next && next->isWord))) return T(Pos::ADJ, w);
    if (isNounWord) return T(Pos::NOUN, singular ? *singular : w);
    if (verbLemma) return T(Pos::VERB, *verbLemma, verbForm(w, *verbLemma));
    if (endsWith(w, u"ly") && w.size() > 4) return T(Pos::ADV, w);
    if (ADVERBS().count(w)) return T(Pos::ADV, w);
    if (isUpper(tok.text[0]) && !sentenceStart) return T(Pos::PROPER, w);
    return T(Pos::NOUN, morph_.lemma(w));
}

VerbForm PosTagger::verbForm(const U& word, const U& lemma) const {
    if (word == lemma) return VerbForm::BASE;
    if (endsWith(word, u"ing") && morph_.ing(lemma) == word) return VerbForm::ING;
    if (morph_.thirdPerson(lemma) == word) return VerbForm::THIRD;
    bool isPast = morph_.past(lemma) == word || morph_.isPastForm(word);
    bool isPP = morph_.pastParticiple(lemma) == word || morph_.isPastParticipleForm(word);
    if (isPast && isPP) return VerbForm::PAST_OR_PARTICIPLE;
    if (isPast) return VerbForm::PAST;
    if (isPP) return VerbForm::PARTICIPLE;
    if (endsWith(word, u"ing")) return VerbForm::ING;
    return VerbForm::BASE;
}

VerbForm PosTagger::formOfAux(const U& w) {
    if (in(w, {u"be", u"have", u"do", u"am", u"are"})) return VerbForm::BASE;
    if (in(w, {u"is", u"has", u"does"})) return VerbForm::THIRD;
    if (in(w, {u"was", u"were", u"did", u"had"})) return VerbForm::PAST;
    if (in(w, {u"been", u"done"})) return VerbForm::PARTICIPLE;
    if (in(w, {u"being", u"having"})) return VerbForm::ING;
    return VerbForm::BASE;
}

// ================================================================== entities

EntityExtractor::EntityExtractor(const std::vector<EntityDef>& entities, const Morphology& morph) : morph_(morph) {
    int longest = 1;
    for (const auto& e : entities) {
        for (const auto& form : e.forms) {
            Strings ws = Tokenizer::words(form);
            Strings lemmas;
            for (const auto& w : ws) lemmas.push_back(morph.lemma(w));
            U key = join(lemmas, u" ");
            if (key.empty()) continue;
            auto& list = index_[key];
            if (std::find(list.begin(), list.end(), &e) == list.end()) list.push_back(&e);
            longest = std::max(longest, static_cast<int>(std::count(key.begin(), key.end(), u' ')) + 1);
        }
    }
    maxLen_ = longest;
}

std::vector<EntityMention> EntityExtractor::extract(const Strings& words) const {
    Strings lemmas;
    for (const auto& w : words) lemmas.push_back(morph_.lemma(w));
    std::vector<EntityMention> result;
    int n = static_cast<int>(words.size());
    int i = 0;
    while (i < n) {
        bool matched = false;
        for (int len = std::min(maxLen_, n - i); len >= 1; len--) {
            Strings slice(lemmas.begin() + i, lemmas.begin() + i + len);
            auto it = index_.find(join(slice, u" "));
            if (it == index_.end()) continue;
            const EntityDef* entity = it->second.front();
            Strings surface(words.begin() + i, words.begin() + i + len);
            const U& last = surface.back();
            bool plural = (morph_.singular(last).has_value() && morph_.lemma(last) != last) ||
                          (entity->pl && len == 1 && last == entity->forms.front());
            bool negated = false;
            for (int k = std::max(0, i - 3); k < i; k++) if (in(words[k], {u"not", u"never", u"no"})) negated = true;
            EntityMention m;
            m.entity = entity;
            m.surface = join(surface, u" ");
            m.plural = plural;
            m.negated = negated;
            m.tokenStart = i;
            m.tokenEnd = i + len;
            result.push_back(std::move(m));
            i += len;
            matched = true;
            break;
        }
        if (!matched) i++;
    }
    std::vector<EntityMention> out;
    USet seen;
    for (auto& m : result) if (seen.insert(m.id()).second) out.push_back(std::move(m));
    return out;
}

}  // namespace lola
