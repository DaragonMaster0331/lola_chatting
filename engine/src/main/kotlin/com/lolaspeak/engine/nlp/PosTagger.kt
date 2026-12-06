package com.lolaspeak.engine.nlp

enum class Pos { PRON, POSS, ART, DET, PREP, TO, CONJ, MODAL, BE, HAVE, DO, NEG, VERB, NOUN, PROPER, ADJ, ADV, NUM, WH, INTERJ, PUNCT }

enum class VerbForm { BASE, THIRD, PAST, PARTICIPLE, PAST_OR_PARTICIPLE, ING }

data class TaggedToken(
    val token: Token,
    val pos: Pos,
    val lemma: String,
    val form: VerbForm? = null,
) {
    val text get() = token.text
    val lower get() = token.lower
}

/**
 * Lightweight lexicon + context POS tagger. It is deliberately simple and only aims to be
 * reliable for the structures the grammar rules and entity extractor rely on.
 */
class PosTagger(private val lexicon: Lexicon, private val morph: Morphology) {

    fun tag(tokens: List<Token>): List<TaggedToken> {
        val out = ArrayList<TaggedToken>(tokens.size)
        for ((i, tok) in tokens.withIndex()) {
            val prev = out.lastOrNull()
            out += tagOne(tok, prev, tokens.getOrNull(i + 1), i == 0 || tokens[i - 1].isPunct)
        }
        return out
    }

    /** Splits contractions into head + clitic tokens with exact character offsets. */
    fun splitClitics(tokens: List<Token>): List<Token> {
        val out = ArrayList<Token>(tokens.size + 4)
        for (t in tokens) {
            val w = t.lower
            val cut = when {
                w.endsWith("n't") && w.length > 3 -> t.text.length - 3
                Regex(".+'(m|re|s|ve|ll|d)$").matches(w) -> w.lastIndexOf('\'')
                else -> -1
            }
            if (cut <= 0) { out += t; continue }
            out += Token(t.text.substring(0, cut), t.start, t.start + cut)
            out += Token(t.text.substring(cut), t.start + cut, t.end)
        }
        return out
    }

    private fun tagOne(tok: Token, prev: TaggedToken?, next: Token?, sentenceStart: Boolean): TaggedToken {
        val w = tok.lower
        if (tok.isPunct) return TaggedToken(tok, Pos.PUNCT, w)
        if (tok.isNumber || w in Lexicon.NUMBER_WORDS) return TaggedToken(tok, Pos.NUM, w)
        // Clitics produced by [GrammarTokens.split]: I'm -> I + 'm, don't -> do + n't
        when (w) {
            "n't" -> return TaggedToken(tok, Pos.NEG, "not")
            "'m" -> return TaggedToken(tok, Pos.BE, "be", VerbForm.BASE)
            "'re" -> return TaggedToken(tok, Pos.BE, "be", VerbForm.BASE)
            "'ve" -> return TaggedToken(tok, Pos.HAVE, "have", VerbForm.BASE)
            "'ll" -> return TaggedToken(tok, Pos.MODAL, "will")
            "'d" -> return TaggedToken(tok, Pos.MODAL, "would")
            "'s" -> return if (prev != null && prev.lower in setOf("he", "she", "it", "that", "what", "there", "where", "who", "how", "here"))
                TaggedToken(tok, Pos.BE, "be", VerbForm.THIRD) else TaggedToken(tok, Pos.POSS, "'s")
            "ca" -> if (next?.lower == "n't") return TaggedToken(tok, Pos.MODAL, "can")
            "wo" -> if (next?.lower == "n't") return TaggedToken(tok, Pos.MODAL, "will")
            "sha" -> if (next?.lower == "n't") return TaggedToken(tok, Pos.MODAL, "shall")
        }
        // Contractions such as "don't", "I'm", "he's" keep their head word's category.
        if (w.endsWith("n't")) {
            val head = w.removeSuffix("n't").let { if (it == "ca") "can" else if (it == "wo") "will" else it }
            return when {
                head in Lexicon.MODALS -> TaggedToken(tok, Pos.MODAL, head)
                head in Lexicon.DO_FORMS -> TaggedToken(tok, Pos.DO, "do", formOfAux(head))
                head in Lexicon.HAVE_FORMS -> TaggedToken(tok, Pos.HAVE, "have", formOfAux(head))
                else -> TaggedToken(tok, Pos.BE, "be", formOfAux(head))
            }
        }
        when (w) {
            "i'm", "you're", "we're", "they're", "he's", "she's", "it's", "that's" -> return TaggedToken(tok, Pos.PRON, w.substringBefore('\''))
            "to" -> return TaggedToken(tok, Pos.TO, w)
            "not", "never" -> return TaggedToken(tok, Pos.NEG, w)
            "yes", "no", "yeah", "ok", "okay", "oh", "wow", "hi", "hello", "hey", "well", "um", "uh" ->
                if (!(w == "no" && next != null && next.isWord && sentenceStart.not())) return TaggedToken(tok, Pos.INTERJ, w)
        }
        if (w == "her") {
            // "her" is a possessive before a noun/adjective, otherwise an object pronoun.
            val nextIsNominal = next != null && next.isWord && (next.lower in lexicon.nouns || next.lower in lexicon.adjectives)
            return TaggedToken(tok, if (nextIsNominal) Pos.POSS else Pos.PRON, w)
        }
        if (w in Lexicon.SUBJECT_PRONOUNS || w in Lexicon.OBJECT_PRONOUNS ||
            w in setOf("this", "that") && (next == null || next.isPunct || next.lower in Lexicon.BE_FORMS || next.lower in Lexicon.MODALS)
        ) return TaggedToken(tok, Pos.PRON, w)
        if (w in Lexicon.POSSESSIVES) return TaggedToken(tok, Pos.POSS, w)
        if (w in Lexicon.ARTICLES) return TaggedToken(tok, Pos.ART, w)
        if (w in Lexicon.WH_WORDS) return TaggedToken(tok, Pos.WH, w)
        if (w in Lexicon.MODALS && !(w == "may" && tok.text[0].isUpperCase() && !sentenceStart)) return TaggedToken(tok, Pos.MODAL, w)
        if (w in Lexicon.BE_FORMS) return TaggedToken(tok, Pos.BE, "be", formOfAux(w))
        if (w in Lexicon.HAVE_FORMS) return TaggedToken(tok, Pos.HAVE, "have", formOfAux(w))
        if (w in Lexicon.DO_FORMS) return TaggedToken(tok, Pos.DO, "do", formOfAux(w))
        if (w in Lexicon.DETERMINERS) return TaggedToken(tok, Pos.DET, w)
        if (w in Lexicon.PREPOSITIONS && w != "like") return TaggedToken(tok, Pos.PREP, w)
        if (w in Lexicon.CONJUNCTIONS) return TaggedToken(tok, Pos.CONJ, w)

        val verbLemma = morph.verbLemma(w)
        val isNounWord = w in lexicon.nouns || morph.singular(w) != null
        val isAdj = w in lexicon.adjectives
        val prevPos = prev?.pos

        // Nominal context: after articles, determiners, possessives, adjectives, numbers.
        val nominalContext = prevPos == Pos.ART || prevPos == Pos.DET || prevPos == Pos.POSS || prevPos == Pos.NUM ||
            (prevPos == Pos.ADJ && prev?.lemma != "like")
        // Verbal context: after subject pronouns, modals, "to", do-support, negation.
        val verbalContext = prevPos == Pos.PRON && prev?.lower in Lexicon.SUBJECT_PRONOUNS + setOf("i'm") ||
            prevPos == Pos.MODAL || prevPos == Pos.TO || prevPos == Pos.DO || prevPos == Pos.NEG

        if (verbLemma != null && (verbalContext || (!nominalContext && !isNounWord && !isAdj))) {
            return TaggedToken(tok, Pos.VERB, verbLemma, verbForm(w, verbLemma))
        }
        if (isAdj && !(nominalContext && isNounWord && next?.isWord != true)) {
            return TaggedToken(tok, Pos.ADJ, w)
        }
        if (isNounWord) return TaggedToken(tok, Pos.NOUN, morph.singular(w) ?: w)
        if (verbLemma != null) return TaggedToken(tok, Pos.VERB, verbLemma, verbForm(w, verbLemma))
        if (w.endsWith("ly") && w.length > 4) return TaggedToken(tok, Pos.ADV, w)
        if (w in ADVERBS) return TaggedToken(tok, Pos.ADV, w)
        if (tok.text[0].isUpperCase() && !sentenceStart) return TaggedToken(tok, Pos.PROPER, w)
        return TaggedToken(tok, Pos.NOUN, morph.lemma(w))
    }

    private fun verbForm(word: String, lemma: String): VerbForm {
        if (word == lemma) return VerbForm.BASE
        if (word.endsWith("ing") && morph.ing(lemma) == word) return VerbForm.ING
        if (morph.thirdPerson(lemma) == word) return VerbForm.THIRD
        val isPast = morph.past(lemma) == word || morph.isPastForm(word)
        val isPP = morph.pastParticiple(lemma) == word || morph.isPastParticipleForm(word)
        return when {
            isPast && isPP -> VerbForm.PAST_OR_PARTICIPLE
            isPast -> VerbForm.PAST
            isPP -> VerbForm.PARTICIPLE
            word.endsWith("ing") -> VerbForm.ING
            else -> VerbForm.BASE
        }
    }

    private fun formOfAux(w: String): VerbForm = when (w) {
        "be", "have", "do" -> VerbForm.BASE
        "am", "are" -> VerbForm.BASE
        "is", "has", "does" -> VerbForm.THIRD
        "was", "were", "did", "had" -> VerbForm.PAST
        "been", "done" -> VerbForm.PARTICIPLE
        "being", "having" -> VerbForm.ING
        else -> VerbForm.BASE
    }

    companion object {
        val ADVERBS = setOf(
            "very", "really", "so", "too", "also", "just", "always", "usually", "often", "sometimes", "rarely",
            "seldom", "ever", "already", "still", "yet", "soon", "now", "then", "today", "tonight", "tomorrow",
            "yesterday", "here", "there", "again", "almost", "quite", "pretty", "rather", "maybe", "perhaps",
            "together", "alone", "abroad", "home", "away", "back", "later", "once", "twice", "much", "well", "even",
            "only", "actually", "probably", "definitely", "especially", "recently", "lately",
        )
    }
}
