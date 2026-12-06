package com.lolaspeak.engine.content

import com.lolaspeak.engine.model.CefrLevel
import kotlinx.serialization.json.Json
import java.io.File

/** Abstraction over where content files come from (Android assets, a folder, a database). */
fun interface ContentSource {
    fun read(path: String): String
}

class FileContentSource(private val root: File) : ContentSource {
    override fun read(path: String): String = File(root, path).readText(Charsets.UTF_8)
}

/**
 * All educational content, indexed for fast lookup. Immutable after construction.
 */
class ContentBundle(
    val version: Int,
    val topics: List<TopicDef>,
    topicContents: List<TopicContent>,
    val templates: List<TemplateDef>,
    val intents: List<IntentDef>,
    val categories: List<CategoryDef>,
    val entities: List<EntityDef>,
    val vocabulary: List<VocabDef>,
    val grammar: GrammarContent,
    val lexicon: LexiconDef,
) {
    val topicById: Map<String, TopicDef> = topics.associateBy { it.id }
    val questions: List<QuestionDef> = topicContents.flatMap { it.questions }
    val questionById: Map<String, QuestionDef> = questions.associateBy { it.id }
    val questionTopic: Map<String, String> =
        topicContents.flatMap { tc -> tc.questions.map { it.id to tc.topic } }.toMap()
    val scenariosByTopic: Map<String, List<ScenarioDef>> =
        topicContents.groupBy { it.topic }.mapValues { e -> e.value.flatMap { it.scenarios } }
    val scenarioById: Map<String, ScenarioDef> = scenariosByTopic.values.flatten().associateBy { it.id }
    val scenarioTopic: Map<String, String> =
        scenariosByTopic.flatMap { (topic, list) -> list.map { it.id to topic } }.toMap()
    val templatesByCategory: Map<TemplateCategory, List<TemplateDef>> = templates.groupBy { it.cat }
    val categoryById: Map<String, CategoryDef> = categories.associateBy { it.id }
    val entityById: Map<String, EntityDef> = entities.associateBy { it.id }
    val vocabularyByWord: Map<String, VocabDef> = vocabulary.associateBy { it.w.lowercase() }
    val grammarRuleById: Map<String, GrammarRuleDef> = grammar.rules.associateBy { it.id }

    /** All question ids reachable from a scenario's entry points. */
    val scenarioPool: Map<String, List<String>> = scenarioById.mapValues { (_, sc) -> reachable(sc.entry) }

    private fun reachable(entry: List<String>): List<String> {
        val seen = LinkedHashSet<String>()
        val queue = ArrayDeque(entry)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!seen.add(id)) continue
            questionById[id]?.n?.values?.flatten()?.forEach { if (it !in seen) queue.addLast(it) }
        }
        return seen.filter { it in questionById }
    }

    fun vocabularyFor(topic: String, level: CefrLevel): List<VocabDef> =
        vocabulary.filter { it.topic == topic && it.lv == level }

    /** Category chain from the most specific to the most general. */
    fun categoryChain(categoryId: String): List<CategoryDef> {
        val chain = mutableListOf<CategoryDef>()
        var current = categoryById[categoryId]
        while (current != null && chain.none { it.id == current!!.id }) {
            chain += current
            current = current.parent?.let { categoryById[it] }
        }
        return chain
    }

    /** Integrity problems (dangling references etc.). Empty when content is consistent. */
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val dupQ = questions.groupBy { it.id }.filter { it.value.size > 1 }.keys
        if (dupQ.isNotEmpty()) problems += "Duplicate question ids: $dupQ"
        val dupT = templates.groupBy { it.id }.filter { it.value.size > 1 }.keys
        if (dupT.isNotEmpty()) problems += "Duplicate template ids: $dupT"
        val dupE = entities.groupBy { it.id }.filter { it.value.size > 1 }.keys
        if (dupE.isNotEmpty()) problems += "Duplicate entity ids: $dupE"
        for (q in questions) {
            q.n.forEach { (key, ids) ->
                ids.filter { it !in questionById }.forEach { problems += "Question ${q.id} -> unknown next '$it' ($key)" }
            }
            if (q.t.isEmpty()) problems += "Question ${q.id} has no text"
        }
        for ((id, sc) in scenarioById) {
            sc.entry.filter { it !in questionById }.forEach { problems += "Scenario $id -> unknown entry '$it'" }
        }
        for (e in entities) {
            if (e.c !in categoryById) problems += "Entity ${e.id} has unknown category ${e.c}"
        }
        for (c in categories) {
            if (c.parent != null && c.parent !in categoryById) problems += "Category ${c.id} has unknown parent ${c.parent}"
        }
        for (i in intents) {
            if (i.entity != null && i.entity !in entityById) problems += "Intent ${i.id} -> unknown entity ${i.entity}"
        }
        for (p in grammar.patterns) {
            if (p.rule !in grammarRuleById) problems += "Pattern ${p.id} -> unknown rule ${p.rule}"
            runCatching { Regex(p.find, RegexOption.IGNORE_CASE) }.onFailure { problems += "Pattern ${p.id} bad regex" }
        }
        for (v in vocabulary) {
            if (v.topic != "general" && v.topic !in topicById) problems += "Vocabulary '${v.w}' unknown topic ${v.topic}"
        }
        return problems
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun load(source: ContentSource, root: String = "content"): ContentBundle {
            fun read(path: String) = source.read("$root/$path")
            val manifest = json.decodeFromString(ContentManifest.serializer(), read("manifest.json"))
            val topics = json.decodeFromString(TopicList.serializer(), read(manifest.topics)).topics
            val topicContents = manifest.questions.map { json.decodeFromString(TopicContent.serializer(), read(it)) }
            val templates = manifest.templates.flatMap { json.decodeFromString(TemplateContent.serializer(), read(it)).templates }
            val intents = manifest.intents.flatMap { json.decodeFromString(IntentContent.serializer(), read(it)).intents }
            val entityContents = manifest.entities.map { json.decodeFromString(EntityContent.serializer(), read(it)) }
            val vocab = manifest.vocabulary.flatMap { json.decodeFromString(VocabContent.serializer(), read(it)).words }
            val grammar = json.decodeFromString(GrammarContent.serializer(), read(manifest.grammar))
            val lexicon = json.decodeFromString(LexiconDef.serializer(), read(manifest.lexicon))
            return ContentBundle(
                version = manifest.version,
                topics = topics,
                topicContents = topicContents,
                templates = templates,
                intents = intents,
                categories = entityContents.flatMap { it.categories },
                entities = entityContents.flatMap { it.entities },
                vocabulary = vocab,
                grammar = grammar,
                lexicon = lexicon,
            )
        }
    }
}
