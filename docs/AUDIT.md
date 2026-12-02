# Independent audit — 2026-11-09

Every row below was re-run on this machine against the working tree (master, `3a5cabd`, plus
uncommitted files noted where they matter). Nothing is taken from the docs. A claim whose command
could not be run is marked **UNVERIFIED** — not passed.

Tree state at audit time: `git status --porcelain` clean. The renderer tree
(`/home/deck/workspace/gles3-port`) is **not** clean: `ext/sms_gx/CMakeLists.txt` (+68 lines, the
Android SDL2 block) and `ext/SDL2/` are uncommitted/untracked. That matters for rows 5–7.

| # | Claim | Where | Command run | Actual result | Verdict |
|---|-------|-------|-------------|---------------|---------|
| 1 | 235 unit tests, 0 failures | PROGRESS.md:63,124 | `./gradlew :app:testDebugUnitTest --rerun-tasks` (XMLs deleted first), then parsed all 24 JUnit XMLs | `TESTS 235 FAILURES 0 ERRORS 0 SKIPPED 0` | **PASS** |
| 2 | Harness 31/31 | PROGRESS.md:64 | `node web/test/run.mjs` | `PASS  31/31 checks in 6.7s` | **PASS** |
| 3 | Harness "fails (28/31) if `settled()` is removed" | PROGRESS.md:63 | not run — would require mutating `web/` source | mutation not performed | **UNVERIFIED** |
| 4 | `assembleDebug` green | PROGRESS.md:125, README.md:88 | `./gradlew :app:assembleDebug` | `BUILD SUCCESSFUL`; `app-debug.apk` 57,547,079 B (PROGRESS.md:11's 54,800,867 B is a stale snapshot) | **PASS** |
| 5 | GLES3 renderer builds for arm64 Android: exit 0, 0 errors, `libsms_gx.a`, ARM aarch64 objects | PROGRESS.md:126 | fresh `cmake -S ext/sms_gx -B … -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DSMS_GX_VULKAN=OFF` + `ninja` (NDK r29) | configure exit 0; `[297/297] Linking CXX static library libsms_gx.a`; 0 `error:`; archive 22,815,294 B; member `GDBase.c.o: ELF 64-bit LSB relocatable, ARM aarch64` | **PASS** |
| 6 | Vulkan renderer builds for arm64 Android: exit 0, 0 errors | PROGRESS.md:127 | same with `-DSMS_GX_VULKAN=ON`, fresh build dir | `[351/351]`; 0 `error:`; `glvk_{device,draw,objects,shader,vma}.cpp.o` all `ARM aarch64`; `SMS_GX_VULKAN_BUILT` on | **PASS** |
| 7 | Vulkan `libsms_gx.a` is **28 MB** | PROGRESS.md:127 | `ls -l libsms_gx.a` in the Vulkan build dir | **36,530,284 B** (36.5 MB / 34.8 MiB) — 30 % larger than claimed | **FAIL** |
| 8 | "the desktop configure is unchanged" | PROGRESS.md:127, patch 0003 message | `cmake -S ext/sms_gx -B … -G Ninja -DSMS_GX_BUILD_TESTS=OFF` (no toolchain file) | configure exit 0 | **PASS** |
| 9 | "all 26 objects still compile" on desktop | patch 0003 message | `ninja -C` the desktop build dir | exit 1, 6 × `fatal error: 'GL/glcorearb.h' file not found` — this host has no desktop GL headers, so the claim could not be exercised either way | **UNVERIFIED** |
| 10 | App-mapped memory cannot be executed: memfd, app-data file, second mapping of a loaded `.so` all `EACCES` | PROGRESS.md:130, tools/android-exec-probe/README.md | built the probe APK, `adb install -r`, `am start … execprobe/.MainActivity`, `adb logcat -d -s ExecProbe` on emulator-5554 (API 34) | `memfd: mprotect(RX) refused: Permission denied` / `files-dir: …` / `lib-dir: …`; `memfd=13 files=13 lib=13`; `sdk=34 abi=x86_64 targetSdk=34` | **PASS** |
| 11 | Data maps RW at a fixed address, incl. the 1 TiB `COLO_BASE` | PROGRESS.md:131 | same probe run | `data@1TiB(port COLO_BASE): RW at 0x10000000000 ok (wrote and read back 0x5a)`, `data@16GiB: RW at 0x400000000 ok`, `data: 1TiB=0 16GiB=0` | **PASS** |
| 12 | Toolchain gate: NDK r26 (clang 17.0.2) fails by design, r29 (clang 21.0.0) exits 0 | PROGRESS.md:129, NATIVE-PORT.md:49 | `COLO_CLANG=<r26 clang> python3 tools/cflags.py`; same with r29 | r26: exit 1, `error: clang 19 or newer is needed`; r29: no output, exit 0. `clang --version`: r26 = 17.0.2, r29 = 21.0.0 | **PASS** |
| 13 | `COLO_TARGET=android` gives one `aarch64-linux-android26` flag, no `-nostdinc`, and a three-stage compile emits an ARM aarch64 object | PROGRESS.md:128 | `COLO_TARGET=android python3 -c "import cflags; print(cflags.TARGET, cflags.ANDROID)"`; `git apply --check patches/android/0001-…` | `TARGET= android ANDROID= <undefined>` — the patch that adds the target is **not applied** in the renderer tree (`cflags.py` has no `ANDROID`); the patch itself applies clean. No three-stage compile was possible | **UNVERIFIED** |
| 14 | Instrumented run: 8 tests ran, 0 skipped, 0 failures | PROGRESS.md:88, README.md:123 | `./gradlew :app:connectedDebugAndroidTest` on colo34 | `Starting 8 tests on colo34(AVD) - 14` / `Finished 8 tests`; XML `tests 8 fail 0 err 0 skip 0` (4 `DiscPipelineTest`, 4 `SafPlumbingTest`) | **PASS** |
| 15 | Hand-off check: 3/3 ok, stand-in emulator read the disc (`magic=47 43 36 45`) | PROGRESS.md:149 | `bash ./tools/handoff-check.sh` | first run exits 2 (`cp: files/settings.json: No such file or directory`); after creating `files/`, exit **3**: `FAIL: no VIEW intent for dev.stonedmodder.fakeemulator reached the system`, `FAIL: intent shape was wrong`, `FAIL: emulator could not read the disc…`, `=== 3 failed check(s) ===`. The app now starts `GameActivity` directly and issues no `ACTION_VIEW` | **FAIL** |
| 16 | No user-visible string mentions Dolphin or an emulator as the way to play | README.md:36, PROGRESS.md:120 ("never mentions an emulator") | `grep -rniE "dolphin\|emulator" app/src/main` (15 hits) | Two are user-visible and name Dolphin as the source of the file the player must supply: `GciSave.kt:121` "…Choose the $EXPORT_NAME file exported from Dolphin." and `GciSave.kt:128` "Export the save again from Dolphin." The rest are comments (`CompanionPanel.kt:217`, `TexturesCoreCards.kt:139`, `GameActivity.kt:41`, `NativeCore.kt:9,76`, `SaveStore.kt:5,39`, `NativeCoreLocator.kt:4`, `NativePortLauncher.kt:32`) or negative statements (`SettingsSections.kt:226`, `GuideScreen.kt:51`, `changelog.json:8,10`) | **FAIL** |
| 17 | Screenshots exist at the dimensions the docs state | docs/screenshots/README.md, PROGRESS.md, README.md | `node tools/png-brightness.mjs` on all 28 PNGs | `thor/*` 1920×1080; `phone-portrait/*` 1080×2400; `phone-landscape/*` 2400×1080; `tablet/*` 2560×1600; `dual/companion-panel.png` 1240×1080. All non-black (mean 25.46–53.66) | **PASS** |
| 18 | PNG measurement `mean=17.10 width=1280 height=720` | PROGRESS.md:16 | measured every PNG in the repo | no 1280×720 PNG exists; no PNG with mean 17.10 | **UNVERIFIED** |
| 19 | Early harness screenshot `mean=47.73` at 2560×1600 | PROGRESS.md:104 | same | no PNG in the repo has mean 47.73 (tablet set is 38.86–53.66) | **UNVERIFIED** |
| 20 | `wide/wide-vs-single.png` is the same window before/after F11, with the log recording both transitions | README.md:118, screenshots/README.md | inspected the image | stacked WIDE and SINGLE frames, activity log reading `00:09:05 • Single pane (NARROW) — from F11.` and `00:09:31 • Wide layout (WIDE) — from F11.` | **PASS** |
| 21 | `dual/stacked.png` and `side-by-side.png` are the live panel (`PixelCopy`) for the current app | README.md:120-122 | inspected `stacked.png` | panel shows `Your disc, its textures and the emulator that plays it`, button `▶ Play in Fake Emulator (test)`, setup row `Emulator: Fake Emulator (test)`. Current source says "the native port that runs it" (`PlayScreen.kt:115`) and has no fake-emulator path; the shot predates the native-port rewrite (commit `e3bad2f`) | **FAIL** |
| 22 | `thor/PLAY-native-port.png` shows NATIVE PORT / Not installed and no emulator | PROGRESS.md:119-120 | inspected the image | `NATIVE PORT — Not installed`, `HD TEXTURES — Not installed`, subtitle "…the native port that runs it"; no "emulator", no "Dolphin" | **PASS** |
| 23 | The companion panel occupies the second display | DUAL-SCREEN.md, PROGRESS.md:15 | `settings put global overlay_display_devices 1240x1080/280`, launch app, `dumpsys window displays` | display 2 (1240×1080, `FLAG_PRESENTATION`): `mObscuringWindow=Window{… u0 dev.stonedmodder.colosseum.debug}` over the secondary launcher — the panel window is there | **PASS** |
| 24 | While a game runs the panel shows a "Dolphin is running your game" card / "the top window is Dolphin at that point" | DUAL-SCREEN.md:46,57-58 | `grep -rn "Dolphin is running" app/src` | no such string; the code says `Text("The native port is running your game")` (`DiscPieces.kt:327`). The doc describes a UI that was removed | **FAIL** |
| 25 | The docs do not claim the game runs anywhere | (assertion to be tested) | `grep -rniE "the game runs\|playable\|game is running" README.md docs/*.md` + APK inspection | README.md:8-9, present tense: "The game runs in a decompilation-based native port (SDL2 + OpenGL on desktop; **an APK native library on Android**)". No build carries that library: `unzip -l app-debug.apk \| grep -E "\.so\|port.json"` → nothing; PROGRESS.md:139 says no end-to-end game build has run | **FAIL** |
| 26 | "There is no `ANDROID` branch in `CMakeLists.txt`" | ANDROID-GLES3-LIMITS.md (Build) | `git -C gles3-port diff ext/sms_gx/CMakeLists.txt`; `grep -n "if(ANDROID)"` | a 68-line `if(ANDROID)` SDL2 block is present (uncommitted) — the doc is stale | **FAIL** |

## What the numbers actually say

- **14 PASS, 7 FAIL, 5 UNVERIFIED.**
- The two headline counts (235 unit tests / 0 failures, harness 31/31) are **true** and reproduce
  exactly.
- The exec probe is **true line for line**, including the `EACCES` codes and the 1 TiB data map.
- The renderer **builds** on arm64 with both backends, exit 0 and no errors — but the Vulkan archive
  is 36.5 MB, not 28 MB, and the Android build depends on an **uncommitted** `CMakeLists.txt` block
  plus an untracked `ext/SDL2/`. A clean checkout of `gles3-port` at `fd3e2f0` does not contain the
  SDL2 wiring, so "it builds" is a property of this working tree, not of the commit.
- The weakest area is **evidence hygiene**, not code: the hand-off table, the dual-screen shots and
  DUAL-SCREEN.md still describe an emulator-based product that the app no longer is.

## Reproduce

```bash
cd /home/deck/workspace/colosseum-launcher-droid
JAVA_HOME=/home/deck/android/jdk ANDROID_HOME=/home/deck/android/sdk \
  ./gradlew --no-daemon --max-workers=4 -Dorg.gradle.jvmargs='-Xmx3g' \
  :app:testDebugUnitTest :app:assembleDebug
node web/test/run.mjs
node -e '…parse app/build/test-results/testDebugUnitTest/*.xml…'   # 235/0/0/0
ANDROID_HOME=/home/deck/android/sdk bash ./tools/handoff-check.sh  # exits 3 today

cd /home/deck/workspace/gles3-port
NDK=/home/deck/android/sdk/ndk/29.0.14206865
cmake -S ext/sms_gx -B /tmp/g3 -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
  -DSMS_GX_VULKAN=ON -DSMS_GX_BUILD_TESTS=OFF && ninja -C /tmp/g3
```
