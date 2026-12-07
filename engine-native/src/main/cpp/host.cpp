#include "host.h"

#include <exception>

namespace lola {

namespace {

constexpr const char* CACHE_FILE = "embeddings_cache.lse";
constexpr const char* STATIC_FILE = "static_embeddings.lse";
constexpr const char* MODEL_FILE = "minilm_l6_v2_qint8.onnx";
constexpr const char* VOCAB_FILE = "vocab.txt";

/** Lines of a text file (Kotlin lines(): \r\n, \n or \r), without the empty element after a final newline. */
Strings readLines(const std::string& path) {
    U text = fromUtf8(readTextFile(path));
    Strings out;
    U cur;
    for (size_t i = 0; i < text.size(); i++) {
        char16_t c = text[i];
        if (c == u'\r' || c == u'\n') {
            out.push_back(cur);
            cur.clear();
            if (c == u'\r' && i + 1 < text.size() && text[i + 1] == u'\n') i++;
        } else {
            cur.push_back(c);
        }
    }
    out.push_back(cur);
    if (!out.empty() && out.back().empty()) out.pop_back();
    return out;
}

bool bln(const J& j, const char* key, bool def) {
    auto it = j.find(key);
    return it == j.end() || it->is_null() ? def : it->get<bool>();
}
int integer(const J& j, const char* key, int def) {
    auto it = j.find(key);
    return it == j.end() || it->is_null() ? def : it->get<int>();
}
const J& field(const J& j, const char* key) {
    auto it = j.find(key);
    if (it == j.end()) throw std::runtime_error(std::string("Field '") + key + "' is required");
    return *it;
}

J nullable(const std::optional<std::string>& s) { return s ? J(*s) : J(nullptr); }

std::string dump(const J& j) { return j.dump(-1, ' ', false, J::error_handler_t::replace); }

std::string describe(const std::exception& e) { return e.what(); }

}  // namespace

std::string EngineHost::errorJson(const std::string& message) {
    J j = J::object();
    j["result"] = nullptr;
    j["error"] = message;
    return dump(j);
}

std::unique_ptr<EngineHost> EngineHost::create(const std::string& configJson) {
    const J config = J::parse(configJson);
    const std::string contentDir = field(config, "contentDir").get<std::string>();
    const std::string modelsDir = field(config, "modelsDir").get<std::string>();
    const std::string cacheDir = field(config, "cacheDir").get<std::string>();
    const int threads = integer(config, "threads", 2);
    const bool semanticModel = bln(config, "semanticModel", true);
    const bool grammarModel = bln(config, "grammarModel", true);
    auto model = [&](const char* name) { return joinPath(modelsDir, name); };

    const int64_t t0 = monotonicMillis();
    std::unique_ptr<EngineHost> host(new EngineHost());
    host->content_ = ContentBundle::load(contentDir);
    Strings problems = host->content_->validate();

    std::optional<std::string> grammarError;
    if (grammarModel) {
        try {
            Strings vocab = readLines(model(OnnxT5GrammarModel::VOCAB_FILE));
            auto g = std::make_unique<OnnxT5GrammarModel>(model(OnnxT5GrammarModel::ENCODER_FILE), model(OnnxT5GrammarModel::DECODER_FILE),
                                                          vocab, threads);
            try {
                g->correct(u"I like to swimming");  // warm-up
            } catch (...) {
            }
            host->grammar_ = std::move(g);
        } catch (const std::exception& e) {
            grammarError = describe(e);
        }
    }

    std::optional<std::string> semanticError;
    int precomputed = 0;
    int computed = 0;
    CachingEncoder* caching = nullptr;
    try {
        if (!semanticModel) throw std::runtime_error("disabled");
        auto onnx = std::make_unique<OnnxSentenceEncoder>(model(MODEL_FILE), readLines(model(VOCAB_FILE)), threads);
        std::unique_ptr<InMemoryEmbeddingStore> shipped;
        if (auto bytes = readBytesFile(model(STATIC_FILE))) shipped = StaticEmbeddingFile::decode(*bytes, onnx->modelId());
        const std::string cacheFile = joinPath(cacheDir, CACHE_FILE);
        std::unique_ptr<InMemoryEmbeddingStore> cached;
        if (!shipped) {
            if (auto bytes = readBytesFile(cacheFile)) cached = StaticEmbeddingFile::decode(*bytes, onnx->modelId());
        }
        const bool save = !shipped;
        std::unique_ptr<InMemoryEmbeddingStore> readOnly =
            shipped ? std::move(shipped) : cached ? std::move(cached) : std::make_unique<InMemoryEmbeddingStore>();
        precomputed = static_cast<int>(readOnly->size());
        auto enc = std::make_unique<CachingEncoder>(std::move(onnx), std::move(readOnly), cacheFile, save);
        caching = enc.get();
        host->encoder_ = std::move(enc);
    } catch (const std::exception& e) {
        semanticError = describe(e);
        auto lexicon = std::make_shared<Lexicon>(host->content_->lexicon);
        auto morph = std::make_shared<Morphology>(*lexicon);
        host->encoder_ = std::make_unique<LexicalSentenceEncoder>(lexicon, morph);
    }

    // Encodes any missing static texts (intent examples, topics).
    host->engine_ = std::make_unique<ConversationEngine>(*host->content_, host->encoder_.get(), host->grammar_.get());
    if (caching) computed = caching->persist();

    J info = J::object();
    info["implementation"] = "c++";
    info["semantic"] = caching != nullptr;
    info["loadMillis"] = monotonicMillis() - t0;
    info["precomputedVectors"] = precomputed;
    info["computedVectors"] = computed;
    info["grammarModel"] = host->grammar_ ? J(host->grammar_->modelId()) : J(nullptr);
    J probs = J::array();
    for (const auto& p : problems) probs.push_back(toUtf8(p));
    info["contentProblems"] = std::move(probs);
    info["semanticError"] = nullable(semanticError);
    info["grammarError"] = nullable(grammarError);
    host->info_ = std::move(info);
    return host;
}

std::string EngineHost::infoJson() const { return dump(info_); }

std::string EngineHost::start(const std::string& requestJson) {
    try {
        const J r = J::parse(requestJson);
        SessionParams params = sessionParamsFromJson(field(r, "params"));
        LearnerContext ctx = learnerContextFromJson(field(r, "ctx"));
        TurnResult result = engine_->startSession(params, ctx);
        J j = J::object();
        j["result"] = toJson(result);
        j["error"] = nullptr;
        return dump(j);
    } catch (const std::exception& e) {
        return errorJson(describe(e));
    } catch (...) {
        return errorJson("unknown error");
    }
}

std::string EngineHost::respond(const std::string& requestJson) {
    try {
        const J r = J::parse(requestJson);
        SessionState state = sessionStateFromJson(field(r, "state"));
        U text = us(field(r, "text"));
        LearnerContext ctx = learnerContextFromJson(field(r, "ctx"));
        TurnResult result = engine_->respond(state, text, ctx);
        J j = J::object();
        j["result"] = toJson(result);
        j["error"] = nullptr;
        return dump(j);
    } catch (const std::exception& e) {
        return errorJson(describe(e));
    } catch (...) {
        return errorJson("unknown error");
    }
}

}  // namespace lola
