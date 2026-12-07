package com.lolaspeak.engine

import com.lolaspeak.engine.TestSupport.lexicalEngine
import com.lolaspeak.engine.dialogue.LearnerContext
import com.lolaspeak.engine.dialogue.SessionParams
import com.lolaspeak.engine.dialogue.TurnResult
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.EngineSettings
import org.junit.Test
import java.io.File

/** Prints realistic scripted dialogues to build/reports/conversation/probe.md for manual review. */
class ChatProbeTest {
    private val dialogues = listOf(
        Triple(CefrLevel.A1, listOf("daily_life", "family"), listOf(
            "My name is Linh.", "I'm fine, thank you.", "I went to the market.", "Yes, I did.", "I bought some fruit.",
            "My mother is a teacher and my father is a doctor.", "No, I don't.", "I have one brother.", "He is very funny.",
            "No, that's all for today.")),
        Triple(CefrLevel.A2, listOf("restaurants", "hobbies"), listOf(
            "I'm Minh.", "Not bad, a little tired.", "I worked a lot.", "My favorite food is pho.", "Usually in the morning.",
            "No, I didn't.", "I like playing guitar.", "Since I was ten.", "Not really, I'm too busy.", "I have 25 years.",
            "Bye!")),
        Triple(CefrLevel.B1, listOf("travel", "work"), listOf(
            "Call me Anna.", "Pretty good, thanks!", "I went to Japan last year with my sister.", "It was amazing, the food was delicious.",
            "Sushi and ramen.", "I want to visit Korea next.", "Because I love K-pop.", "I'm a nurse.",
            "It's hard but I like helping people.", "My boss is very strict.", "No, let's stop here.")),
        Triple(CefrLevel.C1, listOf("technology", "free"), listOf(
            "I'm Omar.", "Great, I just finished a big project.", "We launched a new mobile app.",
            "I think AI will change everything, but we need rules.", "Honestly, I use my phone too much.",
            "Let's talk about sports.", "I play football every Sunday.", "My friends from university.", "No, I don't.",
            "That's all, thanks.")),
    )

    @Test fun probe() {
        val engine = lexicalEngine
        val out = StringBuilder("# Chat probe\n\n")
        for ((level, topics, answers) in dialogues) {
            out.append("## ${level.name} · ${topics.joinToString()}\n\n")
            val ctx = LearnerContext(settings = EngineSettings(level = level))
            var r: TurnResult = engine.startSession(SessionParams(topics, epochDay = 20500), ctx)
            out.append("**Lola:** ${r.message.text}\n\n")
            for (a in answers) {
                if (r.ended) break
                val d = engine.respondDetailed(r.state, a, ctx)
                r = d.result
                val an = d.analysis
                out.append("> **Learner:** $a  \n> `${an?.act} mood=${an?.mood} yn=${an?.yesNo} ents=${an?.entities?.map { it.id + (if (it.negated) "(neg)" else "") }}`\n\n")
                r.correction?.let { out.append("*(correction: ${it.corrected})*\n\n") }
                out.append("**Lola:** ${r.message.text}\n\n")
            }
        }
        File(TestSupport.reportsDir, "probe.md").writeText(out.toString())
    }
}
