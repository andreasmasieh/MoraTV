cmake_minimum_required(VERSION 3.22.1)
project(moratv_glass)

add_library(moratv_glass SHARED
    glass.cpp
    net.cpp
    bridge.cpp)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(moratv_glass
    ${log-lib}
    ${jnigraphics-lib})