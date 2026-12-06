package com.lolaspeak.engine.semantic

import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.content.IntentKind
import com.lolaspeak.engine.embeddings.SentenceEncoder
import com.lolaspeak.engine.embeddings.VectorMath

/**
 * Semantic understanding with sentence embeddings: dialog acts, answer meanings,
 * topic relevance and choice options. Static example vectors come from the cache.
 */
class SemanticMatcher(private val content: ContentBundle, val encoder: SentenceEncoder) {
    val thresholds get() = encoder.thresholds
    private val acts = SemanticIndex(encoder)
    private val answers = SemanticIndex(encoder)
    private val topics = SemanticIndex(encoder)
    private val answerTopic = HashMap<String, String?>()

    init {
        for (intent in content.intents) {
            when (intent.kind) {
                IntentKind.ACT -> acts.add(intent.id, intent.examples)
                IntentKind.ANSWER -> {
                    answers.add(intent.id, intent.examples)
                    answerTopic[intent.id] = intent.topic
                }
            }
        }
        for (t in content.topics) topics.add(t.id, topicDescriptors(t.id))
    }

    fun encode(text: String): FloatArray = encoder.encode(text)

    fun dialogActs(vector: FloatArray): List<LabelScore> = acts.rank(vector)

    fun answerIntents(vector: FloatArray, topic: String?): List<LabelScore> =
        answers.rank(vector) { label -> topic == null || answerTopic[label] == null || answerTopic[label] == topic || topic == "free" }

    fun topicScores(vector: FloatArray): List<LabelScore> = topics.rank(vector)

    /** Index of the best matching option, or null if nothing is similar enough. */
    fun matchOption(vector: FloatArray, options: List<String>): Pair<Int, Double>? {
        if (options.isEmpty()) return null
        val scored = options.mapIndexed { i, o -> i to VectorMath.dot(vector, encoder.encode(o)) }.sortedByDescending { it.second }
        val best = scored.first()
        val gap = if (scored.size > 1) best.second - scored[1].second else 1.0
        return if (best.second >= thresholds.option && gap >= thresholds.margin) best else null
    }

    fun similarity(a: String, b: String): Double = VectorMath.dot(encoder.encode(a), encoder.encode(b))

    companion object {
        /** Every static text the matcher needs – used to precompute the shipped embedding file. */
        fun staticTexts(content: ContentBundle): Set<String> {
            val texts = LinkedHashSet<String>()
            content.intents.forEach { texts += it.examples }
            content.topics.forEach { texts += topicDescriptors(content, it.id) }
            content.questions.forEach { q -> texts += q.opts }
            return texts
        }

        fun topicDescriptors(content: ContentBundle, topicId: String): List<String> {
            val t = content.topicById[topicId] ?: return emptyList()
            return buildList {
                add(t.description)
                add("Let's talk about ${t.name.lowercase()}.")
                t.keywords.chunked(6).forEach { add(it.joinToString(", ")) }
                t.subtopics.forEach { add("${it.name}: ${it.keywords.joinToString(", ")}") }
            }
        }
    }

    private fun topicDescriptors(topicId: String) = topicDescriptors(content, topicId)
}
