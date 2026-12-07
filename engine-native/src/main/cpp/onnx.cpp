#include "onnx.h"

#include <stdexcept>

namespace lola {

bool OnnxSession::hasInput(const std::string& name) const {
    for (const auto& n : inputNames()) if (n == name) return true;
    return false;
}

}  // namespace lola

#ifdef LOLA_NO_ONNX

// Host builds for parity tests run without ONNX Runtime: the engine falls back to the lexical
// encoder and rule-based grammar, exactly like the Kotlin engine when models are disabled.
namespace lola {
std::unique_ptr<OnnxSession> openOnnxSession(const std::string&, int) {
    throw std::runtime_error("ONNX Runtime is not available in this build");
}
}  // namespace lola

#else

#include <onnxruntime_c_api.h>

namespace lola {
namespace {

const OrtApi& api() {
    static const OrtApi* a = [] {
        const OrtApi* p = OrtGetApiBase()->GetApi(ORT_API_VERSION);
        if (!p) throw std::runtime_error("libonnxruntime.so does not support ORT API version " + std::to_string(ORT_API_VERSION));
        return p;
    }();
    return *a;
}

void check(OrtStatus* status) {
    if (!status) return;
    std::string message = api().GetErrorMessage(status);
    api().ReleaseStatus(status);
    throw std::runtime_error("ONNX Runtime: " + message);
}

OrtEnv* env() {
    static OrtEnv* e = [] {
        OrtEnv* out = nullptr;
        check(api().CreateEnv(ORT_LOGGING_LEVEL_WARNING, "lolaspeak", &out));
        return out;
    }();
    return e;
}

OrtMemoryInfo* cpu() {
    static OrtMemoryInfo* m = [] {
        OrtMemoryInfo* out = nullptr;
        check(api().CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &out));
        return out;
    }();
    return m;
}

OrtAllocator* allocator() {
    static OrtAllocator* a = [] {
        OrtAllocator* out = nullptr;
        check(api().GetAllocatorWithDefaultOptions(&out));
        return out;
    }();
    return a;
}

/** Releases ORT objects on scope exit. */
struct ValueGuard {
    std::vector<OrtValue*> values;
    ~ValueGuard() {
        for (OrtValue* v : values) if (v) api().ReleaseValue(v);
    }
};

class NativeSession : public OnnxSession {
public:
    explicit NativeSession(OrtSession* s) : session_(s) {
        inputs_ = names(true);
        auto outputs = names(false);
        if (outputs.empty()) throw std::runtime_error("ONNX model has no outputs");
        firstOutput_ = outputs.front();
    }
    ~NativeSession() override {
        if (session_) api().ReleaseSession(session_);
    }

    const std::vector<std::string>& inputNames() const override { return inputs_; }

    Tensor run(const NamedTensors& inputs) override {
        ValueGuard guard;
        std::vector<const char*> names;
        for (const auto& [name, t] : inputs) {
            OrtValue* value = nullptr;
            if (t->isFloat) {
                check(api().CreateTensorWithDataAsOrtValue(cpu(), const_cast<float*>(t->floats.data()), t->floats.size() * sizeof(float),
                                                           t->shape.data(), t->shape.size(), ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &value));
            } else {
                check(api().CreateTensorWithDataAsOrtValue(cpu(), const_cast<int64_t*>(t->longs.data()), t->longs.size() * sizeof(int64_t),
                                                           t->shape.data(), t->shape.size(), ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64, &value));
            }
            guard.values.push_back(value);
            names.push_back(name.c_str());
        }
        const char* outputName = firstOutput_.c_str();
        OrtValue* output = nullptr;
        check(api().Run(session_, nullptr, names.data(), guard.values.data(), guard.values.size(), &outputName, 1, &output));
        ValueGuard outGuard;
        outGuard.values.push_back(output);
        return readFloats(output);
    }

private:
    std::vector<std::string> names(bool input) {
        size_t count = 0;
        check(input ? api().SessionGetInputCount(session_, &count) : api().SessionGetOutputCount(session_, &count));
        std::vector<std::string> out;
        for (size_t i = 0; i < count; i++) {
            char* name = nullptr;
            check(input ? api().SessionGetInputName(session_, i, allocator(), &name) : api().SessionGetOutputName(session_, i, allocator(), &name));
            out.emplace_back(name);
            check(api().AllocatorFree(allocator(), name));
        }
        return out;
    }

    static Tensor readFloats(OrtValue* value) {
        OrtTensorTypeAndShapeInfo* info = nullptr;
        check(api().GetTensorTypeAndShape(value, &info));
        std::vector<int64_t> shape;
        try {
            size_t rank = 0;
            check(api().GetDimensionsCount(info, &rank));
            shape.resize(rank);
            check(api().GetDimensions(info, shape.data(), rank));
        } catch (...) {
            api().ReleaseTensorTypeAndShapeInfo(info);
            throw;
        }
        api().ReleaseTensorTypeAndShapeInfo(info);
        int64_t count = 1;
        for (int64_t d : shape) count *= d;
        void* data = nullptr;
        check(api().GetTensorMutableData(value, &data));
        const float* f = static_cast<const float*>(data);
        return Tensor::ofFloats(std::vector<float>(f, f + count), shape);
    }

    OrtSession* session_;
    std::vector<std::string> inputs_;
    std::string firstOutput_;
};

}  // namespace

std::unique_ptr<OnnxSession> openOnnxSession(const std::string& path, int threads) {
    OrtSessionOptions* options = nullptr;
    check(api().CreateSessionOptions(&options));
    OrtSession* session = nullptr;
    try {
        check(api().SetSessionGraphOptimizationLevel(options, ORT_ENABLE_ALL));
        check(api().SetIntraOpNumThreads(options, threads));
        check(api().SetInterOpNumThreads(options, 1));
        check(api().CreateSession(env(), path.c_str(), options, &session));
    } catch (...) {
        api().ReleaseSessionOptions(options);
        throw;
    }
    api().ReleaseSessionOptions(options);
    return std::make_unique<NativeSession>(session);
}

}  // namespace lola

#endif
