# Third-party notices

This file lists third-party code that is redistributed with ShellDesk and the obligations attached to it.
It does **not** define the license of ShellDesk itself (see the `LICENSE` file once it is chosen).

> Scope: this version covers the Termux terminal components introduced with the PTY work (C7 / E2).
> Other dependencies (JGit, JSch, Apache Commons Compress, XZ, zstd-jni, OkHttp, llama.cpp bindings, AndroidX,
> Compose, Room, ...) still need to be inventoried; they are not covered here.

## Termux terminal-emulator (Apache License 2.0)

| | |
|---|---|
| Component | `terminal-emulator` library of Termux (`com.termux.terminal.*`), and its JNI source `termux.c` |
| Source | https://github.com/termux/termux-app (`terminal-emulator/`) |
| Used as | Java classes from the binary dependency `com.github.termux.termux-app:terminal-emulator:v0.118.3` (JitPack, unmodified); `termux.c` compiled by ShellDesk from commit `084d709fbf23ea83b5cb85fd3d795c775be06676` (bundled verbatim in `app/src/main/cpp/`, SHA-256 `a60a2654ee85de607748135997ebd50ec00c52343ba06612dc7487e93cb239da`) |
| License | Apache License, Version 2.0 — full text in `licenses/Apache-2.0.txt` |
| Modifications | None. ShellDesk does not modify any file of this library. |

**Where the license statement comes from.** The `termux-app` repository is GPLv3-only, with an explicit exception in
its `LICENSE.md` (identical at tag `v0.118.3` and at the pinned commit): the code derived from
[Terminal Emulator for Android](https://github.com/jackpal/Android-Terminal-Emulator) "is released under Apache License
2.0. Check `terminal-view` and `terminal-emulator` libraries." The individual source files carry **no** license header,
the modules have **no** `LICENSE` file and the repository has **no** `NOTICE` file. The upstream project
(jackpal/Android-Terminal-Emulator) has a `NOTICE`: "Copyright (c) 2005-2008, The Android Open Source Project",
Apache 2.0.

Residual uncertainty (not a blocker, but to keep in mind): the exception is worded at library level; files that Termux
added to these libraries later (for example the Sixel / bitmap support) have no separate statement. Only `terminal-emulator`
is used so far.

### Obligations (Apache License 2.0, section 4) and how they are met

| Obligation | Status |
|---|---|
| (a) Give recipients a copy of the License | Source repository: `licenses/Apache-2.0.txt`. **Binary (APK) distribution: still to do** — the license text and this notice must be reachable from the app (e.g. a "Licences" screen or a bundled asset). |
| (b) Modified files must carry prominent change notices | Not applicable: nothing is modified. If `termux.c` is ever edited, add a change notice and update the hash in `app/src/main/cpp/README.md`. |
| (c) Keep copyright, patent, trademark and attribution notices in the source form | The files carry none. The upstream notice above is reproduced in this file. |
| (d) Reproduce the contents of a `NOTICE` file | The Termux repository has none, so there is nothing to reproduce. Re-check on every upgrade. |
| Section 6 (trademarks) | The name "Termux" is not used as ShellDesk branding. Keep it that way. |

Compatibility note for the future ShellDesk license choice (information only, not legal advice): Apache 2.0 code can be
combined into GPLv3 works; it is **not** compatible with GPLv2-only. Apache 2.0 is also fine for a permissively
licensed project.

## wcwidth tables (MIT) — contained in `terminal-emulator`

`com.termux.terminal.WcWidth` states that its implementation comes from https://github.com/jquast/wcwidth (tables
generated from it). That project is under the MIT license, `Copyright (c) 2014 Jeff Quast`, and its `LICENSE` also
reproduces Markus Kuhn's permission notice (2007-05-26). The MIT license requires the copyright and permission notice
to accompany copies or substantial portions of the software; the full text is in `licenses/MIT-jquast-wcwidth.txt`.

## Build-time provenance

- The Java library is resolved from JitPack, restricted to the group `com.github.termux.termux-app`
  (`settings.gradle.kts`), pinned to the tag `v0.118.3`. JitPack builds from the GitHub tag; consider Gradle dependency
  verification (checksums) before a public release.
- The prebuilt `libtermux.so` inside that AAR (4 KB aligned) is **not** shipped. `scripts/verify-native-libs.sh` checks
  on every release candidate that the APK contains only the ShellDesk-built library, for `arm64-v8a` and `x86_64`,
  aligned on 16 KB.
