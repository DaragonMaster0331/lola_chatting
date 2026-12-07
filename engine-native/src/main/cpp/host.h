// The engine behind the JSON protocol (EngineProtocol.kt): what libengine.so exposes over JNI.
#pragma once

#include <memory>
#include <string>

#include "conversation.h"

namespace lola {

class EngineHost {
public:
    /** Loads content and models as described by an EngineConfig JSON (UTF-8). Throws on failure. */
    static std::unique_ptr<EngineHost> create(const std::string& configJson);

    /** All strings are UTF-8 JSON. start/respond never throw: errors become {"result":null,"error":...}. */
    std::string infoJson() const;
    std::string start(const std::string& requestJson);
    std::string respond(const std::string& requestJson);

    static std::string errorJson(const std::string& message);

private:
    EngineHost() = default;

    std::unique_ptr<ContentBundle> content_;
    std::unique_ptr<GrammarModel> grammar_;
    std::unique_ptr<SentenceEncoder> encoder_;
    std::unique_ptr<ConversationEngine> engine_;  // declared last: destroyed first
    J info_;
};

}  // namespace lola
