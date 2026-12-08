Third-party source file bundled verbatim (not modified).

| | |
|---|---|
| File | `termux.c` |
| Origin | https://github.com/termux/termux-app, path `terminal-emulator/src/main/jni/termux.c` |
| Pinned commit | `084d709fbf23ea83b5cb85fd3d795c775be06676` (2026-09-16) |
| SHA-256 of the file | `a60a2654ee85de607748135997ebd50ec00c52343ba06612dc7487e93cb239da` |
| License | Apache License 2.0 (see `THIRD_PARTY_NOTICES.md` at the repository root) |

Why it is built here instead of using the binary of the AAR: the prebuilt `libtermux.so` published for
`terminal-emulator:v0.118.3` is aligned on 4 KB pages, while Google Play requires 16 KB alignment for apps
targeting Android 15+. The Java side (`com.termux.terminal.JNI`) is unchanged; this library must keep the name
`termux` and the exported `Java_com_termux_terminal_JNI_*` symbols.

Compared with the file shipped in release `v0.118.3`, the pinned commit differs by one line: the
`ReleaseStringUTFChars` call now receives the matching `jstring` (upstream commit message: no effect on Android).

Updating: replace `termux.c` with the new upstream version, update the commit and hash above and in
`THIRD_PARTY_NOTICES.md`, keep the Java dependency version compatible (same native method signatures), then run
`scripts/verify-native-libs.sh`.
