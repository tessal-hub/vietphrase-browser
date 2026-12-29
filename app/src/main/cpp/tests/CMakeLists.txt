cmake_minimum_required(VERSION 3.16)
project(vietphrase_host_tests LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(Threads REQUIRED)

add_library(
    vp_core_host
    STATIC
    ../vpd_compiler.cpp
    ../t2s_converter.cpp
    ../viterbi_segmenter.cpp
    ../syntax_rewriter.cpp
    ../luatnhan_engine.cpp
    ../post_processor.cpp
    ../vp_engine.cpp
)

target_include_directories(vp_core_host PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/..)
target_compile_options(vp_core_host PRIVATE -O2 -Wall -Wextra -Wno-unused-parameter)
target_link_libraries(vp_core_host PUBLIC Threads::Threads)

add_executable(vietphrase_host_tests vietphrase_host_tests.cpp)
target_link_libraries(vietphrase_host_tests PRIVATE vp_core_host)

enable_testing()
add_test(NAME VietPhraseHostRegression COMMAND vietphrase_host_tests)
