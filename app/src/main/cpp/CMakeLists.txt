cmake_minimum_required(VERSION 3.22)
project(pocjni LANGUAGES CXX)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../core core_build)

add_library(poc SHARED poc_jni.cpp)
target_link_libraries(poc PRIVATE poc_core log)
