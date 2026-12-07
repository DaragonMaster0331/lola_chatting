// ONNX Runtime through its C API (libonnxruntime.so, no Java/AAR layer).
#pragma once

#include <cstdint>
#include <memory>
#include <string>
#include <utility>
#include <vector>

namespace lola {

/** A dense row-major tensor holding int64 or float32 data. */
struct Tensor {
    std::vector<int64_t> shape;
    std::vector<int64_t> longs;
    std::vector<float> floats;
    bool isFloat = false;

    static Tensor ofLongs(std::vector<int64_t> data, std::vector<int64_t> shape) {
        Tensor t;
        t.longs = std::move(data);
        t.shape = std::move(shape);
        return t;
    }
    static Tensor ofFloats(std::vector<float> data, std::vector<int64_t> shape) {
        Tensor t;
        t.floats = std::move(data);
        t.shape = std::move(shape);
        t.isFloat = true;
        return t;
    }
};

using NamedTensors = std::vector<std::pair<std::string, const Tensor*>>;

/** One loaded model. Not thread-safe: callers serialize access. */
class OnnxSession {
public:
    virtual ~OnnxSession() = default;
    virtual const std::vector<std::string>& inputNames() const = 0;
    bool hasInput(const std::string& name) const;
    /** Runs the model and returns its first output (float32). */
    virtual Tensor run(const NamedTensors& inputs) = 0;
};

/** Opens [path] with full graph optimization and [threads] intra-op threads; throws on failure. */
std::unique_ptr<OnnxSession> openOnnxSession(const std::string& path, int threads);

}  // namespace lola
