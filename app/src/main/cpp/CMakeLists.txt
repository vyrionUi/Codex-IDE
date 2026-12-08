cmake_minimum_required(VERSION 3.22.1)
project(codexdiscord LANGUAGES CXX)

# El Discord Social SDK exige C++20 (ver docs.discord.com → Platform Compatibility).
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Este CMake solo lo invoca Gradle cuando existe app/libs/discord_partner_sdk.aar.
# El AAR se incluye como dependencia con Prefab habilitado (buildFeatures.prefab = true).
find_package(discord_partner_sdk REQUIRED CONFIG)

add_library(codexdiscord SHARED discord_bridge.cpp)
target_link_libraries(codexdiscord discord_partner_sdk::discord_partner_sdk log)
