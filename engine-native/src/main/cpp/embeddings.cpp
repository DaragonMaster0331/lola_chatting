#include "embeddings.h"

#include <cmath>
#include <cstring>
#include <stdexcept>

namespace lola {

// ================================================================== vector math

namespace VectorMath {

double dot(const Vec& a, const Vec& b) {
    double d = 0;
    for (size_t i = 0; i < a.size(); i++) {
        float p = a[i] * b[i];  // float product, then widened (as Kotlin Float * Float)
        d += p;
    }
    return d;
}

Vec normalize(const Vec& v) {
    double n = 0;
    for (float x : v) {
        float sq = x * x;
        n += sq;
    }
    n = std::sqrt(n);
    if (n == 0.0) return v;
    Vec out(v.size());
    for (size_t i = 0; i < v.size(); i++) out[i] = static_cast<float>(v[i] / n);
    return out;
}

}  // namespace VectorMath

// ================================================================== lexical encoder

const std::string& LexicalSentenceEncoder::modelId() const {
    static const std::string id = "lexical-hash-v1";
    return id;
}

const SemanticThresholds& LexicalSentenceEncoder::thresholds() const {
    static const SemanticThresholds t{0.62, 0.40, 0.30, 0.22, 0.04};
    return t;
}

Vec LexicalSentenceEncoder::encode(const U& text) {
    const int dim = dimension();
    Vec v(static_cast<size_t>(dim), 0.0f);
    Strings words = Tokenizer::words(text);
    Strings lemmas;
    for (const auto& w : words) lemmas.push_back(morph_->lemma(w));
    auto add = [&](const U& feature, float weight) {
        int64_t h = fnv64(feature);
        size_t idx = static_cast<size_t>((static_cast<uint64_t>(h) >> 1) % static_cast<uint64_t>(dim));
        v[idx] += (h & 1) == 0 ? weight : -weight;
    };
    for (size_t i = 0; i < lemmas.size(); i++) {
        const U& l = lemmas[i];
        bool stop = lexicon_->isStopword(l);
        float w = stop ? 0.35f : 1.0f;
        add(u"w:" + l, w);
        if (i > 0) add(u"b:" + lemmas[i - 1] + u"_" + l, 0.5f * w);
        if (l.size() > 3 && !stop) {
            U padded = u"^" + l + u"$";
            for (size_t j = 0; j + 3 <= padded.size(); j++) add(u"c:" + padded.substr(j, 3), 0.25f);
        }
    }
    return VectorMath::normalize(v);
}

// ================================================================== WordPiece

WordPieceTokenizer::WordPieceTokenizer(const Strings& vocabLines, size_t maxLength) : maxLength_(maxLength) {
    for (size_t i = 0; i < vocabLines.size(); i++) vocab_[vocabLines[i]] = static_cast<int>(i);
    cls_ = id(u"[CLS]");
    sep_ = id(u"[SEP]");
    unk_ = id(u"[UNK]");
    id(u"[PAD]");
}

int WordPieceTokenizer::id(const U& token) const {
    auto it = vocab_.find(token);
    if (it == vocab_.end()) throw std::runtime_error("Token " + toUtf8(token) + " missing from vocabulary");
    return it->second;
}

static bool isCjk(int cp) { return (cp >= 0x4E00 && cp <= 0x9FFF) || (cp >= 0x3400 && cp <= 0x4DBF) || (cp >= 0xF900 && cp <= 0xFAFF); }

static bool isBertPunctuation(char16_t ch) {
    int c = ch;
    if ((c >= 33 && c <= 47) || (c >= 58 && c <= 64) || (c >= 91 && c <= 96) || (c >= 123 && c <= 126)) return true;
    return isPunctuationCategory(ch);
}

Strings WordPieceTokenizer::basicTokenize(const U& text) const {
    U cleaned;
    for (char16_t ch : text) {
        if (ch == 0 || ch == 0xFFFD || (isIsoControl(ch) && ch != '\t' && ch != '\n' && ch != '\r')) continue;
        if (isWhitespace(ch)) cleaned.push_back(' ');
        else if (isCjk(ch)) { cleaned.push_back(' '); cleaned.push_back(ch); cleaned.push_back(' '); }
        else cleaned.push_back(ch);
    }
    U lowered = stripAccents(lower(cleaned));
    Strings out;
    for (const auto& raw : split(lowered, u" ")) {
        if (raw.empty()) continue;
        U sb;
        for (char16_t ch : raw) {
            if (isBertPunctuation(ch)) {
                if (!sb.empty()) { out.push_back(sb); sb.clear(); }
                out.push_back(U(1, ch));
            } else {
                sb.push_back(ch);
            }
        }
        if (!sb.empty()) out.push_back(sb);
    }
    return out;
}

std::vector<int> WordPieceTokenizer::wordPiece(const U& word) const {
    if (word.size() > 100) return {unk_};
    std::vector<int> pieces;
    size_t start = 0;
    while (start < word.size()) {
        size_t end = word.size();
        int found = -1;
        while (start < end) {
            U sub = (start > 0 ? U(u"##") : U()) + word.substr(start, end - start);
            auto it = vocab_.find(sub);
            if (it != vocab_.end()) { found = it->second; break; }
            end--;
        }
        if (found < 0) return {unk_};
        pieces.push_back(found);
        start = end;
    }
    return pieces;
}

std::vector<int64_t> WordPieceTokenizer::encode(const U& text) const {
    std::vector<int64_t> ids{cls_};
    bool full = false;
    for (const auto& word : basicTokenize(text)) {
        for (int piece : wordPiece(word)) {
            if (ids.size() >= maxLength_ - 1) { full = true; break; }
            ids.push_back(piece);
        }
        if (full) break;
    }
    ids.push_back(sep_);
    return ids;
}

// ================================================================== ONNX encoder

OnnxSentenceEncoder::OnnxSentenceEncoder(const std::string& modelPath, const Strings& vocabLines, int threads)
    : session_(openOnnxSession(modelPath, threads)), tokenizer_(vocabLines) {
    hasTokenTypes_ = session_->hasInput("token_type_ids");
}

const SemanticThresholds& OnnxSentenceEncoder::thresholds() const {
    static const SemanticThresholds t{0.72, 0.55, 0.45, 0.40, 0.03};
    return t;
}

Vec OnnxSentenceEncoder::encode(const U& text) {
    std::vector<int64_t> ids = tokenizer_.encode(text);
    int64_t n = static_cast<int64_t>(ids.size());
    Tensor inputIds = Tensor::ofLongs(ids, {1, n});
    Tensor mask = Tensor::ofLongs(std::vector<int64_t>(ids.size(), 1), {1, n});
    Tensor types = Tensor::ofLongs(std::vector<int64_t>(ids.size(), 0), {1, n});
    NamedTensors inputs{{"input_ids", &inputIds}, {"attention_mask", &mask}};
    if (hasTokenTypes_) inputs.emplace_back("token_type_ids", &types);
    Tensor out = session_->run(inputs);
    if (out.shape.size() < 3) throw std::runtime_error("Unexpected encoder output shape");
    size_t tokens = static_cast<size_t>(out.shape[1]);
    size_t dim = static_cast<size_t>(out.shape[2]);
    Vec pooled(dim, 0.0f);
    int count = 0;
    for (size_t t = 0; t < tokens; t++) {
        if (mask.longs[t] == 0) continue;
        count++;
        size_t base = t * dim;
        for (size_t d = 0; d < dim; d++) pooled[d] += out.floats[base + d];
    }
    for (size_t d = 0; d < dim; d++) pooled[d] /= static_cast<float>(std::max(count, 1));
    return VectorMath::normalize(pooled);
}

// ================================================================== stores

int64_t embeddingKey(const std::string& modelId, const U& text) {
    return fnv64(fromUtf8(modelId) + U(1, u'\0') + lower(trim(text)));
}

namespace StaticEmbeddingFile {

static const int32_t MAGIC = 0x4C534531;  // "LSE1"

static uint32_t floatBits(float f) {
    uint32_t b;
    std::memcpy(&b, &f, 4);
    return b;
}

static float bitsFloat(uint32_t b) {
    float f;
    std::memcpy(&f, &b, 4);
    return f;
}

Bytes encode(const std::string& modelId, const std::vector<std::pair<int64_t, const Vec*>>& vectors) {
    size_t dim = vectors.empty() ? 0 : vectors.front().second->size();
    Bytes out;
    out.reserve(4 + 2 + modelId.size() + 8 + vectors.size() * (8 + 4 + dim));
    auto byte = [&](uint32_t v) { out.push_back(static_cast<uint8_t>(v & 0xFF)); };
    auto i32 = [&](uint32_t v) { byte(v >> 24); byte(v >> 16); byte(v >> 8); byte(v); };
    i32(static_cast<uint32_t>(MAGIC));
    byte(static_cast<uint32_t>(modelId.size()) >> 8);
    byte(static_cast<uint32_t>(modelId.size()));
    out.insert(out.end(), modelId.begin(), modelId.end());
    i32(static_cast<uint32_t>(dim));
    i32(static_cast<uint32_t>(vectors.size()));
    for (const auto& [key, v] : vectors) {
        uint64_t k = static_cast<uint64_t>(key);
        i32(static_cast<uint32_t>(k >> 32));
        i32(static_cast<uint32_t>(k));
        float maxAbs = 1e-6f;
        for (float x : *v) maxAbs = std::max(maxAbs, std::fabs(x));
        i32(floatBits(maxAbs));
        for (size_t i = 0; i < dim; i++) {
            float scaled = (*v)[i] / maxAbs * 127.0f;
            int q = static_cast<int>(std::floor(static_cast<double>(scaled) + 0.5));  // Math.round(float)
            q = std::min(127, std::max(-127, q));
            byte(static_cast<uint32_t>(static_cast<int8_t>(q)) & 0xFF);
        }
    }
    return out;
}

std::unique_ptr<InMemoryEmbeddingStore> decode(const Bytes& bytes, const std::string& expectedModelId) {
    size_t pos = 0;
    auto need = [&](size_t n) { return pos + n <= bytes.size(); };
    auto u8 = [&]() { return static_cast<uint32_t>(bytes[pos++]); };
    auto i32 = [&]() { uint32_t v = u8() << 24; v |= u8() << 16; v |= u8() << 8; v |= u8(); return v; };
    if (!need(6) || static_cast<int32_t>(i32()) != MAGIC) return nullptr;
    size_t idLen = (u8() << 8) | u8();
    if (!need(idLen)) return nullptr;
    std::string model(bytes.begin() + static_cast<std::ptrdiff_t>(pos), bytes.begin() + static_cast<std::ptrdiff_t>(pos + idLen));
    pos += idLen;
    if (model != expectedModelId) return nullptr;
    if (!need(8)) return nullptr;
    uint32_t dim = i32();
    uint32_t count = i32();
    auto store = std::make_unique<InMemoryEmbeddingStore>();
    for (uint32_t c = 0; c < count; c++) {
        if (!need(12 + dim)) return nullptr;
        uint64_t hi = i32();
        uint64_t lo = i32();
        int64_t key = static_cast<int64_t>((hi << 32) | lo);
        float scale = bitsFloat(i32());
        Vec v(dim);
        for (uint32_t i = 0; i < dim; i++) {
            int8_t b = static_cast<int8_t>(bytes[pos++]);
            v[i] = static_cast<float>(b) * scale / 127.0f;
        }
        store->put(key, std::move(v));
    }
    return store;
}

}  // namespace StaticEmbeddingFile

CachingEncoder::CachingEncoder(std::unique_ptr<SentenceEncoder> delegate, std::unique_ptr<InMemoryEmbeddingStore> readOnly, std::string file, bool save)
    : delegate_(std::move(delegate)), readOnly_(std::move(readOnly)), file_(std::move(file)), save_(save) {}

Vec CachingEncoder::encode(const U& text) {
    for (size_t i = 0; i < recent_.size(); i++) {
        if (recent_[i].first == text) {
            auto hit = std::move(recent_[i]);
            recent_.erase(recent_.begin() + static_cast<std::ptrdiff_t>(i));
            recent_.push_back(std::move(hit));
            return recent_.back().second;
        }
    }
    int64_t key = embeddingKey(delegate_->modelId(), text);
    Vec vec;
    if (const Vec* r = readOnly_->get(key)) vec = *r;
    else if (const Vec* w = writable_.get(key)) vec = *w;
    else {
        vec = delegate_->encode(text);
        if (recording_) writable_.put(key, vec);
    }
    recent_.emplace_back(text, vec);
    if (recent_.size() > 256) recent_.erase(recent_.begin());
    return vec;
}

int CachingEncoder::persist() {
    recording_ = false;
    int computed = static_cast<int>(writable_.size());
    if (save_ && computed > 0) {
        std::vector<std::pair<int64_t, const Vec*>> all;
        for (const auto& [k, v] : readOnly_->all()) all.emplace_back(k, &v);
        for (const auto& [k, v] : writable_.all()) if (!readOnly_->get(k)) all.emplace_back(k, &v);
        writeBytesFile(file_, StaticEmbeddingFile::encode(delegate_->modelId(), all));
    }
    return computed;
}

}  // namespace lola
