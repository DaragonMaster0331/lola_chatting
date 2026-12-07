// Data model shared with the app: educational content, settings, session state and turn results.
// Field names and enum spellings match the Kotlin @Serializable classes in :engine-api, so the
// JSON crossing JNI is identical for both engine implementations.
#pragma once

#include <cstdint>
#include <memory>
#include <optional>
#include <unordered_map>
#include <unordered_set>

#include "omap.h"
#include "text.h"
#include "third_party/nlohmann/json.hpp"

namespace lola {

using J = nlohmann::ordered_json;
using Opt = std::optional<U>;
using USet = std::unordered_set<U>;

// ------------------------------------------------------------------ levels

enum class CefrLevel { A1, A2, B1, B2, C1, C2 };
inline int rank(CefrLevel l) { return static_cast<int>(l); }
CefrLevel parseCefr(const U& s);
const char* cefrName(CefrLevel l);

struct LevelRange {
    CefrLevel min = CefrLevel::A1;
    CefrLevel max = CefrLevel::C2;
    bool contains(CefrLevel l) const { return l >= min && l <= max; }
    int distance(CefrLevel l) const {
        if (l < min) return rank(min) - rank(l);
        if (l > max) return rank(l) - rank(max);
        return 0;
    }
    static LevelRange parse(const U& text);
};

// ------------------------------------------------------------------ content

enum class QuestionType { YES_NO, OPEN, CHOICE };
enum class Tense { PAST, PRESENT, FUTURE };
enum class Mood { POSITIVE, NEGATIVE, NEUTRAL };
enum class IntentKind { ACT, ANSWER };

enum class TemplateCategory {
    GREETING, GREETING_RETURN, INTRODUCTION, ASK_NAME, NAME_ACK,
    TOPIC_INTRO, TOPIC_DISCOVERY, OPINION_QUESTION, COMPARISON_QUESTION,
    GIVE_OPINION, AGREE, DISAGREE, SHOW_INTEREST, EMPATHY, ENCOURAGE,
    ASK_CLARIFICATION, CLARIFY_REPHRASE, SURPRISE, SUGGESTION, SHARE_EXPERIENCE,
    EXPLAIN_REASON, CHANGE_TOPIC, CONTINUE, WRAP_UP_OFFER, END,
    DONT_KNOW_REASSURE, ANSWER_BACK, MEMORY_REFERENCE, VOCAB_INTRO, REVIEW_TIP,
    GENERIC_FOLLOWUP, WHY_FOLLOWUP, MEANING, RETURN_TO_QUESTION, SHORT_ANSWER_NUDGE,
    THANKS_REPLY, USER_QUESTION_REPLY, ENTITY_COMMENT, TOPIC_FOLLOW,
    THIRD_PERSON_FOLLOWUP,
    COUNT_
};

struct Leveled { U t; LevelRange lv; Opt why; };
struct PairDef { U a, b; LevelRange lv; };
struct SubTopicDef { U id, name; Strings keywords; };

struct TopicDef {
    U id, name, icon, description;
    Strings keywords;
    std::vector<SubTopicDef> subtopics;
    std::vector<Leveled> subjects;
    std::vector<PairDef> pairs;
    std::vector<Leveled> opinions;
    Strings grammar;
};

struct QuestionDef {
    U id;
    LevelRange lv;
    U sub;
    QuestionType type = QuestionType::OPEN;
    Strings t, s, b;
    OMap<Strings> n;
    Opt slot;
    Strings kw, opts;
    Tense tense = Tense::PRESENT;
    Opt easy;
};

struct ScenarioDef { U id, title; LevelRange lv; Strings entry; double w = 1.0; };
struct TopicContent { U topic; std::vector<ScenarioDef> scenarios; std::vector<QuestionDef> questions; };

struct TemplateDef {
    U id;
    TemplateCategory cat;
    U t;
    LevelRange lv;
    double w = 1.0;
    std::optional<Mood> mood;
    Strings topics, tags;
};

struct IntentDef { U id; IntentKind kind; Strings examples; Opt topic, entity; };
struct FollowUpDef { U t; LevelRange lv; std::optional<Tense> tense; Opt verb, tag; };
struct CategoryDef { U id; Opt parent; std::vector<FollowUpDef> fq; std::vector<Leveled> notes; };

struct EntityDef {
    U id, c;
    Strings forms;
    Opt name;
    bool pl = false, proper = false;
    Opt act;
    Strings topics;
    std::vector<Leveled> notes;
    std::vector<FollowUpDef> fq;
    Strings tips;
    bool wow = false;
    const U& display() const { return name ? *name : forms.front(); }
};

struct VocabDef {
    U w, pos, d, ex;
    CefrLevel lv;
    U topic;
    Strings syn;
    std::optional<int> diff;
};

struct GrammarRuleDef { U id, name; CefrLevel lv; U type, explanation; Strings examples; };
struct ErrorPatternDef { U id, rule, find, replace; double conf = 0.85; bool minor = false; Opt note; };
struct GrammarContent { std::vector<GrammarRuleDef> rules; std::vector<ErrorPatternDef> patterns; };

struct LexiconDef {
    Strings verbs;
    std::vector<Strings> irregular;
    Strings nouns, uncountable;
    OMap<U> irregularPlurals;
    Strings adjectives, positive, negative, stopwords;
    OMap<U> contractions, misspellings;
    Strings jobs, verbNouns, anExceptions, aExceptions;
    OMap<Strings> evaluative;
};

/** All educational content, indexed. Pointers stay valid for the bundle's lifetime. */
class ContentBundle {
public:
    int version = 0;
    std::vector<TopicDef> topics;
    std::vector<TemplateDef> templates;
    std::vector<IntentDef> intents;
    std::vector<CategoryDef> categories;
    std::vector<EntityDef> entities;
    std::vector<VocabDef> vocabulary;
    GrammarContent grammar;
    LexiconDef lexicon;
    std::vector<TopicContent> topicContents;

    std::vector<const QuestionDef*> questions;
    std::unordered_map<U, const TopicDef*> topicById;
    std::unordered_map<U, const QuestionDef*> questionById;
    std::unordered_map<U, U> questionTopic;
    OMap<std::vector<const ScenarioDef*>> scenariosByTopic;
    std::unordered_map<U, const ScenarioDef*> scenarioById;
    std::unordered_map<U, U> scenarioTopic;
    std::vector<std::vector<const TemplateDef*>> templatesByCategory;
    std::unordered_map<U, const CategoryDef*> categoryById;
    std::unordered_map<U, const EntityDef*> entityById;
    std::unordered_map<U, const VocabDef*> vocabularyByWord;
    std::unordered_map<U, const GrammarRuleDef*> grammarRuleById;
    std::unordered_map<U, Strings> scenarioPool;

    /** Reads manifest.json and the files it names from [dir]. */
    static std::unique_ptr<ContentBundle> load(const std::string& dir);

    const TopicDef* topic(const U& id) const;
    const QuestionDef* question(const U& id) const;
    const EntityDef* entity(const U& id) const;
    std::vector<const CategoryDef*> categoryChain(const U& categoryId) const;
    bool chainHas(const U& categoryId, const U& id) const;
    Strings validate() const;

private:
    void index();
    Strings reachable(const Strings& entry) const;
};

// ------------------------------------------------------------------ settings

enum class CorrectionFrequency { OFF, LOW, MEDIUM, ALWAYS };
enum class ResponseComplexity { SIMPLE, BALANCED, RICH };
enum class ConversationDifficulty { EASY, NORMAL, CHALLENGING };
double minConfidence(CorrectionFrequency f);
int minTurnGap(CorrectionFrequency f);
int followUpDepth(ConversationDifficulty d);
int levelStretch(ConversationDifficulty d);

struct EngineSettings {
    CefrLevel level = CefrLevel::A2;
    CorrectionFrequency correctionFrequency = CorrectionFrequency::MEDIUM;
    ResponseComplexity complexity = ResponseComplexity::BALANCED;
    ConversationDifficulty difficulty = ConversationDifficulty::NORMAL;
    int sessionLength = 16;
    bool showMinorCorrections = false;
    bool aiGrammar = true;
};

// ------------------------------------------------------------------ grammar results

struct GrammarIssue {
    U ruleId, ruleName, errorType, original, replacement, explanation;
    double confidence = 0;
    bool minor = false;
    CefrLevel level = CefrLevel::A2;
};

struct GrammarCorrection {
    U original, corrected, natural;
    std::vector<GrammarIssue> issues;
    bool hasMajorIssues() const {
        for (const auto& i : issues) if (!i.minor) return true;
        return false;
    }
};

struct GrammarPolicy {
    double minConfidence = 0.75;
    bool includeMinor = false;
};

// ------------------------------------------------------------------ memory / vocabulary

enum class MemoryType { NAME, INTEREST, DISLIKE, FACT, EXPERIENCE, PLAN };
enum class VocabStatus { NEW, LEARNING, FAMILIAR, MASTERED };

struct MemoryItem {
    U key;
    MemoryType type = MemoryType::FACT;
    U value;
    Opt entityId, category, topic;
    U sessionId;
    int64_t createdDay = 0;
    int64_t lastUsedDay = -1;
    int mentions = 1;
    double confidence = 0.7;
};

// ------------------------------------------------------------------ dialogue

enum class DialogueStage {
    GREETING, INTRODUCTION, TOPIC_DISCOVERY, ASK_QUESTION, WAIT_FOR_ANSWER, UNDERSTAND_ANSWER,
    RESPOND_TO_ANSWER, ASK_FOLLOWUP, EXPAND_CONVERSATION, REVIEW_ENGLISH, CONTINUE_OR_CHANGE_TOPIC, END_CONVERSATION,
};

enum class QuestionKind { BANK, SMALLTALK, ENTITY_FOLLOWUP, GENERIC_FOLLOWUP, OPINION, COMPARISON, MEMORY, NAME, TOPIC_CHOICE, WRAP_UP };

struct AskedQuestion {
    U text;
    QuestionKind kind = QuestionKind::BANK;
    U topic;
    QuestionType type = QuestionType::OPEN;
    Tense tense = Tense::PRESENT;
    Opt id;
    Strings options;
    Opt entityId, easy;
    Strings suggestions;
};

struct SessionState {
    U sessionId;
    int64_t seed = 0;
    int64_t epochDay = 0;
    CefrLevel level = CefrLevel::A2;
    Strings topics;
    U currentTopic;
    DialogueStage stage = DialogueStage::GREETING;
    int turn = 0;
    int botTurn = 0;
    int topicIndex = 0;
    Opt scenarioId;
    int scenarioQuestions = 0;
    std::optional<AskedQuestion> question;
    Opt lastBankQuestionId;
    int followDepth = 0;
    bool expandedInScenario = false;
    bool expectingName = false;
    bool offeredWrapUp = false;
    bool ended = false;
    Opt userName;
    int lastCorrectionTurn = -100;
    int lastReviewTurn = 0;
    int lastVocabTurn = -100;
    Opt lastOpinionWhy;
    bool smalltalkDone = false;
    int messagesAnalyzed = 0;
    Strings askedQuestions, askedTexts;
    OMap<int> usedTemplates;
    Strings usedSentences, recentOpenings;
    OMap<int> discussedEntities;
    Strings completedScenarios, memoryRefsUsed, introducedVocab, sessionErrors, reviewedRules, usedOpinions;
};

struct SessionParams {
    Strings topics;
    int64_t epochDay = 0;
    int hourOfDay = 12;
    int sessionIndexToday = 0;
    int64_t userSeed = 0;
    U sessionId;
};

struct QuestionStat { int64_t lastEpochDay = 0; int count = 0; };

struct LearnerContext {
    EngineSettings settings;
    Opt userName;
    std::vector<MemoryItem> memories;
    OMap<QuestionStat> questionHistory;
    OMap<int64_t> scenarioHistory;
    OMap<VocabStatus> vocabulary;
    Strings frequentErrors;
    int conversationCount = 0;
};

struct VocabHighlight { U word; int start = 0, end = 0; };
struct BotMessage { U text; std::vector<VocabHighlight> highlights; };
struct SessionSummary { int learnerTurns = 0, corrections = 0, newWords = 0; Strings topics; };

struct TurnResult {
    SessionState state;
    BotMessage message;
    std::optional<GrammarCorrection> correction;
    std::vector<MemoryItem> newMemories;
    Strings usedMemoryKeys;
    Opt askedQuestionId;
    Strings vocabulary;
    Opt introducedWord;
    Strings suggestions;
    std::vector<DialogueStage> stages;
    Opt completedScenario;
    bool ended = false;
    std::optional<SessionSummary> summary;
};

// ------------------------------------------------------------------ JSON

SessionParams sessionParamsFromJson(const J& j);
LearnerContext learnerContextFromJson(const J& j);
SessionState sessionStateFromJson(const J& j);
J toJson(const TurnResult& r);

/** UTF-8 JSON string helpers. */
inline U us(const J& j) { return fromUtf8(j.get<std::string>()); }
inline J js(const U& s) { return J(toUtf8(s)); }

}  // namespace lola
