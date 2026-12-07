// JNI entry points of libengine.so for com.lolaspeak.tutor.data.engine.NativeEngine.
// Strings cross as UTF-16 (GetStringChars / NewString), so any text survives unchanged.
// No C++ exception may escape into the JVM: every entry point catches everything.

#include <jni.h>

#include <mutex>
#include <unordered_map>

#include "host.h"

using lola::EngineHost;

namespace {

std::mutex gLock;
std::unordered_map<jlong, std::unique_ptr<EngineHost>> gHosts;
jlong gNextHandle = 1;
std::optional<std::string> gLastError;

std::string read(JNIEnv* env, jstring s) {
    if (!s) return std::string();
    const jsize len = env->GetStringLength(s);
    const jchar* chars = env->GetStringChars(s, nullptr);
    if (!chars) return std::string();
    lola::U text(reinterpret_cast<const char16_t*>(chars), static_cast<size_t>(len));
    env->ReleaseStringChars(s, chars);
    return lola::toUtf8(text);
}

jstring make(JNIEnv* env, const std::string& utf8) {
    lola::U text = lola::fromUtf8(utf8);
    return env->NewString(reinterpret_cast<const jchar*>(text.data()), static_cast<jsize>(text.size()));
}

EngineHost* find(jlong handle) {
    auto it = gHosts.find(handle);
    return it == gHosts.end() ? nullptr : it->second.get();
}

template <class F>
jstring call(JNIEnv* env, jlong handle, F f) {
    std::string out;
    try {
        // One call at a time: the engine's caches are not thread-safe.
        std::lock_guard<std::mutex> g(gLock);
        EngineHost* host = find(handle);
        out = host ? f(*host) : EngineHost::errorJson("Unknown engine handle " + std::to_string(handle));
    } catch (const std::exception& e) {
        out = EngineHost::errorJson(e.what());
    } catch (...) {
        out = EngineHost::errorJson("unknown error");
    }
    return make(env, out);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeCreate(JNIEnv* env, jclass, jstring config) {
    try {
        auto host = EngineHost::create(read(env, config));
        std::lock_guard<std::mutex> g(gLock);
        jlong handle = gNextHandle++;
        gHosts[handle] = std::move(host);
        gLastError.reset();
        return handle;
    } catch (const std::exception& e) {
        std::lock_guard<std::mutex> g(gLock);
        gLastError = e.what();
    } catch (...) {
        std::lock_guard<std::mutex> g(gLock);
        gLastError = "unknown error";
    }
    return 0;
}

JNIEXPORT jstring JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeLastError(JNIEnv* env, jclass) {
    std::optional<std::string> e;
    {
        std::lock_guard<std::mutex> g(gLock);
        e = gLastError;
    }
    return e ? make(env, *e) : nullptr;
}

JNIEXPORT jstring JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeInfo(JNIEnv* env, jclass, jlong handle) {
    std::string out = "{}";
    try {
        std::lock_guard<std::mutex> g(gLock);
        if (EngineHost* host = find(handle)) out = host->infoJson();
    } catch (...) {
    }
    return make(env, out);
}

JNIEXPORT jstring JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeStart(JNIEnv* env, jclass, jlong handle, jstring request) {
    std::string req = read(env, request);
    return call(env, handle, [&](EngineHost& h) { return h.start(req); });
}

JNIEXPORT jstring JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeRespond(JNIEnv* env, jclass, jlong handle, jstring request) {
    std::string req = read(env, request);
    return call(env, handle, [&](EngineHost& h) { return h.respond(req); });
}

JNIEXPORT void JNICALL Java_com_lolaspeak_tutor_data_engine_NativeEngine_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    try {
        std::unique_ptr<EngineHost> host;
        {
            std::lock_guard<std::mutex> g(gLock);
            auto it = gHosts.find(handle);
            if (it == gHosts.end()) return;
            host = std::move(it->second);
            gHosts.erase(it);
        }
    } catch (...) {
    }
}

}  // extern "C"
