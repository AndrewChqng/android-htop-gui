cmake_minimum_required(VERSION 3.22.1)
project(htoppty C)

add_library(htoppty SHARED pty.c)

target_compile_options(htoppty PRIVATE -Wall -Wextra -Werror=implicit-function-declaration -DNDEBUG -Oz -flto -fvisibility=hidden -ffunction-sections -fdata-sections -fno-unwind-tables -fno-asynchronous-unwind-tables "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=." "-fdebug-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=.")
target_link_options(htoppty PRIVATE -Oz -flto -Wl,--gc-sections -Wl,--icf=all -Wl,-z,max-page-size=16384 -Wl,--build-id=none)

find_library(log-lib log)
target_link_libraries(htoppty ${log-lib})
