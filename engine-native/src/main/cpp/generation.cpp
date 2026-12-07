#include "generation.h"

#include <algorithm>
#include <cmath>

namespace lola {

Strings splitRx(const U& s, const Rx& rx) {
    Strings out;
    size_t last = 0;
    for (const auto& m : rx.findAll(s)) {
        if (m.end == m.start) continue;
        out.push_back(s.substr(last, m.start - last));
        last = m.end;
    }
    out.push_back(s.substr(last));
    return out;
}

static bool has(const Strings& v, const U& x) { return std::find(v.begin(), v.end(), x) != v.end(); }

// ================================================================== slots

Slots SlotBuilder::entity(const EntityDef& e, bool pluralUse, const U& prefix) const {
    const U& base = e.display();
    U lastWord = substringAfterLast(base, ' ');
    bool uncountable = lexicon_.uncountableNouns.count(lower(lastWord)) != 0;
    bool plural = !e.proper && !uncountable && (e.pl || pluralUse);
    U x;
    if (e.proper || uncountable) x = base;
    else if (plural && !e.pl) x = substringBeforeLast(base, lastWord) + morph_.plural(lastWord);
    else x = base;
    Slots s;
    s[u"x"] = x;
    s[u"X"] = capitalize(x);
    s[u"a_x"] = plural || uncountable || e.proper ? x : morph_.indefiniteArticle(x) + u" " + x;
    s[u"it"] = plural ? u"they" : u"it";
    s[u"It"] = plural ? u"They" : u"It";
    s[u"them"] = plural ? u"them" : u"it";
    s[u"is"] = plural ? u"are" : u"is";
    s[u"was"] = plural ? u"were" : u"was";
    s[u"this"] = plural ? u"these" : u"this";
    s[u"x_sg"] = base;
    if (e.act) {
        const U& act = *e.act;
        s[u"do"] = act;
        s[u"do_ing"] = morph_.inflectPhrase(act, [&](const U& w) { return morph_.ing(w); });
        s[u"Do_ing"] = capitalize(s[u"do_ing"]);
        s[u"do_past"] = morph_.inflectPhrase(act, [&](const U& w) { return morph_.past(w); });
        s[u"do_pp"] = morph_.inflectPhrase(act, [&](const U& w) { return morph_.pastParticiple(w); });
        s[u"do_3s"] = morph_.inflectPhrase(act, [&](const U& w) { return morph_.thirdPerson(w); });
    }
    if (prefix.empty()) return s;
    Slots out;
    for (const auto& [k, v] : s) out[prefix + k] = v;
    return out;
}

// ================================================================== templates

static const Rx& slotRegex() { static const Rx r(uR"(\{([A-Za-z_]+)\})"); return r; }

Strings TemplateEngine::requiredSlots(const U& text) const {
    Strings out;
    for (const auto& m : slotRegex().findAll(text)) if (!has(out, m.groups[1])) out.push_back(m.groups[1]);
    return out;
}

std::optional<U> TemplateEngine::render(const U& text, const Slots& slots) const {
    bool missing = false;
    U out = slotRegex().replace(text, [&](const Match& m) {
        auto it = slots.find(m.groups[1]);
        if (it == slots.end()) {
            missing = true;
            return U();
        }
        return it->second;
    });
    if (missing) return std::nullopt;
    return finalize(out);
}

U TemplateEngine::finalize(const U& text) const {
    static const Rx spaces(uR"(\s+)");
    static const Rx beforePunct(uR"(\s+([,.!?;:]))");
    static const Rx sentenceStart(uR"((^|[.!?]\s+)([a-z]))");
    U s = trim(beforePunct.replace(spaces.replace(text, U(u" ")), U(u"$1")));
    return sentenceStart.replace(s, [](const Match& m) { return m.groups[1] + upper(m.groups[2]); });
}

double TemplateEngine::levelWeight(const LevelRange& lv, CefrLevel level) const {
    switch (lv.distance(level)) {
        case 0: return 1.0;
        case 1: return 0.12;
        default: return 0.0;
    }
}

static const U CTX = u"ctx:";

std::optional<Rendered> TemplateEngine::pick(TemplateCategory category, SessionState& state, KRandom& random, const Slots& slots,
                                             std::optional<Mood> mood, const Strings& tags, const Opt& requireTag) const {
    std::vector<const TemplateDef*> candidates;
    for (const TemplateDef* t : content_.templatesByCategory[static_cast<size_t>(category)]) {
        if (!(t->topics.empty() || has(t->topics, state.currentTopic))) continue;
        if (requireTag && !has(t->tags, *requireTag)) continue;
        bool ok = true;
        bool timeTagged = false, timeMatch = false, ctxTagged = false, ctxMatch = false;
        for (const auto& tag : t->tags) {
            if ((tag == u"reply" || tag == u"free") && !(requireTag && tag == *requireTag)) ok = false;
            if (startsWith(tag, u"time:")) timeTagged = true;
            if (has(tags, tag)) timeMatch = true;
            if (startsWith(tag, CTX)) {
                ctxTagged = true;
                if (has(tags, tag)) ctxMatch = true;
            }
            if (startsWith(tag, u"!") && has(tags, tag.substr(1))) ok = false;
        }
        if (!ok || (timeTagged && !timeMatch) || (ctxTagged && !ctxMatch)) continue;
        bool slotsOk = true;
        for (const auto& s : requiredSlots(t->t)) if (!slots.count(s)) slotsOk = false;
        if (!slotsOk) continue;
        candidates.push_back(t);
    }
    std::vector<const TemplateDef*> specific;
    for (const TemplateDef* t : candidates) {
        bool ctx = std::any_of(t->tags.begin(), t->tags.end(), [](const U& tag) { return startsWith(tag, CTX); });
        if (!ctx) continue;
        if (const int* last = state.usedTemplates.get(t->id); last && state.botTurn - *last < 10) continue;
        auto r = render(t->t, slots);
        if (r && has(state.usedSentences, normalize(*r))) continue;
        specific.push_back(t);
    }
    if (!specific.empty() && random.nextDouble() < 0.95) {
        Strings matched;
        for (const auto& tag : tags) {
            if (!startsWith(tag, CTX)) continue;
            if (std::any_of(specific.begin(), specific.end(), [&](const TemplateDef* t) { return has(t->tags, tag); })) matched.push_back(tag);
        }
        auto specificity = [&](const TemplateDef& t) {
            int rank = -1;
            for (size_t i = 0; i < matched.size(); i++) {
                if (has(t.tags, matched[i])) {
                    rank = static_cast<int>(i);
                    break;
                }
            }
            return std::pow(0.3, static_cast<double>(std::max(rank, 0)));
        };
        if (auto r = choose(specific, state, random, slots, mood, specificity)) return r;
    }
    return choose(candidates, state, random, slots, mood, nullptr);
}

std::optional<Rendered> TemplateEngine::choose(std::vector<const TemplateDef*> pool, SessionState& state, KRandom& random, const Slots& slots,
                                               std::optional<Mood> mood, const std::function<double(const TemplateDef&)>& extra) const {
    for (int attempt = 0; attempt < 4; attempt++) {
        auto idx = pickIndex(pool, random, [&](const TemplateDef* t) {
            double w = weight(*t, state, mood, slots);
            return extra ? w * extra(*t) : w * 1.0;
        });
        if (!idx) return std::nullopt;
        const TemplateDef* chosen = pool[*idx];
        auto text = render(chosen->t, slots);
        if (text && (!validator || validator(*text))) {
            remember(state, chosen->id, *text);
            return Rendered{chosen->id, *text};
        }
        pool.erase(std::find(pool.begin(), pool.end(), chosen));
    }
    return std::nullopt;
}

double TemplateEngine::weight(const TemplateDef& t, const SessionState& state, std::optional<Mood> mood, const Slots& slots) const {
    double w = t.w * levelWeight(t.lv, state.level);
    if (w == 0.0) return 0.0;
    if (!t.topics.empty()) w *= 2.0;
    double moodFactor;
    if (!t.mood) moodFactor = 1.0;
    else if (!mood) moodFactor = *t.mood == Mood::NEUTRAL ? 1.0 : 0.0;
    else if (*t.mood == *mood) moodFactor = 1.6;
    else if (*t.mood == Mood::NEUTRAL && *mood == Mood::POSITIVE) moodFactor = 0.25;
    else if (*t.mood == Mood::NEUTRAL && *mood != Mood::NEGATIVE) moodFactor = 0.6;
    else moodFactor = 0.0;
    w *= moodFactor;
    if (const int* last = state.usedTemplates.get(t.id)) {
        int ago = state.botTurn - *last;
        w *= ago < 4 ? 0.01 : ago < 10 ? 0.08 : 0.3;
    }
    auto rendered = render(t.t, slots);
    if (has(state.recentOpenings, opening(rendered ? *rendered : t.t))) w *= 0.15;
    if (rendered && has(state.usedSentences, normalize(*rendered))) w *= 0.02;
    return w;
}

void TemplateEngine::remember(SessionState& state, const Opt& templateId, const U& text) const {
    if (templateId) state.usedTemplates.put(*templateId, state.botTurn);
    state.recentOpenings.push_back(opening(text));
    while (state.recentOpenings.size() > 5) state.recentOpenings.erase(state.recentOpenings.begin());
    state.usedSentences.push_back(normalize(text));
    while (state.usedSentences.size() > 120) state.usedSentences.erase(state.usedSentences.begin());
}

U TemplateEngine::opening(const U& text) const {
    static const Rx other(uR"([^a-z' ])");
    static const Rx spaces(uR"(\s+)");
    Strings parts = splitRx(trim(other.replace(lower(text), U(u" "))), spaces);
    if (parts.size() > 2) parts.resize(2);
    return join(parts, u" ");
}

U TemplateEngine::normalize(const U& text) {
    static const Rx other(uR"([^a-z0-9 ])");
    static const Rx spaces(uR"(\s+)");
    return trim(spaces.replace(other.replace(lower(text), U()), U(u" ")));
}

// ================================================================== question planner

double QuestionPlanner::levelFit(const LevelRange& lv, CefrLevel level, ConversationDifficulty difficulty) const {
    if (lv.contains(level)) return 1.0;
    int d = lv.distance(level);
    if (d == 1 && lv.max < level) return difficulty == ConversationDifficulty::EASY ? 0.6 : 0.2;
    if (d == 1 && lv.min > level && levelStretch(difficulty) > 0) return 0.3;
    return 0.0;
}

double QuestionPlanner::jitter(const U& id, const SessionState& state) const { return 0.5 + unitHash({fnv64(id), state.seed}); }

static double novelty(const QuestionStat* stat, int64_t today) {
    if (!stat) return 1.3;
    int64_t days = today - stat->lastEpochDay;
    if (days <= 0) return 0.04;
    if (days <= 2) return 0.2;
    if (days <= 6) return 0.5;
    if (days <= 20) return 0.85;
    return 1.0;
}

double QuestionPlanner::questionWeight(const QuestionDef& q, const SessionState& state, const LearnerContext& ctx, const USet* keywords) const {
    if (has(state.askedQuestions, q.id)) return 0.0;
    if (isAnswered && isAnswered(q, state)) return 0.0;
    double w = levelFit(q.lv, state.level, ctx.settings.difficulty);
    if (w == 0.0) return 0.0;
    w *= novelty(ctx.questionHistory.get(q.id), state.epochDay);
    w *= jitter(q.id, state);
    if (keywords && !keywords->empty() && !q.kw.empty()) {
        int overlap = 0;
        for (const auto& k : q.kw) if (keywords->count(lower(k))) overlap++;
        w *= 1.0 + 0.8 * overlap;
    }
    if (q.slot) {
        U key = u"fact:" + *q.slot;
        for (const auto& m : ctx.memories) {
            if (m.key == key && m.sessionId != state.sessionId) {
                w *= 0.3;
                break;
            }
        }
    }
    return w;
}

std::vector<const QuestionDef*> QuestionPlanner::questionsOf(const Strings& ids) const {
    std::vector<const QuestionDef*> out;
    for (const auto& id : ids) if (const QuestionDef* q = content_.question(id)) out.push_back(q);
    return out;
}

const ScenarioDef* QuestionPlanner::chooseScenario(const U& topic, const SessionState& state, const LearnerContext& ctx, KRandom& random) const {
    std::vector<const ScenarioDef*> pool;
    if (const auto* all = content_.scenariosByTopic.get(topic)) {
        for (const ScenarioDef* sc : *all) {
            if (has(state.completedScenarios, sc->id)) continue;
            bool eligible = false;
            for (const auto& id : sc->entry) {
                const QuestionDef* q = content_.question(id);
                if (q && questionWeight(*q, state, ctx) > 0) {
                    eligible = true;
                    break;
                }
            }
            if (eligible) pool.push_back(sc);
        }
    }
    auto idx = pickIndex(pool, random, [&](const ScenarioDef* sc) {
        double fit = levelFit(sc->lv, state.level, ctx.settings.difficulty);
        const int64_t* last = ctx.scenarioHistory.get(sc->id);
        double nov;
        if (!last) nov = 1.3;
        else if (state.epochDay - *last <= 0) nov = 0.05;
        else if (state.epochDay - *last <= 3) nov = 0.3;
        else if (state.epochDay - *last <= 7) nov = 0.6;
        else nov = 1.0;
        return sc->w * fit * nov * jitter(sc->id, state);
    });
    return idx ? pool[*idx] : nullptr;
}

const QuestionDef* QuestionPlanner::entryQuestion(const ScenarioDef& scenario, const SessionState& state, const LearnerContext& ctx, KRandom& random) const {
    auto entries = questionsOf(scenario.entry);
    auto weightOf = [&](const QuestionDef* q) { return questionWeight(*q, state, ctx); };
    if (auto i = pickIndex(entries, random, weightOf)) return entries[*i];
    auto it = content_.scenarioPool.find(scenario.id);
    auto pool = it == content_.scenarioPool.end() ? std::vector<const QuestionDef*>() : questionsOf(it->second);
    if (auto i = pickIndex(pool, random, weightOf)) return pool[*i];
    return nullptr;
}

std::optional<std::pair<const QuestionDef*, bool>> QuestionPlanner::next(const QuestionDef* current, const Strings& keys, const Opt& scenarioId,
                                                                         const SessionState& state, const LearnerContext& ctx, const USet& keywords,
                                                                         KRandom& random, bool allowPool) const {
    auto weightOf = [&](const QuestionDef* q) { return questionWeight(*q, state, ctx, &keywords); };
    if (current) {
        for (const auto& key : keys) {
            const Strings* ids = current->n.get(key);
            if (!ids) continue;
            auto eligible = questionsOf(*ids);
            if (auto i = pickIndex(eligible, random, weightOf)) return std::make_pair(eligible[*i], key != u"any");
        }
    }
    if (!allowPool || !scenarioId) return std::nullopt;
    auto it = content_.scenarioPool.find(*scenarioId);
    auto pool = it == content_.scenarioPool.end() ? std::vector<const QuestionDef*>() : questionsOf(it->second);
    if (auto i = pickIndex(pool, random, weightOf)) return std::make_pair(pool[*i], false);
    return std::nullopt;
}

U QuestionPlanner::renderText(const QuestionDef& q, const SessionState& state, KRandom& random) const {
    Strings fresh;
    for (const auto& t : q.t) if (!has(state.askedTexts, TemplateEngine::normalize(t))) fresh.push_back(t);
    const Strings& pool = fresh.empty() ? q.t : fresh;
    int size = static_cast<int>(pool.size());
    int dayPick = static_cast<int>(unitHash({fnv64(q.id), state.epochDay, state.seed}) * size);
    dayPick = std::min(std::max(dayPick, 0), size - 1);
    if (random.nextDouble() < 0.6) return pool[static_cast<size_t>(dayPick)];
    return pool[static_cast<size_t>(random.nextInt(size))];
}

QuestionCandidate QuestionPlanner::candidate(const QuestionDef& q, const U& topic, QuestionKind kind, const U& text, double weight) const {
    QuestionCandidate c;
    c.text = text;
    c.kind = kind;
    c.topic = topic;
    c.weight = weight;
    c.id = q.id;
    c.type = q.type;
    c.tense = q.tense;
    c.options = q.opts;
    c.easy = q.easy;
    c.suggestions = Strings(q.s.begin(), q.s.begin() + static_cast<std::ptrdiff_t>(std::min<size_t>(3, q.s.size())));
    return c;
}

Strings QuestionPlanner::answerKeys(const UserAnalysis& a, const ContentBundle& content) {
    Strings keys;
    if (a.act == DialogAct::DONT_KNOW) keys.push_back(u"unknown");
    if (a.answerIntent) keys.push_back(u"int:" + *a.answerIntent);
    for (const auto& m : a.entities) {
        if (m.negated) continue;
        for (auto* c : content.categoryChain(m.category())) keys.push_back(u"cat:" + c->id);
        keys.push_back(u"ent:" + m.id());
    }
    if (a.optionIndex) {
        if (*a.optionIndex == -1) keys.push_back(u"opt:both");
        else if (*a.optionIndex == -2) keys.push_back(u"opt:neither");
        else keys.push_back(u"opt:" + fromInt(*a.optionIndex));
    }
    if (a.yesNo == YesNo::YES) keys.push_back(u"yes");
    else if (a.yesNo == YesNo::NO) keys.push_back(u"no");
    switch (a.mood()) {
        case Mood::POSITIVE: keys.push_back(u"positive"); break;
        case Mood::NEGATIVE: keys.push_back(u"negative"); break;
        case Mood::NEUTRAL: keys.push_back(u"neutral"); break;
    }
    keys.push_back(u"any");
    Strings out;
    for (const auto& k : keys) if (!has(out, k)) out.push_back(k);
    return out;
}

// ================================================================== follow-ups

std::optional<EntityMention> FollowUpPlanner::chooseFocus(const UserAnalysis& analysis, const SessionState& state) const {
    static const std::unordered_map<U, double> priority = {
        {u"activity", 1.4}, {u"sport", 1.4}, {u"hobby", 1.4}, {u"game", 1.3}, {u"place", 1.2}, {u"country", 1.3}, {u"city", 1.3},
        {u"food", 1.2}, {u"dish", 1.2}, {u"item", 1.1}, {u"clothing", 1.1}, {u"gadget", 1.1}, {u"person", 1.0}, {u"job", 1.2},
        {u"problem", 1.3}, {u"event", 1.2}, {u"pet", 1.3}, {u"media", 1.2}, {u"subject", 1.2},
    };
    std::vector<const EntityMention*> mentions;
    for (const auto& m : analysis.entities) if (!m.negated) mentions.push_back(&m);
    if (mentions.empty()) return std::nullopt;
    const EntityMention* best = nullptr;
    double bestScore = 0;
    for (size_t i = 0; i < mentions.size(); i++) {
        const EntityMention& m = *mentions[i];
        auto chain = content_.categoryChain(m.category());
        double prio = 1.0;
        for (auto* c : chain) {
            auto it = priority.find(c->id);
            if (it != priority.end()) {
                prio = it->second;
                break;
            }
        }
        const int* seen = state.discussedEntities.get(m.id());
        bool discussedBefore = seen && *seen < state.turn;
        bool hasFollowUps = !m.entity->fq.empty() || std::any_of(chain.begin(), chain.end(), [](const CategoryDef* c) { return !c->fq.empty(); });
        double score = prio * (discussedBefore ? 0.4 : 1.0) * (hasFollowUps ? 1.0 : 0.2) * (1.0 + 0.15 * static_cast<double>(i));
        if (!best || score > bestScore) {
            best = &m;
            bestScore = score;
        }
    }
    return *best;
}

std::vector<QuestionCandidate> FollowUpPlanner::entityCandidates(const EntityMention& mention, const UserAnalysis* analysis, const SessionState& state,
                                                                 Tense tense, const Opt& tag, double weight) const {
    const EntityDef& e = *mention.entity;
    Slots slotValues = slots_.entity(e, mention.plural);
    USet lemmas;
    if (analysis) lemmas.insert(analysis->lemmas.begin(), analysis->lemmas.end());
    std::vector<std::pair<const FollowUpDef*, double>> defs;
    for (const auto& f : e.fq) defs.emplace_back(&f, 1.4);
    int depth = 0;
    for (auto* cat : content_.categoryChain(e.c)) {
        for (const auto& f : cat->fq) defs.emplace_back(&f, std::max(1.0 - 0.25 * depth, 0.4));
        depth++;
    }
    std::vector<QuestionCandidate> out;
    for (const auto& [def, w] : defs) {
        if (def->lv.min > state.level || def->lv.distance(state.level) > 1) continue;
        if (tag && def->tag != tag) continue;
        if (!tag && def->tag == Opt(u"recent")) continue;
        if (def->tense && *def->tense != tense) continue;
        if (def->verb && !lemmas.count(*def->verb)) continue;
        auto text = templates_.render(def->t, slotValues);
        if (!text) continue;
        if (has(state.askedTexts, TemplateEngine::normalize(*text))) continue;
        QuestionType type = typeOf(*text);
        QuestionCandidate c;
        c.text = *text;
        c.kind = QuestionKind::ENTITY_FOLLOWUP;
        c.topic = state.currentTopic;
        c.weight = weight * w * (def->verb ? 1.5 : 1.0) * (def->lv.contains(state.level) ? 1.0 : 0.3);
        c.type = type;
        c.tense = def->tense ? *def->tense : tense;
        c.options = optionsOf(*text);
        c.entityId = e.id;
        c.suggestions = suggestionsFor(*text, type);
        out.push_back(std::move(c));
    }
    return out;
}

QuestionType FollowUpPlanner::typeOf(const U& text) {
    static const Rx yesNoStart(uR"(^(do|does|did|are|is|was|were|have|has|had|can|could|would|will|should)\b)", true);
    if (yesNoStart.containsMatchIn(text) && contains(text, u" or ")) return QuestionType::CHOICE;
    if (yesNoStart.containsMatchIn(text)) return QuestionType::YES_NO;
    return QuestionType::OPEN;
}

Strings FollowUpPlanner::optionsOf(const U& text) {
    size_t idx = text.rfind(u" or ");
    if (idx == U::npos) return {};
    U right = trimEndChars(text.substr(idx + 4), u"?.! ");
    Strings rightWords = split(right, u" ");
    Strings leftWords = split(text.substr(0, idx), u" ");
    size_t n = std::min(rightWords.size(), leftWords.size());
    Strings left(leftWords.end() - static_cast<std::ptrdiff_t>(n), leftWords.end());
    return {join(left, u" "), right};
}

Strings FollowUpPlanner::suggestionsFor(const U& question, QuestionType type) {
    Strings words = split(trim(question), u" ");
    U first = words.empty() ? U() : lower(words.front());
    Strings lowWords = split(lower(question), u" ");
    bool subjectYou = lowWords.size() > 1 && lowWords[1] == u"you";
    switch (type) {
        case QuestionType::CHOICE: {
            Strings out;
            for (const auto& o : optionsOf(question)) out.push_back(capitalize(o) + u".");
            out.push_back(u"Both, actually.");
            return out;
        }
        case QuestionType::YES_NO: {
            static const std::pair<const char16_t*, std::pair<const char16_t*, const char16_t*>> pairs[] = {
                {u"do", {u"do", u"don't"}}, {u"did", {u"did", u"didn't"}}, {u"have", {u"have", u"haven't"}}, {u"are", {u"am", u"'m not"}},
                {u"can", {u"can", u"can't"}}, {u"could", {u"could", u"couldn't"}}, {u"would", {u"would", u"wouldn't"}},
                {u"will", {u"will", u"won't"}}, {u"were", {u"was", u"wasn't"}},
            };
            for (const auto& [w, p] : pairs) {
                if (first != w) continue;
                if (!subjectYou) break;
                U yes = p.first, no = p.second;
                U noText = startsWith(no, u"'") ? u"No, I" + no + u"." : u"No, I " + no + u".";
                return {u"Yes, I " + yes + u".", noText, u"Sometimes."};
            }
            return {u"Yes.", u"No, not really.", u"I'm not sure."};
        }
        default:
            return {u"Let me think...", u"I'm not sure.", u"Can you say that again?"};
    }
}

// ================================================================== memory

std::vector<MemoryItem> MemoryManager::extract(const UserAnalysis& a, const SessionState& state, const QuestionDef* question, int64_t epochDay) const {
    static const Rx likeCue(uR"(\b(i|i really|i also|i just|i absolutely|i still) (like|love|enjoy|adore|prefer|am into|am a fan of|am crazy about|am interested in)\b)");
    static const Rx favoriteCue(uR"(\bmy favorite\b)");
    static const Rx dislikeCue(uR"(\b(i do not like|i do not really like|i hate|i can not stand|i do not enjoy|i dislike|i am not into|i am not a fan of)\b)");
    static const USet interestCategories = {u"sport", u"activity", u"hobby", u"game", u"music", u"food", u"drink", u"art", u"media", u"pet", u"dish", u"instrument", u"genre"};
    if (a.act == DialogAct::CLARIFY || a.act == DialogAct::ASK_MEANING || a.act == DialogAct::FAREWELL || a.act == DialogAct::CHANGE_TOPIC) return {};
    std::vector<MemoryItem> out;
    auto item = [&](const U& key, MemoryType type, const U& value, const Opt& entityId, const Opt& category, double conf) {
        MemoryItem m;
        m.key = key;
        m.type = type;
        m.value = value;
        m.entityId = entityId;
        m.category = category;
        m.topic = state.currentTopic;
        m.sessionId = state.sessionId;
        m.createdDay = epochDay;
        m.lastUsedDay = -1;
        m.mentions = 1;
        m.confidence = conf;
        return m;
    };
    if (a.nameCandidate && state.expectingName) out.push_back(item(u"name", MemoryType::NAME, *a.nameCandidate, std::nullopt, std::nullopt, 0.95));
    const U& text = a.normalized;
    bool likes = likeCue.containsMatchIn(text) || favoriteCue.containsMatchIn(text);
    bool dislikes = dislikeCue.containsMatchIn(text);
    Opt slot = question ? question->slot : std::nullopt;
    for (const auto& m : a.entities) {
        if (m.owner) continue;
        const EntityDef& e = *m.entity;
        const U& display = e.display();
        Strings chain;
        for (auto* c : content_.categoryChain(e.c)) chain.push_back(c->id);
        bool interesting = std::any_of(chain.begin(), chain.end(), [&](const U& c) { return interestCategories.count(c) != 0; });
        bool placeLike = std::any_of(chain.begin(), chain.end(), [](const U& c) { return in(c, {u"country", u"city", u"place", u"landmark"}); });
        if (dislikes && (m.negated || !likes)) out.push_back(item(u"dislike:" + e.id, MemoryType::DISLIKE, display, e.id, e.c, 0.8));
        else if (likes && !m.negated) out.push_back(item(u"interest:" + e.id, MemoryType::INTEREST, display, e.id, e.c, 0.85));
        else if (a.tense == Tense::PAST && placeLike && !m.negated) out.push_back(item(u"experience:" + e.id, MemoryType::EXPERIENCE, display, e.id, e.c, 0.7));
        else if (a.tense == Tense::FUTURE && !m.negated) out.push_back(item(u"plan:" + e.id, MemoryType::PLAN, display, e.id, e.c, 0.6));
        else if (interesting && !m.negated && a.sentiment.score >= 0 &&
                 in(slot, {u"hobby", u"free_time", u"weekend", u"sport", u"favorite_food", u"music"}))
            out.push_back(item(u"interest:" + e.id, MemoryType::INTEREST, display, e.id, e.c, 0.7));
    }
    if (slot && a.act != DialogAct::DONT_KNOW) {
        const EntityMention* main = nullptr;
        for (const auto& m : a.entities) {
            if (!m.negated && !m.owner) {
                main = &m;
                break;
            }
        }
        if (main) out.push_back(item(u"fact:" + *slot, MemoryType::FACT, main->entity->display(), main->id(), main->category(), 0.75));
        else if (a.keywords.size() >= 1 && a.keywords.size() <= 3 && a.wordCount() <= 6)
            out.push_back(item(u"fact:" + *slot, MemoryType::FACT, join(a.keywords, u" "), std::nullopt, std::nullopt, 0.5));
    }
    std::vector<MemoryItem> distinct;
    USet seen;
    for (auto& m : out) if (seen.insert(m.key).second) distinct.push_back(std::move(m));
    return distinct;
}

std::optional<MemoryItem> MemoryManager::select(const std::vector<MemoryItem>& memories, const SessionState& state, int64_t epochDay, KRandom& random) const {
    const U& topic = state.currentTopic;
    std::vector<std::pair<const MemoryItem*, double>> scored;
    for (const auto& m : memories) {
        if (!(m.type == MemoryType::INTEREST || m.type == MemoryType::EXPERIENCE || m.type == MemoryType::PLAN)) continue;
        if (!m.entityId || m.sessionId == state.sessionId || has(state.memoryRefsUsed, m.key) || m.lastUsedDay >= epochDay) continue;
        const EntityDef* e = content_.entity(*m.entityId);
        if (!e) continue;
        double relevance;
        if (has(e->topics, topic)) relevance = 2.0;
        else if (m.topic == topic) relevance = 1.5;
        else if (topic == u"free") relevance = 1.0;
        else relevance = 0.0;
        double score = relevance * m.confidence * (1.0 + 0.1 * std::min(m.mentions, 5)) * (m.lastUsedDay < 0 ? 1.2 : 1.0);
        if (score > 0.5) scored.emplace_back(&m, score);
    }
    if (scored.empty()) return std::nullopt;
    auto idx = pickIndex(scored, random, [](const std::pair<const MemoryItem*, double>& p) { return p.second; });
    if (!idx) return std::nullopt;
    return *scored[*idx].first;
}

// ================================================================== vocabulary

VocabularyCoach::VocabularyCoach(const ContentBundle& content, const Morphology& morph) : content_(content), morph_(morph) {
    for (const auto& v : content.vocabulary) {
        if (containsChar(v.w, ' ')) {
            phrases_.push_back(&v);
            phraseRx_.push_back(std::make_unique<Rx>(u"\\b" + rxEscape(lower(v.w)) + u"\\b"));
        } else {
            single_[lower(v.w)] = &v;
        }
    }
}

std::vector<const VocabDef*> VocabularyCoach::find(const U& text) const {
    static const Rx word(uR"([a-z]+(?:'[a-z]+)?)");
    U low = lower(text);
    OMap<const VocabDef*> found;
    for (const auto& m : word.findAll(low)) {
        auto it = single_.find(m.value);
        if (it == single_.end()) it = single_.find(morph_.lemma(m.value));
        if (it == single_.end()) continue;
        found.put(it->second->w, it->second);
    }
    for (size_t i = 0; i < phrases_.size(); i++) if (phraseRx_[i]->containsMatchIn(low)) found.put(phrases_[i]->w, phrases_[i]);
    std::vector<const VocabDef*> out;
    for (const auto& [k, v] : found) out.push_back(v);
    return out;
}

Strings VocabularyCoach::fromLearner(const U& text, CefrLevel level) const {
    Strings out;
    for (const VocabDef* v : find(text)) if (rank(v->lv) >= rank(level) - 1 && rank(v->lv) >= 1) out.push_back(v->w);
    return out;
}

const VocabDef* VocabularyCoach::pickIntroduction(const U& topic, CefrLevel level, const OMap<VocabStatus>& known, const Strings& introduced, KRandom& random) const {
    std::vector<const VocabDef*> pool;
    for (const auto& v : content_.vocabulary) {
        if (!(v.topic == topic || (topic == u"free" && v.topic == u"general"))) continue;
        if (rank(v.lv) < rank(level) || rank(v.lv) > rank(level) + 1) continue;
        if (known.contains(v.w) || has(introduced, v.w)) continue;
        pool.push_back(&v);
    }
    auto idx = pickIndex(pool, random, [&](const VocabDef* v) { return v->lv == level ? 1.0 : 0.5; });
    return idx ? pool[*idx] : nullptr;
}

std::vector<VocabHighlight> VocabularyCoach::highlight(const U& text, CefrLevel level, const OMap<VocabStatus>& statuses, const Opt& extra) const {
    std::vector<VocabHighlight> out;
    U low = lower(text);
    for (const VocabDef* v : find(text)) {
        const VocabStatus* status = statuses.get(v->w);
        bool worth = (extra && v->w == *extra) || (status && *status != VocabStatus::MASTERED) || (!status && rank(v->lv) >= rank(level) && rank(v->lv) >= 1);
        if (!worth) continue;
        U w = lower(v->w);
        Strings forms{w};
        if (!containsChar(v->w, ' ')) {
            forms.push_back(morph_.plural(w));
            forms.push_back(morph_.thirdPerson(w));
            forms.push_back(morph_.ing(w));
            forms.push_back(morph_.past(w));
        }
        Strings distinct;
        for (const auto& f : forms) if (!has(distinct, f)) distinct.push_back(f);
        for (const auto& f : distinct) {
            Rx rx(u"\\b" + rxEscape(f) + u"\\b");
            auto m = rx.find(low);
            if (!m) continue;
            int start = static_cast<int>(m->start), end = static_cast<int>(m->end);
            bool overlaps = std::any_of(out.begin(), out.end(), [&](const VocabHighlight& h) { return h.start < end && start < h.end; });
            if (!overlaps) out.push_back({v->w, start, end});
            break;
        }
    }
    std::stable_sort(out.begin(), out.end(), [](const VocabHighlight& a, const VocabHighlight& b) { return a.start < b.start; });
    return out;
}

}  // namespace lola
