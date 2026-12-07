#include "nlu.h"

#include <algorithm>

namespace lola {

// ================================================================== semantic index

void SemanticIndex::add(const U& label, const Strings& texts) {
    for (const auto& t : texts) entries_.push_back({label, t, encoder_.encode(t)});
}

std::vector<LabelScore> SemanticIndex::rank(const Vec& query, const std::function<bool(const U&)>& filter) const {
    struct Top { double score; U text; };
    OMap<Top> best;
    OMap<double> second;
    for (const auto& e : entries_) {
        if (filter && !filter(e.label)) continue;
        double s = VectorMath::dot(query, e.vector);
        Top* cur = best.get(e.label);
        if (!cur || s > cur->score) {
            if (cur) second.put(e.label, cur->score);
            best.put(e.label, {s, e.text});
        } else {
            const double* sec = second.get(e.label);
            if (s > (sec ? *sec : -1.0)) second.put(e.label, s);
        }
    }
    std::vector<LabelScore> out;
    for (const auto& [label, top] : best) {
        const double* runnerUp = second.get(label);
        double score = runnerUp ? 0.85 * top.score + 0.15 * *runnerUp : top.score;
        out.push_back({label, score, top.text});
    }
    std::stable_sort(out.begin(), out.end(), [](const LabelScore& a, const LabelScore& b) { return a.score > b.score; });
    return out;
}

SemanticMatcher::SemanticMatcher(const ContentBundle& content, SentenceEncoder& encoder)
    : content_(content), encoder_(encoder), acts_(encoder), answers_(encoder), topics_(encoder) {
    for (const auto& intent : content.intents) {
        if (intent.kind == IntentKind::ACT) {
            acts_.add(intent.id, intent.examples);
        } else {
            answers_.add(intent.id, intent.examples);
            answerTopic_[intent.id] = intent.topic;
        }
    }
    for (const auto& t : content.topics) topics_.add(t.id, topicDescriptors(content, t.id));
}

std::vector<LabelScore> SemanticMatcher::answerIntents(const Vec& v, const Opt& topic) const {
    return answers_.rank(v, [&](const U& label) {
        if (!topic) return true;
        auto it = answerTopic_.find(label);
        if (it == answerTopic_.end() || !it->second) return true;
        return *it->second == *topic || *topic == u"free";
    });
}

std::optional<std::pair<int, double>> SemanticMatcher::matchOption(const Vec& v, const Strings& options) {
    if (options.empty()) return std::nullopt;
    std::vector<std::pair<int, double>> scored;
    for (size_t i = 0; i < options.size(); i++) scored.emplace_back(static_cast<int>(i), VectorMath::dot(v, encoder_.encode(options[i])));
    std::stable_sort(scored.begin(), scored.end(), [](const auto& a, const auto& b) { return a.second > b.second; });
    auto best = scored.front();
    double gap = scored.size() > 1 ? best.second - scored[1].second : 1.0;
    if (best.second >= thresholds().option && gap >= thresholds().margin) return best;
    return std::nullopt;
}

Strings SemanticMatcher::topicDescriptors(const ContentBundle& content, const U& topicId) {
    const TopicDef* t = content.topic(topicId);
    if (!t) return {};
    Strings out;
    out.push_back(t->description);
    out.push_back(u"Let's talk about " + lower(t->name) + u".");
    for (size_t i = 0; i < t->keywords.size(); i += 6) {
        Strings chunk(t->keywords.begin() + static_cast<std::ptrdiff_t>(i),
                      t->keywords.begin() + static_cast<std::ptrdiff_t>(std::min(i + 6, t->keywords.size())));
        out.push_back(join(chunk, u", "));
    }
    for (const auto& s : t->subtopics) out.push_back(s.name + u": " + join(s.keywords, u", "));
    return out;
}

// ================================================================== dialog acts

std::optional<DialogAct> dialogActFromId(const U& id) {
    static const char16_t* const names[] = {u"GREETING", u"FAREWELL", u"AFFIRM", u"DENY", u"THANKS", u"ASK_BACK", u"CLARIFY",
                                            u"DONT_KNOW", u"ASK_MEANING", u"CHANGE_TOPIC", u"ASK_WHY", u"USER_QUESTION", u"STATEMENT"};
    U name = lower(removePrefix(id, u"act."));
    for (int i = 0; i < 13; i++) if (lower(names[i]) == name) return static_cast<DialogAct>(i);
    return std::nullopt;
}

bool NluPipeline::isMetaAct(DialogAct a) {
    return a == DialogAct::CLARIFY || a == DialogAct::ASK_MEANING || a == DialogAct::CHANGE_TOPIC || a == DialogAct::FAREWELL ||
           a == DialogAct::THANKS || a == DialogAct::ASK_WHY;
}

Opt maxKey(const OMap<double>& m) {
    const std::pair<U, double>* best = nullptr;
    for (const auto& e : m) if (!best || e.second > best->second) best = &e;
    return best ? Opt(best->first) : std::nullopt;
}

// ================================================================== NLU

namespace {

struct ActRule { DialogAct act; Rx rx; };

const std::vector<ActRule>& actRules() {
    static const std::vector<ActRule>* rules = [] {
        auto* r = new std::vector<ActRule>();
        r->push_back({DialogAct::FAREWELL, Rx(uR"RX(^((ok(ay)?|no|well|alright|all right|sorry|thanks|thank you|um+|hmm+)[,.!]? )*(bye|goodbye|good bye|bye bye|see you( later| soon| tomorrow| next time)?|see ya|good night|talk to you (later|soon|tomorrow)|i (have|need|must|got) to go( now)?|i gotta go|let us (stop|finish|end|call it a day)( here| now| for today)?|let's (stop|finish|end|call it a day)|i want to (stop|finish|end)|i would like to (stop|finish|end)|stop|quit|end( the)? (conversation|chat|session)|i have to leave|i need to leave)\b|^((ok(ay)?|no|well|alright|all right)[,.!]? )*((that is|that's) (all|enough|it)( for (today|now))?|enough for today|(i am|i'm) (done|finished)( for (today|now))?)([,.!]? (thanks|thank you|bye)( so much| very much)?)?\s*$)RX")});
        r->push_back({DialogAct::CLARIFY, Rx(uR"RX(\b(what do you mean|i do not understand|i did not understand|i can not understand|i do not get it|i did not get (it|that)|i did not catch (it|that)|can you repeat|could you repeat|please repeat|repeat (that|it|please|the question)|say (that|it) again|pardon|more slowly|speak slower|i am confused|what is the question|can you explain( the question)?|explain (it|that)( again)?|what was the question|easier question|too difficult|too hard)\b|^(sorry|what|huh|eh)\s*\?*$)RX")});
        r->push_back({DialogAct::ASK_MEANING, Rx(uR"RX(\b(what does|what do) ["']?[a-z][a-z' -]{0,30}["']? mean\b|\bwhat is the meaning of\b|\bthe meaning of\b|^define\b|\bwhat is ["'][a-z]+["'])RX")});
        r->push_back({DialogAct::CHANGE_TOPIC, Rx(uR"RX(\b(change (the )?(topic|subject)|another topic|different topic|new topic|next topic|something else|talk about something|switch (the )?topic|can we talk about|could we talk about|let us talk about|let's talk about|i want to talk about|i would like to talk about|i would rather talk about)\b)RX")});
        r->push_back({DialogAct::ASK_BACK, Rx(uR"RX(^(and )?(what|how) about you\b|\b(and you|you too|what about you|how about you|what about yours|and yours|what do you think|do you|have you|are you)\s*\?*$|^you\s*\?+$)RX")});
        r->push_back({DialogAct::DONT_KNOW, Rx(uR"RX(^(um+ |uh+ |hmm+ |well,? )?(i do not know|i don't know|dunno|no idea|i have no idea|not sure|i am not sure|i'm not sure|hard to say|difficult question|i can not (say|think)|i do not remember|i forgot|i can not remember)\b)RX")});
        r->push_back({DialogAct::THANKS, Rx(uR"RX(^(ok(ay)?,? )?(thank you|thanks|thank u|thx|ty|many thanks)\b)RX")});
        r->push_back({DialogAct::GREETING, Rx(uR"RX(^(hi|hello|hey|hiya|good (morning|afternoon|evening)|howdy|yo)\b)RX")});
        r->push_back({DialogAct::ASK_WHY, Rx(uR"RX(^(why|why is that|why not|how come|why do you (say|think) (that|so))\s*\?*$)RX")});
        r->push_back({DialogAct::DENY, Rx(uR"RX(^(no|nope|nah|not really|not at all|not much|not very|never|no way|i do not|i did not|i have not|i am not|i can not|i would not|i will not|i have never|neither)\b)RX")});
        r->push_back({DialogAct::AFFIRM, Rx(uR"RX(^(yes|yeah|yep|yup|ya|sure|of course|definitely|absolutely|certainly|i do|i did|i have|i am|i can|i would|i will|right|correct|exactly|ok|okay|sounds good|let us (continue|keep going)|let's (continue|keep going)|continue|keep going|go on|why not|true|totally|indeed|probably|maybe|sometimes|a little|kind of)\b)RX")});
        return r;
    }();
    return *rules;
}

const Rx& pronounAux() { static const Rx r(uR"RX(^i (do|did|have|am|can|would|will)\b)RX"); return r; }
const Rx& bareAux() { static const Rx r(uR"RX(i (do|did|have|am|can|would|will)( not| never)?( really| actually| too| so| sometimes| often| always| a lot| of course| yes| no)*)RX"); return r; }
const Rx& questionStart() { static const Rx r(uR"RX(^(do|does|did|are|is|was|were|have|has|can|could|would|will|should|what|where|when|why|who|how|which)\b)RX"); return r; }
const Rx& opinionCue() { static const Rx r(uR"RX(\b(i think|in my opinion|i believe|i feel (that|like)|i guess|personally|i would say|for me|it depends|i prefer|i suppose|i agree|i disagree|in my view|should)\b)RX"); return r; }
const Rx& pastMarkers() { static const Rx r(uR"RX(\b(yesterday|last (night|week|weekend|month|year|summer|winter|spring|fall|time|friday|saturday|sunday|monday|tuesday|wednesday|thursday)|ago|this morning|when i was)\b)RX"); return r; }
const Rx& futureMarkers() { static const Rx r(uR"RX(\b(will|going to|gonna|tomorrow|next (week|weekend|month|year|summer|time)|tonight|plan to|planning to|hope to|want to)\b)RX"); return r; }
const Rx& presentMarkers() { static const Rx r(uR"RX(\b(usually|often|always|sometimes|normally|generally|every (day|week|weekend|morning|evening|night|month|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday)|on (weekends|mondays|tuesdays|wednesdays|thursdays|fridays|saturdays|sundays)|nowadays|these days|(i|we) (like|love|enjoy|prefer|hate|am|have|live|work|play))\b)RX"); return r; }
const Rx& nameRegex() { static const Rx r(uR"RX(\b(?:my name is|my name's|i am called|call me|i'm|i am|it is|it's|this is|name is|people call me|you can call me)\s+([A-Za-z][A-Za-z'-]{1,20}))RX", true); return r; }
const Rx& noCue() { static const Rx r(uR"RX(\b(i do not|i don't|never|not really|i hate|i can not stand|i did not|i have not|i am not)\b)RX"); return r; }
const Rx& yesCue() { static const Rx r(uR"RX(^(i|we) (love|like|enjoy|really|always|usually|often|did|have|am|do)\b)RX"); return r; }

const USet& clauseBreaks() {
    static const USet s = {u"and", u"but", u"so", u"because", u"when", u"while", u"although", u"then", u"or", u"if"};
    return s;
}

}  // namespace

NluPipeline::NluPipeline(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph, SemanticMatcher* semantic)
    : content_(content), lexicon_(lexicon), morph_(morph), semantic_(semantic), normalizer_(lexicon), sentiment_(lexicon, morph),
      entities_(content.entities, morph) {}

UserAnalysis NluPipeline::analyze(const U& raw, const NluContext& ctx) const {
    UserAnalysis a;
    a.raw = raw;
    a.normalized = normalizer_.normalize(raw);
    a.words = Tokenizer::words(a.normalized);
    for (const auto& w : a.words) a.lemmas.push_back(morph_.lemma(w));
    {
        USet seen;
        for (const auto& l : a.lemmas) {
            bool hasLetter = false;
            for (char16_t c : l) if (isLetter(c)) hasLetter = true;
            if (l.size() > 1 && !lexicon_.isStopword(l) && hasLetter && seen.insert(l).second) a.keywords.push_back(l);
        }
    }
    const U stripped = trimEndChars(trim(a.normalized), u".! ");
    const Strings& words = a.words;

    // 1. Rule-based dialog act
    a.act = DialogAct::STATEMENT;
    a.actConfidence = 0.5;
    a.actSource = u"default";
    for (const auto& rule : actRules()) {
        if (!rule.rx.containsMatchIn(stripped)) continue;
        if (!ruleApplies(rule.act, words, stripped)) continue;
        a.act = rule.act;
        a.actConfidence = 0.95;
        a.actSource = u"rule";
        break;
    }
    a.isQuestion = endsWith(trim(raw), u"?") || (questionStart().containsMatchIn(stripped) && words.size() > 1 && in(words[1], {u"you", u"your"}));
    if (a.act == DialogAct::STATEMENT && a.isQuestion) {
        a.act = DialogAct::USER_QUESTION;
        a.actConfidence = 0.8;
        a.actSource = u"rule";
    }

    // 2. Semantic similarity
    std::optional<Vec> vector;
    if (semantic_) vector = semantic_->encode(raw);
    const Vec* vec = vector ? &*vector : nullptr;
    if (vec && a.act == DialogAct::STATEMENT && words.size() <= 12) {
        auto ranked = semantic_->dialogActs(*vec);
        if (!ranked.empty()) {
            const auto& best = ranked.front();
            double gap = ranked.size() > 1 ? best.score - ranked[1].score : 1.0;
            if (best.score >= semantic_->thresholds().dialogAct && gap >= semantic_->thresholds().margin) {
                if (auto act = dialogActFromId(best.label)) {
                    if (ruleApplies(*act, words, stripped, true)) {
                        a.act = *act;
                        a.actConfidence = best.score;
                        a.actSource = u"semantic";
                    }
                }
            }
        }
    }

    // 3. Entities, answer meaning, topics
    a.entities = entities_.extract(words);
    if (vec && !isMetaAct(a.act)) {
        auto ranked = semantic_->answerIntents(*vec, ctx.currentTopic);
        if (!ranked.empty() && ranked.front().score >= semantic_->thresholds().answerIntent) {
            const auto& best = ranked.front();
            a.answerIntent = best.label;
            a.answerIntentScore = best.score;
            const EntityDef* mapped = nullptr;
            for (const auto& i : content_.intents) {
                if (i.id == best.label) {
                    if (i.entity) mapped = content_.entity(*i.entity);
                    break;
                }
            }
            bool contentAnswer = a.entities.empty() && a.act != DialogAct::AFFIRM && a.act != DialogAct::DENY && a.keywords.size() >= 2;
            if (mapped && contentAnswer) {
                EntityMention m;
                m.entity = mapped;
                m.surface = mapped->display();
                m.plural = mapped->pl;
                a.entities.push_back(m);
            }
        }
    }
    assignOwners(words, a.entities);
    a.topicScores = scoreTopics(a.lemmas, a.entities, vec);
    if (Opt k = maxKey(a.topicScores)) {
        if (*a.topicScores.get(*k) >= 2.0) a.detectedTopic = k;
    }

    // 4. Sentiment, yes/no, tense, options
    a.sentiment = sentiment_.analyze(words);
    if (a.act == DialogAct::AFFIRM) a.yesNo = YesNo::YES;
    else if (a.act == DialogAct::DENY) a.yesNo = YesNo::NO;
    else if (noCue().containsMatchIn(stripped)) a.yesNo = YesNo::NO;
    else if (ctx.yesNoExpected && yesCue().containsMatchIn(stripped)) a.yesNo = YesNo::YES;
    else if (ctx.yesNoExpected && a.sentiment.score >= 1.0 && !words.empty() && in(words[0], {u"it", u"that", u"i", u"we", u"yes", u"very", u"really"})) a.yesNo = YesNo::YES;

    if (pastMarkers().containsMatchIn(stripped)) a.tense = Tense::PAST;
    else if (futureMarkers().containsMatchIn(stripped)) a.tense = Tense::FUTURE;
    else if (std::any_of(words.begin(), words.end(), [&](const U& w) {
                 return morph_.isPastForm(w) && !in(w, {u"read", u"put", u"cut", u"set", u"hit", u"let", u"cost", u"hurt"});
             }))
        a.tense = Tense::PAST;
    else if (presentMarkers().containsMatchIn(stripped)) a.tense = Tense::PRESENT;

    a.optionIndex = matchOption(a.lemmas, stripped, vec, ctx.options);
    if (a.act == DialogAct::ASK_MEANING) a.askedMeaningOf = extractMeaningWord(stripped);
    if (a.act == DialogAct::CHANGE_TOPIC) a.requestedTopic = requestedTopic(stripped, a.topicScores);
    a.nameCandidate = extractName(raw, ctx.expectingName);
    a.expressesOpinion = opinionCue().containsMatchIn(stripped);
    return a;
}

std::vector<EntityMention> NluPipeline::entitiesIn(const U& text) const {
    return entities_.extract(Tokenizer::words(normalizer_.normalize(text)));
}

bool NluPipeline::ruleApplies(DialogAct act, const Strings& words, const U& text, bool semanticOnly) const {
    size_t n = words.size();
    switch (act) {
        case DialogAct::FAREWELL: return n <= 8;
        case DialogAct::GREETING: return n <= 4;
        case DialogAct::THANKS: return n <= 6;
        case DialogAct::DONT_KNOW: return n <= 10;
        case DialogAct::CLARIFY: return n <= 12;
        case DialogAct::ASK_BACK: return n <= 8;
        case DialogAct::ASK_WHY: return n <= 6;
        case DialogAct::AFFIRM:
        case DialogAct::DENY:
            if (semanticOnly) return n <= 5;
            return !pronounAux().containsMatchIn(text) || bareAux().matches(join(words, u" "));
        case DialogAct::ASK_MEANING: return !semanticOnly || extractMeaningWord(text).has_value();
        case DialogAct::CHANGE_TOPIC: return true;
        default: return !semanticOnly;
    }
}

OMap<double> NluPipeline::scoreTopics(const Strings& lemmas, const std::vector<EntityMention>& entities, const Vec* vector) const {
    OMap<double> scores;
    USet lemmaSet(lemmas.begin(), lemmas.end());
    U joined = u" " + join(lemmas, u" ") + u" ";
    for (const auto& t : content_.topics) {
        double s = 0.0;
        for (const auto& kw : t.keywords) {
            U k = lower(kw);
            if (containsChar(k, ' ')) {
                Strings parts = split(k, u" ");
                for (auto& p : parts) p = morph_.lemma(p);
                if (contains(joined, u" " + join(parts, u" ") + u" ")) s += 1.0;
            } else if (lemmaSet.count(morph_.lemma(k))) {
                s += 1.0;
            }
        }
        for (const auto& e : entities)
            if (std::find(e.entity->topics.begin(), e.entity->topics.end(), t.id) != e.entity->topics.end()) s += 1.0;
        if (s > 0) scores.put(t.id, s);
    }
    if (vector && semantic_) {
        auto ranked = semantic_->topicScores(*vector);
        double thr = semantic_->thresholds().topic;
        for (size_t i = 0; i < ranked.size() && i < 3; i++) {
            const auto& ls = ranked[i];
            if (ls.score >= thr) {
                const double* cur = scores.get(ls.label);
                scores.put(ls.label, (cur ? *cur : 0.0) + 1.0 + (ls.score - thr) * 4);
            }
        }
    }
    return scores;
}

std::optional<int> NluPipeline::matchOption(const Strings& lemmas, const U& text, const Vec* vector, const Strings& options) const {
    static const Rx both(uR"RX(\b(both|either|all of them)\b)RX");
    static const Rx neither(uR"RX(\b(neither|none)\b)RX");
    if (options.empty()) return std::nullopt;
    if (both.containsMatchIn(text)) return -1;
    if (neither.containsMatchIn(text)) return -2;
    USet lemmaSet(lemmas.begin(), lemmas.end());
    std::vector<std::pair<int, double>> lexical;
    for (size_t i = 0; i < options.size(); i++) {
        Strings optLemmas;
        for (const auto& w : Tokenizer::words(options[i])) {
            U l = morph_.lemma(w);
            if (!lexicon_.isStopword(l)) optLemmas.push_back(l);
        }
        int count = 0;
        for (const auto& l : optLemmas) if (lemmaSet.count(l)) count++;
        lexical.emplace_back(static_cast<int>(i), static_cast<double>(count) / std::max<size_t>(optLemmas.size(), 1));
    }
    std::stable_sort(lexical.begin(), lexical.end(), [](const auto& a, const auto& b) { return a.second > b.second; });
    if (lexical.front().second > 0 && (lexical.size() == 1 || lexical.front().second > lexical[1].second)) return lexical.front().first;
    if (vector && semantic_) {
        if (auto m = semantic_->matchOption(*vector, options)) return m->first;
    }
    return std::nullopt;
}

Opt NluPipeline::extractMeaningWord(const U& text) const {
    static const Rx p1(uR"RX(what (?:does|do) (?:the word |the phrase )?["']?([a-z][a-z' -]{0,30}?)["']? mean)RX");
    static const Rx p2(uR"RX(meaning of (?:the word |the phrase )?["']?([a-z][a-z' -]{0,30}?)["']?(?:\?|$))RX");
    static const Rx p3(uR"RX(^define ["']?([a-z][a-z' -]{0,30}?)["']?$)RX");
    static const Rx p4(uR"RX(what is ["']([a-z]+)["'])RX");
    for (const Rx* p : {&p1, &p2, &p3, &p4}) {
        auto m = p->find(text);
        if (!m) continue;
        U w = trimChars(trim(m->groups[1]), u"'\"");
        if (isBlank(w)) return std::nullopt;
        return w;
    }
    return std::nullopt;
}

void NluPipeline::assignOwners(const Strings& words, std::vector<EntityMention>& entities) const {
    std::vector<EntityMention> persons;
    for (const auto& m : entities)
        if (m.tokenStart >= 0 && content_.chainHas(m.category(), u"person")) persons.push_back(m);
    for (size_t index = 0; index < entities.size(); index++) {
        const EntityMention m = entities[index];
        if (m.tokenStart <= 0 || std::find(persons.begin(), persons.end(), m) != persons.end()) continue;
        Opt owner;
        for (int i = m.tokenStart - 1; i >= 0; i--) {
            const U& w = words[static_cast<size_t>(i)];
            if (clauseBreaks().count(w)) break;
            if (w == u"i" || w == u"we") break;
            if (w == u"he" || w == u"she") {
                owner = w;
                break;
            }
            const EntityMention* person = nullptr;
            for (const auto& p : persons) {
                if (p.tokenEnd - 1 == i && !p.plural) {
                    person = &p;
                    break;
                }
            }
            if (person) {
                int detIdx = person->tokenStart - 1;
                Opt det = detIdx >= 0 && detIdx < static_cast<int>(words.size()) ? Opt(words[static_cast<size_t>(detIdx)]) : std::nullopt;
                if (in(det, {u"my", u"our"})) owner = u"your " + person->surface;
                else if (in(det, {u"his", u"her"})) owner = *det + u" " + person->surface;
                break;
            }
        }
        if (owner) entities[index].owner = owner;
    }
}

Opt NluPipeline::requestedTopic(const U& text, const OMap<double>& scores) const {
    static const Rx about(uR"RX(about (.+)$)RX");
    auto m = about.find(text);
    if (!m) return std::nullopt;
    USet afterLemmas;
    for (const auto& w : Tokenizer::words(m->groups[1])) afterLemmas.insert(morph_.lemma(w));
    for (const auto& t : content_.topics) {
        for (const auto& part : splitAny(lower(t.name), {u" ", u"&"})) {
            U l = morph_.lemma(trim(part));
            if (l.size() > 2 && l != u"and" && afterLemmas.count(l)) return t.id;
        }
    }
    return maxKey(scores);
}

Opt NluPipeline::extractName(const U& raw, bool expectingName) const {
    U cleaned = trim(Tokenizer::cleanQuotes(raw));
    auto match = nameRegex().find(cleaned);
    Opt candidate;
    if (match) {
        candidate = match->groups[1];
    } else if (expectingName) {
        Strings ws = Tokenizer::words(cleaned);
        if (ws.size() >= 1 && ws.size() <= 2) candidate = ws.back();
    }
    if (!candidate) return std::nullopt;
    U low = lower(*candidate);
    if (lexicon_.stopwords.count(low) || lexicon_.adjectives.count(low) || lexicon_.verbs.count(low) || lexicon_.positive.count(low) ||
        lexicon_.negative.count(low) ||
        in(low, {u"fine", u"good", u"ok", u"okay", u"great", u"tired", u"here", u"from", u"not", u"a", u"an", u"the", u"so", u"very"}))
        return std::nullopt;
    if (!expectingName && match && (lexicon_.nouns.count(low) || morph_.verbLemma(low) || !isUpper((*candidate)[0]))) return std::nullopt;
    return capitalize(*candidate);
}

}  // namespace lola
