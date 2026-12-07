package com.lolaspeak.engine.content

import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.LevelRange
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Schema of the educational content shipped in `assets/content`. Content is data:
 * the conversation engine never hard-codes topic questions, templates or vocabulary.
 * Short JSON keys keep the content files compact and easy to author.
 */

@Serializable
enum class QuestionType {
    @SerialName("yes_no") YES_NO,
    @SerialName("open") OPEN,
    @SerialName("choice") CHOICE,
}

@Serializable
enum class Tense {
    @SerialName("past") PAST,
    @SerialName("present") PRESENT,
    @SerialName("future") FUTURE,
}

@Serializable
enum class Mood {
    @SerialName("positive") POSITIVE,
    @SerialName("negative") NEGATIVE,
    @SerialName("neutral") NEUTRAL,
}

@Serializable
data class Leveled(
    val t: String,
    val lv: LevelRange = LevelRange.ALL,
    /** Optional reason the tutor can give when asked "why?". */
    val why: String? = null,
)

@Serializable
data class PairDef(val a: String, val b: String, val lv: LevelRange = LevelRange.ALL)

@Serializable
data class SubTopicDef(val id: String, val name: String, val keywords: List<String> = emptyList())

@Serializable
data class TopicDef(
    val id: String,
    val name: String,
    val icon: String,
    val description: String,
    val keywords: List<String>,
    val subtopics: List<SubTopicDef> = emptyList(),
    /** Noun phrases suitable for "What do you think about {subject}?". */
    val subjects: List<Leveled> = emptyList(),
    /** "Do you prefer {a} or {b}?" comparison pairs. */
    val pairs: List<PairDef> = emptyList(),
    /** The tutor's own short opinions/experiences (complete sentences). */
    val opinions: List<Leveled> = emptyList(),
    /** Grammar rule ids that are especially relevant to this topic. */
    val grammar: List<String> = emptyList(),
)

@Serializable
data class QuestionDef(
    val id: String,
    val lv: LevelRange = LevelRange.ALL,
    val sub: String = "",
    val type: QuestionType = QuestionType.OPEN,
    /** Text variants – all equivalent in meaning and level. */
    val t: List<String>,
    /** Suggested learner answers. */
    val s: List<String> = emptyList(),
    /** The tutor's own answer when the learner asks "What about you?". */
    val b: List<String> = emptyList(),
    /**
     * Next questions keyed by answer type: yes, no, positive, negative, unknown,
     * opt:N, cat:<entity category>, int:<answer intent>, any.
     */
    val n: Map<String, List<String>> = emptyMap(),
    /** Memory slot the answer fills (e.g. "job", "hometown"). */
    val slot: String? = null,
    val kw: List<String> = emptyList(),
    /** Options for choice questions, in the order they appear in the text. */
    val opts: List<String> = emptyList(),
    val tense: Tense = Tense.PRESENT,
    /** A simpler rephrase used when the learner asks for clarification. */
    val easy: String? = null,
)

@Serializable
data class ScenarioDef(
    val id: String,
    val title: String,
    val lv: LevelRange = LevelRange.ALL,
    val entry: List<String>,
    val w: Double = 1.0,
)

@Serializable
data class TopicContent(
    val topic: String,
    val scenarios: List<ScenarioDef> = emptyList(),
    val questions: List<QuestionDef>,
)

@Serializable
enum class TemplateCategory {
    GREETING, GREETING_RETURN, INTRODUCTION, ASK_NAME, NAME_ACK,
    TOPIC_INTRO, TOPIC_DISCOVERY, OPINION_QUESTION, COMPARISON_QUESTION,
    GIVE_OPINION, AGREE, DISAGREE, SHOW_INTEREST, EMPATHY, ENCOURAGE,
    ASK_CLARIFICATION, CLARIFY_REPHRASE, SURPRISE, SUGGESTION, SHARE_EXPERIENCE,
    EXPLAIN_REASON, CHANGE_TOPIC, CONTINUE, WRAP_UP_OFFER, END,
    DONT_KNOW_REASSURE, ANSWER_BACK, MEMORY_REFERENCE, VOCAB_INTRO, REVIEW_TIP,
    GENERIC_FOLLOWUP, WHY_FOLLOWUP, MEANING, RETURN_TO_QUESTION, SHORT_ANSWER_NUDGE,
    THANKS_REPLY, USER_QUESTION_REPLY, ENTITY_COMMENT, TOPIC_FOLLOW,
    THIRD_PERSON_FOLLOWUP,
}

@Serializable
data class TemplateDef(
    val id: String,
    val cat: TemplateCategory,
    val t: String,
    val lv: LevelRange = LevelRange.ALL,
    val w: Double = 1.0,
    val mood: Mood? = null,
    val topics: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
)

@Serializable
data class TemplateContent(val templates: List<TemplateDef>)

@Serializable
enum class IntentKind {
    @SerialName("act") ACT,
    @SerialName("answer") ANSWER,
}

@Serializable
data class IntentDef(
    val id: String,
    val kind: IntentKind,
    val examples: List<String>,
    val topic: String? = null,
    /** For answer intents: the entity this meaning maps to. */
    val entity: String? = null,
)

@Serializable
data class IntentContent(val intents: List<IntentDef>)

@Serializable
data class FollowUpDef(
    val t: String,
    val lv: LevelRange = LevelRange.ALL,
    val tense: Tense? = null,
    /** Only use when the learner used this verb (lemma), e.g. "buy". */
    val verb: String? = null,
    /** "recent" follow-ups are used for memory references. */
    val tag: String? = null,
)

@Serializable
data class CategoryDef(
    val id: String,
    val parent: String? = null,
    val fq: List<FollowUpDef> = emptyList(),
    val notes: List<Leveled> = emptyList(),
)

@Serializable
data class EntityDef(
    val id: String,
    val c: String,
    val forms: List<String>,
    /** Display name; defaults to the first form. */
    val name: String? = null,
    /** True when the display name is plural ("shoes", "video games"). */
    val pl: Boolean = false,
    val proper: Boolean = false,
    /** Activity verb phrase in base form, e.g. "play football". */
    val act: String? = null,
    val topics: List<String> = emptyList(),
    val notes: List<Leveled> = emptyList(),
    val fq: List<FollowUpDef> = emptyList(),
    /** Base-form suggestions, e.g. "get some fresh air" (for problems). */
    val tips: List<String> = emptyList(),
    /** True for entities that deserve a surprised reaction. */
    val wow: Boolean = false,
)

@Serializable
data class EntityContent(
    val categories: List<CategoryDef> = emptyList(),
    val entities: List<EntityDef>,
)

@Serializable
data class VocabDef(
    val w: String,
    val pos: String,
    val d: String,
    val ex: String,
    val lv: CefrLevel,
    val topic: String,
    val syn: List<String> = emptyList(),
    val diff: Int? = null,
) {
    /** 1 (easiest) .. 10 (hardest). */
    val difficulty: Int get() = diff ?: (lv.rank * 2 + 1 + if (w.length > 9) 1 else 0).coerceIn(1, 10)
}

@Serializable
data class VocabContent(val words: List<VocabDef>)

@Serializable
data class GrammarRuleDef(
    val id: String,
    val name: String,
    val lv: CefrLevel,
    val type: String,
    val explanation: String,
    val examples: List<String> = emptyList(),
)

@Serializable
data class ErrorPatternDef(
    val id: String,
    val rule: String,
    /** Case-insensitive regex applied to a sentence; use word boundaries. */
    val find: String,
    val replace: String,
    val conf: Double = 0.85,
    val minor: Boolean = false,
    /** Specific explanation; falls back to the rule explanation. */
    val note: String? = null,
)

@Serializable
data class GrammarContent(val rules: List<GrammarRuleDef>, val patterns: List<ErrorPatternDef>)

@Serializable
data class LexiconDef(
    val verbs: List<String>,
    /** [base, past, past participle] */
    val irregular: List<List<String>>,
    val nouns: List<String>,
    val uncountable: List<String>,
    val irregularPlurals: Map<String, String> = emptyMap(),
    val adjectives: List<String>,
    val positive: List<String>,
    val negative: List<String>,
    val stopwords: List<String>,
    val contractions: Map<String, String>,
    val misspellings: Map<String, String> = emptyMap(),
    val jobs: List<String> = emptyList(),
    /** Verbs that are also common uncountable nouns ("travel", "work"). */
    val verbNouns: List<String> = emptyList(),
    /** Words starting with a vowel letter but a consonant sound, and vice versa. */
    val anExceptions: List<String> = emptyList(),
    val aExceptions: List<String> = emptyList(),
    /** Adjectives the tutor may echo back ("It sounds delicious!"), keyed by "positive"/"negative". */
    val evaluative: Map<String, List<String>> = emptyMap(),
)

@Serializable
data class ContentManifest(
    val version: Int,
    val topics: String,
    val questions: List<String>,
    val templates: List<String>,
    val intents: List<String>,
    val entities: List<String>,
    val vocabulary: List<String>,
    val grammar: String,
    val lexicon: String,
)

@Serializable
data class TopicList(val topics: List<TopicDef>)
