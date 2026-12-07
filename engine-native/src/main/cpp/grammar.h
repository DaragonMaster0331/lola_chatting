// Rule-based grammar checking, the T5 neural corrector and turning its rewrites into explainable edits.
#pragma once

#include "nlp.h"
#include "onnx.h"

namespace lola {

class GrammarChecker {
public:
    GrammarChecker(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph);
    std::optional<GrammarCorrection> check(const U& text, const GrammarPolicy& policy = GrammarPolicy()) const;
    U polish(const U& sentence) const;

    struct Edit {
        int from, to;
        U replacement, ruleId;
        double confidence;
        bool minor = false;
        std::vector<std::pair<U, U>> vars;
    };
    enum class Person { FIRST, THIRD, PLURAL };

private:
    using Tags = std::vector<TaggedToken>;
    using Edits = std::vector<Edit>;

    U correctSentence(const U& sentence, const GrammarPolicy& policy, std::vector<GrammarIssue>& issues) const;
    U resolveMacros(const U& s) const;
    U applyEdits(const U& s, const GrammarPolicy& policy, std::vector<GrammarIssue>& issues, bool articles) const;
    GrammarIssue makeIssue(const U& ruleId, const U& original, const U& replacement, double confidence, bool minor, const Opt& note,
                           const std::vector<std::pair<U, U>>& vars) const;
    Edits tokenRules(const Tags& t, const U& low) const;
    Edits articleAgreement(const Tags& t) const;
    std::optional<Person> subjectPerson(const Tags& t, int i) const;
    std::optional<int> verbAfter(const Tags& t, int i, bool allowNever = true) const;
    void pastTense(const Tags& t, int i, Person person, const U& marker, Edits& edits) const;
    void agreement(const Tags& t, int i, Person person, bool pronoun, Edits& edits) const;
    void beAgreement(const Tags& t, int i, Person person, Edits& edits) const;
    void missingBe(const Tags& t, int i, Person person, bool past, Edits& edits) const;
    void beWithVerb(const Tags& t, int i, Person person, Edits& edits) const;
    bool isVerbBaseCandidate(const TaggedToken* tok) const;
    void verbComplement(const Tags& t, int i, Edits& edits) const;
    void modalBase(const Tags& t, int i, Edits& edits) const;
    void doBase(const Tags& t, int i, Edits& edits) const;
    void haveParticiple(const Tags& t, int i, Edits& edits) const;
    void presentPerfectFinished(const Tags& t, int i, const U& marker, Edits& edits) const;
    std::optional<std::pair<int, int>> nounPhraseStart(const Tags& t, int from) const;
    void missingArticleAfterBe(const Tags& t, int i, Person person, Edits& edits) const;
    void missingArticleAfterHave(const Tags& t, int i, Edits& edits) const;
    void pluralAfterQuantifier(const Tags& t, int i, Edits& edits) const;
    void uncountablePlural(const Tags& t, int i, Edits& edits) const;
    void doubleComparative(const Tags& t, int i, Edits& edits) const;
    Opt comparativeBase(const U& w) const;
    void doubleNegative(const Tags& t, Edits& edits) const;
    void questionWordOrder(const Tags& t, const U& low, Edits& edits) const;

    const Lexicon& lexicon_;
    const Morphology& morph_;
    PosTagger tagger_;
    const std::unordered_map<U, const GrammarRuleDef*>& rules_;
    std::vector<std::pair<const ErrorPatternDef*, std::unique_ptr<Rx>>> patterns_;
    USet properWords_;
};

/** A neural grammar corrector: rewrites one sentence (or nothing on failure). */
class GrammarModel {
public:
    virtual ~GrammarModel() = default;
    virtual const std::string& modelId() const = 0;
    virtual Opt correct(const U& sentence) = 0;
    virtual bool canRead(const U& word) = 0;
};

class SentencePieceTokenizer {
public:
    static constexpr int PAD = 0, EOS = 1, UNK = 2;
    explicit SentencePieceTokenizer(const Strings& lines);
    std::vector<int64_t> encode(const U& text) const;
    bool canEncode(const U& text) const;
    U decode(const std::vector<int64_t>& ids) const;

private:
    void segment(const U& word, std::vector<int64_t>& out) const;
    static bool special(int i) { return i == PAD || i == EOS || i == UNK; }

    Strings pieces_;
    std::vector<double> scores_;
    std::unordered_map<U, int> ids_;
    size_t maxPieceLength_ = 1;
    double unkScore_ = 0;
};

class OnnxT5GrammarModel : public GrammarModel {
public:
    static constexpr const char* MODEL_ID = "gec-t5-small-int8";
    static constexpr const char* ENCODER_FILE = "gec_t5_small_encoder_int8.onnx";
    static constexpr const char* DECODER_FILE = "gec_t5_small_decoder_int8.onnx";
    static constexpr const char* VOCAB_FILE = "gec_spiece.tsv";

    OnnxT5GrammarModel(const std::string& encoderPath, const std::string& decoderPath, const Strings& vocabLines, int threads);
    const std::string& modelId() const override { return id_; }
    Opt correct(const U& sentence) override;
    bool canRead(const U& word) override { return tokenizer_.canEncode(word); }

private:
    std::optional<std::vector<int64_t>> generate(const Tensor& hidden, const Tensor& attention, int maxNew);

    std::unique_ptr<OnnxSession> encoder_, decoder_;
    SentencePieceTokenizer tokenizer_;
    std::string id_ = MODEL_ID;
};

class ModelCorrectionBuilder {
public:
    ModelCorrectionBuilder(const ContentBundle& content, const Lexicon& lexicon, const Morphology& morph, std::function<U(const U&)> polish);
    std::optional<GrammarCorrection> build(const U& original, const U& rewrite, const GrammarPolicy& policy,
                                           const std::function<bool(const U&)>& encodable, const USet& protectedWords) const;
    static int editDistance(const U& x, const U& y);

    struct Tok {
        U text;
        int start, end;
        U lower;
        bool isWord;
    };
    struct Hunk {
        int aFrom, aTo, bFrom, bTo;
        bool operator==(const Hunk& o) const { return aFrom == o.aFrom && aTo == o.aTo && bFrom == o.bFrom && bTo == o.bTo; }
    };
    struct Change {
        Hunk hunk;
        U ruleId;
        bool minor;
        double confidence;
        int size;
        bool operator==(const Change& o) const {
            return hunk == o.hunk && ruleId == o.ruleId && minor == o.minor && confidence == o.confidence && size == o.size;
        }
    };

private:
    using Toks = std::vector<Tok>;
    Toks tokens(const U& s) const;
    std::vector<Hunk> align(const Toks& a, const Toks& b) const;
    std::vector<Hunk> mergeMoves(std::vector<Hunk> hunks, const Toks& a, const Toks& b) const;
    std::optional<Change> judge(const Hunk& h, const Toks& a, const Toks& b, const std::function<bool(const U&)>& encodable,
                                const USet& protectedWords) const;
    bool sentenceStart(const Toks& a, int k) const;
    U classify(const Strings& aw, const Strings& bw) const;
    bool known(const U& w) const;
    U apply(const U& original, const U& rewrite, const Toks& a, const Toks& b, std::vector<Hunk> hunks) const;
    GrammarIssue issue(const Change& c, const U& original, const U& rewrite, const Toks& a, const Toks& b) const;

    const Lexicon& lexicon_;
    const Morphology& morph_;
    std::function<U(const U&)> polish_;
    const std::unordered_map<U, const GrammarRuleDef*>& rules_;
};

}  // namespace lola
