cmake_minimum_required(VERSION 3.22.1)
project(neutts_jni C)

find_package(neutts REQUIRED CONFIG)

add_library(neutts_jni SHARED neutts_jni.c)

target_link_libraries(neutts_jni
    PRIVATE
        neutts::neutts
        log
)

# 16-KB-Page-Alignment für Android 15+/16+ (z. B. Pixel 10 Pro) explizit absichern.
target_link_options(neutts_jni PRIVATE "-Wl,-z,max-page-size=16384")
