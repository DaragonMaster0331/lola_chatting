// Semantic matching (sentence embeddings) and the hybrid NLU pipeline.
#pragma once

#include "embeddings.h"

namespace lola {

struct LabelScore {
    U label;
    double score;
    U example;
};

class SemanticIndex {
public:
    explicit SemanticIndex(SentenceEncoder& encoder) : encoder_(encoder) {}
    void add(const U& label, const Strings& texts);
    std::vector<LabelScore> rank(const Vec& query, const std::function<bool(const U&)>& filter = nullptr) const;

private:
    struct Entry { U label, text; Vec vector; };
    SentenceEncoder& encoder_;
    std::vector<Entry> entries_;
};

class SemanticMatcher {
public:
    SemanticMatcher(const ContentBundle& content, SentenceEncoder& encoder);
    const SemanticThresholds& thresholds() const { return encoder_.thresholds(); }
    Vec encode(const U& text) { return encoder_.encode(text); }
    std::vector<LabelScore> dialogActs(const Vec& v) const { return acts_.rank(v); }
    std::vector<LabelScore> answerIntents(const Vec& v, const Opt& topic) const;
    std::vector<LabelScore> topicScores(const Vec& v) const { return topics_.rank(v); }
    std::optional<std::pair<int, double>> matchOption(const Vec& v, const Strings& options);

    static Strings topicDescriptors(const ContentBundle& content, const U& topicId);

private:
    const ContentBundle& content_;
    SentenceEncoder& encoder_;
    SemanticIndex acts_, answers_, topics_;
    std::unordered_map<U, Opt> answerTopic_;
};

enum class DialogAct { GREETING, FAREWELL, AFFIRM, DENY, THANKS, ASK_BACK, CLARIFY, DONT_KNOW, ASK_MEANING, CHANGE_TOPIC, ASK_WHY, USER_QUESTION, STATEMENT };
std::optional<DialogAct> dialogActFromId(const U& id);
enum class YesNo { YES, NO };

struct NluContext {
    const QuestionDef* question = nullptr;
    Opt questionText;
    std::optional<Tense> questionTense;
    Strings options;
    bool expectingName = false;
    Opt currentTopic;
    bool yesNoExpected = false;
};

struct UserAnalysis {
    U raw, normalized;
    Strings words, lemmas, keywords;
    DialogAct act = DialogAct::STATEMENT;
    double actConfidence = 0.5;
    U actSource;
    Opt answerIntent;
    double answerIntentScore = 0;
    std::vector<EntityMention> entities;
    Sentiment sentiment;
    std::optional<YesNo> yesNo;
    std::optional<Tense> tense;
    OMap<double> topicScores;
    Opt detectedTopic;
    std::optional<int> optionIndex;
    Opt askedMeaningOf, requestedTopic, nameCandidate;
    bool isQuestion = false;
    bool expressesOpinion = false;

    Mood mood() const { return sentiment.mood; }
    int wordCount() const { return static_cast<int>(words.size()); }
};

class NluPipeline {
public:
    NluPipeline(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph, SemanticMatcher* semantic);
    UserAnalysis analyze(const U& raw, const NluContext& ctx) const;
    std::vector<EntityMention> entitiesIn(const U& text) const;

    static bool isMetaAct(DialogAct a);

private:
    bool ruleApplies(DialogAct act, const Strings& words, const U& text, bool semanticOnly = false) const;
    OMap<double> scoreTopics(const Strings& lemmas, const std::vector<EntityMention>& entities, const Vec* vector) const;
    std::optional<int> matchOption(const Strings& lemmas, const U& text, const Vec* vector, const Strings& options) const;
    Opt extractMeaningWord(const U& text) const;
    void assignOwners(const Strings& words, std::vector<EntityMention>& entities) const;
    Opt requestedTopic(const U& text, const OMap<double>& scores) const;
    Opt extractName(const U& raw, bool expectingName) const;

    const ContentBundle& content_;
    const Lexicon& lexicon_;
    const Morphology& morph_;
    SemanticMatcher* semantic_;
    TextNormalizer normalizer_;
    SentimentAnalyzer sentiment_;
    EntityExtractor entities_;
};

/** Key of the best-scoring entry; the first one on ties (Kotlin maxByOrNull). */
Opt maxKey(const OMap<double>& m);

}  // namespace lola
