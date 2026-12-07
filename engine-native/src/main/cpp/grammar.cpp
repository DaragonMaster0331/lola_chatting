#include "grammar.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <limits>
#include <stdexcept>

namespace lola {

namespace {

using Tags = std::vector<TaggedToken>;
using Vars = std::vector<std::pair<U, U>>;

const TaggedToken* at(const Tags& t, int i) { return i >= 0 && i < static_cast<int>(t.size()) ? &t[static_cast<size_t>(i)] : nullptr; }
bool posAt(const Tags& t, int i, Pos p) { const TaggedToken* x = at(t, i); return x && x->pos == p; }
Opt lowerAt(const Tags& t, int i) { const TaggedToken* x = at(t, i); return x ? Opt(x->lower()) : std::nullopt; }

GrammarChecker::Edit E(int from, int to, U rep, const char16_t* rule, double conf, bool minor = false, Vars vars = {}) {
    return GrammarChecker::Edit{from, to, std::move(rep), U(rule), conf, minor, std::move(vars)};
}

const Rx& PAST_MARKERS() {
    static const Rx r(uR"RX(\b(yesterday|last (night|week|weekend|month|year|summer|winter|spring|fall|time|friday|saturday|sunday|monday|tuesday|wednesday|thursday)|\d+ (days?|weeks?|months?|years?|hours?|minutes?) ago|(a|two|three|few|couple of) (days?|weeks?|months?|years?) ago|ago|when i was (a child|a kid|young|little|a student|younger))\b)RX");
    return r;
}
const Rx& FINISHED_MARKERS() { static const Rx r(uR"RX(\b(yesterday|last (night|week|weekend|month|year|summer|time)|ago|in (19|20)\d\d)\b)RX"); return r; }
const Rx& FUTURE_MARKERS() { static const Rx r(uR"RX(\b(will|'ll|going to|gonna|tomorrow|next (week|weekend|month|year|time))\b)RX"); return r; }
const Rx& HABIT_MARKERS() { static const Rx r(uR"RX(\b(every|usually|always|often|sometimes|nowadays|these days|now)\b)RX"); return r; }

const USet& FREQUENCY_ADVERBS() {
    static const USet s = {u"always", u"usually", u"often", u"sometimes", u"rarely", u"seldom", u"also", u"really", u"just", u"still",
                           u"only", u"even", u"already", u"generally", u"normally", u"actually"};
    return s;
}
const USet& STATIVE_SKIP() {
    static const USet s = {u"think", u"know", u"remember", u"believe", u"mean", u"guess", u"hope", u"forget", u"want", u"wish",
                           u"suppose", u"understand", u"need", u"agree", u"feel"};
    return s;
}
const USet& SINGULAR_PEOPLE() {
    static const USet s = {u"mother", u"father", u"mom", u"dad", u"brother", u"sister", u"friend", u"boss", u"teacher", u"son", u"daughter",
                           u"wife", u"husband", u"boyfriend", u"girlfriend", u"grandmother", u"grandfather", u"grandma", u"grandpa",
                           u"cousin", u"aunt", u"uncle", u"neighbor", u"roommate", u"colleague", u"partner", u"baby", u"dog", u"cat"};
    return s;
}
const USet& GERUND_VERBS() {
    static const USet s = {u"enjoy", u"finish", u"mind", u"avoid", u"practice", u"keep", u"suggest", u"consider", u"miss", u"quit",
                           u"imagine", u"recommend", u"risk", u"deny", u"dislike", u"admit"};
    return s;
}
const USet& LIKE_VERBS() { static const USet s = {u"like", u"love", u"hate", u"prefer", u"start", u"begin"}; return s; }
const USet& TO_VERBS() {
    static const USet s = {u"want", u"need", u"plan", u"decide", u"hope", u"learn", u"forget", u"agree", u"promise", u"expect",
                           u"refuse", u"afford", u"manage", u"seem", u"wish", u"intend", u"prepare", u"arrange", u"choose", u"would"};
    return s;
}
const USet& BE_VERB_ERRORS() {
    static const USet s = {u"agree", u"disagree", u"live", u"like", u"love", u"want", u"need", u"know", u"think", u"believe",
                           u"understand", u"come", u"go", u"work", u"study", u"have", u"remember"};
    return s;
}
const USet& HAVE_NOUNS() {
    static const USet s = {u"car", u"dog", u"cat", u"brother", u"sister", u"son", u"daughter", u"job", u"house", u"bike", u"bicycle",
                           u"computer", u"laptop", u"phone", u"question", u"idea", u"problem", u"boyfriend", u"girlfriend", u"apartment",
                           u"pet", u"headache", u"cold", u"meeting", u"test", u"exam", u"garden", u"plan", u"dream", u"camera", u"husband", u"wife"};
    return s;
}
/** Ordered like the Kotlin setOf (firstOrNull depends on it). */
const Strings& STRICT_UNCOUNTABLE() {
    static const Strings s = {u"information", u"advice", u"furniture", u"homework", u"equipment", u"luggage", u"baggage", u"knowledge",
                              u"feedback", u"software", u"evidence", u"traffic", u"housework", u"scenery", u"vocabulary", u"garbage",
                              u"jewelry", u"machinery", u"clothing", u"permission", u"progress"};
    return s;
}
const USet& ACRONYMS() {
    static const USet s = {u"ai", u"tv", u"pc", u"usa", u"uk", u"ceo", u"atm", u"gps", u"dvd", u"sms", u"vr", u"dj", u"mba", u"phd",
                           u"nba", u"fifa", u"bbc", u"cnn", u"nasa", u"html", u"wifi", u"ok"};
    return s;
}
U acronym(const U& word) {
    if (word == u"wifi") return u"Wi-Fi";
    if (word == u"phd") return u"PhD";
    return upper(word);
}
const USet& PROPER_WORDS() {
    static const USet s = {u"monday", u"tuesday", u"wednesday", u"thursday", u"friday", u"saturday", u"sunday",
                           u"january", u"february", u"april", u"june", u"july", u"august", u"september", u"october", u"november", u"december",
                           u"english", u"spanish", u"french", u"german", u"italian", u"chinese", u"japanese", u"korean", u"russian", u"arabic",
                           u"portuguese", u"american", u"british", u"canadian", u"mexican", u"brazilian", u"indian", u"vietnamese", u"thai",
                           u"christmas", u"halloween", u"thanksgiving", u"easter"};
    return s;
}

U matchCase(const U& original, const U& replacement) {
    if (!original.empty() && isUpper(original[0]) && !replacement.empty() && isLower(replacement[0])) return capitalize(replacement);
    return replacement;
}

const Rx& spacesRx() { static const Rx r(uR"(\s+)"); return r; }

}  // namespace

// ================================================================== GrammarChecker

GrammarChecker::GrammarChecker(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph)
    : lexicon_(lexicon), morph_(morph), tagger_(lexicon, morph), rules_(content.grammarRuleById) {
    for (const auto& p : content.grammar.patterns) patterns_.emplace_back(&p, std::make_unique<Rx>(p.find, true));
    properWords_ = PROPER_WORDS();
    for (const auto& e : content.entities) {
        if (!e.proper) continue;
        for (const auto& f : e.forms) if (!containsChar(f, ' ')) properWords_.insert(lower(f));
    }
}

std::optional<GrammarCorrection> GrammarChecker::check(const U& text, const GrammarPolicy& policy) const {
    U cleaned = spacesRx().replace(trim(Tokenizer::cleanQuotes(text)), U(u" "));
    if (Tokenizer::words(cleaned).size() < 2) return std::nullopt;
    std::vector<GrammarIssue> issues;
    Strings sentences = Tokenizer::sentences(cleaned);
    Strings corrected;
    for (const auto& s : sentences) corrected.push_back(correctSentence(s, policy, issues));
    if (issues.empty()) return std::nullopt;
    auto majors = [](const std::vector<GrammarIssue>& v) {
        return static_cast<int>(std::count_if(v.begin(), v.end(), [](const GrammarIssue& i) { return !i.minor; }));
    };
    if (!policy.includeMinor && majors(issues) > 0) {
        std::vector<GrammarIssue> all;
        GrammarPolicy withMinor{policy.minConfidence, true};
        Strings full;
        for (const auto& s : sentences) full.push_back(capitalize(correctSentence(s, withMinor, all)));
        if (majors(all) == majors(issues)) {
            corrected = full;
            issues.clear();
            for (auto& i : all) if (!i.minor) issues.push_back(i);
        }
    }
    U correctedText = join(corrected, u" ");
    if (correctedText == cleaned) return std::nullopt;
    Strings polished;
    for (const auto& c : corrected) polished.push_back(polish(c));
    return GrammarCorrection{cleaned, correctedText, join(polished, u" "), issues};
}

U GrammarChecker::polish(const U& sentence) const {
    static const Rx loneI(uR"((^|\s)i(\s|'|$))");
    U s = trim(sentence);
    if (s.empty()) return s;
    s = capitalize(s);
    s = loneI.replace(s, [](const Match& m) { return m.groups[1] + u"I" + m.groups[2]; });
    if (!oneOf(s.back(), u".!?")) s += u".";
    return s;
}

U GrammarChecker::correctSentence(const U& sentence, const GrammarPolicy& policy, std::vector<GrammarIssue>& issues) const {
    U s = sentence;
    for (const auto& [def, regex] : patterns_) {
        if (def->conf < policy.minConfidence || (def->minor && !policy.includeMinor)) continue;
        auto match = regex->find(s);
        if (!match) continue;
        U replacement = def->replace;
        for (size_t i = match->groups.size(); i-- > 0;) replacement = replaceAll(replacement, u"$" + fromInt(static_cast<int64_t>(i)), match->groups[i]);
        replacement = matchCase(match->value, trim(spacesRx().replace(resolveMacros(replacement), U(u" "))));
        if (replacement == match->value) continue;
        issues.push_back(makeIssue(def->rule, match->value, replacement, def->conf, def->minor, def->note, {}));
        s = s.substr(0, match->start) + replacement + s.substr(match->end);
    }
    s = applyEdits(s, policy, issues, false);
    s = applyEdits(s, policy, issues, true);
    return s;
}

U GrammarChecker::resolveMacros(const U& s) const {
    static const Rx ageBe(uR"((?i)\b(\w+) AGE_BE\b)");
    static const Rx uncount(uR"(UNCOUNT:(\w+))");
    static const Rx plural(uR"(PLURAL:(\w+))");
    static const Rx singular(uR"(SINGULAR:(\w+))");
    static const Rx ed(uR"(ED:(\w+))");
    U r = s;
    r = ageBe.replace(r, [](const Match& m) {
        U subj = m.groups[1];
        U low = lower(subj);
        U be = low == u"i" ? u"am" : in(low, {u"he", u"she", u"it"}) ? u"is" : u"are";
        return subj + u" " + be;
    });
    r = uncount.replace(r, [](const Match& m) {
        U w = lower(m.groups[1]);
        for (const auto& u : STRICT_UNCOUNTABLE()) if (w == u + u"s") return u;
        return removeSuffix(w, u"s");
    });
    auto mapped = [](std::initializer_list<std::pair<const char16_t*, const char16_t*>> table) {
        return [table](const Match& m) {
            U low = lower(m.groups[1]);
            for (const auto& [k, v] : table) if (low == k) return U(v);
            return m.groups[1];
        };
    };
    r = plural.replace(r, mapped({{u"is", u"are"}, {u"was", u"were"}, {u"has", u"have"}}));
    r = singular.replace(r, mapped({{u"are", u"is"}, {u"were", u"was"}, {u"have", u"has"}}));
    r = ed.replace(r, mapped({{u"boring", u"bored"}, {u"interesting", u"interested"}, {u"exciting", u"excited"}, {u"tiring", u"tired"}}));
    return r;
}

U GrammarChecker::applyEdits(const U& s, const GrammarPolicy& policy, std::vector<GrammarIssue>& issues, bool articles) const {
    std::vector<Token> tokens = tagger_.splitClitics(Tokenizer::tokenize(s));
    if (tokens.empty()) return s;
    Tags tagged = tagger_.tag(tokens);
    Edits all = articles ? articleAgreement(tagged) : tokenRules(tagged, lower(s));
    Edits candidates;
    for (auto& e : all) if (e.confidence >= policy.minConfidence && (!e.minor || policy.includeMinor)) candidates.push_back(e);
    std::stable_sort(candidates.begin(), candidates.end(), [](const Edit& a, const Edit& b) { return a.confidence > b.confidence; });
    Edits chosen;
    for (const auto& e : candidates) {
        bool overlaps = false;
        for (const auto& c : chosen) if (e.from < c.to && c.from < e.to) overlaps = true;
        if (!overlaps) chosen.push_back(e);
    }
    std::stable_sort(chosen.begin(), chosen.end(), [](const Edit& a, const Edit& b) { return a.from > b.from; });
    U result = s;
    for (const auto& e : chosen) {
        int start = tokens[static_cast<size_t>(e.from)].start;
        int end = tokens[static_cast<size_t>(e.to - 1)].end;
        U original = s.substr(static_cast<size_t>(start), static_cast<size_t>(end - start));
        U replacement = matchCase(original, e.replacement);
        if (replacement == original) continue;
        result = result.substr(0, static_cast<size_t>(start)) + replacement + result.substr(static_cast<size_t>(end));
        issues.push_back(makeIssue(e.ruleId, original, replacement, e.confidence, e.minor, std::nullopt, e.vars));
    }
    return result;
}

GrammarIssue GrammarChecker::makeIssue(const U& ruleId, const U& original, const U& replacement, double confidence, bool minor,
                                       const Opt& note, const Vars& vars) const {
    auto it = rules_.find(ruleId);
    const GrammarRuleDef* rule = it == rules_.end() ? nullptr : it->second;
    U explanation = note ? *note : rule ? rule->explanation : u"This sounds more natural: \"" + replacement + u"\".";
    Vars all = vars;
    all.emplace_back(u"wrong", original);
    all.emplace_back(u"right", replacement);
    for (const auto& [k, v] : all) explanation = replaceAll(explanation, u"{" + k + u"}", v);
    GrammarIssue i;
    i.ruleId = ruleId;
    i.ruleName = rule ? rule->name : ruleId;
    i.errorType = rule ? rule->type : U(u"grammar");
    i.original = original;
    i.replacement = replacement;
    i.explanation = explanation;
    i.confidence = confidence;
    i.minor = minor;
    i.level = rule ? rule->lv : CefrLevel::A2;
    return i;
}

GrammarChecker::Edits GrammarChecker::tokenRules(const Tags& t, const U& low) const {
    Edits edits;
    auto pm = PAST_MARKERS().find(low);
    bool pastContext = pm && !FUTURE_MARKERS().containsMatchIn(low) && !HABIT_MARKERS().containsMatchIn(low);
    auto fm = FINISHED_MARKERS().find(low);

    for (int i = 0; i < static_cast<int>(t.size()); i++) {
        const TaggedToken& tok = t[static_cast<size_t>(i)];
        if (tok.text() == u"i") edits.push_back(E(i, i + 1, u"I", u"capital_i", 0.99, true));
        if (ACRONYMS().count(tok.lower()) && tok.text() != acronym(tok.lower()) &&
            std::none_of(tok.text().begin(), tok.text().end(), [](char16_t c) { return isUpper(c); }))
            edits.push_back(E(i, i + 1, acronym(tok.lower()), u"capitalization", 0.95, true));
        if (tok.pos != Pos::PUNCT && properWords_.count(tok.lower()) && isLower(tok.text()[0]) && tok.lower() != u"may")
            edits.push_back(E(i, i + 1, capitalize(tok.text()), u"capitalization", 0.95, true));
        auto ms = lexicon_.misspellings.find(tok.lower());
        if (ms != lexicon_.misspellings.end() && tok.pos != Pos::PUNCT) edits.push_back(E(i, i + 1, ms->second, u"spelling", 0.9));

        if (auto person = subjectPerson(t, i)) {
            bool pronoun = tok.pos == Pos::PRON;
            if (pastContext) pastTense(t, i, *person, pm->value, edits);
            else agreement(t, i, *person, pronoun, edits);
            if (pronoun) {
                beAgreement(t, i, *person, edits);
                missingBe(t, i, *person, pastContext, edits);
                beWithVerb(t, i, *person, edits);
                missingArticleAfterBe(t, i, *person, edits);
            }
        }
        switch (tok.pos) {
            case Pos::VERB: verbComplement(t, i, edits); break;
            case Pos::MODAL: modalBase(t, i, edits); break;
            case Pos::DO: doBase(t, i, edits); break;
            case Pos::HAVE:
                haveParticiple(t, i, edits);
                if (fm) presentPerfectFinished(t, i, fm->value, edits);
                missingArticleAfterHave(t, i, edits);
                break;
            default: break;
        }
        pluralAfterQuantifier(t, i, edits);
        uncountablePlural(t, i, edits);
        doubleComparative(t, i, edits);
    }
    doubleNegative(t, edits);
    questionWordOrder(t, low, edits);
    return edits;
}

std::optional<GrammarChecker::Person> GrammarChecker::subjectPerson(const Tags& t, int i) const {
    const TaggedToken& tok = t[static_cast<size_t>(i)];
    if (i > 0) {
        Pos p = t[static_cast<size_t>(i - 1)].pos;
        if (p == Pos::VERB || p == Pos::PREP || p == Pos::TO) return std::nullopt;
        if (p == Pos::DO || p == Pos::MODAL || p == Pos::BE || p == Pos::HAVE) return std::nullopt;
    }
    if (tok.pos == Pos::PRON) {
        if (tok.lower() == u"i") return Person::FIRST;
        if (in(tok.lower(), {u"he", u"she", u"it"})) return Person::THIRD;
        if (in(tok.lower(), {u"you", u"we", u"they"})) return Person::PLURAL;
        return std::nullopt;
    }
    if (tok.pos == Pos::NOUN && i > 0 && t[static_cast<size_t>(i - 1)].pos == Pos::POSS && SINGULAR_PEOPLE().count(tok.lower()) &&
        (i < 2 || (t[static_cast<size_t>(i - 2)].pos != Pos::VERB && t[static_cast<size_t>(i - 2)].pos != Pos::PREP)))
        return Person::THIRD;
    return std::nullopt;
}

std::optional<int> GrammarChecker::verbAfter(const Tags& t, int i, bool allowNever) const {
    int j = i + 1;
    while (j < static_cast<int>(t.size()) && (FREQUENCY_ADVERBS().count(t[static_cast<size_t>(j)].lower()) || (allowNever && t[static_cast<size_t>(j)].lower() == u"never"))) j++;
    if (j < static_cast<int>(t.size())) return j;
    return std::nullopt;
}

static U beForm(GrammarChecker::Person person, bool past) {
    using P = GrammarChecker::Person;
    if (past) return person == P::PLURAL ? u"were" : u"was";
    if (person == P::FIRST) return u"am";
    if (person == P::THIRD) return u"is";
    return u"are";
}

static bool baseOrThird(const TaggedToken& v) { return v.form == VerbForm::BASE || v.form == VerbForm::THIRD; }

void GrammarChecker::pastTense(const Tags& t, int i, Person person, const U& marker, Edits& edits) const {
    auto jo = verbAfter(t, i);
    if (!jo) return;
    int j = *jo;
    const TaggedToken& v = t[static_cast<size_t>(j)];
    Vars vars{{u"marker", marker}};
    if (v.pos == Pos::VERB && baseOrThird(v) && !STATIVE_SKIP().count(v.lemma) &&
        !in(lowerAt(t, j + 1), {u"to", u"that", u"what", u"how", u"if"})) {
        edits.push_back(E(j, j + 1, morph_.past(v.lemma), u"simple_past", 0.85, false, vars));
        for (int k = j + 1; k < static_cast<int>(t.size()) - 1; k++) {
            const TaggedToken& tk = t[static_cast<size_t>(k)];
            if (tk.pos == Pos::PUNCT && tk.lower() != u",") break;
            const TaggedToken& nx = t[static_cast<size_t>(k + 1)];
            if (tk.lower() == u"and" && nx.pos == Pos::VERB && baseOrThird(nx) && !STATIVE_SKIP().count(nx.lemma))
                edits.push_back(E(k + 1, k + 2, morph_.past(nx.lemma), u"simple_past", 0.8, false, vars));
        }
    } else if (v.pos == Pos::BE && in(v.lower(), {u"am", u"is", u"are", u"'m", u"'re", u"'s"}) && j == i + 1) {
        U past = beForm(person, true);
        if (startsWith(v.text(), u"'")) edits.push_back(E(i, j + 1, t[static_cast<size_t>(i)].text() + u" " + past, u"simple_past", 0.85, false, vars));
        else edits.push_back(E(j, j + 1, past, u"simple_past", 0.85, false, vars));
    } else if (v.pos == Pos::DO && in(v.lower(), {u"do", u"does"}) && posAt(t, j + 1, Pos::NEG)) {
        edits.push_back(E(j, j + 1, u"did", u"simple_past", 0.85, false, vars));
    }
}

void GrammarChecker::agreement(const Tags& t, int i, Person person, bool pronoun, Edits& edits) const {
    auto jo = verbAfter(t, i);
    if (!jo) return;
    int j = *jo;
    const TaggedToken& v = t[static_cast<size_t>(j)];
    double conf = pronoun ? 0.85 : 0.75;
    Vars subject{{u"subject", t[static_cast<size_t>(i)].text()}};
    if (person == Person::THIRD) {
        if (v.pos == Pos::VERB && v.form == VerbForm::BASE && v.lower() == v.lemma && v.lemma != u"be" && !posAt(t, j + 1, Pos::VERB))
            edits.push_back(E(j, j + 1, morph_.thirdPerson(v.lemma), u"sv_agreement", conf, false, subject));
        else if (v.pos == Pos::HAVE && v.lower() == u"have")
            edits.push_back(E(j, j + 1, u"has", u"sv_agreement", conf + 0.05, false, subject));
        else if (v.pos == Pos::DO && v.lower() == u"do")
            edits.push_back(E(j, j + 1, u"does", u"sv_agreement", conf + 0.05, false, subject));
    } else if (pronoun) {
        if (v.pos == Pos::VERB && v.form == VerbForm::THIRD) edits.push_back(E(j, j + 1, v.lemma, u"sv_agreement", 0.8, false, subject));
        else if (v.pos == Pos::HAVE && v.lower() == u"has") edits.push_back(E(j, j + 1, u"have", u"sv_agreement", 0.9, false, subject));
        else if (v.pos == Pos::DO && v.lower() == u"does") edits.push_back(E(j, j + 1, u"do", u"sv_agreement", 0.9, false, subject));
    }
}

void GrammarChecker::beAgreement(const Tags& t, int i, Person person, Edits& edits) const {
    const TaggedToken* v = at(t, i + 1);
    if (!v || v->pos != Pos::BE || startsWith(v->text(), u"'")) return;
    bool subjunctive = false;
    for (int k = std::max(0, i - 3); k < i; k++) if (in(t[static_cast<size_t>(k)].lower(), {u"if", u"wish", u"though"})) subjunctive = true;
    U expected;
    if (in(v->lower(), {u"am", u"is", u"are"})) expected = beForm(person, false);
    else if (in(v->lower(), {u"was", u"were"})) {
        if (subjunctive && v->lower() == u"were") return;
        expected = beForm(person, true);
    } else {
        return;
    }
    if (expected != v->lower()) edits.push_back(E(i + 1, i + 2, expected, u"be_agreement", 0.9, false, {{u"subject", t[static_cast<size_t>(i)].text()}}));
}

void GrammarChecker::missingBe(const Tags& t, int i, Person person, bool past, Edits& edits) const {
    if (i > 0 && in(t[static_cast<size_t>(i - 1)].lower(), {u"let", u"make", u"see", u"watch", u"hear", u"help", u"that"})) return;
    int j = i + 1;
    const TaggedToken* next = at(t, j);
    if (!next) return;
    U be = beForm(person, past);
    auto isAdj = [&](int k) {
        const TaggedToken* tk = at(t, k);
        return tk && lexicon_.adjectives.count(tk->lower()) && !(tk->pos == Pos::VERB && tk->form == VerbForm::BASE) &&
               !in(tk->lower(), {u"like", u"well", u"alone", u"free", u"open", u"close", u"clean", u"dry", u"empty", u"warm", u"cool", u"slow", u"clear"});
    };
    double conf;
    if (isAdj(j) && !posAt(t, j + 1, Pos::NOUN)) conf = 0.8;
    else if (in(next->lower(), {u"very", u"so", u"too", u"quite", u"really"}) && isAdj(j + 1)) conf = 0.8;
    else if (next->pos == Pos::VERB && next->form == VerbForm::ING) conf = 0.75;
    else return;
    edits.push_back(E(i, i + 1, t[static_cast<size_t>(i)].text() + u" " + be, u"missing_be", conf));
}

void GrammarChecker::beWithVerb(const Tags& t, int i, Person person, Edits& edits) const {
    int j = i + 1;
    const TaggedToken* be = at(t, j);
    if (!be || be->pos != Pos::BE || in(be->lower(), {u"be", u"been", u"being"})) return;
    int k = j + 1;
    while (k < static_cast<int>(t.size()) && in(t[static_cast<size_t>(k)].lower(), {u"really", u"also", u"very", u"totally", u"completely", u"always", u"usually"})) k++;
    const TaggedToken* v = at(t, k);
    if (!v) return;
    if (v->pos != Pos::VERB || v->form != VerbForm::BASE || v->lower() != v->lemma || v->lemma == u"be") return;
    if (lexicon_.adjectives.count(v->lower()) || lexicon_.nouns.count(v->lower())) return;
    const TaggedToken* after = at(t, k + 1);
    if (after && after->pos == Pos::NOUN && lexicon_.nouns.count(after->lower()) && !BE_VERB_ERRORS().count(v->lower())) return;
    bool past = in(be->lower(), {u"was", u"were"});
    U verb = past ? morph_.past(v->lemma) : person == Person::THIRD ? morph_.thirdPerson(v->lemma) : v->lemma;
    U middle;
    for (int m = j + 1; m < k; m++) middle += t[static_cast<size_t>(m)].text() + u" ";
    edits.push_back(E(i, k + 1, t[static_cast<size_t>(i)].text() + u" " + middle + verb, u"be_with_verb", BE_VERB_ERRORS().count(v->lower()) ? 0.9 : 0.8));
}

bool GrammarChecker::isVerbBaseCandidate(const TaggedToken* tok) const {
    if (!tok) return false;
    switch (tok->pos) {
        case Pos::PRON: case Pos::POSS: case Pos::ART: case Pos::DET: case Pos::PREP: case Pos::PUNCT: case Pos::NUM: case Pos::TO: return false;
        default: break;
    }
    const U& w = tok->lower();
    Opt lemma = morph_.verbLemma(w);
    if (!lemma || *lemma != w) return false;
    if (lexicon_.verbNouns.count(w) || lexicon_.uncountableNouns.count(w) || lexicon_.adjectives.count(w)) return false;
    return true;
}

void GrammarChecker::verbComplement(const Tags& t, int i, Edits& edits) const {
    const U& lemma = t[static_cast<size_t>(i)].lemma;
    int j = i + 1;
    const TaggedToken* next = at(t, j);
    if (!next) return;
    Vars verb{{u"verb", t[static_cast<size_t>(i)].text()}};
    if (GERUND_VERBS().count(lemma)) {
        if (next->pos == Pos::TO && isVerbBaseCandidate(at(t, j + 1)))
            edits.push_back(E(j, j + 2, morph_.ing(t[static_cast<size_t>(j + 1)].lower()), u"gerund_after_verb", 0.85, false, verb));
        else if (isVerbBaseCandidate(next))
            edits.push_back(E(j, j + 1, morph_.ing(next->lower()), u"gerund_after_verb", 0.85, false, verb));
    } else if (LIKE_VERBS().count(lemma) && isVerbBaseCandidate(next)) {
        bool wouldLike = i > 0 && in(t[static_cast<size_t>(i - 1)].lower(), {u"would", u"'d"});
        if (wouldLike) edits.push_back(E(j, j + 1, u"to " + next->lower(), u"infinitive_after_verb", 0.85, false, {{u"verb", u"would like"}}));
        else edits.push_back(E(j, j + 1, morph_.ing(next->lower()), u"gerund_after_verb", lexicon_.countableNouns.count(next->lower()) ? 0.75 : 0.8, false, verb));
    } else if (TO_VERBS().count(lemma)) {
        const TaggedToken* after = at(t, j + 1);
        bool nounObject = lexicon_.verbNouns.count(next->lower()) && after && (after->pos == Pos::ART || after->pos == Pos::POSS || after->pos == Pos::PRON);
        if (isVerbBaseCandidate(next) || nounObject) {
            double conf = lexicon_.verbNouns.count(next->lower()) ? 0.7 : lexicon_.countableNouns.count(next->lower()) ? 0.75 : 0.85;
            edits.push_back(E(j, j + 1, u"to " + next->lower(), u"infinitive_after_verb", conf, false, verb));
        }
    }
}

void GrammarChecker::modalBase(const Tags& t, int i, Edits& edits) const {
    int j = i + 1;
    while (j < static_cast<int>(t.size()) && t[static_cast<size_t>(j)].pos == Pos::NEG) j++;
    const TaggedToken* next = at(t, j);
    if (!next) return;
    Vars modal{{u"modal", t[static_cast<size_t>(i)].text()}};
    if (next->pos == Pos::TO && posAt(t, j + 1, Pos::VERB)) {
        edits.push_back(E(j, j + 2, t[static_cast<size_t>(j + 1)].lemma, u"modal_base", 0.9, false, modal));
    } else if (next->pos == Pos::VERB &&
               (next->form == VerbForm::THIRD || next->form == VerbForm::PAST || next->form == VerbForm::ING || next->form == VerbForm::PAST_OR_PARTICIPLE) &&
               next->lemma != next->lower() && !in(next->lower(), {u"read", u"put", u"cut", u"set", u"hit", u"let", u"cost", u"hurt", u"quit", u"shut"})) {
        edits.push_back(E(j, j + 1, next->lemma, u"modal_base", 0.85, false, modal));
    }
}

void GrammarChecker::doBase(const Tags& t, int i, Edits& edits) const {
    int j = i + 1;
    while (j < static_cast<int>(t.size()) && t[static_cast<size_t>(j)].pos == Pos::NEG) j++;
    if (posAt(t, j, Pos::PRON) && Lexicon::SUBJECT_PRONOUNS().count(t[static_cast<size_t>(j)].lower())) j++;
    const TaggedToken* v = at(t, j);
    if (!v) return;
    if (v->pos == Pos::VERB && v->lemma != u"be" && v->lower() != v->lemma &&
        (v->form == VerbForm::PAST || v->form == VerbForm::THIRD || v->form == VerbForm::PAST_OR_PARTICIPLE || v->form == VerbForm::PARTICIPLE))
        edits.push_back(E(j, j + 1, v->lemma, u"do_base", 0.9, false, {{u"aux", t[static_cast<size_t>(i)].text()}}));
}

void GrammarChecker::haveParticiple(const Tags& t, int i, Edits& edits) const {
    int j = i + 1;
    while (j < static_cast<int>(t.size()) &&
           (t[static_cast<size_t>(j)].pos == Pos::NEG || in(t[static_cast<size_t>(j)].lower(), {u"already", u"just", u"ever", u"never", u"recently", u"also"})))
        j++;
    const TaggedToken* v = at(t, j);
    if (!v) return;
    if (v->pos == Pos::VERB && v->form == VerbForm::PAST && morph_.hasDistinctParticiple(v->lemma))
        edits.push_back(E(j, j + 1, morph_.pastParticiple(v->lemma), u"have_participle", 0.85));
}

void GrammarChecker::presentPerfectFinished(const Tags& t, int i, const U& marker, Edits& edits) const {
    if (!in(t[static_cast<size_t>(i)].lower(), {u"have", u"has", u"'ve"})) return;
    int j = i + 1;
    while (j < static_cast<int>(t.size()) && in(t[static_cast<size_t>(j)].lower(), {u"already", u"just", u"also"})) j++;
    const TaggedToken* v = at(t, j);
    if (!v) return;
    if (v->pos != Pos::VERB || !(v->form == VerbForm::PARTICIPLE || v->form == VerbForm::PAST_OR_PARTICIPLE || v->form == VerbForm::PAST)) return;
    int start = startsWith(t[static_cast<size_t>(i)].text(), u"'") && i > 0 ? i - 1 : i;
    U prefix = start < i ? t[static_cast<size_t>(start)].text() + u" " : U();
    edits.push_back(E(start, j + 1, prefix + morph_.past(v->lemma), u"present_perfect_finished", 0.86, false, {{u"marker", marker}}));
}

std::optional<std::pair<int, int>> GrammarChecker::nounPhraseStart(const Tags& t, int from) const {
    int k = from;
    while (k < static_cast<int>(t.size()) &&
           (t[static_cast<size_t>(k)].pos == Pos::ADJ || in(t[static_cast<size_t>(k)].lower(), {u"very", u"really", u"good", u"new", u"big", u"small", u"nice"})))
        k++;
    const TaggedToken* noun = at(t, k);
    if (!noun || noun->pos != Pos::NOUN) return std::nullopt;
    if (posAt(t, k + 1, Pos::NOUN)) return std::nullopt;
    return std::make_pair(from, k);
}

void GrammarChecker::missingArticleAfterBe(const Tags& t, int i, Person person, Edits& edits) const {
    if (person == Person::PLURAL) return;
    int j = i + 1;
    if (!posAt(t, j, Pos::BE)) return;
    j++;
    while (j < static_cast<int>(t.size()) && t[static_cast<size_t>(j)].pos == Pos::NEG) j++;
    auto np = nounPhraseStart(t, j);
    if (!np) return;
    const U& noun = t[static_cast<size_t>(np->second)].lower();
    if (!lexicon_.jobs.count(noun) || morph_.singular(noun)) return;
    const U& first = t[static_cast<size_t>(np->first)].text();
    edits.push_back(E(np->first, np->first + 1, morph_.indefiniteArticle(first) + u" " + first, u"missing_article", 0.8));
}

void GrammarChecker::missingArticleAfterHave(const Tags& t, int i, Edits& edits) const {
    if (!in(t[static_cast<size_t>(i)].lower(), {u"have", u"has", u"had"})) return;
    if (i == 0 || t[static_cast<size_t>(i - 1)].pos != Pos::PRON) return;
    auto np = nounPhraseStart(t, i + 1);
    if (!np) return;
    if (!HAVE_NOUNS().count(t[static_cast<size_t>(np->second)].lower())) return;
    const U& first = t[static_cast<size_t>(np->first)].text();
    edits.push_back(E(np->first, np->first + 1, morph_.indefiniteArticle(first) + u" " + first, u"missing_article", 0.75));
}

void GrammarChecker::pluralAfterQuantifier(const Tags& t, int i, Edits& edits) const {
    const TaggedToken& tok = t[static_cast<size_t>(i)];
    bool quantifier = false;
    if (tok.pos == Pos::NUM) {
        std::optional<int64_t> n;
        if (auto v = toLongOrNull(tok.lower()); v && *v >= INT32_MIN && *v <= INT32_MAX) n = *v;
        else if (auto it = Lexicon::NUMBER_WORDS().find(tok.lower()); it != Lexicon::NUMBER_WORDS().end()) n = it->second;
        quantifier = n && *n > 1 && lowerAt(t, i + 1) != Opt(u"-");
    } else if (in(tok.lower(), {u"many", u"several", u"these", u"those", u"both", u"various", u"few"})) {
        quantifier = true;
    } else if (tok.lower() == u"of" && i > 0 && in(t[static_cast<size_t>(i - 1)].lower(), {u"lot", u"lots", u"plenty"})) {
        quantifier = true;
    }
    if (!quantifier) return;
    int j = i + 1;
    while (j < static_cast<int>(t.size()) && t[static_cast<size_t>(j)].pos == Pos::ADJ) j++;
    const TaggedToken* noun = at(t, j);
    if (!noun) return;
    const U& w = noun->lower();
    if (noun->pos != Pos::NOUN || !lexicon_.countableNouns.count(w) || lexicon_.uncountableNouns.count(w) || morph_.singular(w)) return;
    if (posAt(t, j + 1, Pos::NOUN)) return;
    if (tok.pos == Pos::NUM && lowerAt(t, j + 1) == Opt(u"old") && w == u"year" && posAt(t, i - 1, Pos::ART)) return;
    U plural = morph_.plural(w);
    if (plural == w) return;
    edits.push_back(E(j, j + 1, plural, u"plural_after_quantifier", tok.lower() == u"of" ? 0.8 : 0.85, false, {{u"quantifier", tok.text()}}));
}

void GrammarChecker::uncountablePlural(const Tags& t, int i, Edits& edits) const {
    const U& w = t[static_cast<size_t>(i)].lower();
    if (!endsWith(w, u"s")) return;
    const U* singular = nullptr;
    for (const auto& u : STRICT_UNCOUNTABLE()) {
        if (w == u + u"s" || w == u + u"es") {
            singular = &u;
            break;
        }
    }
    if (!singular) return;
    if (i > 0 && in(t[static_cast<size_t>(i - 1)].lower(), {u"a", u"an"}))
        edits.push_back(E(i - 1, i + 1, *singular, u"uncountable_nouns", 0.9, false, {{u"noun", *singular}}));
    else
        edits.push_back(E(i, i + 1, *singular, u"uncountable_nouns", 0.9, false, {{u"noun", *singular}}));
}

void GrammarChecker::doubleComparative(const Tags& t, int i, Edits& edits) const {
    const TaggedToken& tok = t[static_cast<size_t>(i)];
    if (tok.lower() != u"more" && tok.lower() != u"most") return;
    const TaggedToken* next = at(t, i + 1);
    if (!next) return;
    const U& w = next->lower();
    bool more = tok.lower() == u"more";
    U replacement;
    if (in(w, {u"better", u"worse", u"best", u"worst"})) replacement = next->text();
    else if (w == u"good") replacement = more ? u"better" : u"best";
    else if (w == u"bad") replacement = more ? u"worse" : u"worst";
    else if ((endsWith(w, u"er") || endsWith(w, u"est")) && comparativeBase(w)) replacement = next->text();
    else return;
    edits.push_back(E(i, i + 2, replacement, u"double_comparative", 0.9));
}

Opt GrammarChecker::comparativeBase(const U& w) const {
    U stem = endsWith(w, u"est") ? dropLast(w, 3) : dropLast(w, 2);
    Strings candidates{stem, stem + u"e", endsWith(stem, u"i") ? dropLast(stem, 1) + u"y" : U(),
                       stem.size() > 2 && stem.back() == stem[stem.size() - 2] ? dropLast(stem, 1) : U()};
    for (const auto& c : candidates) if (!c.empty() && lexicon_.adjectives.count(c) && c.size() >= 3) return c;
    return std::nullopt;
}

void GrammarChecker::doubleNegative(const Tags& t, Edits& edits) const {
    int negIdx = -1;
    for (int k = 0; k < static_cast<int>(t.size()); k++) {
        const TaggedToken& x = t[static_cast<size_t>(k)];
        if ((x.pos == Pos::NEG && x.lower() != u"never") || x.lower() == u"can't") {
            negIdx = k;
            break;
        }
    }
    if (negIdx < 0) return;
    for (int k = negIdx + 1; k < static_cast<int>(t.size()); k++) {
        const TaggedToken& x = t[static_cast<size_t>(k)];
        if (x.pos == Pos::PUNCT && x.lower() != u",") break;
        if (x.pos == Pos::CONJ) break;
        U fix;
        if (x.lower() == u"nothing") fix = u"anything";
        else if (x.lower() == u"nobody") fix = u"anybody";
        else if (x.lower() == u"nowhere") fix = u"anywhere";
        else if (x.lower() == u"noone") fix = u"anyone";
        else continue;
        edits.push_back(E(k, k + 1, fix, u"double_negative", 0.8));
        break;
    }
}

void GrammarChecker::questionWordOrder(const Tags& t, const U& low, Edits& edits) const {
    if (!endsWith(trim(low), u"?") || t.size() < 4) return;
    if (t[0].pos != Pos::WH || in(t[0].lower(), {u"who", u"whose"})) return;
    const TaggedToken& subj = t[1];
    if (subj.pos != Pos::PRON || !Lexicon::SUBJECT_PRONOUNS().count(subj.lower())) return;
    const TaggedToken& v = t[2];
    bool third = Lexicon::THIRD_SINGULAR_PRONOUNS().count(subj.lower()) != 0;
    if (v.pos == Pos::VERB && v.form == VerbForm::BASE)
        edits.push_back(E(1, 2, (third ? U(u"does ") : U(u"do ")) + subj.text(), u"question_word_order", 0.8));
    else if (v.pos == Pos::VERB && v.form == VerbForm::THIRD)
        edits.push_back(E(1, 3, u"does " + subj.text() + u" " + v.lemma, u"question_word_order", 0.8));
    else if (v.pos == Pos::VERB && (v.form == VerbForm::PAST || v.form == VerbForm::PAST_OR_PARTICIPLE))
        edits.push_back(E(1, 3, u"did " + subj.text() + u" " + v.lemma, u"question_word_order", 0.8));
    else if (v.pos == Pos::BE && !startsWith(v.text(), u"'") && !posAt(t, 3, Pos::PUNCT))
        edits.push_back(E(1, 3, v.text() + u" " + subj.text(), u"question_word_order", 0.8));
}

GrammarChecker::Edits GrammarChecker::articleAgreement(const Tags& t) const {
    Edits edits;
    for (int i = 0; i + 1 < static_cast<int>(t.size()); i++) {
        const TaggedToken& a = t[static_cast<size_t>(i)];
        if (a.lower() != u"a" && a.lower() != u"an") continue;
        const TaggedToken& next = t[static_cast<size_t>(i + 1)];
        if (!next.token.isWord) continue;
        U expected = morph_.indefiniteArticle(next.text());
        if (expected != a.lower()) edits.push_back(E(i, i + 1, expected, u"article_a_an", 0.9, false, {{u"word", next.text()}}));
    }
    return edits;
}

// ================================================================== SentencePiece

static const char16_t SP_SPACE = 0x2581;  // ▁

SentencePieceTokenizer::SentencePieceTokenizer(const Strings& lines) {
    for (const auto& line : lines) {
        if (line.empty()) continue;
        size_t tab = line.rfind('\t');
        if (tab == U::npos) throw std::runtime_error("Bad vocabulary line");
        pieces_.push_back(line.substr(0, tab));
        std::string score = toUtf8(line.substr(tab + 1));
        char* end = nullptr;
        double v = std::strtod(score.c_str(), &end);
        if (end == score.c_str()) throw std::runtime_error("Bad vocabulary score: " + score);
        scores_.push_back(v);
    }
    size_t longest = 1;
    for (size_t i = 0; i < pieces_.size(); i++) {
        if (special(static_cast<int>(i)) || startsWith(pieces_[i], u"<extra_id_")) continue;
        if (!ids_.count(pieces_[i])) ids_[pieces_[i]] = static_cast<int>(i);
        longest = std::max(longest, pieces_[i].size());
    }
    maxPieceLength_ = longest;
    double minScore = 0.0;
    bool any = false;
    for (size_t i = 0; i < scores_.size(); i++) {
        if (special(static_cast<int>(i))) continue;
        if (!any || scores_[i] < minScore) minScore = scores_[i];
        any = true;
    }
    unkScore_ = (any ? minScore : 0.0) - 10.0;
}

std::vector<int64_t> SentencePieceTokenizer::encode(const U& text) const {
    static const Rx ws(uR"(\s+)");
    std::vector<int64_t> out;
    U normalized = trim(nfkc(text));
    size_t last = 0;
    Strings words;
    for (const auto& m : ws.findAll(normalized)) {
        words.push_back(normalized.substr(last, m.start - last));
        last = m.end;
    }
    words.push_back(normalized.substr(last));
    for (const auto& w : words) if (!w.empty()) segment(U(1, SP_SPACE) + w, out);
    out.push_back(EOS);
    return out;
}

bool SentencePieceTokenizer::canEncode(const U& text) const {
    auto ids = encode(text);
    return std::find(ids.begin(), ids.end(), static_cast<int64_t>(UNK)) == ids.end();
}

U SentencePieceTokenizer::decode(const std::vector<int64_t>& ids) const {
    U sb;
    for (int64_t id : ids) {
        if (id < 0 || id > INT32_MAX) continue;
        int i = static_cast<int>(id);
        if (special(i) || i >= static_cast<int>(pieces_.size()) || startsWith(pieces_[static_cast<size_t>(i)], u"<extra_id_")) continue;
        sb += pieces_[static_cast<size_t>(i)];
    }
    return trim(replaceChar(sb, SP_SPACE, ' '));
}

void SentencePieceTokenizer::segment(const U& word, std::vector<int64_t>& out) const {
    const size_t n = word.size();
    const double NEG = -std::numeric_limits<double>::infinity();
    std::vector<double> best(n + 1, NEG);
    std::vector<size_t> backLen(n + 1, 0);
    std::vector<int> backId(n + 1, 0);
    best[0] = 0.0;
    for (size_t start = 0; start < n; start++) {
        if (best[start] == NEG) continue;
        bool coveredSingle = false;
        size_t maxEnd = std::min(n, start + maxPieceLength_);
        for (size_t end = start + 1; end <= maxEnd; end++) {
            auto it = ids_.find(word.substr(start, end - start));
            if (it == ids_.end()) continue;
            if (end == start + 1) coveredSingle = true;
            double score = best[start] + scores_[static_cast<size_t>(it->second)];
            if (score > best[end]) {
                best[end] = score;
                backLen[end] = end - start;
                backId[end] = it->second;
            }
        }
        if (!coveredSingle) {
            size_t len = isHighSurrogate(word[start]) && start + 1 < n ? 2 : 1;
            double score = best[start] + unkScore_;
            if (score > best[start + len]) {
                best[start + len] = score;
                backLen[start + len] = len;
                backId[start + len] = UNK;
            }
        }
    }
    std::vector<int> reversed;
    size_t pos = n;
    while (pos > 0) {
        reversed.push_back(backId[pos]);
        if (backLen[pos] == 0) throw std::runtime_error("SentencePiece segmentation failed");
        pos -= backLen[pos];
    }
    bool previousUnk = false;
    for (auto it = reversed.rbegin(); it != reversed.rend(); ++it) {
        if (*it == UNK && previousUnk) continue;
        out.push_back(*it);
        previousUnk = *it == UNK;
    }
}

// ================================================================== T5

OnnxT5GrammarModel::OnnxT5GrammarModel(const std::string& encoderPath, const std::string& decoderPath, const Strings& vocabLines, int threads)
    : encoder_(openOnnxSession(encoderPath, threads)), decoder_(openOnnxSession(decoderPath, threads)), tokenizer_(vocabLines) {}

Opt OnnxT5GrammarModel::correct(const U& sentence) {
    std::vector<int64_t> input = tokenizer_.encode(u"gec: " + sentence);
    if (input.size() > 128) return std::nullopt;
    int64_t n = static_cast<int64_t>(input.size());
    Tensor attention = Tensor::ofLongs(std::vector<int64_t>(input.size(), 1), {1, n});
    Tensor ids = Tensor::ofLongs(input, {1, n});
    Tensor hidden = encoder_->run({{"input_ids", &ids}, {"attention_mask", &attention}});
    int maxNew = std::min(160, static_cast<int>(input.size()) * 3 / 2 + 8);
    auto output = generate(hidden, attention, maxNew);
    if (!output) return std::nullopt;
    U text = tokenizer_.decode(*output);
    if (isBlank(text)) return std::nullopt;
    return text;
}

std::optional<std::vector<int64_t>> OnnxT5GrammarModel::generate(const Tensor& hidden, const Tensor& attention, int maxNew) {
    std::vector<int64_t> tokens{SentencePieceTokenizer::PAD};
    for (int step = 0; step < maxNew; step++) {
        Tensor ids = Tensor::ofLongs(tokens, {1, static_cast<int64_t>(tokens.size())});
        Tensor logits = decoder_->run({{"input_ids", &ids}, {"encoder_hidden_states", &hidden}, {"encoder_attention_mask", &attention}});
        size_t vocab = logits.floats.size() / tokens.size();
        size_t offset = (tokens.size() - 1) * vocab;
        int best = 0;
        float bestScore = -std::numeric_limits<float>::infinity();
        for (size_t v = 0; v < vocab; v++) {
            float s = logits.floats[offset + v];
            if (s > bestScore) {
                bestScore = s;
                best = static_cast<int>(v);
            }
        }
        if (best == SentencePieceTokenizer::EOS) return std::vector<int64_t>(tokens.begin() + 1, tokens.end());
        tokens.push_back(best);
    }
    return std::nullopt;
}

// ================================================================== model corrections

namespace {
const USet& END_PUNCT() { static const USet s = {u".", u"!", u"?"}; return s; }
const USet& NEGATIONS() { static const USet s = {u"not", u"no", u"never", u"nothing", u"nobody", u"none", u"neither", u"nor", u"cannot"}; return s; }
const USet& NEG_PLAIN() {
    static const USet s = {u"dont", u"doesnt", u"didnt", u"isnt", u"arent", u"wasnt", u"werent", u"cant", u"wont", u"havent", u"hasnt",
                           u"couldnt", u"wouldnt", u"shouldnt"};
    return s;
}
const USet& PRECISE_RULES() {
    static const USet s = {u"ai_article", u"ai_preposition", u"ai_agreement", u"ai_verb_tense", u"ai_verb_form", u"ai_plural", u"ai_spelling"};
    return s;
}
bool agreementPair(const U& x, const U& y) {
    static const std::pair<const char16_t*, const char16_t*> pairs[] = {
        {u"is", u"are"}, {u"was", u"were"}, {u"has", u"have"}, {u"do", u"does"}, {u"am", u"is"}, {u"am", u"are"},
        {u"don't", u"doesn't"}, {u"isn't", u"aren't"}, {u"wasn't", u"weren't"}, {u"haven't", u"hasn't"}, {u"dont", u"doesn't"},
    };
    if (x == y) return false;
    for (const auto& [p, q] : pairs) if ((x == p && y == q) || (x == q && y == p)) return true;
    return false;
}
bool hasDigit(const U& w) {
    for (char16_t c : w) if (isDigit(c)) return true;
    return false;
}
bool isNegation(const U& w) { return NEGATIONS().count(w) || endsWith(w, u"n't") || NEG_PLAIN().count(w); }
bool contains(const Strings& v, const U& w) { return std::find(v.begin(), v.end(), w) != v.end(); }
Strings sorted(Strings v) {
    std::sort(v.begin(), v.end());
    return v;
}
/** StringBuilder.append(s, from, to); throws like Kotlin when the range is reversed. */
void appendRange(U& sb, const U& s, size_t from, size_t to) {
    if (from > to || to > s.size()) throw std::out_of_range("start " + std::to_string(from) + ", end " + std::to_string(to));
    sb.append(s, from, to - from);
}
}  // namespace

ModelCorrectionBuilder::ModelCorrectionBuilder(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph, std::function<U(const U&)> polish)
    : lexicon_(lexicon), morph_(morph), polish_(std::move(polish)), rules_(content.grammarRuleById) {}

ModelCorrectionBuilder::Toks ModelCorrectionBuilder::tokens(const U& s) const {
    static const Rx TOKEN(uR"([\p{L}\p{N}]+(?:'[\p{L}]+)*|[^\s\p{L}\p{N}])");
    Toks out;
    for (const auto& m : TOKEN.findAll(s)) out.push_back({m.value, static_cast<int>(m.start), static_cast<int>(m.end), lower(m.value), isLetterOrDigit(m.value[0])});
    return out;
}

static Strings wordsOf(const std::vector<ModelCorrectionBuilder::Tok>& t, int from, int to) {
    Strings out;
    for (int k = from; k < to; k++) if (t[static_cast<size_t>(k)].isWord) out.push_back(t[static_cast<size_t>(k)].lower);
    return out;
}

std::optional<GrammarCorrection> ModelCorrectionBuilder::build(const U& original, const U& rewrite, const GrammarPolicy& policy,
                                                               const std::function<bool(const U&)>& encodable, const USet& protectedWords) const {
    Toks a = tokens(original);
    Toks b = tokens(replaceChar(rewrite, 0x2019, '\''));
    int aWords = static_cast<int>(std::count_if(a.begin(), a.end(), [](const Tok& t) { return t.isWord; }));
    int bWords = static_cast<int>(std::count_if(b.begin(), b.end(), [](const Tok& t) { return t.isWord; }));
    if (aWords < 2 || bWords == 0) return std::nullopt;
    if (bWords < aWords * 0.5 || bWords > aWords * 1.6 + 2) return std::nullopt;

    auto hunks = align(a, b);
    int changedA = 0;
    for (const auto& h : hunks) {
        Strings aw = wordsOf(a, h.aFrom, h.aTo);
        Strings bw = wordsOf(b, h.bFrom, h.bTo);
        if (sorted(aw) != sorted(bw)) changedA += static_cast<int>(aw.size());
    }
    if (aWords - changedA < static_cast<int>(aWords * 0.6)) return std::nullopt;
    std::vector<Change> changes;
    for (const auto& h : hunks) if (auto c = judge(h, a, b, encodable, protectedWords)) changes.push_back(*c);
    int majorSize = 0;
    for (const auto& c : changes) if (!c.minor) majorSize += c.size;
    if (majorSize > std::max(3, static_cast<int>(std::ceil(aWords * 0.4)))) return std::nullopt;

    std::vector<Change> shown;
    for (const auto& c : changes) if ((!c.minor || policy.includeMinor) && c.confidence >= policy.minConfidence) shown.push_back(c);
    bool anyMajor = std::any_of(shown.begin(), shown.end(), [](const Change& c) { return !c.minor; });
    if (!anyMajor && !(policy.includeMinor && !shown.empty())) return std::nullopt;
    std::vector<Change> applied = shown;
    if (anyMajor)
        for (const auto& c : changes)
            if (c.ruleId == u"capitalization" && std::find(shown.begin(), shown.end(), c) == shown.end()) applied.push_back(c);
    std::vector<Hunk> appliedHunks;
    for (const auto& c : applied) appliedHunks.push_back(c.hunk);
    U corrected = apply(original, rewrite, a, b, appliedHunks);
    if (corrected == original) return std::nullopt;
    std::vector<Hunk> allHunks;
    for (const auto& c : changes) allHunks.push_back(c.hunk);
    U natural = polish_(apply(original, rewrite, a, b, allHunks));
    std::vector<GrammarIssue> issues;
    for (const auto& c : shown) issues.push_back(issue(c, original, rewrite, a, b));
    return GrammarCorrection{original, corrected, natural, issues};
}

std::vector<ModelCorrectionBuilder::Hunk> ModelCorrectionBuilder::align(const Toks& a, const Toks& b) const {
    int n = static_cast<int>(a.size());
    int m = static_cast<int>(b.size());
    std::vector<std::vector<int>> lcs(static_cast<size_t>(n + 1), std::vector<int>(static_cast<size_t>(m + 1), 0));
    for (int i = n - 1; i >= 0; i--)
        for (int j = m - 1; j >= 0; j--)
            lcs[i][j] = a[i].lower == b[j].lower ? lcs[i + 1][j + 1] + 1 : std::max(lcs[i + 1][j], lcs[i][j + 1]);
    std::vector<Hunk> hunks;
    int i = 0, j = 0, hi = -1, hj = -1;
    auto close = [&]() {
        if (hi >= 0) {
            hunks.push_back({hi, i, hj, j});
            hi = -1;
            hj = -1;
        }
    };
    while (i < n || j < m) {
        if (i < n && j < m && a[i].lower == b[j].lower) {
            close();
            if (a[i].text != b[j].text) hunks.push_back({i, i + 1, j, j + 1});
            i++;
            j++;
        } else {
            if (hi < 0) {
                hi = i;
                hj = j;
            }
            if (j < m && (i == n || lcs[i][j + 1] >= lcs[i + 1][j])) j++;
            else i++;
        }
    }
    close();
    return mergeMoves(hunks, a, b);
}

std::vector<ModelCorrectionBuilder::Hunk> ModelCorrectionBuilder::mergeMoves(std::vector<Hunk> out, const Toks& a, const Toks& b) const {
    size_t k = 0;
    while (k + 1 < out.size()) {
        const Hunk x = out[k];
        const Hunk y = out[k + 1];
        Strings xa = wordsOf(a, x.aFrom, x.aTo), xb = wordsOf(b, x.bFrom, x.bTo);
        Strings ya = wordsOf(a, y.aFrom, y.aTo), yb = wordsOf(b, y.bFrom, y.bTo);
        bool moved = (xa.empty() && yb.empty() && xb == ya) || (xb.empty() && ya.empty() && xa == yb);
        if (moved && y.aFrom - x.aTo <= 3) {
            out[k] = {x.aFrom, y.aTo, x.bFrom, y.bTo};
            out.erase(out.begin() + static_cast<std::ptrdiff_t>(k + 1));
        } else {
            k++;
        }
    }
    return out;
}

std::optional<ModelCorrectionBuilder::Change> ModelCorrectionBuilder::judge(const Hunk& h, const Toks& a, const Toks& b,
                                                                            const std::function<bool(const U&)>& encodable,
                                                                            const USet& protectedWords) const {
    if (h.aTo - h.aFrom > 4 || h.bTo - h.bFrom > 4) return std::nullopt;
    Strings aw = wordsOf(a, h.aFrom, h.aTo);
    Strings bw = wordsOf(b, h.bFrom, h.bTo);
    for (int k = h.aFrom; k < h.aTo; k++) if (a[k].isWord && !encodable(a[k].text)) return std::nullopt;
    if (aw == bw) {
        bool caseOnly = h.aTo - h.aFrom == h.bTo - h.bFrom;
        if (caseOnly)
            for (int k = 0; k < h.aTo - h.aFrom; k++) if (a[h.aFrom + k].lower != b[h.bFrom + k].lower) caseOnly = false;
        return Change{h, caseOnly ? U(u"capitalization") : U(u"ai_punctuation"), true, 0.9, 0};
    }
    bool aProtected = std::any_of(aw.begin(), aw.end(), [&](const U& w) { return protectedWords.count(w) || hasDigit(w); });
    bool aDropped = std::any_of(aw.begin(), aw.end(), [&](const U& w) { return !contains(bw, w); });
    if (aProtected && aDropped) return std::nullopt;
    bool bDigits = std::any_of(bw.begin(), bw.end(), hasDigit);
    bool bAdded = std::any_of(bw.begin(), bw.end(), [&](const U& w) { return !contains(aw, w); });
    if (bDigits && bAdded) return std::nullopt;
    if (std::any_of(aw.begin(), aw.end(), isNegation) != std::any_of(bw.begin(), bw.end(), isNegation)) return std::nullopt;
    for (int k = h.aFrom; k < h.aTo; k++) {
        const Tok& t = a[k];
        if (t.isWord && isUpper(t.text[0]) && t.lower != u"i" && !sentenceStart(a, k) && !contains(bw, t.lower)) return std::nullopt;
    }
    U ruleId = classify(aw, bw);
    bool small = aw.size() <= 1 && bw.size() <= 1;
    double confidence = small && PRECISE_RULES().count(ruleId) ? 0.86 : 0.8;
    return Change{h, ruleId, false, confidence, static_cast<int>(std::max(aw.size(), bw.size()))};
}

bool ModelCorrectionBuilder::sentenceStart(const Toks& a, int k) const {
    int p = k - 1;
    while (p >= 0 && !a[p].isWord && !END_PUNCT().count(a[p].text)) p--;
    return p < 0 || END_PUNCT().count(a[p].text);
}

U ModelCorrectionBuilder::classify(const Strings& aw, const Strings& bw) const {
    auto all = [](const Strings& ws, const USet& set) {
        return !ws.empty() && std::all_of(ws.begin(), ws.end(), [&](const U& w) { return set.count(w) != 0; });
    };
    if (aw.empty()) {
        if (all(bw, Lexicon::ARTICLES())) return u"ai_article";
        if (all(bw, Lexicon::PREPOSITIONS())) return u"ai_preposition";
        return u"ai_missing_word";
    }
    if (bw.empty()) {
        if (all(aw, Lexicon::ARTICLES())) return u"ai_article";
        if (all(aw, Lexicon::PREPOSITIONS())) return u"ai_preposition";
        return u"ai_extra_word";
    }
    if (aw.size() > 1 && sorted(aw) == sorted(bw)) return u"ai_word_order";
    Strings both = aw;
    both.insert(both.end(), bw.begin(), bw.end());
    if (all(both, Lexicon::ARTICLES())) return u"ai_article";
    if (all(both, Lexicon::PREPOSITIONS())) return u"ai_preposition";
    if (aw.size() == 1 && bw.size() == 1) {
        const U& x = aw[0];
        const U& y = bw[0];
        if (agreementPair(x, y) || (morph_.isVerb(x) && morph_.thirdPerson(x) == y) || (morph_.isVerb(y) && morph_.thirdPerson(y) == x)) return u"ai_agreement";
        Opt lx = morph_.verbLemma(x);
        Opt ly = morph_.verbLemma(y);
        if (lx && lx == ly) return morph_.isPastForm(y) && !morph_.isPastForm(x) ? u"ai_verb_tense" : u"ai_verb_form";
        if (morph_.singular(x) == Opt(y) || morph_.singular(y) == Opt(x) || morph_.plural(x) == y || morph_.plural(y) == x) return u"ai_plural";
        if (std::min(x.size(), y.size()) >= 3 && editDistance(x, y) <= 2 && !known(x)) return u"ai_spelling";
        if (replaceAll(x, u"'", u"") == replaceAll(y, u"'", u"")) return u"ai_spelling";
    }
    auto verbs = [&](const Strings& ws) {
        USet out;
        for (const auto& w : ws) if (Opt l = morph_.verbLemma(w)) out.insert(*l);
        return out;
    };
    if (aw.size() <= 2 && bw.size() <= 2) {
        USet va = verbs(aw), vb = verbs(bw);
        for (const auto& v : va) if (vb.count(v)) return u"ai_verb_form";
    }
    return u"ai_word_choice";
}

bool ModelCorrectionBuilder::known(const U& w) const {
    return lexicon_.verbs.count(w) || lexicon_.nouns.count(w) || lexicon_.adjectives.count(w) || lexicon_.stopwords.count(w) ||
           morph_.verbLemma(w) || morph_.singular(w);
}

U ModelCorrectionBuilder::apply(const U& original, const U& rewrite, const Toks& a, const Toks& b, std::vector<Hunk> hunks) const {
    static const Rx spaces(uR"( {2,})");
    std::stable_sort(hunks.begin(), hunks.end(), [](const Hunk& x, const Hunk& y) { return x.aFrom < y.aFrom; });
    U sb;
    size_t cursor = 0;
    for (const auto& h : hunks) {
        U text = h.bTo > h.bFrom ? rewrite.substr(static_cast<size_t>(b[h.bFrom].start), static_cast<size_t>(b[h.bTo - 1].end - b[h.bFrom].start)) : U();
        bool startsWithWord = !text.empty() && isLetterOrDigit(text[0]);
        if (h.aTo > h.aFrom) {
            appendRange(sb, original, cursor, static_cast<size_t>(a[h.aFrom].start));
            if (text.empty()) {
                while (!sb.empty() && sb.back() == ' ') sb.pop_back();
                cursor = static_cast<size_t>(a[h.aTo - 1].end);
                if (sb.empty()) while (cursor < original.size() && original[cursor] == ' ') cursor++;
            } else {
                sb += text;
                cursor = static_cast<size_t>(a[h.aTo - 1].end);
            }
        } else if (!startsWithWord && h.aFrom > 0) {
            appendRange(sb, original, cursor, static_cast<size_t>(a[h.aFrom - 1].end));
            sb += text;
            cursor = static_cast<size_t>(a[h.aFrom - 1].end);
        } else if (h.aFrom < static_cast<int>(a.size())) {
            appendRange(sb, original, cursor, static_cast<size_t>(a[h.aFrom].start));
            sb += text;
            sb.push_back(' ');
            cursor = static_cast<size_t>(a[h.aFrom].start);
        } else {
            appendRange(sb, original, cursor, original.size());
            if (startsWithWord && !sb.empty() && sb.back() != ' ') sb.push_back(' ');
            sb += text;
            cursor = original.size();
        }
    }
    appendRange(sb, original, cursor, original.size());
    return trim(spaces.replace(sb, U(u" ")));
}

static U joinWords(const U& x, const U& y) {
    if (x.empty()) return y;
    if (y.empty()) return x;
    if (isLetterOrDigit(y[0])) return x + u" " + y;
    return x + y;
}

GrammarIssue ModelCorrectionBuilder::issue(const Change& c, const U& original, const U& rewrite, const Toks& a, const Toks& b) const {
    const Hunk& h = c.hunk;
    auto span = [](const U& s, int from, int to) { return s.substr(static_cast<size_t>(from), static_cast<size_t>(to - from)); };
    U wrong = h.aTo > h.aFrom ? span(original, a[h.aFrom].start, a[h.aTo - 1].end) : U();
    U right = h.bTo > h.bFrom ? span(rewrite, b[h.bFrom].start, b[h.bTo - 1].end) : U();
    if (wrong.empty() || right.empty()) {
        const Tok* left = h.aFrom - 1 >= 0 && h.aFrom - 1 < static_cast<int>(a.size()) && a[h.aFrom - 1].isWord ? &a[h.aFrom - 1] : nullptr;
        const Tok* rightTok = h.aTo >= 0 && h.aTo < static_cast<int>(a.size()) && a[h.aTo].isWord ? &a[h.aTo] : nullptr;
        std::optional<int> from = left ? std::optional<int>(left->start)
                                       : h.aTo > h.aFrom ? std::optional<int>(a[h.aFrom].start)
                                                         : rightTok ? std::optional<int>(rightTok->start) : std::nullopt;
        std::optional<int> to = rightTok ? std::optional<int>(rightTok->end)
                                         : h.aTo > h.aFrom ? std::optional<int>(a[h.aTo - 1].end)
                                                           : left ? std::optional<int>(left->end) : std::nullopt;
        if (from && to) {
            wrong = span(original, *from, *to);
            right = joinWords(joinWords(left ? left->text : U(), right), rightTok ? rightTok->text : U());
        }
    }
    auto it = rules_.find(c.ruleId);
    const GrammarRuleDef* rule = it == rules_.end() ? nullptr : it->second;
    U explanation = rule ? rule->explanation : U(u"This sounds more natural: \"{right}\".");
    explanation = replaceAll(replaceAll(explanation, u"{wrong}", wrong), u"{right}", right);
    GrammarIssue i;
    i.ruleId = c.ruleId;
    i.ruleName = rule ? rule->name : U(u"Grammar");
    i.errorType = rule ? rule->type : U(u"grammar");
    i.original = wrong;
    i.replacement = right;
    i.explanation = explanation;
    i.confidence = c.confidence;
    i.minor = c.minor;
    i.level = rule ? rule->lv : CefrLevel::A2;
    return i;
}

int ModelCorrectionBuilder::editDistance(const U& x, const U& y) {
    std::vector<int> d(y.size() + 1);
    for (size_t j = 0; j <= y.size(); j++) d[j] = static_cast<int>(j);
    for (size_t i = 1; i <= x.size(); i++) {
        int prev = d[0];
        d[0] = static_cast<int>(i);
        for (size_t j = 1; j <= y.size(); j++) {
            int tmp = d[j];
            d[j] = std::min({d[j] + 1, d[j - 1] + 1, prev + (x[i - 1] == y[j - 1] ? 0 : 1)});
            prev = tmp;
        }
    }
    return d[y.size()];
}

}  // namespace lola
