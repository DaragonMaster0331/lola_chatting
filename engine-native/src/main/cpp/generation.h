// Template realisation, question planning, follow-ups, memory and vocabulary coaching.
#pragma once

#include "krandom.h"
#include "nlu.h"

namespace lola {

using Slots = std::unordered_map<U, U>;
inline Slots plus(Slots a, const Slots& b) {
    for (const auto& [k, v] : b) a[k] = v;
    return a;
}

/** WeightedPicker.pick: index of the chosen item, or nothing. */
template <class T, class F>
std::optional<size_t> pickIndex(const std::vector<T>& items, KRandom& random, F weight) {
    if (items.empty()) return std::nullopt;
    std::vector<double> weights(items.size());
    double total = 0;
    for (size_t i = 0; i < items.size(); i++) {
        weights[i] = std::max(static_cast<double>(weight(items[i])), 0.0);
    }
    for (double w : weights) total += w;
    if (total <= 0.0) return std::nullopt;
    double r = random.nextDouble() * total;
    for (size_t i = 0; i < items.size(); i++) {
        r -= weights[i];
        if (r <= 0.0 && weights[i] > 0.0) return i;
    }
    for (size_t i = items.size(); i-- > 0;) if (weights[i] > 0.0) return i;
    return std::nullopt;
}

class SlotBuilder {
public:
    SlotBuilder(const Lexicon& lexicon, const Morphology& morph) : lexicon_(lexicon), morph_(morph) {}
    Slots entity(const EntityDef& e, bool pluralUse, const U& prefix = U()) const;

private:
    const Lexicon& lexicon_;
    const Morphology& morph_;
};

struct Rendered {
    Opt templateId;
    U text;
};

class TemplateEngine {
public:
    explicit TemplateEngine(const ContentBundle& content) : content_(content) {}
    std::function<bool(const U&)> validator;

    Strings requiredSlots(const U& text) const;
    std::optional<U> render(const U& text, const Slots& slots) const;
    U finalize(const U& text) const;
    double levelWeight(const LevelRange& lv, CefrLevel level) const;
    std::optional<Rendered> pick(TemplateCategory category, SessionState& state, KRandom& random, const Slots& slots = {},
                                 std::optional<Mood> mood = std::nullopt, const Strings& tags = {}, const Opt& requireTag = std::nullopt) const;
    void remember(SessionState& state, const Opt& templateId, const U& text) const;
    U opening(const U& text) const;
    static U normalize(const U& text);

private:
    std::optional<Rendered> choose(std::vector<const TemplateDef*> pool, SessionState& state, KRandom& random, const Slots& slots,
                                   std::optional<Mood> mood, const std::function<double(const TemplateDef&)>& extra) const;
    double weight(const TemplateDef& t, const SessionState& state, std::optional<Mood> mood, const Slots& slots) const;

    const ContentBundle& content_;
};

struct QuestionCandidate {
    U text;
    QuestionKind kind;
    U topic;
    double weight = 1.0;
    Opt id;
    QuestionType type = QuestionType::OPEN;
    Tense tense = Tense::PRESENT;
    Strings options;
    Opt entityId, easy;
    Strings suggestions;

    AskedQuestion toAsked() const { return AskedQuestion{text, kind, topic, type, tense, id, options, entityId, easy, suggestions}; }
};

class QuestionPlanner {
public:
    explicit QuestionPlanner(const ContentBundle& content) : content_(content) {}
    std::function<bool(const QuestionDef&, const SessionState&)> isAnswered;

    double levelFit(const LevelRange& lv, CefrLevel level, ConversationDifficulty difficulty) const;
    double jitter(const U& id, const SessionState& state) const;
    double questionWeight(const QuestionDef& q, const SessionState& state, const LearnerContext& ctx, const USet* keywords = nullptr) const;
    const ScenarioDef* chooseScenario(const U& topic, const SessionState& state, const LearnerContext& ctx, KRandom& random) const;
    const QuestionDef* entryQuestion(const ScenarioDef& scenario, const SessionState& state, const LearnerContext& ctx, KRandom& random) const;
    std::optional<std::pair<const QuestionDef*, bool>> next(const QuestionDef* current, const Strings& keys, const Opt& scenarioId,
                                                            const SessionState& state, const LearnerContext& ctx, const USet& keywords,
                                                            KRandom& random, bool allowPool = true) const;
    U renderText(const QuestionDef& q, const SessionState& state, KRandom& random) const;
    QuestionCandidate candidate(const QuestionDef& q, const U& topic, QuestionKind kind, const U& text, double weight = 1.0) const;
    static Strings answerKeys(const UserAnalysis& analysis, const ContentBundle& content);

private:
    std::vector<const QuestionDef*> questionsOf(const Strings& ids) const;
    const ContentBundle& content_;
};

class FollowUpPlanner {
public:
    FollowUpPlanner(const ContentBundle& content, const SlotBuilder& slots, const TemplateEngine& templates)
        : content_(content), slots_(slots), templates_(templates) {}
    std::optional<EntityMention> chooseFocus(const UserAnalysis& analysis, const SessionState& state) const;
    std::vector<QuestionCandidate> entityCandidates(const EntityMention& mention, const UserAnalysis* analysis, const SessionState& state,
                                                    Tense tense, const Opt& tag = std::nullopt, double weight = 1.2) const;
    static QuestionType typeOf(const U& text);
    static Strings optionsOf(const U& text);
    static Strings suggestionsFor(const U& question, QuestionType type);

private:
    const ContentBundle& content_;
    const SlotBuilder& slots_;
    const TemplateEngine& templates_;
};

class MemoryManager {
public:
    explicit MemoryManager(const ContentBundle& content) : content_(content) {}
    std::vector<MemoryItem> extract(const UserAnalysis& analysis, const SessionState& state, const QuestionDef* question, int64_t epochDay) const;
    std::optional<MemoryItem> select(const std::vector<MemoryItem>& memories, const SessionState& state, int64_t epochDay, KRandom& random) const;

private:
    const ContentBundle& content_;
};

class VocabularyCoach {
public:
    VocabularyCoach(const ContentBundle& content, const Morphology& morph);
    std::vector<const VocabDef*> find(const U& text) const;
    Strings fromLearner(const U& text, CefrLevel level) const;
    const VocabDef* pickIntroduction(const U& topic, CefrLevel level, const OMap<VocabStatus>& known, const Strings& introduced, KRandom& random) const;
    std::vector<VocabHighlight> highlight(const U& text, CefrLevel level, const OMap<VocabStatus>& statuses, const Opt& extra) const;

private:
    const ContentBundle& content_;
    const Morphology& morph_;
    std::unordered_map<U, const VocabDef*> single_;
    std::vector<const VocabDef*> phrases_;
    std::vector<std::unique_ptr<Rx>> phraseRx_;
};

/** Regex split (Kotlin CharSequence.split(Regex)). */
Strings splitRx(const U& s, const Rx& rx);

}  // namespace lola
