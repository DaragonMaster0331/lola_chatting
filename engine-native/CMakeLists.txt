# The conversation engine rewritten in C++, built as an Android NDK shared library (libengine.so).
#
# On Android it links ONNX Runtime through its C API (third_party/onnxruntime/lib/<abi>/libonnxruntime.so,
# fetched by :fetchOnnxRuntime). On a desktop host it builds engine_cli without ONNX Runtime, for the
# parity tests against the Kotlin reference engine.
cmake_minimum_required(VERSION 3.22)
project(lolaengine LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

set(SRC ${CMAKE_CURRENT_SOURCE_DIR}/src/main/cpp)
set(ORT_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/onnxruntime)

add_library(lolacore STATIC
    ${SRC}/text.cpp
    ${SRC}/rx.cpp
    ${SRC}/models.cpp
    ${SRC}/platform.cpp
    ${SRC}/nlp.cpp
    ${SRC}/onnx.cpp
    ${SRC}/embeddings.cpp
    ${SRC}/nlu.cpp
    ${SRC}/grammar.cpp
    ${SRC}/generation.cpp
    ${SRC}/conversation.cpp
    ${SRC}/host.cpp
)
target_include_directories(lolacore PUBLIC ${SRC})
# Same floating-point results as the JVM: no fused multiply-add contraction.
target_compile_options(lolacore PUBLIC -ffp-contract=off -fexceptions -frtti -ffunction-sections -fdata-sections)

if(ANDROID)
    add_library(onnxruntime SHARED IMPORTED)
    set_target_properties(onnxruntime PROPERTIES IMPORTED_LOCATION ${ORT_DIR}/lib/${ANDROID_ABI}/libonnxruntime.so)
    target_include_directories(lolacore PRIVATE ${ORT_DIR}/include)

    add_library(engine SHARED ${SRC}/jni.cpp)
    target_link_libraries(engine PRIVATE lolacore onnxruntime log)
    target_compile_options(engine PRIVATE -fvisibility=hidden)
    target_link_options(engine PRIVATE
        -Wl,--gc-sections
        -Wl,--exclude-libs,ALL
        # 16 KB page alignment, required on new Android devices.
        -Wl,-z,max-page-size=16384)
else()
    target_compile_definitions(lolacore PUBLIC LOLA_NO_ONNX=1)
    add_executable(engine_cli ${CMAKE_CURRENT_SOURCE_DIR}/src/test/cpp/cli.cpp)
    target_link_libraries(engine_cli PRIVATE lolacore)
    if(MINGW)
        target_link_options(engine_cli PRIVATE -static)
    endif()
endif()
