#include "conversation.h"

#include <algorithm>

namespace lola {

namespace {

constexpr int MAX_MODEL_WORDS = 60;
/** Confidence of a mistake that is corrected even right after another correction. */
constexpr double CLEAR_MISTAKE = 0.85;

const USet& ACHIEVEMENT_VERBS() {
    static const USet s{u"finish", u"pass", u"win", u"graduate", u"launch", u"complete", u"achieve", u"promote", u"succeed", u"manage"};
    return s;
}
const USet& LIKE_VERBS() {
    static const USet s{u"like", u"love", u"enjoy", u"adore", u"prefer"};
    return s;
}
const Rx& POSSESSION_QUESTION() {
    static const Rx rx(
        u"^(do you have|have you got|do you own|do you live with|have you ever been to|have you been to|do you play|do you speak|can you speak|can you play|are you learning)\\b",
        true);
    return rx;
}
const Rx& SPACES() {
    static const Rx rx(u"\\s+");
    return rx;
}

bool has(const Strings& list, const U& s) { return std::find(list.begin(), list.end(), s) != list.end(); }
void addTag(Strings& tags, const U& t) {
    if (!has(tags, t)) tags.push_back(t);
}
U whom(const U& owner) {
    if (owner == u"he") return u"him";
    if (owner == u"she") return u"her";
    return owner;
}
U whose(const U& owner) {
    if (owner == u"he") return u"his";
    if (owner == u"she") return u"her";
    return owner + u"'s";
}
QuestionCandidate qc(const U& text, QuestionKind kind, const U& topic, double weight) {
    QuestionCandidate c;
    c.text = text;
    c.kind = kind;
    c.topic = topic;
    c.weight = weight;
    return c;
}

}  // namespace

// ================================================================ turn builder

struct ConversationEngine::Turn {
    ConversationEngine& engine;
    SessionState& state;
    const LearnerContext& ctx;
    Strings parts;
    std::vector<DialogueStage> stages;
    Strings vocab;
    Strings usedMemories;
    std::optional<AskedQuestion> asked;
    Opt askedQuestionId, introducedWord, completedScenario;
    bool ended = false;
    int purpose = 0;

    Turn(ConversationEngine& e, SessionState& s, const LearnerContext& c) : engine(e), state(s), ctx(c) {}

    KRandom rnd() { return KRandom(combine({state.seed, static_cast<int64_t>(state.turn), static_cast<int64_t>(state.botTurn), static_cast<int64_t>(purpose++)})); }

    void stage(DialogueStage s) {
        if (stages.empty() || stages.back() != s) stages.push_back(s);
        state.stage = s;
    }

    std::optional<Rendered> pick(TemplateCategory category, const Slots& values = {}, std::optional<Mood> mood = std::nullopt,
                                 const Strings& tags = {}, const Opt& requireTag = std::nullopt) {
        KRandom r = rnd();
        return engine.templates_.pick(category, state, r, values, mood, tags, requireTag);
    }

    /** Renders a template that will be used as the question. */
    Opt peek(TemplateCategory category, const Slots& values = {}, const Strings& tags = {}) {
        KRandom r = rnd();
        auto res = engine.templates_.pick(category, state, r, plus(values, engine.nameSlots(state)), std::nullopt, tags);
        if (!res) return std::nullopt;
        return res->text;
    }

    void say(const std::optional<Rendered>& r) {
        if (!r) return;
        if (!parts.empty() && parts.back() == r->text) return;
        parts.push_back(r->text);
    }

    void ask(const QuestionCandidate& c) {
        AskedQuestion a = c.toAsked();
        asked = a;
        state.askedTexts.push_back(TemplateEngine::normalize(a.text));
        while (state.askedTexts.size() > 200) state.askedTexts.erase(state.askedTexts.begin());
        if (a.id && !has(state.askedQuestions, *a.id)) state.askedQuestions.push_back(*a.id);
        if (!c.id) engine.templates_.remember(state, std::nullopt, a.text);
        stage(DialogueStage::WAIT_FOR_ANSWER);
    }

    void reAsk(const AskedQuestion& q) {
        asked = q;
        stage(DialogueStage::WAIT_FOR_ANSWER);
    }

    TurnResult finish(std::optional<GrammarCorrection> correction, std::vector<MemoryItem> memories) {
        Strings all = parts;
        if (asked) all.push_back(asked->text);
        U text = trim(SPACES().replace(join(all, u" "), U(u" ")));
        if (ended) state.question.reset();
        else state.question = asked;
        if (ended) state.stage = DialogueStage::END_CONVERSATION;
        else if (asked) state.stage = DialogueStage::WAIT_FOR_ANSWER;
        state.botTurn++;
        TurnResult r;
        r.message.highlights = engine.vocabulary_.highlight(text, state.level, ctx.vocabulary, introducedWord);
        r.message.text = text;
        if (ended) {
            SessionSummary s;
            s.learnerTurns = state.turn;
            s.corrections = static_cast<int>(state.sessionErrors.size());
            s.newWords = static_cast<int>(state.introducedVocab.size());
            s.topics = state.topics;
            r.summary = s;
        }
        r.state = state;
        r.correction = std::move(correction);
        r.newMemories = std::move(memories);
        r.usedMemoryKeys = usedMemories;
        r.askedQuestionId = askedQuestionId;
        for (const auto& v : vocab) if (!has(r.vocabulary, v)) r.vocabulary.push_back(v);
        r.introducedWord = introducedWord;
        if (asked) r.suggestions = asked->suggestions;
        r.stages = stages;
        r.completedScenario = completedScenario;
        r.ended = ended;
        return r;
    }
};

// ================================================================ construction

ConversationEngine::ConversationEngine(const ContentBundle& content_, SentenceEncoder* encoder, GrammarModel* grammarModel)
    : content(content_),
      grammarModel_(grammarModel),
      lexicon_(content_.lexicon),
      morph_(lexicon_),
      semantic_(encoder ? std::make_unique<SemanticMatcher>(content_, *encoder) : nullptr),
      nlu_(content_, lexicon_, morph_, semantic_.get()),
      grammar_(content_, lexicon_, morph_),
      modelCorrections_(content_, lexicon_, morph_, [this](const U& s) { return grammar_.polish(s); }),
      slots_(lexicon_, morph_),
      templates_(content_),
      planner_(content_),
      followUps_(content_, slots_, templates_),
      memory_(content_),
      vocabulary_(content_, morph_) {
    templates_.validator = [this](const U& text) { return !grammar_.check(text, GrammarPolicy{0.8, false}).has_value(); };
    planner_.isAnswered = [this](const QuestionDef& q, const SessionState& s) { return alreadyAnswered(q, s); };
}

// ================================================================ public API

TurnResult ConversationEngine::startSession(const SessionParams& params, const LearnerContext& ctx) {
    Strings topics;
    for (const auto& t : params.topics) if (t == u"free" || content.topicById.count(t)) topics.push_back(t);
    if (topics.empty()) topics.push_back(u"free");
    Strings sorted = topics;
    std::sort(sorted.begin(), sorted.end());
    int64_t seed = combine({params.userSeed, params.epochDay, fnv64(join(sorted, u",")), static_cast<int64_t>(params.sessionIndexToday)});
    Strings ordered = topics;
    if (topics.size() > 1) {
        KRandom r(seed);
        r.shuffle(ordered);
    }
    SessionState state;
    state.sessionId = params.sessionId;
    state.seed = seed;
    state.epochDay = params.epochDay;
    state.level = ctx.settings.level;
    state.topics = ordered;
    state.currentTopic = ordered.front();
    state.userName = ctx.userName;

    Turn turn(*this, state, ctx);
    turn.stage(DialogueStage::GREETING);
    U timeTag = params.hourOfDay >= 5 && params.hourOfDay <= 11    ? u"time:morning"
                : params.hourOfDay >= 12 && params.hourOfDay <= 17 ? u"time:afternoon"
                                                                     : u"time:evening";
    std::optional<Rendered> greet;
    if (ctx.userName && ctx.conversationCount > 0) {
        greet = turn.pick(TemplateCategory::GREETING_RETURN, Slots{{u"name", *ctx.userName}}, std::nullopt, Strings{timeTag});
    } else {
        Slots values;
        if (ctx.userName) values[u"name"] = *ctx.userName;
        greet = turn.pick(TemplateCategory::GREETING, values, std::nullopt, Strings{timeTag});
    }
    turn.say(greet ? greet : std::optional<Rendered>(Rendered{std::nullopt, u"Hi!"}));
    if (!ctx.userName) {
        turn.stage(DialogueStage::INTRODUCTION);
        turn.say(turn.pick(TemplateCategory::INTRODUCTION));
        auto askR = turn.pick(TemplateCategory::ASK_NAME);
        U ask = askR ? askR->text : U(u"What's your name?");
        state.expectingName = true;
        QuestionCandidate c = qc(ask, QuestionKind::NAME, state.currentTopic, 1.0);
        c.suggestions = {u"My name is Alex.", u"I'm Sam.", u"Call me Kim."};
        turn.ask(c);
    } else {
        askSmalltalk(turn);
    }
    return turn.finish(std::nullopt, {});
}

TurnResult ConversationEngine::respond(const SessionState& previous, const U& text, const LearnerContext& ctx) {
    SessionState state = previous;
    state.turn++;
    Turn turn(*this, state, ctx);
    if (state.ended) {
        turn.say(Rendered{std::nullopt, u"This conversation has ended. Start a new one whenever you're ready!"});
        turn.ended = true;
        return turn.finish(std::nullopt, {});
    }
    const std::optional<AskedQuestion> q = state.question;
    const QuestionDef* bankQ = q && q->id ? content.question(*q->id) : nullptr;
    NluContext nctx;
    nctx.question = bankQ;
    if (q) {
        nctx.questionText = q->text;
        nctx.questionTense = q->tense;
        nctx.options = q->options;
    }
    nctx.expectingName = state.expectingName;
    nctx.currentTopic = state.currentTopic;
    nctx.yesNoExpected = q && (q->type == QuestionType::YES_NO || q->kind == QuestionKind::WRAP_UP);
    UserAnalysis analysis = nlu_.analyze(text, nctx);

    turn.stage(DialogueStage::UNDERSTAND_ANSWER);
    state.messagesAnalyzed++;
    auto correction = correctionFor(text, analysis, state, ctx);
    auto memories = memory_.extract(analysis, state, bankQ, state.epochDay);
    for (const auto& m : memories) {
        if (m.type == MemoryType::NAME) {
            state.userName = m.value;
            break;
        }
    }
    for (const auto& w : vocabulary_.fromLearner(text, state.level)) turn.vocab.push_back(w);
    for (const auto& m : analysis.entities) {
        if (!state.discussedEntities.contains(m.id())) state.discussedEntities.put(m.id(), state.turn);
    }

    DialogAct act = analysis.act;
    if (act == DialogAct::FAREWELL) end(turn);
    else if (q && q->kind == QuestionKind::WRAP_UP) handleWrapUp(turn, analysis);
    else if (act == DialogAct::CLARIFY && q) clarify(turn, *q);
    else if (act == DialogAct::ASK_MEANING) explainMeaning(turn, analysis, q);
    else if (act == DialogAct::CHANGE_TOPIC) changeTopic(turn, analysis);
    else if (state.expectingName) handleName(turn, analysis);
    else if (q && q->kind == QuestionKind::TOPIC_CHOICE) handleTopicChoice(turn, analysis);
    else if (act == DialogAct::ASK_BACK) answerBack(turn, analysis, bankQ);
    else if (act == DialogAct::ASK_WHY) explainWhy(turn, q);
    else if (act == DialogAct::USER_QUESTION) answerUserQuestion(turn, analysis, q);
    else if (act == DialogAct::DONT_KNOW) handleDontKnow(turn, analysis, q, bankQ);
    else if (act == DialogAct::THANKS && analysis.wordCount() <= 4) {
        turn.say(turn.pick(TemplateCategory::THANKS_REPLY));
        if (q) reAsk(turn, *q);
        else nextStep(turn, analysis);
    } else if (act == DialogAct::GREETING && q && q->kind != QuestionKind::SMALLTALK) {
        turn.say(turn.pick(TemplateCategory::GREETING, {}, std::nullopt, Strings{u"reply"}, U(u"reply")));
        reAsk(turn, *q);
    } else {
        handleAnswer(turn, analysis);
    }
    return turn.finish(std::move(correction), std::move(memories));
}

// ================================================================ handlers

void ConversationEngine::handleAnswer(Turn& turn, const UserAnalysis& analysis) {
    SessionState& state = turn.state;
    turn.stage(DialogueStage::RESPOND_TO_ANSWER);
    maybeFollowTopic(state, analysis);
    auto focus = followUps_.chooseFocus(analysis, state);
    react(turn, analysis, focus);
    comment(turn, analysis, focus);
    nextStep(turn, analysis, focus);
}

void ConversationEngine::react(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focus) {
    SessionState& state = turn.state;
    const auto q = state.question;
    Slots values;
    if (focus) values = slots_.entity(*focus->entity, focus->plural);
    values = plus(values, nameSlots(state));
    if (focus && focus->owner) {
        values[u"who"] = *focus->owner;
        values[u"whom"] = whom(*focus->owner);
    }
    Strings tags = contextTags(analysis, focus, q);
    if (auto e = echoAdjective(analysis)) values[u"adj"] = e->first;
    bool shortOpen = analysis.wordCount() <= 2 && analysis.entities.empty() && q && q->type == QuestionType::OPEN;
    Mood mood = analysis.yesNo == YesNo::NO && analysis.mood() != Mood::NEGATIVE ? Mood::NEUTRAL : analysis.mood();
    bool problem = focus && content.chainHas(focus->category(), u"problem");
    TemplateCategory category;
    if (analysis.mood() == Mood::NEGATIVE && analysis.sentiment.score <= -0.7) category = TemplateCategory::EMPATHY;
    else if (problem && analysis.mood() != Mood::POSITIVE && (focus->tokenStart >= 0 || analysis.mood() == Mood::NEGATIVE))
        category = TemplateCategory::EMPATHY;
    else if (focus && focus->entity->wow && !focus->owner) category = TemplateCategory::SURPRISE;
    else if (analysis.expressesOpinion && state.level >= CefrLevel::B1 && q &&
             (q->kind == QuestionKind::OPINION || q->kind == QuestionKind::COMPARISON))
        category = turn.rnd().nextDouble() < 0.22 ? TemplateCategory::DISAGREE : TemplateCategory::AGREE;
    else if (shortOpen) category = TemplateCategory::ENCOURAGE;
    else category = TemplateCategory::SHOW_INTEREST;

    auto r = turn.pick(category, values, mood, tags);
    if (!r) r = turn.pick(TemplateCategory::SHOW_INTEREST, values, mood, tags);
    if (!r) r = turn.pick(TemplateCategory::SHOW_INTEREST, nameSlots(state), Mood::NEUTRAL);
    turn.say(r);
}

Strings ConversationEngine::contextTags(const UserAnalysis& analysis, const std::optional<EntityMention>& focus,
                                        const std::optional<AskedQuestion>& q) const {
    // Ordered most specific first; TemplateEngine prefers templates for earlier tags.
    Strings tags;
    if (focus) {
        addTag(tags, u"ctx:ent:" + focus->id());
        for (const auto* c : content.categoryChain(focus->category())) addTag(tags, u"ctx:cat:" + c->id);
    }
    if (auto e = echoAdjective(analysis)) addTag(tags, e->second ? u"ctx:adj_pos" : u"ctx:adj_neg");
    bool negated = false;
    for (const auto& w : analysis.words) if (in(w, {u"not", u"never", u"fail", u"failed"})) negated = true;
    bool achievement = false, likes = false;
    for (const auto& l : analysis.lemmas) {
        if (in(l, ACHIEVEMENT_VERBS())) achievement = true;
        if (in(l, LIKE_VERBS())) likes = true;
    }
    if (achievement && !negated && analysis.mood() != Mood::NEGATIVE) addTag(tags, u"ctx:achievement");
    if (focus && focus->owner) addTag(tags, u"ctx:third");
    if (focus && focus->entity->act) addTag(tags, u"ctx:act");
    if (likes && analysis.yesNo != YesNo::NO) addTag(tags, u"ctx:likes");
    if (analysis.expressesOpinion) addTag(tags, u"ctx:opinion");
    if (q && q->type == QuestionType::YES_NO && analysis.yesNo) addTag(tags, *analysis.yesNo == YesNo::YES ? u"ctx:yes" : u"ctx:no");
    if (analysis.wordCount() <= 3) addTag(tags, u"ctx:short");
    std::optional<Tense> tense = analysis.tense;
    if (!tense && q) tense = q->tense;
    addTag(tags, tense == Tense::PAST ? u"ctx:past" : tense == Tense::FUTURE ? u"ctx:future" : u"ctx:present");
    return tags;
}

std::optional<std::pair<U, bool>> ConversationEngine::echoAdjective(const UserAnalysis& analysis) const {
    const Strings& w = analysis.words;
    if (w.empty() || !in(w.front(), {u"it", u"that", u"this", u"the", u"everything", u"there"})) return std::nullopt;
    for (size_t i = 0; i < w.size(); i++) {
        bool negated = false;
        for (size_t d = 1; d <= 2; d++) {
            if (i >= d && in(w[i - d], {u"not", u"never", u"no"})) negated = true;
        }
        if (negated) continue;
        if (in(w[i], lexicon_.evaluativePositive)) return std::make_pair(w[i], true);
        if (in(w[i], lexicon_.evaluativeNegative)) return std::make_pair(w[i], false);
    }
    return std::nullopt;
}

std::vector<QuestionCandidate> ConversationEngine::thirdPersonCandidates(Turn& turn, const EntityMention& focus, const UserAnalysis& analysis) {
    std::vector<QuestionCandidate> out;
    if (!focus.owner) return out;
    const U& owner = *focus.owner;
    SessionState& state = turn.state;
    Slots values = slots_.entity(*focus.entity, focus.plural);
    values[u"who"] = owner;
    values[u"whom"] = whom(owner);
    values[u"whose"] = whose(owner);
    Strings tags = contextTags(analysis, focus, state.question);
    for (int k = 0; k < 2; k++) {
        Opt text = turn.peek(TemplateCategory::THIRD_PERSON_FOLLOWUP, values, tags);
        if (!text) continue;
        if (has(state.askedTexts, TemplateEngine::normalize(*text))) continue;
        bool dup = false;
        for (const auto& c : out) if (c.text == *text) dup = true;
        if (dup) continue;
        QuestionType type = FollowUpPlanner::typeOf(*text);
        QuestionCandidate c = qc(*text, QuestionKind::GENERIC_FOLLOWUP, state.currentTopic, 1.5);
        c.type = type;
        c.tense = analysis.tense.value_or(Tense::PRESENT);
        c.suggestions = FollowUpPlanner::suggestionsFor(*text, type);
        out.push_back(std::move(c));
    }
    return out;
}

void ConversationEngine::comment(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focus) {
    SessionState& state = turn.state;
    const EngineSettings& settings = turn.ctx.settings;
    double probability = settings.complexity == ResponseComplexity::SIMPLE     ? 0.12
                         : settings.complexity == ResponseComplexity::BALANCED ? 0.45
                                                                               : 0.8;
    if (state.level == CefrLevel::A1) probability *= 0.6;
    KRandom rnd = turn.rnd();
    // A learner with a real problem ("I have a headache", "I'm so tired") gets a friendly
    // suggestion; a neutral mention ("I worked a lot") does not.
    const EntityMention* problem = nullptr;
    for (const auto& m : analysis.entities) {
        if (!m.entity->tips.empty() && !m.negated && !m.owner) {
            problem = &m;
            break;
        }
    }
    bool illness = problem && content.chainHas(problem->category(), u"illness");
    if (problem && analysis.mood() != Mood::POSITIVE && (analysis.sentiment.score < 0 || illness)) {
        U used = join(state.usedSentences, u" ");
        Strings fresh;
        for (const auto& t : problem->entity->tips) if (!contains(used, u"maybe you could " + t)) fresh.push_back(t);
        U tip = !fresh.empty() ? rnd.pick(fresh) : rnd.pick(problem->entity->tips);
        Slots values{{u"tip", tip}};
        values = plus(values, slots_.entity(*problem->entity, problem->plural));
        turn.say(turn.pick(TemplateCategory::SUGGESTION, values));
        return;
    }
    // Vocabulary introduction, at most every five turns.
    if (settings.complexity != ResponseComplexity::SIMPLE && state.turn - state.lastVocabTurn >= 5 && state.smalltalkDone &&
        rnd.nextDouble() < 0.5) {
        if (introduceVocabulary(turn)) return;
    }
    if (rnd.nextDouble() > probability) return;
    const EntityMention* commentEntity = nullptr;
    for (const auto& m : analysis.entities) {
        if (m.negated) continue;
        if ((!focus || m != *focus) && noteFor(m, state)) {
            commentEntity = &m;
            break;
        }
    }
    if (!commentEntity) {
        for (const auto& m : analysis.entities) {
            if (!m.negated && noteFor(m, state)) {
                commentEntity = &m;
                break;
            }
        }
    }
    if (commentEntity) {
        if (auto note = noteFor(*commentEntity, state)) {
            turn.say(note);
            return;
        }
    }
    if (focus && focus->entity->act && !focus->owner && analysis.mood() != Mood::NEGATIVE && analysis.yesNo != YesNo::NO) {
        turn.say(turn.pick(TemplateCategory::SHARE_EXPERIENCE, slots_.entity(*focus->entity, focus->plural)));
    }
}

std::optional<Rendered> ConversationEngine::noteFor(const EntityMention& m, const SessionState& state) const {
    std::vector<const Leveled*> notes;
    for (const auto& n : m.entity->notes) notes.push_back(&n);
    for (const auto* c : content.categoryChain(m.category())) for (const auto& n : c->notes) notes.push_back(&n);
    Slots values = slots_.entity(*m.entity, m.plural);
    for (const auto* n : notes) {
        if (!(n->lv.contains(state.level) || n->lv.max < state.level)) continue;
        auto text = templates_.render(n->t, values);
        if (!text) continue;
        if (has(state.usedSentences, TemplateEngine::normalize(*text))) continue;
        return Rendered{std::nullopt, *text};
    }
    return std::nullopt;
}

bool ConversationEngine::introduceVocabulary(Turn& turn) {
    SessionState& state = turn.state;
    U topic = content.topicById.count(state.currentTopic) ? state.currentTopic : U(u"general");
    KRandom r = turn.rnd();
    const VocabDef* v = vocabulary_.pickIntroduction(topic, state.level, turn.ctx.vocabulary, state.introducedVocab, r);
    if (!v) return false;
    auto rendered = turn.pick(TemplateCategory::VOCAB_INTRO, Slots{{u"word", v->w}, {u"definition", v->d}, {u"example", v->ex}, {u"pos", v->pos}});
    if (!rendered) return false;
    turn.say(rendered);
    state.introducedVocab.push_back(v->w);
    state.lastVocabTurn = state.turn;
    turn.introducedWord = v->w;
    turn.vocab.push_back(v->w);
    return true;
}

int ConversationEngine::depthLimit(const SessionState& state, const LearnerContext& ctx) const {
    if (state.question && state.question->kind == QuestionKind::SMALLTALK) return 1;
    int base = followUpDepth(ctx.settings.difficulty);
    return state.level == CefrLevel::A1 ? std::max(base - 1, 1) : base;
}

void ConversationEngine::nextStep(Turn& turn, const UserAnalysis& analysis, const std::optional<EntityMention>& focusIn) {
    SessionState& state = turn.state;
    const LearnerContext& ctx = turn.ctx;
    const auto q = state.question;
    Strings keys = QuestionPlanner::answerKeys(analysis, content);
    USet keywordSet(analysis.lemmas.begin(), analysis.lemmas.end());
    for (const auto& m : analysis.entities) keywordSet.insert(m.id());

    if (state.turn >= ctx.settings.sessionLength && !state.offeredWrapUp && state.smalltalkDone) {
        offerWrapUp(turn);
        return;
    }

    const QuestionDef* lastBank = state.lastBankQuestionId ? content.question(*state.lastBankQuestionId) : nullptr;
    if (q && state.followDepth < depthLimit(state, ctx) && q->kind != QuestionKind::NAME) {
        std::vector<QuestionCandidate> candidates;
        std::optional<EntityMention> focus = focusIn ? focusIn : followUps_.chooseFocus(analysis, state);
        Tense tense = analysis.tense.value_or(q->tense);
        if (focus) {
            // "My mother is a teacher": ask about the mother, not "Do you like your job?".
            auto more = focus->owner ? thirdPersonCandidates(turn, *focus, analysis) : followUps_.entityCandidates(*focus, &analysis, state, tense);
            for (auto& c : more) candidates.push_back(std::move(c));
        }
        if (q->kind == QuestionKind::BANK || q->kind == QuestionKind::SMALLTALK) {
            const QuestionDef* bank = q->id ? content.question(*q->id) : nullptr;
            KRandom r = turn.rnd();
            auto n = planner_.next(bank, keys, state.scenarioId, state, ctx, keywordSet, r, false);
            if (n) {
                const QuestionDef& nq = *n->first;
                U topic = topicOf(nq);
                QuestionKind kind = kindFor(nq);
                KRandom r2 = turn.rnd();
                U text = planner_.renderText(nq, state, r2);
                candidates.push_back(planner_.candidate(nq, topic, kind, text, n->second ? 1.6 : 0.6));
            }
        }
        if (candidates.empty() && analysis.wordCount() >= 3 && state.level >= CefrLevel::A2 && q->kind != QuestionKind::SMALLTALK &&
            turn.rnd().nextDouble() < 0.6) {
            TemplateCategory cat = analysis.expressesOpinion || q->kind == QuestionKind::OPINION || q->kind == QuestionKind::COMPARISON
                                       ? TemplateCategory::WHY_FOLLOWUP
                                       : TemplateCategory::GENERIC_FOLLOWUP;
            Opt text = turn.peek(cat, {}, contextTags(analysis, focus, q));
            if (text && !has(state.askedTexts, TemplateEngine::normalize(*text))) {
                QuestionCandidate c = qc(*text, QuestionKind::GENERIC_FOLLOWUP, state.currentTopic, 0.5);
                c.tense = tense;
                candidates.push_back(std::move(c));
            }
        }
        if (candidates.empty() && analysis.wordCount() <= 2 && q->type == QuestionType::OPEN && analysis.act == DialogAct::STATEMENT) {
            if (Opt text = turn.peek(TemplateCategory::SHORT_ANSWER_NUDGE)) {
                candidates.push_back(qc(*text, QuestionKind::GENERIC_FOLLOWUP, state.currentTopic, 0.5));
            }
        }
        KRandom r = turn.rnd();
        auto chosen = pickIndex(candidates, r, [](const QuestionCandidate& c) { return c.weight; });
        if (chosen) {
            const QuestionCandidate& c = candidates[*chosen];
            turn.stage(DialogueStage::ASK_FOLLOWUP);
            if (c.id) {
                askBank(turn, *content.question(*c.id), c.text);
            } else {
                state.followDepth++;
                turn.ask(c);
            }
            return;
        }
    }

    if ((q && (q->kind == QuestionKind::SMALLTALK || q->kind == QuestionKind::NAME)) || !state.smalltalkDone) {
        state.smalltalkDone = true;
        turn.stage(DialogueStage::CONTINUE_OR_CHANGE_TOPIC);
        startTopic(turn, state.currentTopic, true);
        return;
    }

    if (!state.expandedInScenario && state.scenarioQuestions >= 2 && state.level >= CefrLevel::A2 && expand(turn)) return;

    if (state.turn - state.lastReviewTurn >= 7 && review(turn)) state.lastReviewTurn = state.turn;

    turn.stage(DialogueStage::CONTINUE_OR_CHANGE_TOPIC);
    nextScenarioQuestion(turn, lastBank, keys, keywordSet);
}

U ConversationEngine::topicOf(const QuestionDef& q) const {
    auto it = content.questionTopic.find(q.id);
    return it == content.questionTopic.end() ? U(u"free") : it->second;
}

QuestionKind ConversationEngine::kindFor(const QuestionDef& q) const {
    return topicOf(q) == u"smalltalk" ? QuestionKind::SMALLTALK : QuestionKind::BANK;
}

void ConversationEngine::askBank(Turn& turn, const QuestionDef& q, const Opt& text) {
    SessionState& state = turn.state;
    U rendered;
    if (text) {
        rendered = *text;
    } else {
        KRandom r = turn.rnd();
        rendered = planner_.renderText(q, state, r);
    }
    U topic = topicOf(q);
    if (topic != u"smalltalk") state.scenarioQuestions++;
    state.lastBankQuestionId = q.id;
    state.followDepth = 0;
    turn.askedQuestionId = q.id;
    turn.ask(planner_.candidate(q, topic == u"smalltalk" ? state.currentTopic : topic, kindFor(q), rendered));
}

void ConversationEngine::askSmalltalk(Turn& turn) {
    SessionState& state = turn.state;
    KRandom r = turn.rnd();
    const ScenarioDef* sc = planner_.chooseScenario(u"smalltalk", state, turn.ctx, r);
    const QuestionDef* q = nullptr;
    if (sc) {
        KRandom r2 = turn.rnd();
        q = planner_.entryQuestion(*sc, state, turn.ctx, r2);
    }
    if (!q) {
        state.smalltalkDone = true;
        startTopic(turn, state.currentTopic, true);
        return;
    }
    turn.stage(DialogueStage::ASK_QUESTION);
    askBank(turn, *q);
}

static int maxPerScenario(CefrLevel level) { return level <= CefrLevel::A2 ? 4 : 5; }

void ConversationEngine::startTopic(Turn& turn, const U& topicIn, bool announce) {
    const U topic = topicIn;  // may alias state.currentTopic
    SessionState& state = turn.state;
    turn.stage(DialogueStage::TOPIC_DISCOVERY);
    state.currentTopic = topic;
    state.scenarioId.reset();
    state.scenarioQuestions = 0;
    state.followDepth = 0;
    state.expandedInScenario = false;
    if (topic == u"free") {
        auto p = turn.pick(TemplateCategory::TOPIC_DISCOVERY);
        U prompt = p ? p->text : U(u"What would you like to talk about today?");
        std::vector<const TopicDef*> others;
        for (const auto& t : content.topics) if (t.id != u"free") others.push_back(&t);
        KRandom r = turn.rnd();
        r.shuffle(others);
        Strings sample;
        for (size_t i = 0; i < others.size() && i < 3; i++) sample.push_back(u"Let's talk about " + lower(others[i]->name) + u".");
        QuestionCandidate c = qc(prompt, QuestionKind::TOPIC_CHOICE, topic, 1.0);
        c.suggestions = sample;
        turn.ask(c);
        return;
    }
    const TopicDef* def = content.topic(topic);
    if (announce && def) turn.say(turn.pick(TemplateCategory::TOPIC_INTRO, plus(Slots{{u"topic", lower(def->name)}}, nameSlots(state))));
    if (askMemoryQuestion(turn)) return;
    nextScenarioQuestion(turn, nullptr, {}, {});
}

bool ConversationEngine::askMemoryQuestion(Turn& turn) {
    SessionState& state = turn.state;
    if (!state.memoryRefsUsed.empty()) return false;
    KRandom r = turn.rnd();
    auto m = memory_.select(turn.ctx.memories, state, state.epochDay, r);
    if (!m) return false;
    const EntityDef* e = m->entityId ? content.entity(*m->entityId) : nullptr;
    if (!e) return false;
    EntityMention mention;
    mention.entity = e;
    mention.surface = e->name ? *e->name : e->forms.front();
    mention.plural = e->pl;
    mention.negated = false;
    mention.tokenStart = -1;
    mention.tokenEnd = -1;
    Tense tense = m->type == MemoryType::PLAN ? Tense::FUTURE : Tense::PRESENT;
    auto questions = followUps_.entityCandidates(mention, nullptr, state, Tense::PRESENT, U(u"recent"));
    for (auto& c : followUps_.entityCandidates(mention, nullptr, state, tense)) questions.push_back(std::move(c));
    KRandom r2 = turn.rnd();
    auto idx = pickIndex(questions, r2, [](const QuestionCandidate& c) { return c.weight; });
    if (!idx) return false;
    QuestionCandidate question = questions[*idx];
    Slots values = slots_.entity(*e, e->pl, u"mem_");
    values[u"mem"] = values.at(u"mem_x");
    auto ing = values.find(u"mem_do_ing");
    values[u"mem_ing"] = ing != values.end() ? ing->second : values.at(u"mem_x");
    U tag = m->type == MemoryType::EXPERIENCE ? u"experience" : m->type == MemoryType::PLAN ? u"plan" : u"interest";
    auto intro = turn.pick(TemplateCategory::MEMORY_REFERENCE, plus(values, nameSlots(state)), std::nullopt, {}, tag);
    if (!intro) return false;
    turn.say(intro);
    state.memoryRefsUsed.push_back(m->key);
    turn.usedMemories.push_back(m->key);
    turn.stage(DialogueStage::ASK_QUESTION);
    question.kind = QuestionKind::MEMORY;
    turn.ask(question);
    return true;
}

void ConversationEngine::nextScenarioQuestion(Turn& turn, const QuestionDef* lastBank, const Strings& keys, const USet& keywords) {
    SessionState& state = turn.state;
    const LearnerContext& ctx = turn.ctx;
    const U topic = state.currentTopic;
    if (topic == u"free" || !content.topicById.count(topic)) {
        startTopic(turn, u"free", false);
        return;
    }
    const ScenarioDef* scenario = nullptr;
    if (state.scenarioId) {
        auto it = content.scenarioById.find(*state.scenarioId);
        if (it != content.scenarioById.end()) scenario = it->second;
    }
    const QuestionDef* next = nullptr;
    if (scenario && state.scenarioQuestions < maxPerScenario(state.level)) {
        const QuestionDef* fromLast = nullptr;
        if (lastBank) {
            auto it = content.questionTopic.find(lastBank->id);
            if (it != content.questionTopic.end() && it->second == topic) fromLast = lastBank;
        }
        KRandom r = turn.rnd();
        auto n = planner_.next(fromLast, keys, scenario->id, state, ctx, keywords, r);
        if (n) next = n->first;
    }
    if (!next) {
        if (scenario) {
            state.completedScenarios.push_back(scenario->id);
            turn.completedScenario = scenario->id;
            if (has(state.topics, u"free") && state.topics.size() == 1) {
                turn.say(turn.pick(TemplateCategory::CONTINUE));
                startTopic(turn, u"free", false);
                return;
            }
            if (state.topics.size() > 1) {
                state.topicIndex = (state.topicIndex + 1) % static_cast<int>(state.topics.size());
                const U nextTopic = state.topics[state.topicIndex];
                if (nextTopic != topic) {
                    announceTopicChange(turn, nextTopic);
                    startTopic(turn, nextTopic, false);
                    return;
                }
            }
            turn.say(turn.pick(TemplateCategory::CONTINUE));
        }
        {
            KRandom r = turn.rnd();
            scenario = planner_.chooseScenario(topic, state, ctx, r);
        }
        if (!scenario) {
            // Every scenario of this topic was used in this session: start over.
            auto& done = state.completedScenarios;
            done.erase(std::remove_if(done.begin(), done.end(),
                                      [&](const U& s) {
                                          auto it = content.scenarioTopic.find(s);
                                          return it != content.scenarioTopic.end() && it->second == topic;
                                      }),
                       done.end());
            KRandom r = turn.rnd();
            scenario = planner_.chooseScenario(topic, state, ctx, r);
        }
        if (!scenario) {
            if (!expand(turn)) end(turn);
            return;
        }
        state.scenarioId = scenario->id;
        state.scenarioQuestions = 0;
        state.expandedInScenario = false;
        KRandom r = turn.rnd();
        next = planner_.entryQuestion(*scenario, state, ctx, r);
    }
    if (!next) {
        if (!expand(turn)) end(turn);
        return;
    }
    turn.stage(DialogueStage::ASK_QUESTION);
    askBank(turn, *next);
}

bool ConversationEngine::expand(Turn& turn) {
    SessionState& state = turn.state;
    const TopicDef* def = content.topic(state.currentTopic);
    if (!def) return false;
    KRandom rnd = turn.rnd();
    CefrLevel level = state.level;
    std::vector<const Leveled*> subjects;
    for (const auto& s : def->subjects) if (s.lv.contains(level)) subjects.push_back(&s);
    std::vector<const PairDef*> pairs;
    for (const auto& p : def->pairs) if (p.lv.contains(level)) pairs.push_back(&p);
    if (subjects.empty() && pairs.empty()) return false;
    bool useComparison = !pairs.empty() && (subjects.empty() || rnd.nextBoolean());
    QuestionCandidate question;
    if (useComparison) {
        std::vector<const PairDef*> fresh;
        for (const auto* p : pairs) if (!has(state.usedOpinions, TemplateEngine::normalize(p->a + p->b))) fresh.push_back(p);
        if (fresh.empty()) fresh = pairs;
        const PairDef* p = rnd.pick(fresh);
        state.usedOpinions.push_back(TemplateEngine::normalize(p->a + p->b));
        Opt text = turn.peek(TemplateCategory::COMPARISON_QUESTION, Slots{{u"a", p->a}, {u"b", p->b}});
        if (!text) return false;
        question = qc(*text, QuestionKind::COMPARISON, state.currentTopic, 1.0);
        question.type = QuestionType::CHOICE;
        question.options = {p->a, p->b};
        question.suggestions = {u"I prefer " + p->a + u".", u"I prefer " + p->b + u".", u"It depends."};
    } else {
        std::vector<const Leveled*> fresh;
        for (const auto* s : subjects) if (!has(state.usedOpinions, TemplateEngine::normalize(s->t))) fresh.push_back(s);
        if (fresh.empty()) fresh = subjects;
        const Leveled* s = rnd.pick(fresh);
        state.usedOpinions.push_back(TemplateEngine::normalize(s->t));
        Opt text = turn.peek(TemplateCategory::OPINION_QUESTION, Slots{{u"subject", s->t}});
        if (!text) return false;
        question = qc(*text, QuestionKind::OPINION, state.currentTopic, 1.0);
        question.suggestions = {u"I think it's great.", u"In my opinion, it depends.", u"I'm not sure."};
    }
    turn.stage(DialogueStage::EXPAND_CONVERSATION);
    std::vector<const Leveled*> opinions;
    for (const auto& o : def->opinions) {
        if (o.lv.contains(level) && !has(state.usedSentences, TemplateEngine::normalize(o.t))) opinions.push_back(&o);
    }
    if (!opinions.empty() && rnd.nextDouble() < 0.7) {
        const Leveled* o = rnd.pick(opinions);
        auto r = turn.pick(TemplateCategory::GIVE_OPINION, Slots{{u"opinion", o->t}});
        if (r) {
            turn.say(r);
            state.lastOpinionWhy = o->why;
        }
    }
    state.expandedInScenario = true;
    state.followDepth = std::max(depthLimit(state, turn.ctx) - 1, 0);
    turn.ask(question);
    return true;
}

bool ConversationEngine::review(Turn& turn) {
    SessionState& state = turn.state;
    OMap<int> counts;
    for (const auto& e : state.sessionErrors) if (!has(state.reviewedRules, e)) counts[e]++;
    const U* ruleId = nullptr;
    int best = 0;
    for (const auto& [k, v] : counts) {
        if (!ruleId || v > best) {
            ruleId = &k;
            best = v;
        }
    }
    if (!ruleId) return false;
    const U id = *ruleId;
    auto it = content.grammarRuleById.find(id);
    if (it == content.grammarRuleById.end()) return false;
    const GrammarRuleDef* rule = it->second;
    if (rule->examples.empty()) return false;
    auto r = turn.pick(TemplateCategory::REVIEW_TIP, Slots{{u"tip", rule->examples.front()}, {u"rule", rule->name}});
    if (!r) return false;
    turn.stage(DialogueStage::REVIEW_ENGLISH);
    turn.say(r);
    state.reviewedRules.push_back(id);
    return true;
}

void ConversationEngine::offerWrapUp(Turn& turn) {
    SessionState& state = turn.state;
    state.offeredWrapUp = true;
    turn.stage(DialogueStage::CONTINUE_OR_CHANGE_TOPIC);
    Opt text = turn.peek(TemplateCategory::WRAP_UP_OFFER, nameSlots(state));
    QuestionCandidate c = qc(text ? *text : U(u"Do you want to keep going?"), QuestionKind::WRAP_UP, state.currentTopic, 1.0);
    c.type = QuestionType::YES_NO;
    c.suggestions = {u"Yes, let's keep going!", u"No, let's stop here."};
    turn.ask(c);
}

void ConversationEngine::handleWrapUp(Turn& turn, const UserAnalysis& analysis) {
    if (analysis.yesNo == YesNo::NO || analysis.act == DialogAct::DENY) {
        end(turn);
        return;
    }
    auto r = turn.pick(TemplateCategory::CONTINUE, {}, std::nullopt, {}, U(u"keep_going"));
    if (!r) r = turn.pick(TemplateCategory::CONTINUE);
    turn.say(r);
    SessionState& state = turn.state;
    turn.stage(DialogueStage::CONTINUE_OR_CHANGE_TOPIC);
    const QuestionDef* last = state.lastBankQuestionId ? content.question(*state.lastBankQuestionId) : nullptr;
    nextScenarioQuestion(turn, last, Strings{u"any"}, {});
}

void ConversationEngine::end(Turn& turn) {
    SessionState& state = turn.state;
    turn.stage(DialogueStage::END_CONVERSATION);
    auto r = turn.pick(TemplateCategory::END, nameSlots(state));
    turn.say(r ? r : std::optional<Rendered>(Rendered{std::nullopt, u"Goodbye! Great job today."}));
    state.ended = true;
    turn.ended = true;
}

void ConversationEngine::clarify(Turn& turn, const AskedQuestion& q) {
    turn.stage(DialogueStage::ASK_QUESTION);
    turn.say(turn.pick(TemplateCategory::CLARIFY_REPHRASE));
    const QuestionDef* bank = q.id ? content.question(*q.id) : nullptr;
    U simpler = q.text;
    if (q.easy) {
        simpler = *q.easy;
    } else if (bank) {
        for (const auto& t : bank->t) {
            if (t != q.text) {
                simpler = t;
                break;
            }
        }
    }
    AskedQuestion copy = q;
    copy.text = simpler;
    turn.reAsk(copy);
}

void ConversationEngine::reAsk(Turn& turn, const AskedQuestion& q) {
    turn.say(turn.pick(TemplateCategory::RETURN_TO_QUESTION));
    turn.reAsk(q);
}

void ConversationEngine::explainMeaning(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q) {
    const Opt& word = analysis.askedMeaningOf;
    const VocabDef* v = nullptr;
    if (word) {
        auto it = content.vocabularyByWord.find(*word);
        if (it == content.vocabularyByWord.end()) it = content.vocabularyByWord.find(morph_.lemma(*word));
        if (it != content.vocabularyByWord.end()) v = it->second;
    }
    if (v) {
        turn.say(turn.pick(TemplateCategory::MEANING, Slots{{u"word", v->w}, {u"definition", v->d}, {u"example", v->ex}, {u"pos", v->pos}},
                           std::nullopt, {}, U(u"known")));
        turn.introducedWord = v->w;
        turn.vocab.push_back(v->w);
    } else {
        turn.say(turn.pick(TemplateCategory::MEANING, Slots{{u"word", word ? *word : U(u"that")}}, std::nullopt, {}, U(u"unknown")));
    }
    if (q) reAsk(turn, *q);
    else nextStep(turn, analysis);
}

void ConversationEngine::changeTopic(Turn& turn, const UserAnalysis& analysis) {
    SessionState& state = turn.state;
    U target;
    if (analysis.requestedTopic && content.topicById.count(*analysis.requestedTopic) && *analysis.requestedTopic != state.currentTopic) {
        target = *analysis.requestedTopic;
    } else {
        Strings pool;
        if (state.topics.size() > 1 && !has(state.topics, u"free")) pool = state.topics;
        else for (const auto& t : content.topics) pool.push_back(t.id);
        Strings others;
        for (const auto& t : pool) if (t != state.currentTopic && t != u"free") others.push_back(t);
        KRandom r = turn.rnd();
        target = others.empty() ? state.currentTopic : r.pick(others);
    }
    if (state.scenarioId) state.completedScenarios.push_back(*state.scenarioId);
    turn.stage(DialogueStage::CONTINUE_OR_CHANGE_TOPIC);
    announceTopicChange(turn, target);
    state.smalltalkDone = true;
    startTopic(turn, target, false);
}

void ConversationEngine::announceTopicChange(Turn& turn, const U& topic) {
    const TopicDef* def = content.topic(topic);
    if (topic == u"free" || !def) turn.say(turn.pick(TemplateCategory::CHANGE_TOPIC, {}, std::nullopt, {}, U(u"free")));
    else turn.say(turn.pick(TemplateCategory::CHANGE_TOPIC, Slots{{u"topic", lower(def->name)}}));
}

void ConversationEngine::handleName(Turn& turn, const UserAnalysis& analysis) {
    SessionState& state = turn.state;
    state.expectingName = false;
    turn.stage(DialogueStage::INTRODUCTION);
    if (analysis.nameCandidate) {
        const U name = *analysis.nameCandidate;
        state.userName = name;
        turn.say(turn.pick(TemplateCategory::NAME_ACK, Slots{{u"name", name}}));
    } else {
        turn.say(turn.pick(TemplateCategory::SHOW_INTEREST, {}, Mood::NEUTRAL));
    }
    askSmalltalk(turn);
}

void ConversationEngine::handleTopicChoice(Turn& turn, const UserAnalysis& analysis) {
    SessionState& state = turn.state;
    Opt candidate = analysis.requestedTopic;
    if (!candidate) candidate = analysis.detectedTopic;
    if (!candidate) {
        OMap<double> filtered;
        for (const auto& [k, v] : analysis.topicScores) if (k != u"free") filtered.put(k, v);
        candidate = maxKey(filtered);
    }
    U chosen;
    if (candidate && content.topicById.count(*candidate) && *candidate != u"free") {
        chosen = *candidate;
    } else {
        USet doneTopics;
        for (const auto& s : state.completedScenarios) {
            auto it = content.scenarioTopic.find(s);
            if (it != content.scenarioTopic.end()) doneTopics.insert(it->second);
        }
        std::vector<const TopicDef*> open;
        for (const auto& t : content.topics) if (t.id != u"free" && !doneTopics.count(t.id)) open.push_back(&t);
        KRandom r = turn.rnd();
        if (!open.empty()) {
            chosen = r.pick(open)->id;
        } else {
            for (const auto& t : content.topics) {
                if (t.id != u"free") {
                    chosen = t.id;
                    break;
                }
            }
            if (chosen.empty()) throw std::runtime_error("Collection contains no element matching the predicate.");
        }
    }
    U name = lower(content.topic(chosen)->name);
    turn.say(turn.pick(TemplateCategory::TOPIC_INTRO, plus(Slots{{u"topic", name}}, nameSlots(state))));
    startTopic(turn, chosen, false);
}

void ConversationEngine::answerBack(Turn& turn, const UserAnalysis& analysis, const QuestionDef* bankQ) {
    SessionState& state = turn.state;
    turn.stage(DialogueStage::RESPOND_TO_ANSWER);
    auto focus = followUps_.chooseFocus(analysis, state);
    if (!analysis.entities.empty() || analysis.wordCount() > 4) react(turn, analysis, focus);
    Strings own;
    if (bankQ) for (const auto& b : bankQ->b) if (!has(state.usedSentences, TemplateEngine::normalize(b))) own.push_back(b);
    std::vector<const Leveled*> opinions;
    if (const TopicDef* def = content.topic(state.currentTopic)) {
        for (const auto& o : def->opinions) {
            if (o.lv.contains(state.level) && !has(state.usedSentences, TemplateEngine::normalize(o.t))) opinions.push_back(&o);
        }
    }
    Opt answer;
    {
        KRandom r1 = turn.rnd();
        if (!own.empty()) {
            answer = r1.pick(own);
        } else {
            KRandom r2 = turn.rnd();
            if (!opinions.empty()) {
                const Leveled* o = r2.pick(opinions);
                state.lastOpinionWhy = o->why;
                answer = o->t;
            }
        }
    }
    auto r = answer ? turn.pick(TemplateCategory::ANSWER_BACK, Slots{{u"answer", *answer}}, std::nullopt, {}, U(u"answer"))
                    : turn.pick(TemplateCategory::ANSWER_BACK, {}, std::nullopt, {}, U(u"generic"));
    turn.say(r);
    nextStep(turn, analysis, focus);
}

void ConversationEngine::explainWhy(Turn& turn, const std::optional<AskedQuestion>& q) {
    SessionState& state = turn.state;
    if (state.lastOpinionWhy) {
        const U why = *state.lastOpinionWhy;
        turn.say(turn.pick(TemplateCategory::EXPLAIN_REASON, Slots{{u"why", why}}, std::nullopt, {}, U(u"reason")));
        state.lastOpinionWhy.reset();
    } else {
        turn.say(turn.pick(TemplateCategory::EXPLAIN_REASON, {}, std::nullopt, {}, U(u"curious")));
    }
    if (q) turn.reAsk(*q);
    else offerWrapUp(turn);
}

void ConversationEngine::answerUserQuestion(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q) {
    static const Rx NAME(u"\\byour name\\b|\\bwho are you\\b");
    static const Rx HOW(u"\\bhow are you\\b|\\bhow is it going\\b|\\bhow about you\\b");
    static const Rx IDENTITY(u"\\b(are you|you are) (a |an )?(robot|human|real|ai|bot|machine|person|computer)");
    static const Rx FROM(u"\\bwhere (are you from|do you live|do you come from)\\b");
    static const Rx AGE(u"\\bhow old are you\\b");
    static const Rx ENTITY(u"\\b(do you|have you|would you|can you|are you)\\b");
    SessionState& state = turn.state;
    const U& text = analysis.normalized;
    const EntityMention* entity = analysis.entities.empty() ? nullptr : &analysis.entities.front();
    U tag;
    if (NAME.containsMatchIn(text)) tag = u"name";
    else if (HOW.containsMatchIn(text)) tag = u"how_are_you";
    else if (IDENTITY.containsMatchIn(text)) tag = u"identity";
    else if (FROM.containsMatchIn(text)) tag = u"from";
    else if (AGE.containsMatchIn(text)) tag = u"age";
    else if (entity && ENTITY.containsMatchIn(text)) tag = u"entity";
    else tag = u"generic";
    Slots values;
    if (entity) values = slots_.entity(*entity->entity, entity->plural);
    values = plus(values, nameSlots(state));
    turn.stage(DialogueStage::RESPOND_TO_ANSWER);
    auto r = turn.pick(TemplateCategory::USER_QUESTION_REPLY, values, std::nullopt, {}, tag);
    if (!r) r = turn.pick(TemplateCategory::USER_QUESTION_REPLY, {}, std::nullopt, {}, U(u"generic"));
    turn.say(r);
    if (q && q->kind != QuestionKind::SMALLTALK && analysis.entities.empty()) reAsk(turn, *q);
    else nextStep(turn, analysis);
}

void ConversationEngine::handleDontKnow(Turn& turn, const UserAnalysis& analysis, const std::optional<AskedQuestion>& q,
                                        const QuestionDef* bankQ) {
    SessionState& state = turn.state;
    turn.stage(DialogueStage::RESPOND_TO_ANSWER);
    turn.say(turn.pick(TemplateCategory::DONT_KNOW_REASSURE));
    if (bankQ) {
        KRandom r = turn.rnd();
        auto easier = planner_.next(bankQ, Strings{u"unknown"}, state.scenarioId, state, turn.ctx, USet(), r, false);
        if (easier) {
            turn.stage(DialogueStage::ASK_QUESTION);
            askBank(turn, *easier->first);
            return;
        }
        if (bankQ->easy && q && q->text != *bankQ->easy) {
            AskedQuestion copy = *q;
            copy.text = *bankQ->easy;
            turn.reAsk(copy);
            return;
        }
    }
    state.followDepth = depthLimit(state, turn.ctx);
    nextStep(turn, analysis);
}

void ConversationEngine::maybeFollowTopic(SessionState& state, const UserAnalysis& analysis) const {
    if (!analysis.detectedTopic) return;
    const U t = *analysis.detectedTopic;
    if (t == state.currentTopic || (state.question && state.question->kind == QuestionKind::SMALLTALK) || !content.topicById.count(t)) return;
    bool allowed = has(state.topics, u"free") || has(state.topics, t);
    const double* ts = analysis.topicScores.get(t);
    const double* cs = analysis.topicScores.get(state.currentTopic);
    bool strong = (ts ? *ts : 0.0) >= 3.0 && (cs ? *cs : 0.0) < 1.0;
    if (allowed && strong) {
        state.currentTopic = t;
        state.scenarioId.reset();
        state.scenarioQuestions = 0;
        state.expandedInScenario = false;
        auto it = std::find(state.topics.begin(), state.topics.end(), t);
        state.topicIndex = it == state.topics.end() ? 0 : static_cast<int>(it - state.topics.begin());
    }
}

std::optional<GrammarCorrection> ConversationEngine::correctionFor(const U& text, const UserAnalysis& analysis, SessionState& state,
                                                                   const LearnerContext& ctx) {
    CorrectionFrequency freq = ctx.settings.correctionFrequency;
    if (freq == CorrectionFrequency::OFF) return std::nullopt;
    DialogAct a = analysis.act;
    bool social = a == DialogAct::GREETING || a == DialogAct::THANKS || a == DialogAct::FAREWELL || a == DialogAct::CLARIFY ||
                  a == DialogAct::ASK_MEANING;
    if (social && analysis.wordCount() <= 5) return std::nullopt;
    // Right after a correction only clear mistakes are corrected, so the learner isn't nagged
    // about small things every turn; "Low" keeps its full gap.
    bool withinGap = state.turn - state.lastCorrectionTurn <= minTurnGap(freq);
    if (withinGap && freq == CorrectionFrequency::LOW) return std::nullopt;
    GrammarPolicy policy{minConfidence(freq), ctx.settings.showMinorCorrections};
    auto rules = grammar_.check(text, policy);
    std::optional<GrammarCorrection> model;
    if (ctx.settings.aiGrammar) model = modelCorrection(text, &analysis, &state, policy);
    auto result = mergeCorrections(std::move(rules), std::move(model));
    if (!result) return std::nullopt;
    if (!result->hasMajorIssues() && !ctx.settings.showMinorCorrections) return std::nullopt;
    if (withinGap) {
        bool clear = false;
        for (const auto& i : result->issues) if (!i.minor && i.confidence >= CLEAR_MISTAKE) clear = true;
        if (!clear) return std::nullopt;
    }
    state.lastCorrectionTurn = state.turn;
    for (const auto& i : result->issues) if (!i.minor) state.sessionErrors.push_back(i.ruleId);
    return result;
}

std::optional<GrammarCorrection> ConversationEngine::modelCorrection(const U& text, const UserAnalysis* analysis, const SessionState* state,
                                                                     const GrammarPolicy& policy) {
    GrammarModel* model = grammarModel_;
    if (!model) return std::nullopt;
    U cleaned = SPACES().replace(trim(Tokenizer::cleanQuotes(text)), U(u" "));
    size_t words = Tokenizer::words(cleaned).size();
    if (words < 2 || words > static_cast<size_t>(MAX_MODEL_WORDS)) return std::nullopt;
    Strings rewritten;
    for (const auto& sentence : Tokenizer::sentences(cleaned)) {
        if (Tokenizer::words(sentence).size() < 2) {
            rewritten.push_back(sentence);
            continue;
        }
        Opt fixed;
        try {
            fixed = model->correct(sentence);
        } catch (...) {
            fixed.reset();
        }
        rewritten.push_back(fixed ? *fixed : sentence);
    }
    U rewrite = join(rewritten, u" ");
    USet protectedWords;
    if (state && state->userName) protectedWords.insert(lower(*state->userName));
    if (analysis) {
        for (const auto& m : analysis->entities) {
            if (m.entity->proper) for (const auto& w : Tokenizer::words(lower(m.surface))) protectedWords.insert(w);
        }
    }
    return modelCorrections_.build(cleaned, rewrite, policy, [model](const U& w) { return model->canRead(w); }, protectedWords);
}

std::optional<GrammarCorrection> ConversationEngine::mergeCorrections(std::optional<GrammarCorrection> rules,
                                                                      std::optional<GrammarCorrection> model) const {
    if (!model) return rules;
    if (!rules) return model;
    U modelText = lower(model->corrected);
    for (const auto& i : rules->issues) {
        Rx rx(u"(?<![a-z'])" + rxEscape(lower(i.replacement)) + u"(?![a-z'])");
        if (!rx.containsMatchIn(modelText)) return rules;
    }
    GrammarCorrection out;
    out.original = rules->original;
    out.corrected = model->corrected;
    out.natural = model->natural;
    out.issues = rules->issues;
    for (const auto& m : model->issues) {
        bool overlaps = false;
        for (const auto& r : rules->issues) {
            if (containsIgnoreCase(r.original, m.original) || containsIgnoreCase(m.original, r.original)) overlaps = true;
        }
        if (!overlaps) out.issues.push_back(m);
    }
    return out;
}

Slots ConversationEngine::nameSlots(const SessionState& state) const {
    if (state.userName) return Slots{{u"name", *state.userName}};
    return {};
}

bool ConversationEngine::alreadyAnswered(const QuestionDef& q, const SessionState& state) const {
    if (state.discussedEntities.empty()) return false;
    if (q.t.empty()) return false;
    const U& first = q.t.front();
    if (!POSSESSION_QUESTION().containsMatchIn(first)) return false;
    auto it = questionEntities_.find(q.id);
    if (it == questionEntities_.end()) {
        USet ids;
        for (const auto& m : nlu_.entitiesIn(first)) ids.insert(m.id());
        it = questionEntities_.emplace(q.id, std::move(ids)).first;
    }
    for (const auto& id : it->second) if (state.discussedEntities.contains(id)) return true;
    return false;
}

}  // namespace lola
