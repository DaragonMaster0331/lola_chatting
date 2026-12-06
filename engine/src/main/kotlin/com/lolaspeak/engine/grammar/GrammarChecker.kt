package com.lolaspeak.engine.grammar

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.ErrorPatternDef
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.nlp.Pos
import com.lolaspeak.engine.nlp.PosTagger
import com.lolaspeak.engine.nlp.TaggedToken
import com.lolaspeak.engine.nlp.Tokenizer
import com.lolaspeak.engine.nlp.VerbForm

/**
 * Rule-based grammar checker for common learner errors.
 *
 * Pipeline per sentence: data-driven error patterns (regex, from content) ->
 * POS-tagged token rules (tense, agreement, verb patterns, articles, plurals, word order) ->
 * a/an agreement. Every rule has a confidence; anything below the policy threshold is
 * left untouched, so uncertain cases are handled conservatively. It is not perfect and
 * never claims to be: it only flags patterns it can recognise reliably.
 */
class GrammarChecker(
    content: ContentBundle,
    private val lexicon: Lexicon,
    private val morph: Morphology,
) {
    private val tagger = PosTagger(lexicon, morph)
    private val rules = content.grammarRuleById
    private val patterns: List<Pair<ErrorPatternDef, Regex>> =
        content.grammar.patterns.map { it to Regex(it.find, RegexOption.IGNORE_CASE) }
    private val properWords: Set<String> = PROPER_WORDS + content.entities
        .filter { it.proper }
        .flatMap { e -> e.forms.filter { ' ' !in it }.map { it.lowercase() } }

    private data class Edit(
        val from: Int,
        val to: Int,
        val replacement: String,
        val ruleId: String,
        val confidence: Double,
        val minor: Boolean = false,
        val vars: Map<String, String> = emptyMap(),
    )

    private enum class Person { FIRST, THIRD, PLURAL }

    fun check(text: String, policy: GrammarPolicy = GrammarPolicy()): GrammarCorrection? {
        val cleaned = Tokenizer.cleanQuotes(text).trim().replace(Regex("\\s+"), " ")
        if (Tokenizer.words(cleaned).size < 2) return null
        var issues = mutableListOf<GrammarIssue>()
        var corrected = Tokenizer.sentences(cleaned).map { correctSentence(it, policy, issues) }
        if (issues.isEmpty()) return null
        // A sentence with a real mistake is shown with its capitals fixed too ("i want make ai" ->
        // "I want to make AI"), but those small fixes are listed only when minor corrections are on.
        if (!policy.includeMinor && issues.any { !it.minor }) {
            val all = mutableListOf<GrammarIssue>()
            val full = Tokenizer.sentences(cleaned).map { s ->
                correctSentence(s, policy.copy(includeMinor = true), all).replaceFirstChar { it.uppercaseChar() }
            }
            if (all.count { !it.minor } == issues.count { !it.minor }) {
                corrected = full
                issues = all.filterTo(mutableListOf()) { !it.minor }
            }
        }
        val correctedText = corrected.joinToString(" ")
        if (correctedText == cleaned) return null
        return GrammarCorrection(cleaned, correctedText, corrected.joinToString(" ") { polish(it) }, issues)
    }

    /** Capitalized first letter and terminal punctuation. */
    fun polish(sentence: String): String {
        var s = sentence.trim()
        if (s.isEmpty()) return s
        s = s.replaceFirstChar { it.uppercaseChar() }
        s = s.replace(Regex("(^|\\s)i(\\s|'|$)")) { m -> m.groupValues[1] + "I" + m.groupValues[2] }
        if (s.last() !in ".!?") s += "."
        return s
    }

    private fun correctSentence(sentence: String, policy: GrammarPolicy, issues: MutableList<GrammarIssue>): String {
        var s = sentence
        // 1. Data-driven patterns (collocations, prepositions, common learner phrases).
        for ((def, regex) in patterns) {
            if (def.conf < policy.minConfidence || (def.minor && !policy.includeMinor)) continue
            val match = regex.find(s) ?: continue
            var replacement = def.replace
            for (i in match.groupValues.indices.reversed()) replacement = replacement.replace("$$i", match.groupValues[i])
            replacement = matchCase(match.value, resolveMacros(replacement).replace(Regex("\\s+"), " ").trim())
            if (replacement == match.value) continue
            issues += makeIssue(def.rule, match.value, replacement, def.conf, def.minor, def.note, emptyMap())
            s = s.replaceRange(match.range, replacement)
        }
        // 2. Token rules, then 3. a/an agreement on the result.
        s = applyEdits(s, policy, issues) { t, low -> tokenRules(t, low) }
        s = applyEdits(s, policy, issues) { t, _ -> articleAgreement(t) }
        return s
    }

    /** Small replacement macros used by content patterns. */
    private fun resolveMacros(s: String): String {
        var r = s
        r = Regex("(?i)\\b(\\w+) AGE_BE\\b").replace(r) { m ->
            val subj = m.groupValues[1]
            val be = when (subj.lowercase()) { "i" -> "am"; "he", "she", "it" -> "is"; else -> "are" }
            "$subj $be"
        }
        r = Regex("UNCOUNT:(\\w+)").replace(r) { m ->
            val w = m.groupValues[1].lowercase()
            STRICT_UNCOUNTABLE.firstOrNull { w == it + "s" } ?: w.removeSuffix("s")
        }
        r = Regex("PLURAL:(\\w+)").replace(r) { m -> mapOf("is" to "are", "was" to "were", "has" to "have")[m.groupValues[1].lowercase()] ?: m.groupValues[1] }
        r = Regex("SINGULAR:(\\w+)").replace(r) { m -> mapOf("are" to "is", "were" to "was", "have" to "has")[m.groupValues[1].lowercase()] ?: m.groupValues[1] }
        r = Regex("ED:(\\w+)").replace(r) { m -> mapOf("boring" to "bored", "interesting" to "interested", "exciting" to "excited", "tiring" to "tired")[m.groupValues[1].lowercase()] ?: m.groupValues[1] }
        return r
    }

    private fun applyEdits(
        s: String,
        policy: GrammarPolicy,
        issues: MutableList<GrammarIssue>,
        ruleSet: (List<TaggedToken>, String) -> List<Edit>,
    ): String {
        val tokens = tagger.splitClitics(Tokenizer.tokenize(s))
        if (tokens.isEmpty()) return s
        val tagged = tagger.tag(tokens)
        val candidates = ruleSet(tagged, s.lowercase())
            .filter { it.confidence >= policy.minConfidence && (!it.minor || policy.includeMinor) }
            .sortedByDescending { it.confidence }
        val chosen = mutableListOf<Edit>()
        for (e in candidates) if (chosen.none { e.from < it.to && it.from < e.to }) chosen += e
        var result = s
        for (e in chosen.sortedByDescending { it.from }) {
            val start = tokens[e.from].start
            val end = tokens[e.to - 1].end
            val original = s.substring(start, end)
            val replacement = matchCase(original, e.replacement)
            if (replacement == original) continue
            result = result.replaceRange(start, end, replacement)
            issues += makeIssue(e.ruleId, original, replacement, e.confidence, e.minor, null, e.vars)
        }
        return result
    }

    private fun matchCase(original: String, replacement: String): String =
        if (original.firstOrNull()?.isUpperCase() == true && replacement.firstOrNull()?.isLowerCase() == true)
            replacement.replaceFirstChar { it.uppercaseChar() } else replacement

    private fun makeIssue(
        ruleId: String, original: String, replacement: String, confidence: Double,
        minor: Boolean, note: String?, vars: Map<String, String>,
    ): GrammarIssue {
        val rule = rules[ruleId]
        var explanation = note ?: rule?.explanation ?: "This sounds more natural: \"$replacement\"."
        val all = vars + mapOf("wrong" to original, "right" to replacement)
        all.forEach { (k, v) -> explanation = explanation.replace("{$k}", v) }
        return GrammarIssue(
            ruleId = ruleId,
            ruleName = rule?.name ?: ruleId,
            errorType = rule?.type ?: "grammar",
            original = original,
            replacement = replacement,
            explanation = explanation,
            confidence = confidence,
            minor = minor,
            level = rule?.lv ?: CefrLevel.A2,
        )
    }

    // ===================================================================== token rules

    private fun tokenRules(t: List<TaggedToken>, low: String): List<Edit> {
        val edits = mutableListOf<Edit>()
        val pastMarker = PAST_MARKERS.find(low)?.value
        val pastContext = pastMarker != null && !FUTURE_MARKERS.containsMatchIn(low) && !HABIT_MARKERS.containsMatchIn(low)
        val finishedMarker = FINISHED_MARKERS.find(low)?.value

        for (i in t.indices) {
            val tok = t[i]
            if (tok.text == "i") edits += Edit(i, i + 1, "I", "capital_i", 0.99, minor = true)
            if (tok.lower in ACRONYMS && tok.text != acronym(tok.lower) && tok.text.none { it.isUpperCase() }) {
                edits += Edit(i, i + 1, acronym(tok.lower), "capitalization", 0.95, minor = true)
            }
            if (tok.pos != Pos.PUNCT && tok.lower in properWords && tok.text[0].isLowerCase() && tok.lower != "may") {
                edits += Edit(i, i + 1, tok.text.replaceFirstChar { it.uppercaseChar() }, "capitalization", 0.95, minor = true)
            }
            lexicon.misspellings[tok.lower]?.let { fix ->
                if (tok.pos != Pos.PUNCT) edits += Edit(i, i + 1, fix, "spelling", 0.9)
            }

            val person = subjectPerson(t, i)
            if (person != null) {
                val pronoun = tok.pos == Pos.PRON
                if (pastContext) pastTense(t, i, person, pastMarker!!, edits)
                else agreement(t, i, person, pronoun, edits)
                if (pronoun) {
                    beAgreement(t, i, person, edits)
                    missingBe(t, i, person, pastContext, edits)
                    beWithVerb(t, i, person, edits)
                    missingArticleAfterBe(t, i, person, edits)
                }
            }
            when (tok.pos) {
                Pos.VERB -> verbComplement(t, i, edits)
                Pos.MODAL -> modalBase(t, i, edits)
                Pos.DO -> doBase(t, i, edits)
                Pos.HAVE -> {
                    haveParticiple(t, i, edits)
                    if (finishedMarker != null) presentPerfectFinished(t, i, finishedMarker, edits)
                    missingArticleAfterHave(t, i, edits)
                }
                else -> {}
            }
            pluralAfterQuantifier(t, i, edits)
            uncountablePlural(t, i, edits)
            doubleComparative(t, i, edits)
        }
        doubleNegative(t, edits)
        questionWordOrder(t, low, edits)
        return edits
    }

    private fun subjectPerson(t: List<TaggedToken>, i: Int): Person? {
        val tok = t[i]
        // An object of a preceding verb ("let it go", "made them laugh") is not a subject.
        if (i > 0 && (t[i - 1].pos == Pos.VERB || t[i - 1].pos == Pos.PREP || t[i - 1].pos == Pos.TO)) return null
        // Inverted questions ("How did it go?", "Does it take long?", "What was it like?"): the verb after
        // the subject is correctly a base form; errors there are handled by doBase/modalBase.
        if (i > 0 && t[i - 1].pos in setOf(Pos.DO, Pos.MODAL, Pos.BE, Pos.HAVE)) return null
        if (tok.pos == Pos.PRON) return when (tok.lower) {
            "i" -> Person.FIRST
            "he", "she", "it" -> Person.THIRD
            "you", "we", "they" -> Person.PLURAL
            else -> null
        }
        if (tok.pos == Pos.NOUN && i > 0 && t[i - 1].pos == Pos.POSS && tok.lower in SINGULAR_PEOPLE &&
            (i < 2 || t[i - 2].pos !in setOf(Pos.VERB, Pos.PREP))
        ) return Person.THIRD
        return null
    }

    /** Index of the verb after a subject, skipping frequency adverbs. */
    private fun verbAfter(t: List<TaggedToken>, i: Int, allowNever: Boolean = true): Int? {
        var j = i + 1
        while (j < t.size && (t[j].lower in FREQUENCY_ADVERBS || (allowNever && t[j].lower == "never"))) j++
        return if (j < t.size) j else null
    }

    private fun beForm(person: Person, past: Boolean) = when {
        past -> if (person == Person.PLURAL) "were" else "was"
        person == Person.FIRST -> "am"
        person == Person.THIRD -> "is"
        else -> "are"
    }

    private fun pastTense(t: List<TaggedToken>, i: Int, person: Person, marker: String, edits: MutableList<Edit>) {
        val j = verbAfter(t, i) ?: return
        val v = t[j]
        val vars = mapOf("marker" to marker)
        when {
            v.pos == Pos.VERB && (v.form == VerbForm.BASE || v.form == VerbForm.THIRD) && v.lemma !in STATIVE_SKIP &&
                t.getOrNull(j + 1)?.lower !in setOf("to", "that", "what", "how", "if") -> {
                edits += Edit(j, j + 1, morph.past(v.lemma), "simple_past", 0.85, vars = vars)
                // Coordinated verbs without a repeated subject: "I go home and watch TV".
                var k = j + 1
                while (k < t.size - 1) {
                    if (t[k].pos == Pos.PUNCT && t[k].lower != ",") break
                    if (t[k].lower == "and" && t[k + 1].pos == Pos.VERB &&
                        (t[k + 1].form == VerbForm.BASE || t[k + 1].form == VerbForm.THIRD) && t[k + 1].lemma !in STATIVE_SKIP
                    ) edits += Edit(k + 1, k + 2, morph.past(t[k + 1].lemma), "simple_past", 0.8, vars = vars)
                    k++
                }
            }
            v.pos == Pos.BE && v.lower in setOf("am", "is", "are", "'m", "'re", "'s") && j == i + 1 -> {
                val past = beForm(person, true)
                if (v.text.startsWith("'")) edits += Edit(i, j + 1, t[i].text + " " + past, "simple_past", 0.85, vars = vars)
                else edits += Edit(j, j + 1, past, "simple_past", 0.85, vars = vars)
            }
            v.pos == Pos.DO && v.lower in setOf("do", "does") && t.getOrNull(j + 1)?.pos == Pos.NEG ->
                edits += Edit(j, j + 1, "did", "simple_past", 0.85, vars = vars)
        }
    }

    private fun agreement(t: List<TaggedToken>, i: Int, person: Person, pronoun: Boolean, edits: MutableList<Edit>) {
        val j = verbAfter(t, i) ?: return
        val v = t[j]
        val conf = if (pronoun) 0.85 else 0.75
        if (person == Person.THIRD) {
            when {
                v.pos == Pos.VERB && v.form == VerbForm.BASE && v.lower == v.lemma && v.lemma != "be" &&
                    t.getOrNull(j + 1)?.pos != Pos.VERB ->
                    edits += Edit(j, j + 1, morph.thirdPerson(v.lemma), "sv_agreement", conf, vars = mapOf("subject" to t[i].text))
                v.pos == Pos.HAVE && v.lower == "have" -> edits += Edit(j, j + 1, "has", "sv_agreement", conf + 0.05, vars = mapOf("subject" to t[i].text))
                v.pos == Pos.DO && v.lower == "do" -> edits += Edit(j, j + 1, "does", "sv_agreement", conf + 0.05, vars = mapOf("subject" to t[i].text))
            }
        } else if (pronoun) {
            when {
                v.pos == Pos.VERB && v.form == VerbForm.THIRD -> edits += Edit(j, j + 1, v.lemma, "sv_agreement", 0.8, vars = mapOf("subject" to t[i].text))
                v.pos == Pos.HAVE && v.lower == "has" -> edits += Edit(j, j + 1, "have", "sv_agreement", 0.9, vars = mapOf("subject" to t[i].text))
                v.pos == Pos.DO && v.lower == "does" -> edits += Edit(j, j + 1, "do", "sv_agreement", 0.9, vars = mapOf("subject" to t[i].text))
            }
        }
    }

    private fun beAgreement(t: List<TaggedToken>, i: Int, person: Person, edits: MutableList<Edit>) {
        val v = t.getOrNull(i + 1) ?: return
        if (v.pos != Pos.BE || v.text.startsWith("'")) return
        val subjunctive = (maxOf(0, i - 3) until i).any { t[it].lower in setOf("if", "wish", "though") }
        val expected = when (v.lower) {
            "am", "is", "are" -> beForm(person, false)
            "was", "were" -> if (subjunctive && v.lower == "were") return else beForm(person, true)
            else -> return
        }
        if (expected != v.lower) edits += Edit(i + 1, i + 2, expected, "be_agreement", 0.9, vars = mapOf("subject" to t[i].text))
    }

    private fun missingBe(t: List<TaggedToken>, i: Int, person: Person, past: Boolean, edits: MutableList<Edit>) {
        if (i > 0 && t[i - 1].lower in setOf("let", "make", "see", "watch", "hear", "help", "that")) return
        val j = i + 1
        val next = t.getOrNull(j) ?: return
        val be = beForm(person, past)
        val isAdj = { k: Int ->
            val tk = t.getOrNull(k)
            tk != null && tk.lower in lexicon.adjectives && !(tk.pos == Pos.VERB && tk.form == VerbForm.BASE) &&
                tk.lower !in setOf("like", "well", "alone", "free", "open", "close", "clean", "dry", "empty", "warm", "cool", "slow", "clear")
        }
        val conf = when {
            isAdj(j) && t.getOrNull(j + 1)?.pos != Pos.NOUN -> 0.8
            next.lower in setOf("very", "so", "too", "quite", "really") && isAdj(j + 1) -> 0.8
            next.pos == Pos.VERB && next.form == VerbForm.ING -> 0.75
            else -> return
        }
        edits += Edit(i, i + 1, t[i].text + " " + be, "missing_be", conf)
    }

    private fun beWithVerb(t: List<TaggedToken>, i: Int, person: Person, edits: MutableList<Edit>) {
        val j = i + 1
        val be = t.getOrNull(j) ?: return
        if (be.pos != Pos.BE || be.lower in setOf("be", "been", "being")) return
        var k = j + 1
        while (k < t.size && t[k].lower in setOf("really", "also", "very", "totally", "completely", "always", "usually")) k++
        val v = t.getOrNull(k) ?: return
        if (v.pos != Pos.VERB || v.form != VerbForm.BASE || v.lower != v.lemma || v.lemma == "be") return
        if (v.lower in lexicon.adjectives || v.lower in lexicon.nouns) return
        if (t.getOrNull(k + 1)?.pos == Pos.NOUN && t.getOrNull(k + 1)?.lower in lexicon.nouns && v.lower !in BE_VERB_ERRORS) return
        val past = be.lower in setOf("was", "were")
        val verb = when {
            past -> morph.past(v.lemma)
            person == Person.THIRD -> morph.thirdPerson(v.lemma)
            else -> v.lemma
        }
        val middle = (j + 1 until k).joinToString("") { t[it].text + " " }
        edits += Edit(i, k + 1, t[i].text + " " + middle + verb, "be_with_verb", if (v.lower in BE_VERB_ERRORS) 0.9 else 0.8)
    }

    private fun isVerbBaseCandidate(tok: TaggedToken?): Boolean {
        tok ?: return false
        if (tok.pos in setOf(Pos.PRON, Pos.POSS, Pos.ART, Pos.DET, Pos.PREP, Pos.PUNCT, Pos.NUM, Pos.TO)) return false
        val w = tok.lower
        if (morph.verbLemma(w) != w) return false
        if (w in lexicon.verbNouns || w in lexicon.uncountableNouns || w in lexicon.adjectives) return false
        return true
    }

    private fun verbComplement(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        val lemma = t[i].lemma
        val j = i + 1
        val next = t.getOrNull(j) ?: return
        when {
            lemma in GERUND_VERBS -> {
                if (next.pos == Pos.TO && isVerbBaseCandidate(t.getOrNull(j + 1))) {
                    edits += Edit(j, j + 2, morph.ing(t[j + 1].lower), "gerund_after_verb", 0.85, vars = mapOf("verb" to t[i].text))
                } else if (isVerbBaseCandidate(next)) {
                    edits += Edit(j, j + 1, morph.ing(next.lower), "gerund_after_verb", 0.85, vars = mapOf("verb" to t[i].text))
                }
            }
            lemma in LIKE_VERBS && isVerbBaseCandidate(next) -> {
                val wouldLike = i > 0 && t[i - 1].lower in setOf("would", "'d")
                if (wouldLike) edits += Edit(j, j + 1, "to " + next.lower, "infinitive_after_verb", 0.85, vars = mapOf("verb" to "would like"))
                else edits += Edit(j, j + 1, morph.ing(next.lower), "gerund_after_verb",
                    if (next.lower in lexicon.countableNouns) 0.75 else 0.8, vars = mapOf("verb" to t[i].text))
            }
            lemma in TO_VERBS && (isVerbBaseCandidate(next) || (next.lower in lexicon.verbNouns && t.getOrNull(j + 1)?.pos in setOf(Pos.ART, Pos.POSS, Pos.PRON))) -> {
                val conf = when {
                    next.lower in lexicon.verbNouns -> 0.7
                    next.lower in lexicon.countableNouns -> 0.75
                    else -> 0.85
                }
                edits += Edit(j, j + 1, "to " + next.lower, "infinitive_after_verb", conf, vars = mapOf("verb" to t[i].text))
            }
        }
    }

    private fun modalBase(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        var j = i + 1
        while (j < t.size && t[j].pos == Pos.NEG) j++
        val next = t.getOrNull(j) ?: return
        if (next.pos == Pos.TO && t.getOrNull(j + 1)?.pos == Pos.VERB) {
            val v = t[j + 1]
            edits += Edit(j, j + 2, v.lemma, "modal_base", 0.9, vars = mapOf("modal" to t[i].text))
        } else if (next.pos == Pos.VERB && next.form in setOf(VerbForm.THIRD, VerbForm.PAST, VerbForm.ING, VerbForm.PAST_OR_PARTICIPLE) &&
            next.lemma != next.lower && next.lower !in setOf("read", "put", "cut", "set", "hit", "let", "cost", "hurt", "quit", "shut")
        ) {
            edits += Edit(j, j + 1, next.lemma, "modal_base", 0.85, vars = mapOf("modal" to t[i].text))
        }
    }

    private fun doBase(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        var j = i + 1
        while (j < t.size && t[j].pos == Pos.NEG) j++
        if (t.getOrNull(j)?.pos == Pos.PRON && t.getOrNull(j)?.lower in Lexicon.SUBJECT_PRONOUNS) j++
        val v = t.getOrNull(j) ?: return
        if (v.pos == Pos.VERB && v.lemma != "be" && v.lower != v.lemma &&
            v.form in setOf(VerbForm.PAST, VerbForm.THIRD, VerbForm.PAST_OR_PARTICIPLE, VerbForm.PARTICIPLE)
        ) edits += Edit(j, j + 1, v.lemma, "do_base", 0.9, vars = mapOf("aux" to t[i].text))
    }

    private fun haveParticiple(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        var j = i + 1
        while (j < t.size && (t[j].pos == Pos.NEG || t[j].lower in setOf("already", "just", "ever", "never", "recently", "also"))) j++
        val v = t.getOrNull(j) ?: return
        if (v.pos == Pos.VERB && v.form == VerbForm.PAST && morph.hasDistinctParticiple(v.lemma)) {
            edits += Edit(j, j + 1, morph.pastParticiple(v.lemma), "have_participle", 0.85)
        }
    }

    private fun presentPerfectFinished(t: List<TaggedToken>, i: Int, marker: String, edits: MutableList<Edit>) {
        if (t[i].lower !in setOf("have", "has", "'ve")) return
        var j = i + 1
        while (j < t.size && t[j].lower in setOf("already", "just", "also")) j++
        val v = t.getOrNull(j) ?: return
        if (v.pos != Pos.VERB || v.form !in setOf(VerbForm.PARTICIPLE, VerbForm.PAST_OR_PARTICIPLE, VerbForm.PAST)) return
        val start = if (t[i].text.startsWith("'") && i > 0) i - 1 else i
        val prefix = if (start < i) t[start].text + " " else ""
        edits += Edit(start, j + 1, prefix + morph.past(v.lemma), "present_perfect_finished", 0.86, vars = mapOf("marker" to marker))
    }

    private fun nounPhraseStart(t: List<TaggedToken>, from: Int): Pair<Int, Int>? {
        var k = from
        while (k < t.size && (t[k].pos == Pos.ADJ || t[k].lower in setOf("very", "really", "good", "new", "big", "small", "nice"))) k++
        val noun = t.getOrNull(k) ?: return null
        if (noun.pos != Pos.NOUN) return null
        if (t.getOrNull(k + 1)?.pos == Pos.NOUN) return null
        return from to k
    }

    private fun missingArticleAfterBe(t: List<TaggedToken>, i: Int, person: Person, edits: MutableList<Edit>) {
        if (person == Person.PLURAL) return
        var j = i + 1
        if (t.getOrNull(j)?.pos != Pos.BE) return
        j++
        while (j < t.size && t[j].pos == Pos.NEG) j++
        val (start, nounIdx) = nounPhraseStart(t, j) ?: return
        val noun = t[nounIdx].lower
        if (noun !in lexicon.jobs || morph.singular(noun) != null) return
        edits += Edit(start, start + 1, morph.indefiniteArticle(t[start].text) + " " + t[start].text, "missing_article", 0.8)
    }

    private fun missingArticleAfterHave(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        if (t[i].lower !in setOf("have", "has", "had")) return
        if (i == 0 || t[i - 1].pos != Pos.PRON) return
        val (start, nounIdx) = nounPhraseStart(t, i + 1) ?: return
        val noun = t[nounIdx].lower
        if (noun !in HAVE_NOUNS) return
        edits += Edit(start, start + 1, morph.indefiniteArticle(t[start].text) + " " + t[start].text, "missing_article", 0.75)
    }

    private fun pluralAfterQuantifier(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        val tok = t[i]
        val quantifier = when {
            tok.pos == Pos.NUM -> {
                val n = tok.lower.toIntOrNull() ?: Lexicon.NUMBER_WORDS[tok.lower]
                n != null && n > 1 && t.getOrNull(i + 1)?.lower != "-"
            }
            tok.lower in setOf("many", "several", "these", "those", "both", "various", "few") -> true
            tok.lower == "of" && i > 0 && t[i - 1].lower in setOf("lot", "lots", "plenty") -> true
            else -> false
        }
        if (!quantifier) return
        var j = i + 1
        while (j < t.size && t[j].pos == Pos.ADJ) j++
        val noun = t.getOrNull(j) ?: return
        val w = noun.lower
        if (noun.pos != Pos.NOUN || w !in lexicon.countableNouns || w in lexicon.uncountableNouns || morph.singular(w) != null) return
        if (t.getOrNull(j + 1)?.pos == Pos.NOUN) return
        if (tok.pos == Pos.NUM && t.getOrNull(j + 1)?.lower == "old" && w == "year" && t.getOrNull(i - 1)?.pos == Pos.ART) return
        val plural = morph.plural(w)
        if (plural == w) return
        val conf = if (tok.lower == "of") 0.8 else 0.85
        edits += Edit(j, j + 1, plural, "plural_after_quantifier", conf, vars = mapOf("quantifier" to tok.text))
    }

    private fun uncountablePlural(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        val w = t[i].lower
        if (!w.endsWith("s")) return
        val singular = STRICT_UNCOUNTABLE.firstOrNull { w == it + "s" || w == it + "es" } ?: return
        if (i > 0 && t[i - 1].lower in setOf("a", "an")) {
            edits += Edit(i - 1, i + 1, singular, "uncountable_nouns", 0.9, vars = mapOf("noun" to singular))
        } else {
            edits += Edit(i, i + 1, singular, "uncountable_nouns", 0.9, vars = mapOf("noun" to singular))
        }
    }

    private fun doubleComparative(t: List<TaggedToken>, i: Int, edits: MutableList<Edit>) {
        val tok = t[i]
        if (tok.lower != "more" && tok.lower != "most") return
        val next = t.getOrNull(i + 1) ?: return
        val w = next.lower
        val irregular = mapOf("good" to if (tok.lower == "more") "better" else "best", "bad" to if (tok.lower == "more") "worse" else "worst")
        val replacement = when {
            w in setOf("better", "worse", "best", "worst") -> next.text
            w in irregular -> irregular.getValue(w)
            (w.endsWith("er") || w.endsWith("est")) && comparativeBase(w) != null -> next.text
            else -> return
        }
        edits += Edit(i, i + 2, replacement, "double_comparative", 0.9)
    }

    private fun comparativeBase(w: String): String? {
        val stem = if (w.endsWith("est")) w.dropLast(3) else w.dropLast(2)
        val candidates = listOf(stem, stem + "e", if (stem.endsWith("i")) stem.dropLast(1) + "y" else "",
            if (stem.length > 2 && stem.last() == stem[stem.length - 2]) stem.dropLast(1) else "")
        return candidates.firstOrNull { it.isNotEmpty() && it in lexicon.adjectives && it.length >= 3 }
    }

    private fun doubleNegative(t: List<TaggedToken>, edits: MutableList<Edit>) {
        val negIdx = t.indexOfFirst { it.pos == Pos.NEG && it.lower != "never" || it.lower == "can't" }
        if (negIdx < 0) return
        for (k in negIdx + 1 until t.size) {
            if (t[k].pos == Pos.PUNCT && t[k].lower != ",") break
            if (t[k].pos == Pos.CONJ) break
            val fix = mapOf("nothing" to "anything", "nobody" to "anybody", "nowhere" to "anywhere", "noone" to "anyone")[t[k].lower] ?: continue
            edits += Edit(k, k + 1, fix, "double_negative", 0.8)
            break
        }
    }

    private fun questionWordOrder(t: List<TaggedToken>, low: String, edits: MutableList<Edit>) {
        if (!low.trim().endsWith("?") || t.size < 4) return
        if (t[0].pos != Pos.WH || t[0].lower in setOf("who", "whose")) return
        val subj = t[1]
        if (subj.pos != Pos.PRON || subj.lower !in Lexicon.SUBJECT_PRONOUNS) return
        val v = t[2]
        val third = subj.lower in Lexicon.THIRD_SINGULAR_PRONOUNS
        when {
            v.pos == Pos.VERB && v.form == VerbForm.BASE ->
                edits += Edit(1, 2, (if (third) "does " else "do ") + subj.text, "question_word_order", 0.8)
            v.pos == Pos.VERB && v.form == VerbForm.THIRD ->
                edits += Edit(1, 3, "does ${subj.text} ${v.lemma}", "question_word_order", 0.8)
            v.pos == Pos.VERB && (v.form == VerbForm.PAST || v.form == VerbForm.PAST_OR_PARTICIPLE) ->
                edits += Edit(1, 3, "did ${subj.text} ${v.lemma}", "question_word_order", 0.8)
            v.pos == Pos.BE && !v.text.startsWith("'") && t.getOrNull(3)?.pos != Pos.PUNCT ->
                edits += Edit(1, 3, "${v.text} ${subj.text}", "question_word_order", 0.8)
        }
    }

    private fun articleAgreement(t: List<TaggedToken>): List<Edit> {
        val edits = mutableListOf<Edit>()
        for (i in 0 until t.size - 1) {
            val a = t[i]
            if (a.lower != "a" && a.lower != "an") continue
            val next = t[i + 1]
            if (!next.token.isWord) continue
            val expected = morph.indefiniteArticle(next.text)
            if (expected != a.lower) edits += Edit(i, i + 1, expected, "article_a_an", 0.9, vars = mapOf("word" to next.text))
        }
        return edits
    }

    companion object {
        val PAST_MARKERS = Regex("\\b(yesterday|last (night|week|weekend|month|year|summer|winter|spring|fall|time|friday|saturday|sunday|monday|tuesday|wednesday|thursday)|\\d+ (days?|weeks?|months?|years?|hours?|minutes?) ago|(a|two|three|few|couple of) (days?|weeks?|months?|years?) ago|ago|when i was (a child|a kid|young|little|a student|younger))\\b")
        val FINISHED_MARKERS = Regex("\\b(yesterday|last (night|week|weekend|month|year|summer|time)|ago|in (19|20)\\d\\d)\\b")
        val FUTURE_MARKERS = Regex("\\b(will|'ll|going to|gonna|tomorrow|next (week|weekend|month|year|time))\\b")
        val HABIT_MARKERS = Regex("\\b(every|usually|always|often|sometimes|nowadays|these days|now)\\b")
        val FREQUENCY_ADVERBS = setOf("always", "usually", "often", "sometimes", "rarely", "seldom", "also", "really", "just", "still", "only", "even", "already", "generally", "normally", "actually")
        val STATIVE_SKIP = setOf("think", "know", "remember", "believe", "mean", "guess", "hope", "forget", "want", "wish", "suppose", "understand", "need", "agree", "feel")
        val SINGULAR_PEOPLE = setOf(
            "mother", "father", "mom", "dad", "brother", "sister", "friend", "boss", "teacher", "son", "daughter",
            "wife", "husband", "boyfriend", "girlfriend", "grandmother", "grandfather", "grandma", "grandpa",
            "cousin", "aunt", "uncle", "neighbor", "roommate", "colleague", "partner", "baby", "dog", "cat",
        )
        val GERUND_VERBS = setOf("enjoy", "finish", "mind", "avoid", "practice", "keep", "suggest", "consider", "miss", "quit", "imagine", "recommend", "risk", "deny", "dislike", "admit")
        val LIKE_VERBS = setOf("like", "love", "hate", "prefer", "start", "begin")
        val TO_VERBS = setOf("want", "need", "plan", "decide", "hope", "learn", "forget", "agree", "promise", "expect", "refuse", "afford", "manage", "seem", "wish", "intend", "prepare", "arrange", "choose", "would")
        val BE_VERB_ERRORS = setOf("agree", "disagree", "live", "like", "love", "want", "need", "know", "think", "believe", "understand", "come", "go", "work", "study", "have", "remember")
        val HAVE_NOUNS = setOf(
            "car", "dog", "cat", "brother", "sister", "son", "daughter", "job", "house", "bike", "bicycle", "computer",
            "laptop", "phone", "question", "idea", "problem", "boyfriend", "girlfriend", "apartment", "pet", "headache",
            "cold", "meeting", "test", "exam", "garden", "plan", "dream", "camera", "husband", "wife",
        )
        val STRICT_UNCOUNTABLE = setOf(
            "information", "advice", "furniture", "homework", "equipment", "luggage", "baggage", "knowledge",
            "feedback", "software", "evidence", "traffic", "housework", "scenery", "vocabulary", "garbage",
            "jewelry", "machinery", "clothing", "permission", "progress",
        )
        /** Acronyms written in capitals ("ai" -> "AI"). Only words that are never ordinary words. */
        val ACRONYMS = setOf(
            "ai", "tv", "pc", "usa", "uk", "ceo", "atm", "gps", "dvd", "sms", "vr", "dj", "mba", "phd", "nba", "fifa",
            "bbc", "cnn", "nasa", "html", "wifi", "ok",
        )
        private val ACRONYM_FORMS = mapOf("wifi" to "Wi-Fi", "phd" to "PhD")

        fun acronym(word: String): String = ACRONYM_FORMS[word] ?: word.uppercase()

        val PROPER_WORDS = setOf(
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
            "january", "february", "april", "june", "july", "august", "september", "october", "november", "december",
            "english", "spanish", "french", "german", "italian", "chinese", "japanese", "korean", "russian", "arabic",
            "portuguese", "american", "british", "canadian", "mexican", "brazilian", "indian", "vietnamese", "thai",
            "christmas", "halloween", "thanksgiving", "easter", "internet",
        ) - setOf("internet")
    }
}
