// Sentence embeddings: MiniLM via ONNX Runtime, the lexical fallback, vector caches.
#pragma once

#include <memory>
#include <string>
#include <unordered_map>
#include <vector>

#include "hashing.h"
#include "nlp.h"
#include "onnx.h"
#include "platform.h"

namespace lola {

using Vec = std::vector<float>;

struct SemanticThresholds {
    double dialogAct, answerIntent, option, topic, margin;
};

class SentenceEncoder {
public:
    virtual ~SentenceEncoder() = default;
    virtual const std::string& modelId() const = 0;
    virtual int dimension() const = 0;
    virtual const SemanticThresholds& thresholds() const = 0;
    virtual Vec encode(const U& text) = 0;
};

namespace VectorMath {
double dot(const Vec& a, const Vec& b);
Vec normalize(const Vec& v);
}  // namespace VectorMath

class LexicalSentenceEncoder : public SentenceEncoder {
public:
    LexicalSentenceEncoder(std::shared_ptr<Lexicon> lexicon, std::shared_ptr<Morphology> morph) : lexicon_(std::move(lexicon)), morph_(std::move(morph)) {}
    const std::string& modelId() const override;
    int dimension() const override { return 512; }
    const SemanticThresholds& thresholds() const override;
    Vec encode(const U& text) override;

private:
    std::shared_ptr<Lexicon> lexicon_;
    std::shared_ptr<Morphology> morph_;
};

class WordPieceTokenizer {
public:
    explicit WordPieceTokenizer(const Strings& vocabLines, size_t maxLength = 128);
    std::vector<int64_t> encode(const U& text) const;

private:
    Strings basicTokenize(const U& text) const;
    std::vector<int> wordPiece(const U& word) const;
    int id(const U& token) const;

    std::unordered_map<U, int> vocab_;
    size_t maxLength_;
    int cls_, sep_, unk_;
};

class OnnxSentenceEncoder : public SentenceEncoder {
public:
    static constexpr const char* MODEL_ID = "all-MiniLM-L6-v2-qint8";
    OnnxSentenceEncoder(const std::string& modelPath, const Strings& vocabLines, int threads);
    const std::string& modelId() const override { return id_; }
    int dimension() const override { return 384; }
    const SemanticThresholds& thresholds() const override;
    Vec encode(const U& text) override;

private:
    std::unique_ptr<OnnxSession> session_;
    WordPieceTokenizer tokenizer_;
    std::string id_ = MODEL_ID;
    bool hasTokenTypes_;
};

class InMemoryEmbeddingStore {
public:
    const Vec* get(int64_t key) const {
        auto it = map_.find(key);
        return it == map_.end() ? nullptr : &it->second;
    }
    void put(int64_t key, Vec v) { map_[key] = std::move(v); }
    size_t size() const { return map_.size(); }
    const std::unordered_map<int64_t, Vec>& all() const { return map_; }

private:
    std::unordered_map<int64_t, Vec> map_;
};

int64_t embeddingKey(const std::string& modelId, const U& text);

namespace StaticEmbeddingFile {
Bytes encode(const std::string& modelId, const std::vector<std::pair<int64_t, const Vec*>>& vectors);
/** Null when the data belongs to another model or is truncated. */
std::unique_ptr<InMemoryEmbeddingStore> decode(const Bytes& bytes, const std::string& expectedModelId);
}  // namespace StaticEmbeddingFile

/**
 * Cache in front of the ONNX encoder: precomputed (read-only) vectors, then vectors computed on
 * this launch, then the model. While recording, newly computed vectors are kept for [persist].
 */
class CachingEncoder : public SentenceEncoder {
public:
    CachingEncoder(std::unique_ptr<SentenceEncoder> delegate, std::unique_ptr<InMemoryEmbeddingStore> readOnly, std::string file, bool save);
    const std::string& modelId() const override { return delegate_->modelId(); }
    int dimension() const override { return delegate_->dimension(); }
    const SemanticThresholds& thresholds() const override { return delegate_->thresholds(); }
    Vec encode(const U& text) override;
    size_t precomputed() const { return readOnly_->size(); }
    /** Stops recording and writes the cache file when vectors were computed. Returns their number. */
    int persist();

private:
    std::unique_ptr<SentenceEncoder> delegate_;
    std::unique_ptr<InMemoryEmbeddingStore> readOnly_;
    InMemoryEmbeddingStore writable_;
    std::string file_;
    bool save_;
    bool recording_ = true;
    std::vector<std::pair<U, Vec>> recent_;
};

}  // namespace lola
