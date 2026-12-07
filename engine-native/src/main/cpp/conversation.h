// The offline conversational tutor: NLU -> dialogue state machine -> content planning -> templates.
// A pure, deterministic function of (state, learner text, context), like the Kotlin engine.
#pragma once

#include "generation.h"
#include "grammar.h"

namespace lola {

class ConversationEngine {
public:
    ConversationEngine(const ContentBundle& content, SentenceEncoder* encoder, GrammarModel* grammarModel);

    TurnResult startSession(const SessionParams& params, const LearnerContext& ctx);
    TurnResult respond(const SessionState& previous, const U& text, const LearnerContext& ctx);

    const ContentBundle& content;

private:
    struct Turn;

    void handleAnswer(Turn& turn, const UserAnalysis& analysis);
    void react(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focus);
    Strings contextTags(const UserAnalysis& analysis, const std::optional<EntityMention>& focus, const std::optional<AskedQuestion>& q) const;
    std::optional<std::pair<U, bool>> echoAdjective(const UserAnalysis& analysis) const;
    std::vector<QuestionCandidate> thirdPersonCandidates(Turn& turn, const EntityMention& focus, const UserAnalysis& analysis);
    void comment(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focus);
    std::optional<Rendered> noteFor(const EntityMention& m, const SessionState& state) const;
    bool introduceVocabulary(Turn& turn);
    int depthLimit(const SessionState& state, const LearnerContext& ctx) const;
    void nextStep(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focusIn = std::nullopt);
    U topicOf(const QuestionDef& q) const;
    QuestionKind kindFor(const QuestionDef& q) const;
    void askBank(Turn& turn, const QuestionDef& q, const Opt& text = std::nullopt);
    void askSmalltalk(Turn& turn);
    void startTopic(Turn& turn, const U& topic, bool announce);
    bool askMemoryQuestion(Turn& turn);
    void nextScenarioQuestion(Turn& turn, const QuestionDef* lastBank, const Strings& keys, const USet& keywords);
    bool expand(Turn& turn);
    bool review(Turn& turn);
    void offerWrapUp(Turn& turn);
    void handleWrapUp(Turn& turn, const UserAnalysis& analysis);
    void end(Turn& turn);
    void clarify(Turn& turn, const AskedQuestion& q);
    void reAsk(Turn& turn, const AskedQuestion& q);
    void explainMeaning(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q);
    void changeTopic(Turn& turn, const UserAnalysis& analysis);
    void announceTopicChange(Turn& turn, const U& topic);
    void handleName(Turn& turn, const UserAnalysis& analysis);
    void handleTopicChoice(Turn& turn, const UserAnalysis& analysis);
    void answerBack(Turn& turn, const UserAnalysis& analysis, const QuestionDef* bankQ);
    void explainWhy(Turn& turn, const std::optional<AskedQuestion>& q);
    void answerUserQuestion(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q);
    void handleDontKnow(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q, const QuestionDef* bankQ);
    void maybeFollowTopic(SessionState& state, const UserAnalysis& analysis) const;
    std::optional<GrammarCorrection> correctionFor(const U& text, const UserAnalysis& analysis, SessionState& state, const LearnerContext& ctx);
    std::optional<GrammarCorrection> modelCorrection(const U& text, const UserAnalysis* analysis, const SessionState* state, const GrammarPolicy& policy);
    std::optional<GrammarCorrection> mergeCorrections(std::optional<GrammarCorrection> rules, std::optional<GrammarCorrection> model) const;
    Slots nameSlots(const SessionState& state) const;
    bool alreadyAnswered(const QuestionDef& q, const SessionState& state) const;

    GrammarModel* grammarModel_;
    Lexicon lexicon_;
    Morphology morph_;
    std::unique_ptr<SemanticMatcher> semantic_;
    NluPipeline nlu_;
    GrammarChecker grammar_;
    ModelCorrectionBuilder modelCorrections_;
    SlotBuilder slots_;
    TemplateEngine templates_;
    QuestionPlanner planner_;
    FollowUpPlanner followUps_;
    MemoryManager memory_;
    VocabularyCoach vocabulary_;
    mutable std::unordered_map<U, USet> questionEntities_;
};

}  // namespace lola
