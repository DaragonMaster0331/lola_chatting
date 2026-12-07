// Lexicon, morphology, tokenization, POS tagging, sentiment and entity extraction.
#pragma once

#include <functional>
#include <initializer_list>

#include "models.h"
#include "rx.h"

namespace lola {

/** w in setOf(...) for literal word lists. */
inline bool in(const U& w, std::initializer_list<const char16_t*> words) {
    for (const char16_t* x : words) if (w == x) return true;
    return false;
}
inline bool in(const U& w, const USet& set) { return set.count(w) != 0; }
inline bool in(const Opt& w, std::initializer_list<const char16_t*> words) { return w && in(*w, words); }
inline bool in(const Opt& w, const USet& set) { return w && set.count(*w) != 0; }

class Lexicon {
public:
    explicit Lexicon(const LexiconDef& def);

    USet verbs, countableNouns, uncountableNouns, nouns, adjectives, positive, negative, stopwords;
    std::unordered_map<U, U> contractions, misspellings;
    USet jobs, verbNouns, anExceptions, aExceptions;
    std::vector<Strings> irregular;
    OMap<U> irregularPlurals;
    USet evaluativePositive, evaluativeNegative;

    bool isStopword(const U& word) const { return stopwords.count(lower(word)) != 0; }

    static const USet& SUBJECT_PRONOUNS();
    static const USet& THIRD_SINGULAR_PRONOUNS();
    static const USet& OBJECT_PRONOUNS();
    static const USet& POSSESSIVES();
    static const USet& ARTICLES();
    static const USet& DETERMINERS();
    static const USet& PREPOSITIONS();
    static const USet& CONJUNCTIONS();
    static const USet& MODALS();
    static const USet& BE_FORMS();
    static const USet& HAVE_FORMS();
    static const USet& DO_FORMS();
    static const USet& WH_WORDS();
    static const std::unordered_map<U, int>& NUMBER_WORDS();
};

class Morphology {
public:
    explicit Morphology(const Lexicon& lexicon);

    bool isVerb(const U& base) const { return lexicon_.verbs.count(base) != 0; }
    U thirdPerson(const U& base) const;
    U past(const U& base) const;
    U pastParticiple(const U& base) const;
    U ing(const U& base) const;
    U inflectPhrase(const U& phrase, const std::function<U(const U&)>& form) const;
    U plural(const U& noun) const;
    Opt singular(const U& word) const;
    bool isPluralNoun(const U& word) const { return singular(word).has_value(); }
    Opt verbLemma(const U& word) const;
    bool isThirdPersonForm(const U& word) const;
    bool isPastForm(const U& word) const;
    bool isPastParticipleForm(const U& word) const;
    bool isIngForm(const U& word) const;
    bool hasDistinctParticiple(const U& base) const { return past(base) != pastParticiple(base); }
    U lemma(const U& word) const;
    U indefiniteArticle(const U& word) const;

    static bool isVowel(char16_t c);
    static int syllables(const U& word);

private:
    U regularPast(const U& base) const;
    bool shouldDouble(const U& base) const;

    const Lexicon& lexicon_;
    std::unordered_map<U, U> irregularPast_, irregularPP_, pastToBase_, ppToBase_, pluralToSingular_;
};

struct Token {
    U text;
    int start = 0;
    int end = 0;
    U lower;
    bool isWord = false;
    bool isNumber = false;
    bool isPunct = false;
    Token() = default;
    Token(U t, int s, int e);
};

namespace Tokenizer {
U cleanQuotes(const U& text);
std::vector<Token> tokenize(const U& text);
Strings words(const U& text);
Strings sentences(const U& text);
}  // namespace Tokenizer

class TextNormalizer {
public:
    explicit TextNormalizer(const Lexicon& lexicon) : lexicon_(lexicon) {}
    U normalize(const U& text) const;

private:
    const Lexicon& lexicon_;
};

struct Sentiment {
    double score = 0;
    Mood mood = Mood::NEUTRAL;
    double intensity = 0;
};

class SentimentAnalyzer {
public:
    SentimentAnalyzer(const Lexicon& lexicon, const Morphology& morph) : lexicon_(lexicon), morph_(morph) {}
    Sentiment analyze(const Strings& normalizedWords) const;

private:
    const Lexicon& lexicon_;
    const Morphology& morph_;
};

enum class Pos { PRON, POSS, ART, DET, PREP, TO, CONJ, MODAL, BE, HAVE, DO, NEG, VERB, NOUN, PROPER, ADJ, ADV, NUM, WH, INTERJ, PUNCT };
enum class VerbForm { NONE, BASE, THIRD, PAST, PARTICIPLE, PAST_OR_PARTICIPLE, ING };

struct TaggedToken {
    Token token;
    Pos pos;
    U lemma;
    VerbForm form = VerbForm::NONE;
    const U& text() const { return token.text; }
    const U& lower() const { return token.lower; }
};

class PosTagger {
public:
    PosTagger(const Lexicon& lexicon, const Morphology& morph) : lexicon_(lexicon), morph_(morph) {}
    std::vector<TaggedToken> tag(const std::vector<Token>& tokens) const;
    std::vector<Token> splitClitics(const std::vector<Token>& tokens) const;

private:
    TaggedToken tagOne(const Token& tok, const TaggedToken* prev, const Token* next, bool sentenceStart) const;
    VerbForm verbForm(const U& word, const U& lemma) const;
    static VerbForm formOfAux(const U& w);

    const Lexicon& lexicon_;
    const Morphology& morph_;
};

struct EntityMention {
    const EntityDef* entity = nullptr;
    U surface;
    bool plural = false;
    bool negated = false;
    int tokenStart = -1;
    int tokenEnd = -1;
    Opt owner;
    const U& id() const { return entity->id; }
    const U& category() const { return entity->c; }
    bool operator==(const EntityMention& o) const {
        return entity == o.entity && surface == o.surface && plural == o.plural && negated == o.negated &&
               tokenStart == o.tokenStart && tokenEnd == o.tokenEnd && owner == o.owner;
    }
    bool operator!=(const EntityMention& o) const { return !(*this == o); }
};

class EntityExtractor {
public:
    EntityExtractor(const std::vector<EntityDef>& entities, const Morphology& morph);
    std::vector<EntityMention> extract(const Strings& words) const;

private:
    const Morphology& morph_;
    std::unordered_map<U, std::vector<const EntityDef*>> index_;
    int maxLen_ = 1;
};

}  // namespace lola
