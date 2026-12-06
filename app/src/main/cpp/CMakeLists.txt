cmake_minimum_required(VERSION 3.22.1)
project(glauncher_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)

add_library(glauncher_bridge SHARED bridge.cpp)
target_link_libraries(glauncher_bridge android log dl)
