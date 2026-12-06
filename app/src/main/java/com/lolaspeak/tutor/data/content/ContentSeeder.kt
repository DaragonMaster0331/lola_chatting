package com.lolaspeak.tutor.data.content

import androidx.room.withTransaction
import com.lolaspeak.engine.content.ContentBundle
import com.lolaspeak.engine.util.Hashing
import com.lolaspeak.tutor.data.db.AppDatabase
import com.lolaspeak.tutor.data.db.ContentMetaEntity
import com.lolaspeak.tutor.data.db.GrammarErrorPatternEntity
import com.lolaspeak.tutor.data.db.GrammarRuleEntity
import com.lolaspeak.tutor.data.db.IntentEntity
import com.lolaspeak.tutor.data.db.IntentExampleEntity
import com.lolaspeak.tutor.data.db.SentenceTemplateEntity
import com.lolaspeak.tutor.data.db.SubTopicEntity
import com.lolaspeak.tutor.data.db.TopicEntity
import com.lolaspeak.tutor.data.db.VocabularyEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Seed importer: copies the educational content into Room on first launch and whenever the
 * content changes (detected by a signature hash). Learner progress on vocabulary is preserved.
 */
@Singleton
class ContentSeeder @Inject constructor(private val db: AppDatabase) {

    suspend fun seedIfNeeded(content: ContentBundle): Boolean {
        val signature = signature(content)
        val meta = db.contentDao().meta()
        if (meta != null && meta.version == content.version && meta.hash == signature) return false
        val dao = db.contentDao()
        val vocab = db.vocabularyDao()
        db.withTransaction {
            dao.clearTopics(); dao.clearSubTopics(); dao.clearTemplates(); dao.clearIntents()
            dao.clearGrammarRules(); dao.clearGrammarPatterns()
            dao.upsertTopics(content.topics.mapIndexed { i, t ->
                TopicEntity(t.id, t.name, t.icon, t.description, t.keywords.joinToString(","), i)
            })
            dao.upsertSubTopics(content.topics.flatMap { t ->
                t.subtopics.map { SubTopicEntity("${t.id}.${it.id}", t.id, it.name, it.keywords.joinToString(",")) }
            })
            dao.upsertTemplates(content.templates.map { t ->
                SentenceTemplateEntity(t.id, t.cat.name, t.t, t.lv.toString(), t.w, t.mood?.name, t.topics.joinToString(","), t.tags.joinToString(","))
            })
            dao.upsertIntents(content.intents.map { IntentEntity(it.id, it.kind.name, it.topic, it.entity) })
            dao.insertIntentExamples(content.intents.flatMap { i -> i.examples.map { IntentExampleEntity(intentId = i.id, text = it) } })
            dao.upsertGrammarRules(content.grammar.rules.map { r ->
                GrammarRuleEntity(r.id, r.name, r.lv.name, r.type, r.explanation, Json.encodeToString(JsonArray.serializer(), JsonArray(r.examples.map(::JsonPrimitive))))
            })
            dao.upsertGrammarPatterns(content.grammar.patterns.map { p ->
                GrammarErrorPatternEntity(p.id, p.rule, p.find, p.replace, p.conf, p.minor, p.note)
            })
            val rows = content.vocabulary.map { v ->
                VocabularyEntity(v.w, v.pos, v.d, v.ex, v.lv.name, v.topic, v.syn.joinToString(","), v.difficulty)
            }
            vocab.insertCatalog(rows)
            rows.forEach { vocab.updateCatalog(it.word, it.pos, it.definition, it.example, it.level, it.topic, it.synonyms, it.difficulty) }
            dao.setMeta(ContentMetaEntity(version = content.version, hash = signature))
        }
        return true
    }

    private fun signature(c: ContentBundle): Long = Hashing.fnv64(
        listOf(c.topics.size, c.questions.size, c.templates.size, c.intents.size, c.entities.size, c.vocabulary.size,
            c.grammar.rules.size, c.grammar.patterns.size).joinToString("|") +
            c.templates.joinToString { it.t }.hashCode() + c.vocabulary.joinToString { it.w + it.d }.hashCode(),
    )
}
