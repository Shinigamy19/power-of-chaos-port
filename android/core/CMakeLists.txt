cmake_minimum_required(VERSION 3.22)

# Built both standalone (host toolchain for CTest) and as a subdirectory of
# the Android app's CMake project.
if(CMAKE_SOURCE_DIR STREQUAL CMAKE_CURRENT_SOURCE_DIR)
    project(poc_core LANGUAGES CXX)
    enable_testing()
endif()

add_library(poc_core STATIC
    src/ai.cpp
    src/cards.cpp
    src/collection.cpp
    src/continuous.cpp
    src/duel.cpp
    src/effects.cpp
    src/equips.cpp
    src/fusion.cpp
    src/rituals.cpp
    src/spirits.cpp
    src/terrain.cpp
    src/ydc.cpp
)
target_include_directories(poc_core PUBLIC include)
target_compile_features(poc_core PUBLIC cxx_std_17)

if(CMAKE_SOURCE_DIR STREQUAL CMAKE_CURRENT_SOURCE_DIR)
    add_executable(poc_core_tests
        tests/main.cpp
        tests/cards_test.cpp
        tests/collection_test.cpp
        tests/duel_test.cpp
        tests/effects_test.cpp
        tests/ai_test.cpp
        tests/fusion_test.cpp
        tests/ydc_test.cpp
    )
    target_link_libraries(poc_core_tests PRIVATE poc_core)
    target_include_directories(poc_core_tests PRIVATE tests)
    add_test(NAME poc_core_tests COMMAND poc_core_tests)
endif()
