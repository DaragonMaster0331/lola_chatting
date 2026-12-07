package com.lolaspeak.engine.intent

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.QuestionDef
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.nlp.EntityExtractor
import com.lolaspeak.engine.nlp.EntityMention
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.nlp.SentimentAnalyzer
import com.lolaspeak.engine.nlp.TextNormalizer
import com.lolaspeak.engine.nlp.Tokenizer
import com.lolaspeak.engine.semantic.SemanticMatcher

/** What the tutor just asked – used for context-aware understanding. */
data class NluContext(
    val question: QuestionDef? = null,
    val questionText: String? = null,
    val questionTense: Tense? = null,
    val options: List<String> = emptyList(),
    val expectingName: Boolean = false,
    val currentTopic: String? = null,
    val yesNoExpected: Boolean = false,
)

/**
 * Hybrid NLU: normalization -> tokenization -> lemmas/keywords -> rule-based dialog acts ->
 * sentence-embedding similarity (acts, answer meanings, topics, options) -> entities ->
 * sentiment -> tense. Rules give precision; embeddings give paraphrase coverage; when
 * the semantic model is unavailable or unsure, deterministic rules decide.
 */
class NluPipeline(
    private val content: ContentBundle,
    private val lexicon: Lexicon,
    private val morph: Morphology,
    private val semantic: SemanticMatcher?,
) {
    private val normalizer = TextNormalizer(lexicon)
    private val sentimentAnalyzer = SentimentAnalyzer(lexicon, morph)
    private val entityExtractor = EntityExtractor(content.entities, morph)

    private val actRules: List<Pair<DialogAct, Regex>> = listOf(
        DialogAct.FAREWELL to Regex("^((ok(ay)?|no|well|alright|all right|sorry|thanks|thank you|um+|hmm+)[,.!]? )*(bye|goodbye|good bye|bye bye|see you( later| soon| tomorrow| next time)?|see ya|good night|talk to you (later|soon|tomorrow)|i (have|need|must|got) to go( now)?|i gotta go|let us (stop|finish|end|call it a day)( here| now| for today)?|let's (stop|finish|end|call it a day)|i want to (stop|finish|end)|i would like to (stop|finish|end)|stop|quit|end( the)? (conversation|chat|session)|i have to leave|i need to leave)\\b|" +
            "^((ok(ay)?|no|well|alright|all right)[,.!]? )*((that is|that's) (all|enough|it)( for (today|now))?|enough for today|(i am|i'm) (done|finished)( for (today|now))?)([,.!]? (thanks|thank you|bye)( so much| very much)?)?\\s*$"),
        DialogAct.CLARIFY to Regex("\\b(what do you mean|i do not understand|i did not understand|i can not understand|i do not get it|i did not get (it|that)|i did not catch (it|that)|can you repeat|could you repeat|please repeat|repeat (that|it|please|the question)|say (that|it) again|pardon|more slowly|speak slower|i am confused|what is the question|can you explain( the question)?|explain (it|that)( again)?|what was the question|easier question|too difficult|too hard)\\b|^(sorry|what|huh|eh)\\s*\\?*$"),
        DialogAct.ASK_MEANING to Regex("\\b(what does|what do) [\"']?[a-z][a-z' -]{0,30}[\"']? mean\\b|\\bwhat is the meaning of\\b|\\bthe meaning of\\b|^define\\b|\\bwhat is [\"'][a-z]+[\"']"),
        DialogAct.CHANGE_TOPIC to Regex("\\b(change (the )?(topic|subject)|another topic|different topic|new topic|next topic|something else|talk about something|switch (the )?topic|can we talk about|could we talk about|let us talk about|let's talk about|i want to talk about|i would like to talk about|i would rather talk about)\\b"),
        DialogAct.ASK_BACK to Regex("^(and )?(what|how) about you\\b|\\b(and you|you too|what about you|how about you|what about yours|and yours|what do you think|do you|have you|are you)\\s*\\?*$|^you\\s*\\?+$"),
        DialogAct.DONT_KNOW to Regex("^(um+ |uh+ |hmm+ |well,? )?(i do not know|i don't know|dunno|no idea|i have no idea|not sure|i am not sure|i'm not sure|hard to say|difficult question|i can not (say|think)|i do not remember|i forgot|i can not remember)\\b"),
        DialogAct.THANKS to Regex("^(ok(ay)?,? )?(thank you|thanks|thank u|thx|ty|many thanks)\\b"),
        DialogAct.GREETING to Regex("^(hi|hello|hey|hiya|good (morning|afternoon|evening)|howdy|yo)\\b"),
        DialogAct.ASK_WHY to Regex("^(why|why is that|why not|how come|why do you (say|think) (that|so))\\s*\\?*$"),
        DialogAct.DENY to Regex("^(no|nope|nah|not really|not at all|not much|not very|never|no way|i do not|i did not|i have not|i am not|i can not|i would not|i will not|i have never|neither)\\b"),
        DialogAct.AFFIRM to Regex("^(yes|yeah|yep|yup|ya|sure|of course|definitely|absolutely|certainly|i do|i did|i have|i am|i can|i would|i will|right|correct|exactly|ok|okay|sounds good|let us (continue|keep going)|let's (continue|keep going)|continue|keep going|go on|why not|true|totally|indeed|probably|maybe|sometimes|a little|kind of)\\b"),
    )

    private val pronounAux = Regex("^i (do|did|have|am|can|would|will)\\b")
    private val bareAux = Regex("i (do|did|have|am|can|would|will)( not| never)?( really| actually| too| so| sometimes| often| always| a lot| of course| yes| no)*")
    private val questionStart = Regex("^(do|does|did|are|is|was|were|have|has|can|could|would|will|should|what|where|when|why|who|how|which)\\b")
    private val opinionCue = Regex("\\b(i think|in my opinion|i believe|i feel (that|like)|i guess|personally|i would say|for me|it depends|i prefer|i suppose|i agree|i disagree|in my view|should)\\b")
    private val pastMarkers = Regex("\\b(yesterday|last (night|week|weekend|month|year|summer|winter|spring|fall|time|friday|saturday|sunday|monday|tuesday|wednesday|thursday)|ago|this morning|when i was)\\b")
    private val futureMarkers = Regex("\\b(will|going to|gonna|tomorrow|next (week|weekend|month|year|summer|time)|tonight|plan to|planning to|hope to|want to)\\b")
    /** Habits and likes: "I usually...", "every Sunday", "I like..." – answers about the present. */
    private val presentMarkers = Regex("\\b(usually|often|always|sometimes|normally|generally|every (day|week|weekend|morning|evening|night|month|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday)|on (weekends|mondays|tuesdays|wednesdays|thursdays|fridays|saturdays|sundays)|nowadays|these days|(i|we) (like|love|enjoy|prefer|hate|am|have|live|work|play))\\b")
    private val nameRegex =Regex("\\b(?:my name is|my name's|i am called|call me|i'm|i am|it is|it's|this is|name is|people call me|you can call me)\\s+([A-Za-z][A-Za-z'-]{1,20})", RegexOption.IGNORE_CASE)

    fun analyze(raw: String, ctx: NluContext = NluContext()): UserAnalysis {
        val normalized = normalizer.normalize(raw)
        val words = Tokenizer.words(normalized)
        val lemmas = words.map { morph.lemma(it) }
        val keywords = lemmas.filter { it.length > 1 && !lexicon.isStopword(it) && it.any(Char::isLetter) }.distinct()
        val stripped = normalized.trim().trimEnd('.', '!', ' ')

        // 1. Rule-based dialog act
        var act = DialogAct.STATEMENT
        var actConfidence = 0.5
        var actSource = "default"
        for ((candidate, regex) in actRules) {
            if (!regex.containsMatchIn(stripped)) continue
            if (!ruleApplies(candidate, words, stripped)) continue
            act = candidate; actConfidence = 0.95; actSource = "rule"
            break
        }
        val isQuestion = raw.trim().endsWith("?") || (questionStart.containsMatchIn(stripped) && words.getOrNull(1) in setOf("you", "your"))
        if (act == DialogAct.STATEMENT && isQuestion) {
            act = DialogAct.USER_QUESTION; actConfidence = 0.8; actSource = "rule"
        }

        // 2. Semantic similarity (sentence embeddings)
        val vector = semantic?.encode(raw)
        if (vector != null && semantic != null && act == DialogAct.STATEMENT && words.size <= 12) {
            val ranked = semantic.dialogActs(vector)
            val best = ranked.firstOrNull()
            val gap = if (ranked.size > 1) best!!.score - ranked[1].score else 1.0
            if (best != null && best.score >= semantic.thresholds.dialogAct && gap >= semantic.thresholds.margin) {
                DialogAct.fromId(best.label)?.let {
                    if (ruleApplies(it, words, stripped, semanticOnly = true)) {
                        act = it; actConfidence = best.score; actSource = "semantic"
                    }
                }
            }
        }

        // 3. Entities, meaning of the answer, topics
        val entities = entityExtractor.extract(words).toMutableList()
        var answerIntent: String? = null
        var answerScore = 0.0
        if (vector != null && semantic != null && act !in META_ACTS) {
            val best = semantic.answerIntents(vector, ctx.currentTopic).firstOrNull()
            if (best != null && best.score >= semantic.thresholds.answerIntent) {
                answerIntent = best.label
                answerScore = best.score
                val mapped = content.intents.firstOrNull { it.id == best.label }?.entity?.let { content.entityById[it] }
                // Only infer an entity for a real content answer with no entity of its own: a bare
                // "No, I didn't." must not turn into "tiredness".
                val contentAnswer = entities.isEmpty() && act !in setOf(DialogAct.AFFIRM, DialogAct.DENY) && keywords.size >= 2
                if (mapped != null && contentAnswer) {
                    entities += EntityMention(mapped, mapped.name ?: mapped.forms.first(), mapped.pl, false, -1, -1)
                }
            }
        }
        assignOwners(words, entities)
        val topicScores = scoreTopics(lemmas, entities, vector)
        val detectedTopic = topicScores.maxByOrNull { it.value }?.takeIf { it.value >= 2.0 }?.key

        // 4. Sentiment, yes/no, tense, options
        val sentiment = sentimentAnalyzer.analyze(words)
        val yesNo = when {
            act == DialogAct.AFFIRM -> YesNo.YES
            act == DialogAct.DENY -> YesNo.NO
            Regex("\\b(i do not|i don't|never|not really|i hate|i can not stand|i did not|i have not|i am not)\\b").containsMatchIn(stripped) -> YesNo.NO
            ctx.yesNoExpected && Regex("^(i|we) (love|like|enjoy|really|always|usually|often|did|have|am|do)\\b").containsMatchIn(stripped) -> YesNo.YES
            ctx.yesNoExpected && sentiment.score >= 1.0 && words.firstOrNull() in setOf("it", "that", "i", "we", "yes", "very", "really") -> YesNo.YES
            else -> null
        }
        val tense = when {
            pastMarkers.containsMatchIn(stripped) -> Tense.PAST
            futureMarkers.containsMatchIn(stripped) -> Tense.FUTURE
            words.any { morph.isPastForm(it) && it !in setOf("read", "put", "cut", "set", "hit", "let", "cost", "hurt") } -> Tense.PAST
            presentMarkers.containsMatchIn(stripped) -> Tense.PRESENT
            else -> null
        }
        val optionIndex = matchOption(lemmas, stripped, vector, ctx.options)

        return UserAnalysis(
            raw = raw,
            normalized = normalized,
            words = words,
            lemmas = lemmas,
            keywords = keywords,
            act = act,
            actConfidence = actConfidence,
            actSource = actSource,
            answerIntent = answerIntent,
            answerIntentScore = answerScore,
            entities = entities,
            sentiment = sentiment,
            yesNo = yesNo,
            tense = tense,
            topicScores = topicScores,
            detectedTopic = detectedTopic,
            optionIndex = optionIndex,
            askedMeaningOf = if (act == DialogAct.ASK_MEANING) extractMeaningWord(stripped) else null,
            requestedTopic = if (act == DialogAct.CHANGE_TOPIC) requestedTopic(stripped, topicScores) else null,
            nameCandidate = extractName(raw, ctx.expectingName),
            isQuestion = isQuestion,
            expressesOpinion = opinionCue.containsMatchIn(stripped),
        )
    }

    /** Entities named in any text (used on the tutor's own questions). */
    fun entitiesIn(text: String): List<EntityMention> = entityExtractor.extract(Tokenizer.words(normalizer.normalize(text)))

    private fun ruleApplies(act: DialogAct, words: List<String>, text: String, semanticOnly: Boolean = false): Boolean = when (act) {
        DialogAct.FAREWELL -> words.size <= 8
        DialogAct.GREETING -> words.size <= 4
        DialogAct.THANKS -> words.size <= 6
        DialogAct.DONT_KNOW -> words.size <= 10
        DialogAct.CLARIFY -> words.size <= 12
        DialogAct.ASK_BACK -> words.size <= 8
        DialogAct.ASK_WHY -> words.size <= 6
        // "I do." / "I am not, really" are yes/no answers; "I'm lost" or "I have two cats" are not.
        // Other "I + auxiliary" sentences stay statements (yesNo is still derived separately).
        DialogAct.AFFIRM, DialogAct.DENY -> if (semanticOnly) words.size <= 5
        else !pronounAux.containsMatchIn(text) || bareAux.matches(words.joinToString(" "))
        DialogAct.ASK_MEANING -> !semanticOnly || extractMeaningWord(text) != null
        DialogAct.CHANGE_TOPIC -> true
        else -> !semanticOnly
    }

    private fun scoreTopics(lemmas: List<String>, entities: List<EntityMention>, vector: FloatArray?): Map<String, Double> {
        val scores = LinkedHashMap<String, Double>() // insertion order: identical iteration on every platform
        val lemmaSet = lemmas.toSet()
        val joined = " " + lemmas.joinToString(" ") + " "
        for (t in content.topics) {
            var s = 0.0
            for (kw in t.keywords) {
                val k = kw.lowercase()
                if (' ' in k) { if (joined.contains(" " + k.split(' ').joinToString(" ") { morph.lemma(it) } + " ")) s += 1.0 }
                else if (morph.lemma(k) in lemmaSet) s += 1.0
            }
            for (e in entities) if (t.id in e.entity.topics) s += 1.0
            if (s > 0) scores[t.id] = s
        }
        if (vector != null && semantic != null) {
            for (ls in semantic.topicScores(vector).take(3)) {
                if (ls.score >= semantic.thresholds.topic) scores[ls.label] = (scores[ls.label] ?: 0.0) + 1.0 + (ls.score - semantic.thresholds.topic) * 4
            }
        }
        return scores
    }

    private fun matchOption(lemmas: List<String>, text: String, vector: FloatArray?, options: List<String>): Int? {
        if (options.isEmpty()) return null
        if (Regex("\\b(both|either|all of them)\\b").containsMatchIn(text)) return -1
        if (Regex("\\b(neither|none)\\b").containsMatchIn(text)) return -2
        val lemmaSet = lemmas.toSet()
        val lexical = options.mapIndexed { i, opt ->
            val optLemmas = Tokenizer.words(opt).map { morph.lemma(it) }.filter { !lexicon.isStopword(it) }
            i to optLemmas.count { it in lemmaSet }.toDouble() / optLemmas.size.coerceAtLeast(1)
        }.sortedByDescending { it.second }
        if (lexical.first().second > 0 && (lexical.size == 1 || lexical.first().second > lexical[1].second)) return lexical.first().first
        if (vector != null && semantic != null) return semantic.matchOption(vector, options)?.first
        return null
    }

    private fun extractMeaningWord(text: String): String? {
        val patterns = listOf(
            Regex("what (?:does|do) (?:the word |the phrase )?[\"']?([a-z][a-z' -]{0,30}?)[\"']? mean"),
            Regex("meaning of (?:the word |the phrase )?[\"']?([a-z][a-z' -]{0,30}?)[\"']?(?:\\?|$)"),
            Regex("^define [\"']?([a-z][a-z' -]{0,30}?)[\"']?$"),
            Regex("what is [\"']([a-z]+)[\"']"),
        )
        for (p in patterns) {
            val m = p.find(text) ?: continue
            return m.groupValues[1].trim().trim('\'', '"').ifBlank { null }
        }
        return null
    }

    /**
     * Marks mentions that are about someone else: "My mother is a teacher" (teacher -> "your
     * mother"), "He plays football" (football -> "he"). The nearest subject before the mention
     * decides; "I"/"we" mean the learner. Person entities themselves ("my boss") stay unowned.
     */
    private fun assignOwners(words: List<String>, entities: MutableList<EntityMention>) {
        val persons = entities.filter { m -> m.tokenStart >= 0 && content.categoryChain(m.category).any { it.id == "person" } }
        for ((index, m) in entities.withIndex()) {
            if (m.tokenStart <= 0 || m in persons) continue
            var owner: String? = null
            var i = m.tokenStart - 1
            while (i >= 0) {
                val w = words[i]
                if (w in CLAUSE_BREAKS) break
                if (w == "i" || w == "we") break
                if (w == "he" || w == "she") { owner = w; break }
                val person = persons.firstOrNull { it.tokenEnd - 1 == i && !it.plural }
                if (person != null) {
                    owner = when (val det = words.getOrNull(person.tokenStart - 1)) {
                        "my", "our" -> "your " + person.surface
                        "his", "her" -> "$det " + person.surface
                        else -> null
                    }
                    break
                }
                i--
            }
            if (owner != null) entities[index] = m.copy(owner = owner)
        }
    }

    private fun requestedTopic(text: String, scores: Map<String, Double>): String? {
        val after = Regex("about (.+)$").find(text)?.groupValues?.get(1) ?: return null
        val afterLemmas = Tokenizer.words(after).map { morph.lemma(it) }.toSet()
        content.topics.firstOrNull { t ->
            t.name.lowercase().split(" ", "&").map { morph.lemma(it.trim()) }.filter { it.length > 2 && it != "and" }.any { it in afterLemmas }
        }?.let { return it.id }
        return scores.maxByOrNull { it.value }?.key
    }

    private fun extractName(raw: String, expectingName: Boolean): String? {
        val cleaned = Tokenizer.cleanQuotes(raw).trim()
        val match = nameRegex.find(cleaned)
        val candidate = match?.groupValues?.get(1)
            ?: if (expectingName) {
                val ws = Tokenizer.words(cleaned)
                if (ws.size in 1..2) ws.last() else null
            } else null
        candidate ?: return null
        val low = candidate.lowercase()
        if (low in lexicon.stopwords || low in lexicon.adjectives || low in lexicon.verbs || low in lexicon.positive ||
            low in lexicon.negative || low in setOf("fine", "good", "ok", "okay", "great", "tired", "here", "from", "not", "a", "an", "the", "so", "very")
        ) return null
        if (!expectingName && match != null && (low in lexicon.nouns || morph.verbLemma(low) != null || !candidate[0].isUpperCase())) return null
        return candidate.replaceFirstChar { it.uppercaseChar() }
    }

    companion object {
        private val CLAUSE_BREAKS = setOf("and", "but", "so", "because", "when", "while", "although", "then", "or", "if")
        val META_ACTS = setOf(DialogAct.CLARIFY, DialogAct.ASK_MEANING, DialogAct.CHANGE_TOPIC, DialogAct.FAREWELL, DialogAct.THANKS, DialogAct.ASK_WHY)
    }
}
