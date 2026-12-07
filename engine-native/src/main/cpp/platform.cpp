#include "platform.h"

#include <chrono>
#include <cstdio>
#include <stdexcept>

namespace lola {

static std::optional<std::string> readAll(const std::string& path) {
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return std::nullopt;
    std::string out;
    char buf[65536];
    size_t n;
    while ((n = std::fread(buf, 1, sizeof buf, f)) > 0) out.append(buf, n);
    bool failed = std::ferror(f) != 0;
    std::fclose(f);
    if (failed) return std::nullopt;
    return out;
}

std::string readTextFile(const std::string& path) {
    auto s = readAll(path);
    if (!s) throw std::runtime_error("Cannot read " + path);
    return *s;
}

std::optional<Bytes> readBytesFile(const std::string& path) {
    auto s = readAll(path);
    if (!s) return std::nullopt;
    return Bytes(s->begin(), s->end());
}

bool writeBytesFile(const std::string& path, const Bytes& bytes) {
    std::string tmp = path + ".tmp";
    FILE* f = std::fopen(tmp.c_str(), "wb");
    if (!f) return false;
    bool ok = bytes.empty() || std::fwrite(bytes.data(), 1, bytes.size(), f) == bytes.size();
    ok = std::fclose(f) == 0 && ok;
    if (!ok) {
        std::remove(tmp.c_str());
        return false;
    }
    std::remove(path.c_str());  // Windows (host tests) cannot rename over an existing file
    if (std::rename(tmp.c_str(), path.c_str()) != 0) {
        std::remove(tmp.c_str());
        return false;
    }
    return true;
}

int64_t monotonicMillis() {
    using namespace std::chrono;
    return duration_cast<milliseconds>(steady_clock::now().time_since_epoch()).count();
}

std::string joinPath(const std::string& dir, const std::string& name) {
    return !dir.empty() && dir.back() == '/' ? dir + name : dir + "/" + name;
}

}  // namespace lola
