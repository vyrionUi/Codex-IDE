cmake_minimum_required(VERSION 3.22.1)
project(codexnative LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Parser oficial de Luau (MIT, https://github.com/luau-lang/luau), versión fijada.
include(FetchContent)
set(LUAU_BUILD_CLI OFF CACHE BOOL "" FORCE)
set(LUAU_BUILD_TESTS OFF CACHE BOOL "" FORCE)
FetchContent_Declare(luau URL https://github.com/luau-lang/luau/archive/refs/tags/0.738.tar.gz)
FetchContent_MakeAvailable(luau)

add_library(codexluau SHARED luau_check.cpp luau_run.cpp)
target_link_libraries(codexluau Luau.Ast Luau.Compiler Luau.VM)

# Puente de Discord: solo si existe el AAR (lo indica Gradle).
if(CODEX_DISCORD)
    find_package(discord_partner_sdk REQUIRED CONFIG)
    add_library(codexdiscord SHARED discord_bridge.cpp)
    set_target_properties(codexdiscord PROPERTIES CXX_STANDARD 20)
    target_link_libraries(codexdiscord discord_partner_sdk::discord_partner_sdk log)
endif()
