cmake_minimum_required(VERSION 3.22)
project(execprobe CXX)

add_library(execprobe SHARED probe.cpp)
target_compile_features(execprobe PRIVATE cxx_std_17)
target_link_libraries(execprobe log)

# The payload exists so experiment 3 can map a library that the dynamic linker already mapped
# executable. It needs no code of its own: any .so will do.
add_library(probe_payload SHARED payload.cpp)
