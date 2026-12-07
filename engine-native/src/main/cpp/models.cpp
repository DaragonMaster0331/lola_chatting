#include "models.h"

#include <algorithm>
#include <deque>
#include <stdexcept>

#include "platform.h"
#include "rx.h"

namespace lola {

// ================================================================== enums

namespace {

template <class E, size_t N>
E parseEnum(const char* const (&names)[N], const std::string& s, const char* what) {
    for (size_t i = 0; i < N; i++) if (s == names[i]) return static_cast<E>(i);
    throw std::runtime_error(std::string(what) + " does not contain element with name '" + s + "'");
}

const char* const kCefr[] = {"A1", "A2", "B1", "B2", "C1", "C2"};
const char* const kQuestionType[] = {"yes_no", "open", "choice"};
const char* const kTense[] = {"past", "present", "future"};
const char* const kMood[] = {"positive", "negative", "neutral"};
const char* const kIntentKind[] = {"act", "answer"};
const char* const kCategory[] = {
    "GREETING", "GREETING_RETURN", "INTRODUCTION", "ASK_NAME", "NAME_ACK",
    "TOPIC_INTRO", "TOPIC_DISCOVERY", "OPINION_QUESTION", "COMPARISON_QUESTION",
    "GIVE_OPINION", "AGREE", "DISAGREE", "SHOW_INTEREST", "EMPATHY", "ENCOURAGE",
    "ASK_CLARIFICATION", "CLARIFY_REPHRASE", "SURPRISE", "SUGGESTION", "SHARE_EXPERIENCE",
    "EXPLAIN_REASON", "CHANGE_TOPIC", "CONTINUE", "WRAP_UP_OFFER", "END",
    "DONT_KNOW_REASSURE", "ANSWER_BACK", "MEMORY_REFERENCE", "VOCAB_INTRO", "REVIEW_TIP",
    "GENERIC_FOLLOWUP", "WHY_FOLLOWUP", "MEANING", "RETURN_TO_QUESTION", "SHORT_ANSWER_NUDGE",
    "THANKS_REPLY", "USER_QUESTION_REPLY", "ENTITY_COMMENT", "TOPIC_FOLLOW",
    "THIRD_PERSON_FOLLOWUP",
};
const char* const kFrequency[] = {"OFF", "LOW", "MEDIUM", "ALWAYS"};
const char* const kComplexity[] = {"SIMPLE", "BALANCED", "RICH"};
const char* const kDifficulty[] = {"EASY", "NORMAL", "CHALLENGING"};
const char* const kMemoryType[] = {"NAME", "INTEREST", "DISLIKE", "FACT", "EXPERIENCE", "PLAN"};
const char* const kVocabStatus[] = {"NEW", "LEARNING", "FAMILIAR", "MASTERED"};
const char* const kStage[] = {
    "GREETING", "INTRODUCTION", "TOPIC_DISCOVERY", "ASK_QUESTION", "WAIT_FOR_ANSWER", "UNDERSTAND_ANSWER",
    "RESPOND_TO_ANSWER", "ASK_FOLLOWUP", "EXPAND_CONVERSATION", "REVIEW_ENGLISH", "CONTINUE_OR_CHANGE_TOPIC", "END_CONVERSATION",
};
const char* const kKind[] = {"BANK", "SMALLTALK", "ENTITY_FOLLOWUP", "GENERIC_FOLLOWUP", "OPINION", "COMPARISON", "MEMORY", "NAME", "TOPIC_CHOICE", "WRAP_UP"};

// ================================================================== JSON readers

const J* field(const J& o, const char* k) {
    auto it = o.find(k);
    return it == o.end() || it->is_null() ? nullptr : &*it;
}

const J& req(const J& o, const char* k) {
    auto it = o.find(k);
    if (it == o.end() || it->is_null()) throw std::runtime_error(std::string("Field '") + k + "' is required");
    return *it;
}

U str(const J& o, const char* k, const U& def = U()) {
    const J* f = field(o, k);
    return f ? us(*f) : def;
}

U reqStr(const J& o, const char* k) { return us(req(o, k)); }

Opt optStr(const J& o, const char* k) {
    const J* f = field(o, k);
    return f ? Opt(us(*f)) : std::nullopt;
}

Strings strList(const J& j) {
    Strings out;
    out.reserve(j.size());
    for (const auto& e : j) out.push_back(us(e));
    return out;
}

Strings strs(const J& o, const char* k) {
    const J* f = field(o, k);
    return f ? strList(*f) : Strings();
}

double dbl(const J& o, const char* k, double def) {
    const J* f = field(o, k);
    return f ? f->get<double>() : def;
}

int64_t lng(const J& o, const char* k, int64_t def) {
    const J* f = field(o, k);
    return f ? f->get<int64_t>() : def;
}

bool bln(const J& o, const char* k, bool def) {
    const J* f = field(o, k);
    return f ? f->get<bool>() : def;
}

LevelRange lvl(const J& o, const char* k) {
    const J* f = field(o, k);
    return f ? LevelRange::parse(us(*f)) : LevelRange();
}

template <class E, size_t N>
E en(const J& o, const char* k, const char* const (&names)[N], E def, const char* what) {
    const J* f = field(o, k);
    return f ? parseEnum<E>(names, f->get<std::string>(), what) : def;
}

template <class E, size_t N>
std::optional<E> optEn(const J& o, const char* k, const char* const (&names)[N], const char* what) {
    const J* f = field(o, k);
    if (!f) return std::nullopt;
    return parseEnum<E>(names, f->get<std::string>(), what);
}

OMap<U> strMap(const J& o, const char* k) {
    OMap<U> out;
    if (const J* f = field(o, k)) for (auto it = f->begin(); it != f->end(); ++it) out.put(fromUtf8(it.key()), us(it.value()));
    return out;
}

OMap<Strings> listMap(const J& o, const char* k) {
    OMap<Strings> out;
    if (const J* f = field(o, k)) for (auto it = f->begin(); it != f->end(); ++it) out.put(fromUtf8(it.key()), strList(it.value()));
    return out;
}

// ---- content readers

Leveled leveled(const J& j) { return {reqStr(j, "t"), lvl(j, "lv"), optStr(j, "why")}; }

std::vector<Leveled> leveledList(const J& o, const char* k) {
    std::vector<Leveled> out;
    if (const J* f = field(o, k)) for (const auto& e : *f) out.push_back(leveled(e));
    return out;
}

FollowUpDef followUp(const J& j) {
    return {reqStr(j, "t"), lvl(j, "lv"), optEn<Tense>(j, "tense", kTense, "Tense"), optStr(j, "verb"), optStr(j, "tag")};
}

std::vector<FollowUpDef> followUps(const J& o, const char* k) {
    std::vector<FollowUpDef> out;
    if (const J* f = field(o, k)) for (const auto& e : *f) out.push_back(followUp(e));
    return out;
}

TopicDef topicDef(const J& j) {
    TopicDef t;
    t.id = reqStr(j, "id");
    t.name = reqStr(j, "name");
    t.icon = reqStr(j, "icon");
    t.description = reqStr(j, "description");
    t.keywords = strList(req(j, "keywords"));
    if (const J* f = field(j, "subtopics"))
        for (const auto& s : *f) t.subtopics.push_back({reqStr(s, "id"), reqStr(s, "name"), strs(s, "keywords")});
    t.subjects = leveledList(j, "subjects");
    if (const J* f = field(j, "pairs"))
        for (const auto& p : *f) t.pairs.push_back({reqStr(p, "a"), reqStr(p, "b"), lvl(p, "lv")});
    t.opinions = leveledList(j, "opinions");
    t.grammar = strs(j, "grammar");
    return t;
}

QuestionDef questionDef(const J& j) {
    QuestionDef q;
    q.id = reqStr(j, "id");
    q.lv = lvl(j, "lv");
    q.sub = str(j, "sub");
    q.type = en(j, "type", kQuestionType, QuestionType::OPEN, "QuestionType");
    q.t = strList(req(j, "t"));
    q.s = strs(j, "s");
    q.b = strs(j, "b");
    q.n = listMap(j, "n");
    q.slot = optStr(j, "slot");
    q.kw = strs(j, "kw");
    q.opts = strs(j, "opts");
    q.tense = en(j, "tense", kTense, Tense::PRESENT, "Tense");
    q.easy = optStr(j, "easy");
    return q;
}

TemplateDef templateDef(const J& j) {
    TemplateDef t;
    t.id = reqStr(j, "id");
    t.cat = parseEnum<TemplateCategory>(kCategory, req(j, "cat").get<std::string>(), "TemplateCategory");
    t.t = reqStr(j, "t");
    t.lv = lvl(j, "lv");
    t.w = dbl(j, "w", 1.0);
    t.mood = optEn<Mood>(j, "mood", kMood, "Mood");
    t.topics = strs(j, "topics");
    t.tags = strs(j, "tags");
    return t;
}

EntityDef entityDef(const J& j) {
    EntityDef e;
    e.id = reqStr(j, "id");
    e.c = reqStr(j, "c");
    e.forms = strList(req(j, "forms"));
    e.name = optStr(j, "name");
    e.pl = bln(j, "pl", false);
    e.proper = bln(j, "proper", false);
    e.act = optStr(j, "act");
    e.topics = strs(j, "topics");
    e.notes = leveledList(j, "notes");
    e.fq = followUps(j, "fq");
    e.tips = strs(j, "tips");
    e.wow = bln(j, "wow", false);
    return e;
}

J parseFile(const std::string& dir, const std::string& name) {
    std::string path = joinPath(dir, name);
    try {
        return J::parse(readTextFile(path));
    } catch (const J::exception& e) {
        throw std::runtime_error("Bad JSON in " + path + ": " + e.what());
    }
}

std::string utf8(const J& j) { return j.get<std::string>(); }

/** A file's top-level array field, by value (safe to iterate in a range-for). */
J fileArray(const std::string& dir, const std::string& name, const char* key) {
    J doc = parseFile(dir, name);
    return req(doc, key);
}

}  // namespace

CefrLevel parseCefr(const U& s) {
    U t = trim(s);
    for (int i = 0; i < 6; i++) if (lower(t) == lower(fromUtf8(kCefr[i]))) return static_cast<CefrLevel>(i);
    throw std::invalid_argument("Unknown CEFR level '" + toUtf8(s) + "'");
}

const char* cefrName(CefrLevel l) { return kCefr[rank(l)]; }

LevelRange LevelRange::parse(const U& text) {
    U t = trim(text);
    if (t.empty() || t == u"*") return LevelRange();
    Strings parts = split(t, u"-");
    LevelRange r;
    if (parts.size() == 1) {
        r.min = r.max = parseCefr(parts[0]);
    } else if (parts.size() == 2) {
        r.min = parseCefr(parts[0]);
        r.max = parseCefr(parts[1]);
    } else {
        throw std::invalid_argument("Bad level range '" + toUtf8(text) + "'");
    }
    if (r.min > r.max) throw std::invalid_argument("Invalid level range " + toUtf8(text));
    return r;
}

double minConfidence(CorrectionFrequency f) {
    static const double v[] = {2.0, 0.85, 0.75, 0.7};
    return v[static_cast<int>(f)];
}

int minTurnGap(CorrectionFrequency f) {
    static const int v[] = {INT32_MAX, 3, 1, 0};
    return v[static_cast<int>(f)];
}

int followUpDepth(ConversationDifficulty d) { return static_cast<int>(d) + 2; }
int levelStretch(ConversationDifficulty d) { return d == ConversationDifficulty::CHALLENGING ? 1 : 0; }

// ================================================================== content bundle

std::unique_ptr<ContentBundle> ContentBundle::load(const std::string& dir) {
    auto b = std::make_unique<ContentBundle>();
    J manifest = parseFile(dir, "manifest.json");
    b->version = static_cast<int>(req(manifest, "version").get<int64_t>());
    for (const auto& t : fileArray(dir, utf8(req(manifest, "topics")), "topics")) b->topics.push_back(topicDef(t));
    for (const auto& file : req(manifest, "questions")) {
        J j = parseFile(dir, utf8(file));
        TopicContent tc;
        tc.topic = reqStr(j, "topic");
        if (const J* f = field(j, "scenarios"))
            for (const auto& s : *f) tc.scenarios.push_back({reqStr(s, "id"), reqStr(s, "title"), lvl(s, "lv"), strList(req(s, "entry")), dbl(s, "w", 1.0)});
        for (const auto& q : req(j, "questions")) tc.questions.push_back(questionDef(q));
        b->topicContents.push_back(std::move(tc));
    }
    for (const auto& file : req(manifest, "templates"))
        for (const auto& t : fileArray(dir, utf8(file), "templates")) b->templates.push_back(templateDef(t));
    for (const auto& file : req(manifest, "intents"))
        for (const auto& i : fileArray(dir, utf8(file), "intents"))
            b->intents.push_back({reqStr(i, "id"), parseEnum<IntentKind>(kIntentKind, utf8(req(i, "kind")), "IntentKind"),
                                  strList(req(i, "examples")), optStr(i, "topic"), optStr(i, "entity")});
    for (const auto& file : req(manifest, "entities")) {
        J j = parseFile(dir, utf8(file));
        if (const J* f = field(j, "categories"))
            for (const auto& c : *f) b->categories.push_back({reqStr(c, "id"), optStr(c, "parent"), followUps(c, "fq"), leveledList(c, "notes")});
        for (const auto& e : req(j, "entities")) b->entities.push_back(entityDef(e));
    }
    for (const auto& file : req(manifest, "vocabulary"))
        for (const auto& w : fileArray(dir, utf8(file), "words")) {
            VocabDef v;
            v.w = reqStr(w, "w");
            v.pos = reqStr(w, "pos");
            v.d = reqStr(w, "d");
            v.ex = reqStr(w, "ex");
            v.lv = parseEnum<CefrLevel>(kCefr, utf8(req(w, "lv")), "CefrLevel");
            v.topic = reqStr(w, "topic");
            v.syn = strs(w, "syn");
            if (const J* f = field(w, "diff")) v.diff = static_cast<int>(f->get<int64_t>());
            b->vocabulary.push_back(std::move(v));
        }
    {
        J g = parseFile(dir, utf8(req(manifest, "grammar")));
        for (const auto& r : req(g, "rules"))
            b->grammar.rules.push_back({reqStr(r, "id"), reqStr(r, "name"), parseEnum<CefrLevel>(kCefr, utf8(req(r, "lv")), "CefrLevel"),
                                        reqStr(r, "type"), reqStr(r, "explanation"), strs(r, "examples")});
        for (const auto& p : req(g, "patterns"))
            b->grammar.patterns.push_back({reqStr(p, "id"), reqStr(p, "rule"), reqStr(p, "find"), reqStr(p, "replace"),
                                           dbl(p, "conf", 0.85), bln(p, "minor", false), optStr(p, "note")});
    }
    {
        J l = parseFile(dir, utf8(req(manifest, "lexicon")));
        LexiconDef& d = b->lexicon;
        d.verbs = strList(req(l, "verbs"));
        for (const auto& row : req(l, "irregular")) d.irregular.push_back(strList(row));
        d.nouns = strList(req(l, "nouns"));
        d.uncountable = strList(req(l, "uncountable"));
        d.irregularPlurals = strMap(l, "irregularPlurals");
        d.adjectives = strList(req(l, "adjectives"));
        d.positive = strList(req(l, "positive"));
        d.negative = strList(req(l, "negative"));
        d.stopwords = strList(req(l, "stopwords"));
        d.contractions = strMap(l, "contractions");
        d.misspellings = strMap(l, "misspellings");
        d.jobs = strs(l, "jobs");
        d.verbNouns = strs(l, "verbNouns");
        d.anExceptions = strs(l, "anExceptions");
        d.aExceptions = strs(l, "aExceptions");
        d.evaluative = listMap(l, "evaluative");
    }
    b->index();
    return b;
}

void ContentBundle::index() {
    for (const auto& t : topics) topicById[t.id] = &t;
    for (const auto& tc : topicContents) {
        for (const auto& q : tc.questions) {
            questions.push_back(&q);
            questionById[q.id] = &q;
            questionTopic[q.id] = tc.topic;
        }
        auto& list = scenariosByTopic[tc.topic];
        for (const auto& sc : tc.scenarios) list.push_back(&sc);
    }
    for (const auto& [topic, list] : scenariosByTopic) {
        for (const ScenarioDef* sc : list) {
            scenarioById[sc->id] = sc;
            scenarioTopic[sc->id] = topic;
        }
    }
    templatesByCategory.assign(static_cast<size_t>(TemplateCategory::COUNT_), {});
    for (const auto& t : templates) templatesByCategory[static_cast<size_t>(t.cat)].push_back(&t);
    for (const auto& c : categories) categoryById[c.id] = &c;
    for (const auto& e : entities) entityById[e.id] = &e;
    for (const auto& v : vocabulary) vocabularyByWord[lower(v.w)] = &v;
    for (const auto& r : grammar.rules) grammarRuleById[r.id] = &r;
    for (const auto& [id, sc] : scenarioById) scenarioPool[id] = reachable(sc->entry);
}

Strings ContentBundle::reachable(const Strings& entry) const {
    Strings seen;
    USet seenSet;
    std::deque<U> queue(entry.begin(), entry.end());
    while (!queue.empty()) {
        U id = queue.front();
        queue.pop_front();
        if (!seenSet.insert(id).second) continue;
        seen.push_back(id);
        if (const QuestionDef* q = question(id))
            for (const auto& [key, ids] : q->n)
                for (const auto& next : ids) if (!seenSet.count(next)) queue.push_back(next);
    }
    Strings out;
    for (const auto& id : seen) if (questionById.count(id)) out.push_back(id);
    return out;
}

const TopicDef* ContentBundle::topic(const U& id) const {
    auto it = topicById.find(id);
    return it == topicById.end() ? nullptr : it->second;
}

const QuestionDef* ContentBundle::question(const U& id) const {
    auto it = questionById.find(id);
    return it == questionById.end() ? nullptr : it->second;
}

const EntityDef* ContentBundle::entity(const U& id) const {
    auto it = entityById.find(id);
    return it == entityById.end() ? nullptr : it->second;
}

std::vector<const CategoryDef*> ContentBundle::categoryChain(const U& categoryId) const {
    std::vector<const CategoryDef*> chain;
    auto it = categoryById.find(categoryId);
    const CategoryDef* current = it == categoryById.end() ? nullptr : it->second;
    while (current) {
        bool seen = false;
        for (auto* c : chain) if (c->id == current->id) seen = true;
        if (seen) break;
        chain.push_back(current);
        if (!current->parent) break;
        auto p = categoryById.find(*current->parent);
        current = p == categoryById.end() ? nullptr : p->second;
    }
    return chain;
}

bool ContentBundle::chainHas(const U& categoryId, const U& id) const {
    for (auto* c : categoryChain(categoryId)) if (c->id == id) return true;
    return false;
}

namespace {
template <class T, class F>
Strings duplicates(const std::vector<T>& items, F id) {
    OMap<int> counts;
    for (const auto& i : items) counts[id(i)]++;
    Strings out;
    for (const auto& [k, n] : counts) if (n > 1) out.push_back(k);
    return out;
}

template <class T, class F>
Strings duplicatesP(const std::vector<const T*>& items, F id) {
    OMap<int> counts;
    for (const auto* i : items) counts[id(*i)]++;
    Strings out;
    for (const auto& [k, n] : counts) if (n > 1) out.push_back(k);
    return out;
}

U listText(const Strings& s) { return u"[" + join(s, u", ") + u"]"; }
}  // namespace

Strings ContentBundle::validate() const {
    Strings problems;
    auto dupQ = duplicatesP(questions, [](const QuestionDef& q) { return q.id; });
    if (!dupQ.empty()) problems.push_back(u"Duplicate question ids: " + listText(dupQ));
    auto dupT = duplicates(templates, [](const TemplateDef& t) { return t.id; });
    if (!dupT.empty()) problems.push_back(u"Duplicate template ids: " + listText(dupT));
    auto dupE = duplicates(entities, [](const EntityDef& e) { return e.id; });
    if (!dupE.empty()) problems.push_back(u"Duplicate entity ids: " + listText(dupE));
    for (const auto* q : questions) {
        for (const auto& [key, ids] : q->n)
            for (const auto& id : ids)
                if (!questionById.count(id)) problems.push_back(u"Question " + q->id + u" -> unknown next '" + id + u"' (" + key + u")");
        if (q->t.empty()) problems.push_back(u"Question " + q->id + u" has no text");
    }
    // Kotlin iterates scenarioById in insertion order.
    for (const auto& [topic, list] : scenariosByTopic)
        for (const ScenarioDef* sc : list)
            for (const auto& id : sc->entry)
                if (!questionById.count(id)) problems.push_back(u"Scenario " + sc->id + u" -> unknown entry '" + id + u"'");
    for (const auto& e : entities)
        if (!categoryById.count(e.c)) problems.push_back(u"Entity " + e.id + u" has unknown category " + e.c);
    for (const auto& c : categories)
        if (c.parent && !categoryById.count(*c.parent)) problems.push_back(u"Category " + c.id + u" has unknown parent " + *c.parent);
    for (const auto& i : intents)
        if (i.entity && !entityById.count(*i.entity)) problems.push_back(u"Intent " + i.id + u" -> unknown entity " + *i.entity);
    for (const auto& p : grammar.patterns) {
        if (!grammarRuleById.count(p.rule)) problems.push_back(u"Pattern " + p.id + u" -> unknown rule " + p.rule);
        try {
            Rx check(p.find, true);
        } catch (const std::exception&) {
            problems.push_back(u"Pattern " + p.id + u" bad regex");
        }
    }
    for (const auto& v : vocabulary)
        if (v.topic != u"general" && !topicById.count(v.topic)) problems.push_back(u"Vocabulary '" + v.w + u"' unknown topic " + v.topic);
    return problems;
}

// ================================================================== request JSON

namespace {

EngineSettings settingsFromJson(const J& j) {
    EngineSettings s;
    s.level = en(j, "level", kCefr, CefrLevel::A2, "CefrLevel");
    s.correctionFrequency = en(j, "correctionFrequency", kFrequency, CorrectionFrequency::MEDIUM, "CorrectionFrequency");
    s.complexity = en(j, "complexity", kComplexity, ResponseComplexity::BALANCED, "ResponseComplexity");
    s.difficulty = en(j, "difficulty", kDifficulty, ConversationDifficulty::NORMAL, "ConversationDifficulty");
    s.sessionLength = static_cast<int>(lng(j, "sessionLength", 16));
    s.showMinorCorrections = bln(j, "showMinorCorrections", false);
    s.aiGrammar = bln(j, "aiGrammar", true);
    return s;
}

MemoryItem memoryFromJson(const J& j) {
    MemoryItem m;
    m.key = reqStr(j, "key");
    m.type = parseEnum<MemoryType>(kMemoryType, utf8(req(j, "type")), "MemoryType");
    m.value = reqStr(j, "value");
    m.entityId = optStr(j, "entityId");
    m.category = optStr(j, "category");
    m.topic = optStr(j, "topic");
    m.sessionId = str(j, "sessionId");
    m.createdDay = lng(j, "createdDay", 0);
    m.lastUsedDay = lng(j, "lastUsedDay", -1);
    m.mentions = static_cast<int>(lng(j, "mentions", 1));
    m.confidence = dbl(j, "confidence", 0.7);
    return m;
}

AskedQuestion askedFromJson(const J& j) {
    AskedQuestion a;
    a.text = reqStr(j, "text");
    a.kind = parseEnum<QuestionKind>(kKind, utf8(req(j, "kind")), "QuestionKind");
    a.topic = reqStr(j, "topic");
    a.type = en(j, "type", kQuestionType, QuestionType::OPEN, "QuestionType");
    a.tense = en(j, "tense", kTense, Tense::PRESENT, "Tense");
    a.id = optStr(j, "id");
    a.options = strs(j, "options");
    a.entityId = optStr(j, "entityId");
    a.easy = optStr(j, "easy");
    a.suggestions = strs(j, "suggestions");
    return a;
}

OMap<int> intMap(const J& o, const char* k) {
    OMap<int> out;
    if (const J* f = field(o, k)) for (auto it = f->begin(); it != f->end(); ++it) out.put(fromUtf8(it.key()), static_cast<int>(it.value().get<int64_t>()));
    return out;
}

J strsJson(const Strings& s) {
    J a = J::array();
    for (const auto& x : s) a.push_back(js(x));
    return a;
}

J optJson(const Opt& s) { return s ? js(*s) : J(nullptr); }

J intMapJson(const OMap<int>& m) {
    J o = J::object();
    for (const auto& [k, v] : m) o[toUtf8(k)] = v;
    return o;
}

J askedJson(const AskedQuestion& a) {
    J j = J::object();
    j["text"] = js(a.text);
    j["kind"] = kKind[static_cast<int>(a.kind)];
    j["topic"] = js(a.topic);
    j["type"] = kQuestionType[static_cast<int>(a.type)];
    j["tense"] = kTense[static_cast<int>(a.tense)];
    j["id"] = optJson(a.id);
    j["options"] = strsJson(a.options);
    j["entityId"] = optJson(a.entityId);
    j["easy"] = optJson(a.easy);
    j["suggestions"] = strsJson(a.suggestions);
    return j;
}

J stateJson(const SessionState& s) {
    J j = J::object();
    j["sessionId"] = js(s.sessionId);
    j["seed"] = s.seed;
    j["epochDay"] = s.epochDay;
    j["level"] = cefrName(s.level);
    j["topics"] = strsJson(s.topics);
    j["currentTopic"] = js(s.currentTopic);
    j["stage"] = kStage[static_cast<int>(s.stage)];
    j["turn"] = s.turn;
    j["botTurn"] = s.botTurn;
    j["topicIndex"] = s.topicIndex;
    j["scenarioId"] = optJson(s.scenarioId);
    j["scenarioQuestions"] = s.scenarioQuestions;
    j["question"] = s.question ? askedJson(*s.question) : J(nullptr);
    j["lastBankQuestionId"] = optJson(s.lastBankQuestionId);
    j["followDepth"] = s.followDepth;
    j["expandedInScenario"] = s.expandedInScenario;
    j["expectingName"] = s.expectingName;
    j["offeredWrapUp"] = s.offeredWrapUp;
    j["ended"] = s.ended;
    j["userName"] = optJson(s.userName);
    j["lastCorrectionTurn"] = s.lastCorrectionTurn;
    j["lastReviewTurn"] = s.lastReviewTurn;
    j["lastVocabTurn"] = s.lastVocabTurn;
    j["lastOpinionWhy"] = optJson(s.lastOpinionWhy);
    j["smalltalkDone"] = s.smalltalkDone;
    j["messagesAnalyzed"] = s.messagesAnalyzed;
    j["askedQuestions"] = strsJson(s.askedQuestions);
    j["askedTexts"] = strsJson(s.askedTexts);
    j["usedTemplates"] = intMapJson(s.usedTemplates);
    j["usedSentences"] = strsJson(s.usedSentences);
    j["recentOpenings"] = strsJson(s.recentOpenings);
    j["discussedEntities"] = intMapJson(s.discussedEntities);
    j["completedScenarios"] = strsJson(s.completedScenarios);
    j["memoryRefsUsed"] = strsJson(s.memoryRefsUsed);
    j["introducedVocab"] = strsJson(s.introducedVocab);
    j["sessionErrors"] = strsJson(s.sessionErrors);
    j["reviewedRules"] = strsJson(s.reviewedRules);
    j["usedOpinions"] = strsJson(s.usedOpinions);
    return j;
}

J memoryJson(const MemoryItem& m) {
    J j = J::object();
    j["key"] = js(m.key);
    j["type"] = kMemoryType[static_cast<int>(m.type)];
    j["value"] = js(m.value);
    j["entityId"] = optJson(m.entityId);
    j["category"] = optJson(m.category);
    j["topic"] = optJson(m.topic);
    j["sessionId"] = js(m.sessionId);
    j["createdDay"] = m.createdDay;
    j["lastUsedDay"] = m.lastUsedDay;
    j["mentions"] = m.mentions;
    j["confidence"] = m.confidence;
    return j;
}

J correctionJson(const GrammarCorrection& c) {
    J j = J::object();
    j["original"] = js(c.original);
    j["corrected"] = js(c.corrected);
    j["natural"] = js(c.natural);
    J issues = J::array();
    for (const auto& i : c.issues) {
        J o = J::object();
        o["ruleId"] = js(i.ruleId);
        o["ruleName"] = js(i.ruleName);
        o["errorType"] = js(i.errorType);
        o["original"] = js(i.original);
        o["replacement"] = js(i.replacement);
        o["explanation"] = js(i.explanation);
        o["confidence"] = i.confidence;
        o["minor"] = i.minor;
        o["level"] = cefrName(i.level);
        issues.push_back(std::move(o));
    }
    j["issues"] = std::move(issues);
    return j;
}

}  // namespace

SessionParams sessionParamsFromJson(const J& j) {
    SessionParams p;
    p.topics = strList(req(j, "topics"));
    p.epochDay = req(j, "epochDay").get<int64_t>();
    p.hourOfDay = static_cast<int>(lng(j, "hourOfDay", 12));
    p.sessionIndexToday = static_cast<int>(lng(j, "sessionIndexToday", 0));
    p.userSeed = lng(j, "userSeed", 0);
    p.sessionId = str(j, "sessionId", u"session-" + fromInt(p.epochDay) + u"-" + fromInt(p.sessionIndexToday));
    return p;
}

LearnerContext learnerContextFromJson(const J& j) {
    LearnerContext c;
    if (const J* f = field(j, "settings")) c.settings = settingsFromJson(*f);
    c.userName = optStr(j, "userName");
    if (const J* f = field(j, "memories")) for (const auto& m : *f) c.memories.push_back(memoryFromJson(m));
    if (const J* f = field(j, "questionHistory"))
        for (auto it = f->begin(); it != f->end(); ++it)
            c.questionHistory.put(fromUtf8(it.key()), {req(it.value(), "lastEpochDay").get<int64_t>(), static_cast<int>(req(it.value(), "count").get<int64_t>())});
    if (const J* f = field(j, "scenarioHistory"))
        for (auto it = f->begin(); it != f->end(); ++it) c.scenarioHistory.put(fromUtf8(it.key()), it.value().get<int64_t>());
    if (const J* f = field(j, "vocabulary"))
        for (auto it = f->begin(); it != f->end(); ++it)
            c.vocabulary.put(fromUtf8(it.key()), parseEnum<VocabStatus>(kVocabStatus, it.value().get<std::string>(), "VocabStatus"));
    c.frequentErrors = strs(j, "frequentErrors");
    c.conversationCount = static_cast<int>(lng(j, "conversationCount", 0));
    return c;
}

SessionState sessionStateFromJson(const J& j) {
    SessionState s;
    s.sessionId = reqStr(j, "sessionId");
    s.seed = req(j, "seed").get<int64_t>();
    s.epochDay = req(j, "epochDay").get<int64_t>();
    s.level = parseEnum<CefrLevel>(kCefr, utf8(req(j, "level")), "CefrLevel");
    s.topics = strList(req(j, "topics"));
    s.currentTopic = reqStr(j, "currentTopic");
    s.stage = en(j, "stage", kStage, DialogueStage::GREETING, "DialogueStage");
    s.turn = static_cast<int>(lng(j, "turn", 0));
    s.botTurn = static_cast<int>(lng(j, "botTurn", 0));
    s.topicIndex = static_cast<int>(lng(j, "topicIndex", 0));
    s.scenarioId = optStr(j, "scenarioId");
    s.scenarioQuestions = static_cast<int>(lng(j, "scenarioQuestions", 0));
    if (const J* f = field(j, "question")) s.question = askedFromJson(*f);
    s.lastBankQuestionId = optStr(j, "lastBankQuestionId");
    s.followDepth = static_cast<int>(lng(j, "followDepth", 0));
    s.expandedInScenario = bln(j, "expandedInScenario", false);
    s.expectingName = bln(j, "expectingName", false);
    s.offeredWrapUp = bln(j, "offeredWrapUp", false);
    s.ended = bln(j, "ended", false);
    s.userName = optStr(j, "userName");
    s.lastCorrectionTurn = static_cast<int>(lng(j, "lastCorrectionTurn", -100));
    s.lastReviewTurn = static_cast<int>(lng(j, "lastReviewTurn", 0));
    s.lastVocabTurn = static_cast<int>(lng(j, "lastVocabTurn", -100));
    s.lastOpinionWhy = optStr(j, "lastOpinionWhy");
    s.smalltalkDone = bln(j, "smalltalkDone", false);
    s.messagesAnalyzed = static_cast<int>(lng(j, "messagesAnalyzed", 0));
    s.askedQuestions = strs(j, "askedQuestions");
    s.askedTexts = strs(j, "askedTexts");
    s.usedTemplates = intMap(j, "usedTemplates");
    s.usedSentences = strs(j, "usedSentences");
    s.recentOpenings = strs(j, "recentOpenings");
    s.discussedEntities = intMap(j, "discussedEntities");
    s.completedScenarios = strs(j, "completedScenarios");
    s.memoryRefsUsed = strs(j, "memoryRefsUsed");
    s.introducedVocab = strs(j, "introducedVocab");
    s.sessionErrors = strs(j, "sessionErrors");
    s.reviewedRules = strs(j, "reviewedRules");
    s.usedOpinions = strs(j, "usedOpinions");
    return s;
}

J toJson(const TurnResult& r) {
    J j = J::object();
    j["state"] = stateJson(r.state);
    J msg = J::object();
    msg["text"] = js(r.message.text);
    J hl = J::array();
    for (const auto& h : r.message.highlights) hl.push_back(J{{"word", toUtf8(h.word)}, {"start", h.start}, {"end", h.end}});
    msg["highlights"] = std::move(hl);
    j["message"] = std::move(msg);
    j["correction"] = r.correction ? correctionJson(*r.correction) : J(nullptr);
    J mems = J::array();
    for (const auto& m : r.newMemories) mems.push_back(memoryJson(m));
    j["newMemories"] = std::move(mems);
    j["usedMemoryKeys"] = strsJson(r.usedMemoryKeys);
    j["askedQuestionId"] = optJson(r.askedQuestionId);
    j["vocabulary"] = strsJson(r.vocabulary);
    j["introducedWord"] = optJson(r.introducedWord);
    j["suggestions"] = strsJson(r.suggestions);
    J stages = J::array();
    for (auto s : r.stages) stages.push_back(kStage[static_cast<int>(s)]);
    j["stages"] = std::move(stages);
    j["completedScenario"] = optJson(r.completedScenario);
    j["ended"] = r.ended;
    if (r.summary) {
        j["summary"] = J{{"learnerTurns", r.summary->learnerTurns}, {"corrections", r.summary->corrections},
                         {"newWords", r.summary->newWords}, {"topics", strsJson(r.summary->topics)}};
    } else {
        j["summary"] = nullptr;
    }
    return j;
}

}  // namespace lola
