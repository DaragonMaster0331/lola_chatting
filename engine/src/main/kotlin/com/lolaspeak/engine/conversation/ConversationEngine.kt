package com.lolaspeak.engine.conversation

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.Mood
import com.lolaspeak.engine.content.QuestionDef
import com.lolaspeak.engine.content.QuestionType
import com.lolaspeak.engine.content.TemplateCategory
import com.lolaspeak.engine.content.Tense
import com.lolaspeak.engine.dialogue.AskedQuestion
import com.lolaspeak.engine.dialogue.BotMessage
import com.lolaspeak.engine.dialogue.DialogueStage
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.QuestionKind
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.SessionState
import com.lolaspeak.engine.dialogue.SessionSummary
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.embeddings.SentenceEncoder
import com.lolaspeak.engine.generation.FollowUpPlanner
import com.lolaspeak.engine.generation.QuestionCandidate
import com.lolaspeak.engine.generation.QuestionPlanner
import com.lolaspeak.engine.generation.Rendered
import com.lolaspeak.engine.generation.SlotBuilder
import com.lolaspeak.engine.generation.TemplateEngine
import com.lolaspeak.engine.grammar.GrammarChecker
import com.lolaspeak.engine.grammar.GrammarCorrection
import com.lolaspeak.engine.grammar.GrammarPolicy
import com.lolaspeak.engine.grammar.GrammarModel
import com.lolaspeak.engine.grammar.ModelCorrectionBuilder
import com.lolaspeak.engine.nlp.Tokenizer
import com.lolaspeak.engine.intent.DialogAct
import com.lolaspeak.engine.intent.NluContext
import com.lolaspeak.engine.intent.NluPipeline
import com.lolaspeak.engine.intent.UserAnalysis
import com.lolaspeak.engine.intent.YesNo
import com.lolaspeak.engine.memory.MemoryItem
import com.lolaspeak.engine.memory.MemoryManager
import com.lolaspeak.engine.memory.MemoryType
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.CorrectionFrequency
import com.lolaspeak.engine.model.ResponseComplexity
import com.lolaspeak.engine.nlp.EntityMention
import com.lolaspeak.engine.nlp.Lexicon
import com.lolaspeak.engine.nlp.Morphology
import com.lolaspeak.engine.semantic.SemanticMatcher
import com.lolaspeak.engine.util.Hashing
import com.lolaspeak.engine.util.WeightedPicker
import com.lolaspeak.engine.vocabulary.VocabularyCoach
import kotlin.random.Random

/**
 * Offline conversational tutor. Hybrid architecture, no language model:
 * NLU (rules + sentence embeddings) -> dialogue state machine -> content planning
 * (question bank, entity-driven follow-ups, memory, vocabulary) -> template realisation
 * with grammatical slot filling and novelty-aware weighted selection.
 *
 * The engine is pure and deterministic: (state, learner text, context) -> result.
 */
class ConversationEngine(
    val content: ContentBundle,
    val encoder: SentenceEncoder? = null,
    /** Optional neural grammar corrector for learner messages (rules are always used). */
    val grammarModel: GrammarModel? = null,
) {
    val lexicon = Lexicon(content.lexicon)
    val morph = Morphology(lexicon)
    val semantic: SemanticMatcher? = encoder?.let { SemanticMatcher(content, it) }
    val nlu = NluPipeline(content, lexicon, morph, semantic)
    val grammar = GrammarChecker(content, lexicon, morph)
    private val modelCorrections = ModelCorrectionBuilder(content, lexicon, morph, grammar::polish)
    private val slots = SlotBuilder(lexicon, morph)
    val templates = TemplateEngine(content).also { te ->
        te.validator = { text -> grammar.check(text, GrammarPolicy(minConfidence = 0.8)) == null }
    }
    private val planner = QuestionPlanner(content)
    private val followUps = FollowUpPlanner(content, slots, templates, morph)
    val memory = MemoryManager(content)
    val vocabulary = VocabularyCoach(content, morph)

    // ================================================================ public API

    fun startSession(params: SessionParams, ctx: LearnerContext): TurnResult {
        val topics = params.topics.filter { it == "free" || it in content.topicById }.ifEmpty { listOf("free") }
        val seed = Hashing.combine(
            params.userSeed, params.epochDay, Hashing.fnv64(topics.sorted().joinToString(",")), params.sessionIndexToday.toLong(),
        )
        val ordered = if (topics.size > 1) topics.shuffled(Random(seed)) else topics
        val state = SessionState(
            sessionId = params.sessionId, seed = seed, epochDay = params.epochDay, level = ctx.settings.level,
            topics = ordered, currentTopic = ordered.first(), userName = ctx.userName,
        )
        val turn = Turn(state, ctx)
        turn.stage(DialogueStage.GREETING)
        val timeTag = when {
            params.hourOfDay in 5..11 -> "time:morning"
            params.hourOfDay in 12..17 -> "time:afternoon"
            else -> "time:evening"
        }
        val userName = ctx.userName
        val greet = if (userName != null && ctx.conversationCount > 0)
            turn.pick(TemplateCategory.GREETING_RETURN, mapOf("name" to userName), tags = setOf(timeTag))
        else turn.pick(TemplateCategory.GREETING, ctx.userName?.let { mapOf("name" to it) } ?: emptyMap(), tags = setOf(timeTag))
        turn.say(greet ?: Rendered(null, "Hi!"))
        if (ctx.userName == null) {
            turn.stage(DialogueStage.INTRODUCTION)
            turn.say(turn.pick(TemplateCategory.INTRODUCTION))
            val ask = turn.pick(TemplateCategory.ASK_NAME)?.text ?: "What's your name?"
            state.expectingName = true
            turn.ask(QuestionCandidate(ask, QuestionKind.NAME, state.currentTopic, 1.0, suggestions = listOf("My name is Alex.", "I'm Sam.", "Call me Kim.")))
        } else {
            askSmalltalk(turn)
        }
        return turn.finish(null, emptyList())
    }

    fun respond(previous: SessionState, text: String, ctx: LearnerContext): TurnResult = respondDetailed(previous, text, ctx).result

    /** A turn plus the NLU analysis of the learner message (for diagnostics and tests). */
    class DetailedTurn(val result: TurnResult, val analysis: UserAnalysis?)

    fun respondDetailed(previous: SessionState, text: String, ctx: LearnerContext): DetailedTurn {
        val state = previous.deepCopy()
        state.turn++
        val turn = Turn(state, ctx)
        if (state.ended) {
            turn.say(Rendered(null, "This conversation has ended. Start a new one whenever you're ready!"))
            turn.ended = true
            return DetailedTurn(turn.finish(null, emptyList()), null)
        }
        val q = state.question
        val bankQ = q?.id?.let { content.questionById[it] }
        val analysis = nlu.analyze(
            text,
            NluContext(
                question = bankQ, questionText = q?.text, questionTense = q?.tense, options = q?.options.orEmpty(),
                expectingName = state.expectingName, currentTopic = state.currentTopic,
                yesNoExpected = q?.type == QuestionType.YES_NO || q?.kind == QuestionKind.WRAP_UP,
            ),
        )
        turn.stage(DialogueStage.UNDERSTAND_ANSWER)
        state.messagesAnalyzed++
        val correction = correctionFor(text, analysis, state, ctx)
        val memories = memory.extract(analysis, state, bankQ, state.epochDay)
        memories.firstOrNull { it.type == MemoryType.NAME }?.let { state.userName = it.value }
        turn.vocabulary += vocabulary.fromLearner(text, state.level)
        for (m in analysis.entities) if (!state.discussedEntities.containsKey(m.id)) state.discussedEntities[m.id] = state.turn

        when {
            analysis.act == DialogAct.FAREWELL -> end(turn)
            q?.kind == QuestionKind.WRAP_UP -> handleWrapUp(turn, analysis)
            analysis.act == DialogAct.CLARIFY && q != null -> clarify(turn, q)
            analysis.act == DialogAct.ASK_MEANING -> explainMeaning(turn, analysis, q)
            analysis.act == DialogAct.CHANGE_TOPIC -> changeTopic(turn, analysis)
            state.expectingName -> handleName(turn, analysis)
            q?.kind == QuestionKind.TOPIC_CHOICE -> handleTopicChoice(turn, analysis)
            analysis.act == DialogAct.ASK_BACK -> answerBack(turn, analysis, bankQ)
            analysis.act == DialogAct.ASK_WHY -> explainWhy(turn, q)
            analysis.act == DialogAct.USER_QUESTION -> answerUserQuestion(turn, analysis, q)
            analysis.act == DialogAct.DONT_KNOW -> handleDontKnow(turn, analysis, q, bankQ)
            analysis.act == DialogAct.THANKS && analysis.wordCount <= 4 -> {
                turn.say(turn.pick(TemplateCategory.THANKS_REPLY))
                if (q != null) reAsk(turn, q) else nextStep(turn, analysis)
            }
            analysis.act == DialogAct.GREETING && q != null && q.kind != QuestionKind.SMALLTALK -> {
                turn.say(turn.pick(TemplateCategory.GREETING, tags = setOf("reply"), requireTag = "reply"))
                reAsk(turn, q)
            }
            else -> handleAnswer(turn, analysis)
        }
        return DetailedTurn(turn.finish(correction, memories), analysis)
    }

    // ================================================================ handlers

    private fun handleAnswer(turn: Turn, analysis: UserAnalysis) {
        val state = turn.state
        turn.stage(DialogueStage.RESPOND_TO_ANSWER)
        maybeFollowTopic(state, analysis)
        val focus = followUps.chooseFocus(analysis, state)
        react(turn, analysis, focus)
        comment(turn, analysis, focus)
        nextStep(turn, analysis, focus)
    }

    private fun react(turn: Turn, analysis: UserAnalysis, focus: EntityMention?) {
        val state = turn.state
        val q = state.question
        val values = focus?.let { slots.entity(it.entity, it.plural) }.orEmpty().toMutableMap()
        values += nameSlots(state)
        focus?.owner?.let { owner ->
            values["who"] = owner
            values["whom"] = when (owner) { "he" -> "him"; "she" -> "her"; else -> owner }
        }
        val tags = contextTags(analysis, focus, q)
        echoAdjective(analysis)?.let { (adj, _) -> values["adj"] = adj }
        val shortOpen = analysis.wordCount <= 2 && analysis.entities.isEmpty() && q?.type == QuestionType.OPEN
        val mood = when {
            analysis.yesNo == YesNo.NO && analysis.mood != Mood.NEGATIVE -> Mood.NEUTRAL
            else -> analysis.mood
        }
        val problem = focus != null && content.categoryChain(focus.category).any { it.id == "problem" }
        val category = when {
            analysis.mood == Mood.NEGATIVE && analysis.sentiment.score <= -0.7 -> TemplateCategory.EMPATHY
            problem && analysis.mood != Mood.POSITIVE && (focus!!.tokenStart >= 0 || analysis.mood == Mood.NEGATIVE) -> TemplateCategory.EMPATHY
            focus?.entity?.wow == true && focus.owner == null -> TemplateCategory.SURPRISE
            analysis.expressesOpinion && state.level >= CefrLevel.B1 &&
                (q?.kind == QuestionKind.OPINION || q?.kind == QuestionKind.COMPARISON) ->
                if (turn.rnd().nextDouble() < 0.22) TemplateCategory.DISAGREE else TemplateCategory.AGREE
            shortOpen -> TemplateCategory.ENCOURAGE
            else -> TemplateCategory.SHOW_INTEREST
        }
        turn.say(
            turn.pick(category, values, mood = mood, tags = tags)
                ?: turn.pick(TemplateCategory.SHOW_INTEREST, values, mood = mood, tags = tags)
                ?: turn.pick(TemplateCategory.SHOW_INTEREST, nameSlots(state), mood = Mood.NEUTRAL),
        )
    }

    /**
     * Context of the learner's answer, used to choose templates written for it: the entity's
     * category chain, yes/no answers, opinions, achievements, likes, tense and whether the
     * answer is about someone else.
     */
    private fun contextTags(analysis: UserAnalysis, focus: EntityMention?, q: AskedQuestion?): MutableSet<String> {
        // Ordered most specific first; TemplateEngine prefers templates for earlier tags.
        val tags = linkedSetOf<String>()
        if (focus != null) {
            tags += "ctx:ent:${focus.id}"
            content.categoryChain(focus.category).forEach { tags += "ctx:cat:${it.id}" }
        }
        echoAdjective(analysis)?.let { (_, positive) -> tags += if (positive) "ctx:adj_pos" else "ctx:adj_neg" }
        val negated = analysis.words.any { it in setOf("not", "never", "fail", "failed") }
        if (analysis.lemmas.any { it in ACHIEVEMENT_VERBS } && !negated && analysis.mood != Mood.NEGATIVE) tags += "ctx:achievement"
        if (focus?.owner != null) tags += "ctx:third"
        if (focus?.entity?.act != null) tags += "ctx:act"
        if (analysis.lemmas.any { it in LIKE_VERBS } && analysis.yesNo != YesNo.NO) tags += "ctx:likes"
        if (analysis.expressesOpinion) tags += "ctx:opinion"
        if (q?.type == QuestionType.YES_NO) when (analysis.yesNo) {
            YesNo.YES -> tags += "ctx:yes"
            YesNo.NO -> tags += "ctx:no"
            null -> {}
        }
        if (analysis.wordCount <= 3) tags += "ctx:short"
        tags += when (analysis.tense ?: q?.tense) {
            Tense.PAST -> "ctx:past"
            Tense.FUTURE -> "ctx:future"
            else -> "ctx:present"
        }
        return tags
    }

    /** An evaluative adjective about a thing or experience ("It was amazing") to echo back. */
    private fun echoAdjective(analysis: UserAnalysis): Pair<String, Boolean>? {
        val w = analysis.words
        if (w.firstOrNull() !in setOf("it", "that", "this", "the", "everything", "there")) return null
        for ((i, word) in w.withIndex()) {
            val negated = (1..2).any { d -> w.getOrNull(i - d) in setOf("not", "never", "no") }
            if (negated) continue
            if (word in lexicon.evaluativePositive) return word to true
            if (word in lexicon.evaluativeNegative) return word to false
        }
        return null
    }

    /** Follow-up questions about the person an answer was about ("My brother plays football"). */
    private fun thirdPersonCandidates(turn: Turn, focus: EntityMention, analysis: UserAnalysis): List<QuestionCandidate> {
        val owner = focus.owner ?: return emptyList()
        val state = turn.state
        val values = slots.entity(focus.entity, focus.plural).toMutableMap()
        values["who"] = owner
        values["whom"] = when (owner) { "he" -> "him"; "she" -> "her"; else -> owner }
        values["whose"] = when (owner) { "he" -> "his"; "she" -> "her"; else -> "$owner's" }
        val tags = contextTags(analysis, focus, state.question)
        val out = mutableListOf<QuestionCandidate>()
        repeat(2) {
            val text = turn.peek(TemplateCategory.THIRD_PERSON_FOLLOWUP, values, tags) ?: return@repeat
            if (TemplateEngine.normalize(text) in state.askedTexts || out.any { it.text == text }) return@repeat
            val type = FollowUpPlanner.typeOf(text)
            out += QuestionCandidate(text, QuestionKind.GENERIC_FOLLOWUP, state.currentTopic, 1.5, type = type,
                tense = analysis.tense ?: Tense.PRESENT, suggestions = FollowUpPlanner.suggestionsFor(text, type))
        }
        return out
    }

    private fun comment(turn: Turn, analysis: UserAnalysis, focus: EntityMention?) {
        val state = turn.state
        val settings = turn.ctx.settings
        var probability = when (settings.complexity) {
            ResponseComplexity.SIMPLE -> 0.12
            ResponseComplexity.BALANCED -> 0.45
            ResponseComplexity.RICH -> 0.8
        }
        if (state.level == CefrLevel.A1) probability *= 0.6
        val rnd = turn.rnd()
        // A learner with a real problem ("I have a headache", "I'm so tired") gets a friendly
        // suggestion; a neutral mention ("I worked a lot") does not.
        val problem = analysis.entities.firstOrNull { it.entity.tips.isNotEmpty() && !it.negated && it.owner == null }
        val illness = problem != null && content.categoryChain(problem.category).any { it.id == "illness" }
        if (problem != null && analysis.mood != Mood.POSITIVE && (analysis.sentiment.score < 0 || illness)) {
            val tip = problem.entity.tips.filter { "maybe you could $it" !in state.usedSentences.joinToString(" ") }.randomOrNull(rnd)
                ?: problem.entity.tips.random(rnd)
            turn.say(turn.pick(TemplateCategory.SUGGESTION, mapOf("tip" to tip) + slots.entity(problem.entity, problem.plural)))
            return
        }
        // Vocabulary introduction, at most every five turns.
        if (settings.complexity != ResponseComplexity.SIMPLE && state.turn - state.lastVocabTurn >= 5 && state.smalltalkDone && rnd.nextDouble() < 0.5) {
            if (introduceVocabulary(turn)) return
        }
        if (rnd.nextDouble() > probability) return
        val commentEntity = analysis.entities.filter { !it.negated }.let { list ->
            list.firstOrNull { it != focus && noteFor(it, state) != null } ?: list.firstOrNull { noteFor(it, state) != null }
        }
        if (commentEntity != null) {
            noteFor(commentEntity, state)?.let { turn.say(it); return }
        }
        if (focus?.entity?.act != null && focus.owner == null && analysis.mood != Mood.NEGATIVE && analysis.yesNo != YesNo.NO) {
            turn.say(turn.pick(TemplateCategory.SHARE_EXPERIENCE, slots.entity(focus.entity, focus.plural)))
        }
    }

    private fun noteFor(m: EntityMention, state: SessionState): Rendered? {
        val notes = m.entity.notes + content.categoryChain(m.category).flatMap { it.notes }
        val values = slots.entity(m.entity, m.plural)
        val usable = notes.filter { state.level in it.lv || it.lv.max < state.level }
            .mapNotNull { templates.render(it.t, values) }
            .filter { TemplateEngine.normalize(it) !in state.usedSentences }
        return usable.firstOrNull()?.let { Rendered(null, it) }
    }

    private fun introduceVocabulary(turn: Turn): Boolean {
        val state = turn.state
        val topic = if (state.currentTopic in content.topicById) state.currentTopic else "general"
        val v = vocabulary.pickIntroduction(topic, state.level, turn.ctx.vocabulary.keys, state.introducedVocab, turn.rnd()) ?: return false
        val r = turn.pick(
            TemplateCategory.VOCAB_INTRO,
            mapOf("word" to v.w, "definition" to v.d, "example" to v.ex, "pos" to v.pos),
        ) ?: return false
        turn.say(r)
        state.introducedVocab += v.w
        state.lastVocabTurn = state.turn
        turn.introducedWord = v.w
        turn.vocabulary += v.w
        return true
    }

    private fun depthLimit(state: SessionState, ctx: LearnerContext): Int {
        if (state.question?.kind == QuestionKind.SMALLTALK) return 1
        val base = ctx.settings.difficulty.followUpDepth
        return if (state.level == CefrLevel.A1) (base - 1).coerceAtLeast(1) else base
    }

    /** Decides what comes after responding: follow-up, expansion, review, or moving on. */
    private fun nextStep(turn: Turn, analysis: UserAnalysis, focusIn: EntityMention? = null) {
        val state = turn.state
        val ctx = turn.ctx
        val q = state.question
        val keys = QuestionPlanner.answerKeys(analysis, content)
        val keywordSet = (analysis.lemmas + analysis.entities.map { it.id }).toSet()

        if (state.turn >= ctx.settings.sessionLength && !state.offeredWrapUp && state.smalltalkDone) {
            offerWrapUp(turn)
            return
        }

        val lastBank = state.lastBankQuestionId?.let { content.questionById[it] }
        if (q != null && state.followDepth < depthLimit(state, ctx) && q.kind != QuestionKind.NAME) {
            val candidates = mutableListOf<QuestionCandidate>()
            val focus = focusIn ?: followUps.chooseFocus(analysis, state)
            val tense = analysis.tense ?: q.tense
            if (focus != null) {
                // "My mother is a teacher": ask about the mother, not "Do you like your job?".
                candidates += if (focus.owner != null) thirdPersonCandidates(turn, focus, analysis)
                else followUps.entityCandidates(focus, analysis, state, tense)
            }
            if (q.kind == QuestionKind.BANK || q.kind == QuestionKind.SMALLTALK) {
                val bank = q.id?.let { content.questionById[it] }
                planner.next(bank, keys, state.scenarioId, state, ctx, keywordSet, turn.rnd(), allowPool = false)?.let { (nq, specific) ->
                    candidates += planner.candidate(nq, topicOf(nq), kindFor(nq), planner.renderText(nq, state, turn.rnd()), if (specific) 1.6 else 0.6)
                }
            }
            if (candidates.isEmpty() && analysis.wordCount >= 3 && state.level >= CefrLevel.A2 && q.kind != QuestionKind.SMALLTALK && turn.rnd().nextDouble() < 0.6) {
                val cat = if (analysis.expressesOpinion || q.kind == QuestionKind.OPINION || q.kind == QuestionKind.COMPARISON) TemplateCategory.WHY_FOLLOWUP else TemplateCategory.GENERIC_FOLLOWUP
                turn.peek(cat, tags = contextTags(analysis, focus, q))?.takeIf { TemplateEngine.normalize(it) !in state.askedTexts }?.let { candidates += QuestionCandidate(it, QuestionKind.GENERIC_FOLLOWUP, state.currentTopic, 0.5, tense = tense) }
            }
            if (candidates.isEmpty() && analysis.wordCount <= 2 && q.type == QuestionType.OPEN && analysis.act == DialogAct.STATEMENT) {
                turn.peek(TemplateCategory.SHORT_ANSWER_NUDGE)?.let { candidates += QuestionCandidate(it, QuestionKind.GENERIC_FOLLOWUP, state.currentTopic, 0.5) }
            }
            val chosen = WeightedPicker.pick(candidates, turn.rnd()) { it.weight }
            if (chosen != null) {
                turn.stage(DialogueStage.ASK_FOLLOWUP)
                if (chosen.id != null) askBank(turn, content.questionById.getValue(chosen.id), chosen.text)
                else {
                    state.followDepth++
                    turn.ask(chosen)
                }
                return
            }
        }

        if (q?.kind == QuestionKind.SMALLTALK || q?.kind == QuestionKind.NAME || !state.smalltalkDone) {
            state.smalltalkDone = true
            turn.stage(DialogueStage.CONTINUE_OR_CHANGE_TOPIC)
            startTopic(turn, state.currentTopic, announce = true)
            return
        }

        if (!state.expandedInScenario && state.scenarioQuestions >= 2 && state.level >= CefrLevel.A2 && expand(turn)) return

        if (state.turn - state.lastReviewTurn >= 7 && review(turn)) state.lastReviewTurn = state.turn

        turn.stage(DialogueStage.CONTINUE_OR_CHANGE_TOPIC)
        nextScenarioQuestion(turn, lastBank, keys, keywordSet)
    }

    private fun topicOf(q: QuestionDef) = content.questionTopic[q.id] ?: "free"
    private fun kindFor(q: QuestionDef) = if (topicOf(q) == "smalltalk") QuestionKind.SMALLTALK else QuestionKind.BANK

    private fun askBank(turn: Turn, q: QuestionDef, text: String? = null) {
        val state = turn.state
        val rendered = text ?: planner.renderText(q, state, turn.rnd())
        val topic = topicOf(q)
        if (topic != "smalltalk") state.scenarioQuestions++
        state.lastBankQuestionId = q.id
        state.followDepth = 0
        turn.askedQuestionId = q.id
        turn.ask(planner.candidate(q, if (topic == "smalltalk") state.currentTopic else topic, kindFor(q), rendered))
    }

    private fun askSmalltalk(turn: Turn) {
        val state = turn.state
        val sc = planner.chooseScenario("smalltalk", state, turn.ctx, turn.rnd())
        val q = sc?.let { planner.entryQuestion(it, state, turn.ctx, turn.rnd()) }
        if (q == null) {
            state.smalltalkDone = true
            startTopic(turn, state.currentTopic, announce = true)
            return
        }
        turn.stage(DialogueStage.ASK_QUESTION)
        askBank(turn, q)
    }

    private fun maxPerScenario(level: CefrLevel) = if (level <= CefrLevel.A2) 4 else 5

    private fun startTopic(turn: Turn, topic: String, announce: Boolean) {
        val state = turn.state
        turn.stage(DialogueStage.TOPIC_DISCOVERY)
        state.currentTopic = topic
        state.scenarioId = null
        state.scenarioQuestions = 0
        state.followDepth = 0
        state.expandedInScenario = false
        if (topic == "free") {
            val prompt = turn.pick(TemplateCategory.TOPIC_DISCOVERY)?.text ?: "What would you like to talk about today?"
            val sample = content.topics.filter { it.id != "free" }.shuffled(turn.rnd()).take(3).map { "Let's talk about ${it.name.lowercase()}." }
            turn.ask(QuestionCandidate(prompt, QuestionKind.TOPIC_CHOICE, topic, 1.0, suggestions = sample))
            return
        }
        val def = content.topicById[topic]
        if (announce && def != null) turn.say(turn.pick(TemplateCategory.TOPIC_INTRO, mapOf("topic" to def.name.lowercase()) + nameSlots(state)))
        if (askMemoryQuestion(turn)) return
        nextScenarioQuestion(turn, null, emptyList(), emptySet())
    }

    private fun askMemoryQuestion(turn: Turn): Boolean {
        val state = turn.state
        if (state.memoryRefsUsed.isNotEmpty()) return false
        val m = memory.select(turn.ctx.memories, state, state.epochDay, turn.rnd()) ?: return false
        val e = content.entityById[m.entityId] ?: return false
        val mention = EntityMention(e, e.name ?: e.forms.first(), e.pl, false, -1, -1)
        val tense = if (m.type == MemoryType.PLAN) Tense.FUTURE else Tense.PRESENT
        val questions = followUps.entityCandidates(mention, null, state, Tense.PRESENT, tag = "recent") +
            followUps.entityCandidates(mention, null, state, tense)
        val question = WeightedPicker.pick(questions, turn.rnd()) { it.weight } ?: return false
        val values = slots.entity(e, e.pl, prefix = "mem_").toMutableMap()
        values["mem"] = values.getValue("mem_x")
        values["mem_ing"] = values["mem_do_ing"] ?: values.getValue("mem_x")
        val tag = when (m.type) {
            MemoryType.EXPERIENCE -> "experience"
            MemoryType.PLAN -> "plan"
            else -> "interest"
        }
        val intro = turn.pick(TemplateCategory.MEMORY_REFERENCE, values + nameSlots(state), requireTag = tag) ?: return false
        turn.say(intro)
        state.memoryRefsUsed += m.key
        turn.usedMemories += m.key
        turn.stage(DialogueStage.ASK_QUESTION)
        turn.ask(question.copy(kind = QuestionKind.MEMORY))
        return true
    }

    private fun nextScenarioQuestion(turn: Turn, lastBank: QuestionDef?, keys: List<String>, keywords: Set<String>) {
        val state = turn.state
        val ctx = turn.ctx
        val topic = state.currentTopic
        if (topic == "free" || topic !in content.topicById) {
            startTopic(turn, "free", announce = false)
            return
        }
        var scenario = state.scenarioId?.let { content.scenarioById[it] }
        var next: QuestionDef? = null
        if (scenario != null && state.scenarioQuestions < maxPerScenario(state.level)) {
            val fromLast = if (lastBank != null && content.questionTopic[lastBank.id] == topic) lastBank else null
            next = planner.next(fromLast, keys, scenario.id, state, ctx, keywords, turn.rnd())?.first
        }
        if (next == null) {
            if (scenario != null) {
                state.completedScenarios += scenario.id
                turn.completedScenario = scenario.id
                if ("free" in state.topics && state.topics.size == 1) {
                    turn.say(turn.pick(TemplateCategory.CONTINUE))
                    startTopic(turn, "free", announce = false)
                    return
                }
                if (state.topics.size > 1) {
                    state.topicIndex = (state.topicIndex + 1) % state.topics.size
                    val nextTopic = state.topics[state.topicIndex]
                    if (nextTopic != topic) {
                        announceTopicChange(turn, nextTopic)
                        startTopic(turn, nextTopic, announce = false)
                        return
                    }
                }
                turn.say(turn.pick(TemplateCategory.CONTINUE))
            }
            scenario = planner.chooseScenario(topic, state, ctx, turn.rnd())
            if (scenario == null) {
                // Every scenario of this topic was used in this session: start over.
                state.completedScenarios.removeAll { content.scenarioTopic[it] == topic }
                scenario = planner.chooseScenario(topic, state, ctx, turn.rnd())
            }
            if (scenario == null) {
                if (!expand(turn)) end(turn)
                return
            }
            state.scenarioId = scenario.id
            state.scenarioQuestions = 0
            state.expandedInScenario = false
            next = planner.entryQuestion(scenario, state, ctx, turn.rnd())
        }
        if (next == null) {
            if (!expand(turn)) end(turn)
            return
        }
        turn.stage(DialogueStage.ASK_QUESTION)
        askBank(turn, next)
    }

    /** EXPAND_CONVERSATION: share an opinion, then ask an opinion or comparison question. */
    private fun expand(turn: Turn): Boolean {
        val state = turn.state
        val def = content.topicById[state.currentTopic] ?: return false
        val rnd = turn.rnd()
        val level = state.level
        val subjects = def.subjects.filter { level in it.lv }
        val pairs = def.pairs.filter { level in it.lv }
        if (subjects.isEmpty() && pairs.isEmpty()) return false
        val useComparison = pairs.isNotEmpty() && (subjects.isEmpty() || rnd.nextBoolean())
        val question: QuestionCandidate = if (useComparison) {
            val p = pairs.filter { TemplateEngine.normalize(it.a + it.b) !in state.usedOpinions }.ifEmpty { pairs }.random(rnd)
            state.usedOpinions += TemplateEngine.normalize(p.a + p.b)
            val text = turn.peek(TemplateCategory.COMPARISON_QUESTION, mapOf("a" to p.a, "b" to p.b)) ?: return false
            QuestionCandidate(text, QuestionKind.COMPARISON, state.currentTopic, 1.0, type = QuestionType.CHOICE,
                options = listOf(p.a, p.b), suggestions = listOf("I prefer ${p.a}.", "I prefer ${p.b}.", "It depends."))
        } else {
            val s = subjects.filter { TemplateEngine.normalize(it.t) !in state.usedOpinions }.ifEmpty { subjects }.random(rnd)
            state.usedOpinions += TemplateEngine.normalize(s.t)
            val text = turn.peek(TemplateCategory.OPINION_QUESTION, mapOf("subject" to s.t)) ?: return false
            QuestionCandidate(text, QuestionKind.OPINION, state.currentTopic, 1.0,
                suggestions = listOf("I think it's great.", "In my opinion, it depends.", "I'm not sure."))
        }
        turn.stage(DialogueStage.EXPAND_CONVERSATION)
        val opinions = def.opinions.filter { level in it.lv && TemplateEngine.normalize(it.t) !in state.usedSentences }
        if (opinions.isNotEmpty() && rnd.nextDouble() < 0.7) {
            val o = opinions.random(rnd)
            val r = turn.pick(TemplateCategory.GIVE_OPINION, mapOf("opinion" to o.t))
            if (r != null) {
                turn.say(r)
                state.lastOpinionWhy = o.why
            }
        }
        state.expandedInScenario = true
        state.followDepth = (depthLimit(state, turn.ctx) - 1).coerceAtLeast(0)
        turn.ask(question)
        return true
    }

    /** REVIEW_ENGLISH: a short tip about a mistake made in this session. */
    private fun review(turn: Turn): Boolean {
        val state = turn.state
        val counts = state.sessionErrors.filter { it !in state.reviewedRules }.groupingBy { it }.eachCount()
        val ruleId = counts.maxByOrNull { it.value }?.key ?: return false
        val rule = content.grammarRuleById[ruleId] ?: return false
        val tip = rule.examples.firstOrNull() ?: return false
        val r = turn.pick(TemplateCategory.REVIEW_TIP, mapOf("tip" to tip, "rule" to rule.name)) ?: return false
        turn.stage(DialogueStage.REVIEW_ENGLISH)
        turn.say(r)
        state.reviewedRules += ruleId
        return true
    }

    private fun offerWrapUp(turn: Turn) {
        val state = turn.state
        state.offeredWrapUp = true
        turn.stage(DialogueStage.CONTINUE_OR_CHANGE_TOPIC)
        val text = turn.peek(TemplateCategory.WRAP_UP_OFFER, nameSlots(state)) ?: "Do you want to keep going?"
        turn.ask(QuestionCandidate(text, QuestionKind.WRAP_UP, state.currentTopic, 1.0, type = QuestionType.YES_NO,
            suggestions = listOf("Yes, let's keep going!", "No, let's stop here.")))
    }

    private fun handleWrapUp(turn: Turn, analysis: UserAnalysis) {
        if (analysis.yesNo == YesNo.NO || analysis.act == DialogAct.DENY) {
            end(turn)
            return
        }
        turn.say(turn.pick(TemplateCategory.CONTINUE, requireTag = "keep_going") ?: turn.pick(TemplateCategory.CONTINUE))
        val state = turn.state
        turn.stage(DialogueStage.CONTINUE_OR_CHANGE_TOPIC)
        nextScenarioQuestion(turn, state.lastBankQuestionId?.let { content.questionById[it] }, listOf("any"), emptySet())
    }

    private fun end(turn: Turn) {
        val state = turn.state
        turn.stage(DialogueStage.END_CONVERSATION)
        turn.say(turn.pick(TemplateCategory.END, nameSlots(state)) ?: Rendered(null, "Goodbye! Great job today."))
        state.ended = true
        turn.ended = true
    }

    private fun clarify(turn: Turn, q: AskedQuestion) {
        val state = turn.state
        turn.stage(DialogueStage.ASK_QUESTION)
        turn.say(turn.pick(TemplateCategory.CLARIFY_REPHRASE))
        val bank = q.id?.let { content.questionById[it] }
        val simpler = q.easy ?: bank?.t?.firstOrNull { it != q.text } ?: q.text
        turn.reAsk(q.copy(text = simpler))
    }

    private fun reAsk(turn: Turn, q: AskedQuestion) {
        turn.say(turn.pick(TemplateCategory.RETURN_TO_QUESTION))
        turn.reAsk(q)
    }

    private fun explainMeaning(turn: Turn, analysis: UserAnalysis, q: AskedQuestion?) {
        val word = analysis.askedMeaningOf
        val v = word?.let { content.vocabularyByWord[it] ?: content.vocabularyByWord[morph.lemma(it)] }
        if (v != null) {
            turn.say(turn.pick(TemplateCategory.MEANING, mapOf("word" to v.w, "definition" to v.d, "example" to v.ex, "pos" to v.pos), requireTag = "known"))
            turn.introducedWord = v.w
            turn.vocabulary += v.w
        } else {
            turn.say(turn.pick(TemplateCategory.MEANING, mapOf("word" to (word ?: "that")), requireTag = "unknown"))
        }
        if (q != null) reAsk(turn, q) else nextStep(turn, analysis)
    }

    private fun changeTopic(turn: Turn, analysis: UserAnalysis) {
        val state = turn.state
        val requested = analysis.requestedTopic?.takeIf { it in content.topicById && it != state.currentTopic }
        val target = requested ?: run {
            val others = (if (state.topics.size > 1 && "free" !in state.topics) state.topics else content.topics.map { it.id })
                .filter { it != state.currentTopic && it != "free" }
            others.randomOrNull(turn.rnd()) ?: state.currentTopic
        }
        state.scenarioId?.let { state.completedScenarios += it }
        turn.stage(DialogueStage.CONTINUE_OR_CHANGE_TOPIC)
        announceTopicChange(turn, target)
        state.smalltalkDone = true
        startTopic(turn, target, announce = false)
    }

    /** "Let's move on to travel." – or, for free conversation, "Let's talk about something else." */
    private fun announceTopicChange(turn: Turn, topic: String) {
        val name = content.topicById[topic]?.name?.lowercase()
        if (topic == "free" || name == null) turn.say(turn.pick(TemplateCategory.CHANGE_TOPIC, requireTag = "free"))
        else turn.say(turn.pick(TemplateCategory.CHANGE_TOPIC, mapOf("topic" to name)))
    }

    private fun handleName(turn: Turn, analysis: UserAnalysis) {
        val state = turn.state
        state.expectingName = false
        turn.stage(DialogueStage.INTRODUCTION)
        val name = analysis.nameCandidate
        if (name != null) {
            state.userName = name
            turn.say(turn.pick(TemplateCategory.NAME_ACK, mapOf("name" to name)))
        } else {
            turn.say(turn.pick(TemplateCategory.SHOW_INTEREST, mood = Mood.NEUTRAL))
        }
        askSmalltalk(turn)
    }

    private fun handleTopicChoice(turn: Turn, analysis: UserAnalysis) {
        val state = turn.state
        val chosen = (analysis.requestedTopic ?: analysis.detectedTopic ?: analysis.topicScores.filterKeys { it != "free" }.maxByOrNull { it.value }?.key)
            ?.takeIf { it in content.topicById && it != "free" }
            ?: content.topics.filter { it.id != "free" && it.id !in state.completedScenarios.mapNotNull { s -> content.scenarioTopic[s] } }
                .randomOrNull(turn.rnd())?.id ?: content.topics.first { it.id != "free" }.id
        val name = content.topicById.getValue(chosen).name.lowercase()
        turn.say(turn.pick(TemplateCategory.TOPIC_INTRO, mapOf("topic" to name) + nameSlots(state)))
        startTopic(turn, chosen, announce = false)
    }

    private fun answerBack(turn: Turn, analysis: UserAnalysis, bankQ: QuestionDef?) {
        val state = turn.state
        turn.stage(DialogueStage.RESPOND_TO_ANSWER)
        val focus = followUps.chooseFocus(analysis, state)
        if (analysis.entities.isNotEmpty() || analysis.wordCount > 4) react(turn, analysis, focus)
        val own = bankQ?.b.orEmpty().filter { TemplateEngine.normalize(it) !in state.usedSentences }
        val opinions = content.topicById[state.currentTopic]?.opinions.orEmpty()
            .filter { state.level in it.lv && TemplateEngine.normalize(it.t) !in state.usedSentences }
        val answer = own.randomOrNull(turn.rnd()) ?: opinions.randomOrNull(turn.rnd())?.also { state.lastOpinionWhy = it.why }?.t
        val r = if (answer != null) turn.pick(TemplateCategory.ANSWER_BACK, mapOf("answer" to answer), requireTag = "answer")
        else turn.pick(TemplateCategory.ANSWER_BACK, requireTag = "generic")
        turn.say(r)
        nextStep(turn, analysis, focus)
    }

    private fun explainWhy(turn: Turn, q: AskedQuestion?) {
        val state = turn.state
        val why = state.lastOpinionWhy
        if (why != null) {
            turn.say(turn.pick(TemplateCategory.EXPLAIN_REASON, mapOf("why" to why), requireTag = "reason"))
            state.lastOpinionWhy = null
        } else {
            turn.say(turn.pick(TemplateCategory.EXPLAIN_REASON, requireTag = "curious"))
        }
        if (q != null) turn.reAsk(q) else offerWrapUp(turn)
    }

    private fun answerUserQuestion(turn: Turn, analysis: UserAnalysis, q: AskedQuestion?) {
        val state = turn.state
        val text = analysis.normalized
        val entity = analysis.entities.firstOrNull()
        val tag = when {
            Regex("\\byour name\\b|\\bwho are you\\b").containsMatchIn(text) -> "name"
            Regex("\\bhow are you\\b|\\bhow is it going\\b|\\bhow about you\\b").containsMatchIn(text) -> "how_are_you"
            Regex("\\b(are you|you are) (a |an )?(robot|human|real|ai|bot|machine|person|computer)").containsMatchIn(text) -> "identity"
            Regex("\\bwhere (are you from|do you live|do you come from)\\b").containsMatchIn(text) -> "from"
            Regex("\\bhow old are you\\b").containsMatchIn(text) -> "age"
            entity != null && Regex("\\b(do you|have you|would you|can you|are you)\\b").containsMatchIn(text) -> "entity"
            else -> "generic"
        }
        val values = (entity?.let { slots.entity(it.entity, it.plural) }.orEmpty()) + nameSlots(state)
        turn.stage(DialogueStage.RESPOND_TO_ANSWER)
        turn.say(turn.pick(TemplateCategory.USER_QUESTION_REPLY, values, requireTag = tag)
            ?: turn.pick(TemplateCategory.USER_QUESTION_REPLY, requireTag = "generic"))
        if (q != null && q.kind != QuestionKind.SMALLTALK && analysis.entities.isEmpty()) reAsk(turn, q)
        else nextStep(turn, analysis)
    }

    private fun handleDontKnow(turn: Turn, analysis: UserAnalysis, q: AskedQuestion?, bankQ: QuestionDef?) {
        val state = turn.state
        turn.stage(DialogueStage.RESPOND_TO_ANSWER)
        turn.say(turn.pick(TemplateCategory.DONT_KNOW_REASSURE))
        if (bankQ != null) {
            val easier = planner.next(bankQ, listOf("unknown"), state.scenarioId, state, turn.ctx, emptySet(), turn.rnd(), allowPool = false)
            if (easier != null) {
                turn.stage(DialogueStage.ASK_QUESTION)
                askBank(turn, easier.first)
                return
            }
            val easy = bankQ.easy
            if (easy != null && q != null && q.text != easy) {
                turn.reAsk(q.copy(text = easy))
                return
            }
        }
        state.followDepth = depthLimit(state, turn.ctx)
        nextStep(turn, analysis)
    }

    private fun maybeFollowTopic(state: SessionState, analysis: UserAnalysis) {
        val t = analysis.detectedTopic ?: return
        if (t == state.currentTopic || state.question?.kind == QuestionKind.SMALLTALK || t !in content.topicById) return
        val allowed = "free" in state.topics || t in state.topics
        val strong = (analysis.topicScores[t] ?: 0.0) >= 3.0 && (analysis.topicScores[state.currentTopic] ?: 0.0) < 1.0
        if (allowed && strong) {
            state.currentTopic = t
            state.scenarioId = null
            state.scenarioQuestions = 0
            state.expandedInScenario = false
            state.topicIndex = state.topics.indexOf(t).coerceAtLeast(0)
        }
    }

    private fun correctionFor(text: String, analysis: UserAnalysis, state: SessionState, ctx: LearnerContext): GrammarCorrection? {
        val freq = ctx.settings.correctionFrequency
        if (freq == CorrectionFrequency.OFF) return null
        if (analysis.act in setOf(DialogAct.GREETING, DialogAct.THANKS, DialogAct.FAREWELL, DialogAct.CLARIFY, DialogAct.ASK_MEANING) && analysis.wordCount <= 5) return null
        // Right after a correction only clear mistakes are corrected, so the learner isn't nagged
        // about small things every turn; "Low" keeps its full gap.
        val withinGap = state.turn - state.lastCorrectionTurn <= freq.minTurnGap
        if (withinGap && freq == CorrectionFrequency.LOW) return null
        val policy = GrammarPolicy(freq.minConfidence, ctx.settings.showMinorCorrections)
        val rules = grammar.check(text, policy)
        val model = if (ctx.settings.aiGrammar) modelCorrection(text, analysis, state, policy) else null
        val result = mergeCorrections(rules, model) ?: return null
        if (!result.hasMajorIssues && !ctx.settings.showMinorCorrections) return null
        if (withinGap && result.issues.none { !it.minor && it.confidence >= CLEAR_MISTAKE }) return null
        state.lastCorrectionTurn = state.turn
        result.issues.filter { !it.minor }.forEach { state.sessionErrors += it.ruleId }
        return result
    }

    /**
     * The neural model's correction of [text], reduced to small explainable edits; null when there
     * is no model, it fails, or it finds nothing safe to correct.
     */
    fun modelCorrection(text: String, analysis: UserAnalysis?, state: SessionState?, policy: GrammarPolicy): GrammarCorrection? {
        val model = grammarModel ?: return null
        val cleaned = Tokenizer.cleanQuotes(text).trim().replace(Regex("\\s+"), " ")
        val words = Tokenizer.words(cleaned).size
        if (words < 2 || words > MAX_MODEL_WORDS) return null
        val rewrite = Tokenizer.sentences(cleaned).joinToString(" ") { sentence ->
            if (Tokenizer.words(sentence).size < 2) sentence
            else runCatching { model.correct(sentence) }.getOrNull() ?: sentence
        }
        val protectedWords = buildSet {
            state?.userName?.lowercase()?.let { add(it) }
            analysis?.entities?.forEach { m -> if (m.entity.proper) Tokenizer.words(m.surface.lowercase()).forEach { add(it) } }
        }
        return modelCorrections.build(cleaned, rewrite, policy, model::canRead, protectedWords)
    }

    /**
     * Rule corrections have specific explanations; the model catches what rules miss. When the
     * model's sentence keeps every rule fix, it is used with both sets of issues; otherwise the
     * rules win.
     */
    private fun mergeCorrections(rules: GrammarCorrection?, model: GrammarCorrection?): GrammarCorrection? {
        if (model == null) return rules
        if (rules == null) return model
        val modelText = model.corrected.lowercase()
        val keepsRuleFixes = rules.issues.all { Regex("(?<![a-z'])" + Regex.escape(it.replacement.lowercase()) + "(?![a-z'])").containsMatchIn(modelText) }
        if (!keepsRuleFixes) return rules
        val extra = model.issues.filter { m ->
            rules.issues.none { r -> r.original.contains(m.original, ignoreCase = true) || m.original.contains(r.original, ignoreCase = true) }
        }
        return GrammarCorrection(rules.original, model.corrected, model.natural, rules.issues + extra)
    }

    private fun nameSlots(state: SessionState): Map<String, String> = state.userName?.let { mapOf("name" to it) } ?: emptyMap()

    /** Entities named by each bank question's text, for [alreadyAnswered]. */
    private val questionEntities = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /**
     * True for a bank question the learner has answered without being asked: "Do you have any
     * brothers or sisters?" after "I have one brother".
     */
    private fun alreadyAnswered(q: QuestionDef, state: SessionState): Boolean {
        if (state.discussedEntities.isEmpty()) return false
        val first = q.t.firstOrNull() ?: return false
        if (!POSSESSION_QUESTION.containsMatchIn(first)) return false
        val ids = questionEntities.getOrPut(q.id) { nlu.entitiesIn(first).map { it.id }.toSet() }
        return ids.any { it in state.discussedEntities }
    }

    init {
        planner.isAnswered = ::alreadyAnswered
    }

    private companion object {
        const val MAX_MODEL_WORDS = 60
        /** Confidence of a mistake that is corrected even right after another correction. */
        const val CLEAR_MISTAKE = 0.85
        val ACHIEVEMENT_VERBS = setOf("finish", "pass", "win", "graduate", "launch", "complete", "achieve", "promote", "succeed", "manage")
        val LIKE_VERBS = setOf("like", "love", "enjoy", "adore", "prefer")
        val POSSESSION_QUESTION = Regex("^(do you have|have you got|do you own|do you live with|have you ever been to|have you been to|do you play|do you speak|can you speak|can you play|are you learning)\\b", RegexOption.IGNORE_CASE)
    }

    // ================================================================ turn builder

    private inner class Turn(val state: SessionState, val ctx: LearnerContext) {
        val parts = mutableListOf<String>()
        val stages = mutableListOf<DialogueStage>()
        val vocabulary = mutableListOf<String>()
        val usedMemories = mutableListOf<String>()
        var asked: AskedQuestion? = null
        var askedQuestionId: String? = null
        var introducedWord: String? = null
        var completedScenario: String? = null
        var ended = false
        private var purpose = 0

        fun rnd(): Random = Random(Hashing.combine(state.seed, state.turn.toLong(), state.botTurn.toLong(), (purpose++).toLong()))

        fun stage(s: DialogueStage) {
            if (stages.lastOrNull() != s) stages += s
            state.stage = s
        }

        fun pick(
            category: TemplateCategory,
            values: Map<String, String> = emptyMap(),
            mood: Mood? = null,
            tags: Set<String> = emptySet(),
            requireTag: String? = null,
        ): Rendered? = templates.pick(category, state, rnd(), values, mood, tags, requireTag)

        /** Renders a template that will be used as the question. */
        fun peek(category: TemplateCategory, values: Map<String, String> = emptyMap(), tags: Set<String> = emptySet()): String? =
            templates.pick(category, state, rnd(), values + nameSlots(state), tags = tags)?.text

        fun say(r: Rendered?) {
            r ?: return
            if (parts.lastOrNull() == r.text) return
            parts += r.text
        }

        fun ask(c: QuestionCandidate) {
            val a = c.toAsked()
            asked = a
            state.askedTexts += TemplateEngine.normalize(a.text)
            while (state.askedTexts.size > 200) state.askedTexts.removeAt(0)
            a.id?.let { if (it !in state.askedQuestions) state.askedQuestions += it }
            if (c.id == null) templates.remember(state, null, a.text)
            stage(DialogueStage.WAIT_FOR_ANSWER)
        }

        fun reAsk(q: AskedQuestion) {
            asked = q
            stage(DialogueStage.WAIT_FOR_ANSWER)
        }

        fun finish(correction: GrammarCorrection?, memories: List<MemoryItem>): TurnResult {
            val all = parts.toMutableList()
            asked?.let { all += it.text }
            val text = all.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            state.question = if (ended) null else asked
            if (ended) state.stage = DialogueStage.END_CONVERSATION
            else if (asked != null) state.stage = DialogueStage.WAIT_FOR_ANSWER
            state.botTurn++
            val highlights = this@ConversationEngine.vocabulary.highlight(text, state.level, ctx.vocabulary, introducedWord)
            val summary = if (ended) SessionSummary(state.turn, state.sessionErrors.size, state.introducedVocab.size, state.topics) else null
            return TurnResult(
                state = state,
                message = BotMessage(text, highlights),
                correction = correction,
                newMemories = memories,
                usedMemoryKeys = usedMemories,
                askedQuestionId = askedQuestionId,
                vocabulary = vocabulary.distinct(),
                introducedWord = introducedWord,
                suggestions = asked?.suggestions.orEmpty(),
                stages = stages,
                completedScenario = completedScenario,
                ended = ended,
                summary = summary,
            )
        }
    }
}
