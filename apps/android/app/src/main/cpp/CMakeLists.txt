cmake_minimum_required(VERSION 3.22.1)
project(sora_llama C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# llama.cpp 不随仓库分发：构建前执行 scripts/dev/fetch-llama.sh（版本固定）。
if(NOT DEFINED SORA_LLAMA_DIR OR NOT EXISTS "${SORA_LLAMA_DIR}/CMakeLists.txt")
    message(FATAL_ERROR
        "找不到 llama.cpp：${SORA_LLAMA_DIR}\n"
        "请先执行 bash scripts/dev/fetch-llama.sh")
endif()

set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

add_subdirectory("${SORA_LLAMA_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/llama.cpp")

add_library(sora_llama SHARED llama_jni.cpp)
target_include_directories(sora_llama PRIVATE "${SORA_LLAMA_DIR}/include")
target_link_libraries(sora_llama PRIVATE llama android log)
target_compile_options(sora_llama PRIVATE -O2 -fvisibility=hidden)
