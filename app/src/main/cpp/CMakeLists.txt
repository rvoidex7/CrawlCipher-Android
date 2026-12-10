cmake_minimum_required(VERSION 3.22.1)

project(crawlcipher_pty)

if(NOT EXISTS "${RUST_RUNTIME_LIBRARY}")
    message(FATAL_ERROR "Rust Android library is missing: ${RUST_RUNTIME_LIBRARY}")
endif()

add_library(crawlcipher_runtime SHARED IMPORTED)
set_target_properties(crawlcipher_runtime PROPERTIES
    IMPORTED_LOCATION "${RUST_RUNTIME_LIBRARY}"
    IMPORTED_SONAME "libcrawlcipher_runtime.so"
)

add_library(crawlcipher_pty SHARED pty_bridge.cpp)

find_library(log-lib log)

target_link_libraries(crawlcipher_pty ${log-lib} crawlcipher_runtime)
