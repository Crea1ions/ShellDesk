cmake_minimum_required(VERSION 3.22.1)
project(shelldesk_pty C)

# The library name must stay "termux": com.termux.terminal.JNI calls System.loadLibrary("termux")
# and the exported symbols are Java_com_termux_terminal_JNI_*.
add_library(termux SHARED termux.c)

target_compile_options(termux PRIVATE -std=c11 -Wall -Wextra -Werror -Os -fno-stack-protector)
# 16 KB page alignment (Google Play requirement for apps targeting Android 15+).
target_link_options(termux PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections)
