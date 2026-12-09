cmake_minimum_required(VERSION 3.22.1)
project(videotomp3 C)

file(GLOB LAME_SOURCES ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame/*.c)

add_library(videotomp3 SHARED lame_jni.c mp3enc.c ${LAME_SOURCES})

target_include_directories(videotomp3 PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}
        ${CMAKE_CURRENT_SOURCE_DIR}/lame/include
        ${CMAKE_CURRENT_SOURCE_DIR}/lame/libmp3lame)

target_compile_definitions(videotomp3 PRIVATE
        STDC_HEADERS HAVE_STDINT_H HAVE_LIMITS_H ieee754_float32_t=float)

# Always optimise the encoder, even in debug builds.
target_compile_options(videotomp3 PRIVATE -O3 -w)

target_link_libraries(videotomp3 m)
