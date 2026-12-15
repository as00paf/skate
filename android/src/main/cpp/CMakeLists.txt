# The player's OpenAL: OpenAL Soft with its Oboe backend (AAudio), plus the JNI binding AndroidAudioDevice calls.
#
# libopenal.so stays a separate shared library: OpenAL Soft is LGPL-2.1, so a game ships it replaceable, as LWJGL does
# on the desktop. Oboe (Apache-2.0) is linked into it statically. libskate_openal.so is the JNI binding, plain C.
# Both sources are downloaded at configure time and checked against their SHA-256. To build from a local copy, pass
# -DFETCHCONTENT_SOURCE_DIR_OPENALSOFT=<dir> or -DFETCHCONTENT_SOURCE_DIR_OBOE=<dir>.
cmake_minimum_required(VERSION 3.28)
project(skate_audio C CXX)

include(FetchContent)

set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# Oboe's add_library has no type: static
set(BUILD_SHARED_LIBS OFF)

FetchContent_Declare(oboe
    URL https://github.com/google/oboe/archive/refs/tags/1.11.2.tar.gz
    URL_HASH SHA256=fcd94c23221770dd720c458c0f49794c4adbb94568ccdf5aaa05a3bcb1e46bf6
    EXCLUDE_FROM_ALL)
FetchContent_MakeAvailable(oboe)
# Oboe builds its debug configuration with -Werror; a newer NDK's warnings must not fail the player's build
target_compile_options(oboe PRIVATE -Wno-error)
# OpenAL Soft links the target oboe::oboe when it exists (its Oboe check, CMakeLists.txt "Check for Oboe")
add_library(oboe::oboe ALIAS oboe)
set(CMAKE_DISABLE_FIND_PACKAGE_oboe TRUE)

set(LIBTYPE SHARED)
set(ALSOFT_REQUIRE_OBOE ON)
set(ALSOFT_BACKEND_OPENSL OFF)
set(ALSOFT_BACKEND_WAVE OFF)
set(ALSOFT_EAX OFF)
set(ALSOFT_UTILS OFF)
set(ALSOFT_NO_CONFIG_UTIL ON)
set(ALSOFT_EXAMPLES OFF)
set(ALSOFT_TESTS OFF)
set(ALSOFT_INSTALL OFF)
set(ALSOFT_INSTALL_CONFIG OFF)
set(ALSOFT_INSTALL_HRTF_DATA OFF)
set(ALSOFT_INSTALL_AMBDEC_PRESETS OFF)
set(ALSOFT_INSTALL_EXAMPLES OFF)
set(ALSOFT_INSTALL_UTILS OFF)
set(ALSOFT_UPDATE_BUILD_VERSION OFF)
set(ALSOFT_ENABLE_MODULES OFF)

FetchContent_Declare(openalsoft
    URL https://github.com/kcat/openal-soft/archive/refs/tags/1.25.2.tar.gz
    URL_HASH SHA256=fb27e5839aa11f0e5b9d33756965291fad5d6909ab928ea1f796f4a1a6877894)
FetchContent_MakeAvailable(openalsoft)

add_library(skate_openal SHARED skate_openal_jni.c)
target_compile_definitions(skate_openal PRIVATE AL_ALEXT_PROTOTYPES)
target_include_directories(skate_openal PRIVATE ${openalsoft_SOURCE_DIR}/include)
target_link_libraries(skate_openal PRIVATE OpenAL log)
target_link_options(skate_openal PRIVATE "-Wl,-z,max-page-size=16384")
