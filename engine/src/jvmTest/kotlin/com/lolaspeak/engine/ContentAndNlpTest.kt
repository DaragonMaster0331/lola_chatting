package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.content
import com.lolaspeak.engine.TestSupport.lexicon
import com.lolaspeak.engine.TestSupport.morph
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.LevelRange
import com.lolaspeak.engine.nlp.EntityExtractor
import com.lolaspeak.engine.nlp.TextNormalizer
import com.lolaspeak.engine.nlp.Tokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Areas 1–4: content integrity, morphology, normalization/tokenization, entity extraction. */
class ContentAndNlpTest {

    // ---------------------------------------------------------------- 1. content
    @Test fun contentLoadsAndValidates() {
        assertEquals(emptyList<String>(), content.validate())
        assertEquals(20, content.topics.size)
        assertTrue(content.questions.size >= 300)
        assertTrue(content.templates.size >= 250)
        assertTrue(content.entities.size >= 300)
        assertTrue(content.vocabulary.size >= 400)
        assertTrue(content.intents.any { it.id == "act.clarify" })
    }

    @Test fun everyTopicHasVocabularyAtEveryLevel() {
        for (t in content.topics.map { it.id }.filter { it != "free" } + "general") {
            for (lv in CefrLevel.entries) assertTrue("$t $lv", content.vocabulary.any { it.topic == t && it.lv == lv })
        }
    }

    @Test fun everyScenarioReachesQuestions() {
        for ((id, pool) in content.scenarioPool) assertTrue(id, pool.isNotEmpty())
    }

    @Test fun levelRangesParse() {
        assertEquals(LevelRange(CefrLevel.A2, CefrLevel.B1), LevelRange.parse("A2-B1"))
        assertEquals(LevelRange.ALL, LevelRange.parse("*"))
        assertTrue(CefrLevel.B1 in LevelRange.parse("A2-B2"))
    }

    // ---------------------------------------------------------------- 2. morphology
    @Test fun inflection() {
        assertEquals("goes", morph.thirdPerson("go"))
        assertEquals("studies", morph.thirdPerson("study"))
        assertEquals("went", morph.past("go"))
        assertEquals("stopped", morph.past("stop"))
        assertEquals("gone", morph.pastParticiple("go"))
        assertEquals("running", morph.ing("run"))
        assertEquals("making", morph.ing("make"))
        assertEquals("children", morph.plural("child"))
        assertEquals("cities", morph.plural("city"))
        assertEquals("information", morph.plural("information"))
    }

    @Test fun lemmatization() {
        assertEquals("go", morph.lemma("went"))
        assertEquals("study", morph.lemma("studies"))
        assertEquals("child", morph.lemma("children"))
        assertEquals("cat", morph.lemma("cats"))
        assertEquals("swimming", morph.lemma("swimming")) // nouns keep their form
    }

    @Test fun indefiniteArticles() {
        assertEquals("an", morph.indefiniteArticle("engineer"))
        assertEquals("a", morph.indefiniteArticle("university"))
        assertEquals("an", morph.indefiniteArticle("hour"))
        assertEquals("a", morph.indefiniteArticle("teacher"))
    }

    // ---------------------------------------------------------------- 3. normalization
    @Test fun normalizationExpandsContractions() {
        val n = TextNormalizer(lexicon)
        assertEquals("i do not know", n.normalize("I don't know").trimEnd('.'))
        assertEquals("i am fine", n.normalize("I’m fine").trimEnd('.'))
        assertTrue(n.normalize("I can't sleep").contains("can not"))
    }

    @Test fun tokenizer() {
        assertEquals(listOf("i", "love", "k", "pop", "and", "r", "b"), Tokenizer.words("I love K-pop and R&B!"))
        assertEquals(listOf("Hi!", "How are you?"), Tokenizer.sentences("Hi! How are you?"))
    }

    // ---------------------------------------------------------------- 4. entities
    private val extractor by lazy { EntityExtractor(content.entities, morph) }
    private fun entities(text: String) = extractor.extract(Tokenizer.words(TextNormalizer(lexicon).normalize(text)))

    @Test fun extractsEntitiesWithLongestMatch() {
        val ids = entities("I play table tennis with my brother in Ho Chi Minh City").map { it.id }
        assertEquals(listOf("table_tennis", "brother", "ho_chi_minh_city"), ids)
    }

    @Test fun lemmaAwareAndPlural() {
        val m = entities("My dogs love swimming").first { it.id == "dog" }
        assertTrue(m.plural)
        assertTrue(entities("I went running yesterday").any { it.id == "running" })
    }

    @Test fun negationIsDetected() {
        assertTrue(entities("I don't like coffee").first { it.id == "coffee" }.negated)
        assertFalse(entities("I like coffee").first { it.id == "coffee" }.negated)
    }

    @Test fun commonVerbsDoNotTriggerEntities() {
        assertTrue(entities("I watch movies and I booked a hotel").none { it.id == "watch" || it.id == "books" })
        assertTrue(entities("I have a cold").any { it.id == "cold" })
        assertTrue(entities("It is cold today").none { it.id == "cold" })
    }
}
