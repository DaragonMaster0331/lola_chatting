// Host test driver for the C++ engine (built without ONNX Runtime).
//
//   engine_cli            (the first stdin line is the EngineConfig JSON)
//   engine_cli <configJson>
//
// Then reads one command per line on stdin and answers with one JSON line on stdout:
//   info               -> EngineInfo
//   start <json>       -> EngineResponse for a StartRequest
//   respond <json>     -> EngineResponse for a RespondRequest
// The Kotlin parity test drives it with the same requests it sends to the Kotlin engine.

#include <iostream>
#include <string>

#include "host.h"

int main(int argc, char** argv) {
    std::ios::sync_with_stdio(false);
    std::string config;
    if (argc >= 2) {
        config = argv[1];
    } else if (!std::getline(std::cin, config)) {
        std::cerr << "usage: engine_cli [configJson]\n";
        return 2;
    }
    if (!config.empty() && config.back() == '\r') config.pop_back();
    std::unique_ptr<lola::EngineHost> host;
    try {
        host = lola::EngineHost::create(config);
    } catch (const std::exception& e) {
        std::cerr << "create failed: " << e.what() << "\n";
        return 1;
    }
    std::string line;
    while (std::getline(std::cin, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty()) continue;
        std::string out;
        if (line == "info") out = host->infoJson();
        else if (line.rfind("start ", 0) == 0) out = host->start(line.substr(6));
        else if (line.rfind("respond ", 0) == 0) out = host->respond(line.substr(8));
        else if (line == "quit") break;
        else out = lola::EngineHost::errorJson("unknown command");
        std::cout << out << '\n' << std::flush;
    }
    return 0;
}
