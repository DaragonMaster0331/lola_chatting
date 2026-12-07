// Plain files and a clock, the only platform services the engine needs.
#pragma once

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace lola {

using Bytes = std::vector<uint8_t>;

/** Reads a whole file; throws std::runtime_error when it is missing. */
std::string readTextFile(const std::string& path);
std::optional<Bytes> readBytesFile(const std::string& path);
/** Writes through a temp file + rename. False on failure. */
bool writeBytesFile(const std::string& path, const Bytes& bytes);
int64_t monotonicMillis();
std::string joinPath(const std::string& dir, const std::string& name);

}  // namespace lola
