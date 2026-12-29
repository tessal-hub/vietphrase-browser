cmake_minimum_required(VERSION 3.22.1)
project(vietphrase_engine LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Fast mmap Double-Array Trie VietPhrase 2.2 core (zero LLM dependency)
add_library(
    vietphrase_engine
    SHARED
    vpd_compiler.cpp
    t2s_converter.cpp
    viterbi_segmenter.cpp
    syntax_rewriter.cpp
    luatnhan_engine.cpp
    post_processor.cpp
    vp_engine.cpp
    jni_bridge.cpp
)

target_compile_options(
    vietphrase_engine
    PRIVATE
    -O3
    -fvisibility=hidden
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_libraries(
    vietphrase_engine
    log
)

# Optional lazy-loaded offline LLM engine (llama.cpp GGUF, static-linked into libvp_llama.so)
set(LLAMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/llama.cpp")
if(EXISTS "${LLAMA_DIR}/CMakeLists.txt")
    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
    set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
    set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
    set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(GGML_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
    set(LLAMA_ALL_WARNINGS OFF CACHE BOOL "" FORCE)
    set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
    set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_UI OFF CACHE BOOL "" FORCE)
    set(LLAMA_TOOLS_INSTALL OFF CACHE BOOL "" FORCE)
    set(LLAMA_TESTS_INSTALL OFF CACHE BOOL "" FORCE)

    add_subdirectory("${LLAMA_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/llama_build" EXCLUDE_FROM_ALL)

    add_library(
        vp_llama
        SHARED
        llama_bridge.cpp
    )

    target_include_directories(
        vp_llama
        PRIVATE
        "${LLAMA_DIR}/include"
        "${LLAMA_DIR}/ggml/include"
    )

    target_compile_options(
        vp_llama
        PRIVATE
        -O3
        -fvisibility=hidden
        -Wno-deprecated-declarations
    )

    target_link_libraries(
        vp_llama
        PRIVATE
        llama
        log
    )
endif()
