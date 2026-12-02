# sms_gx on arm64 Android (GLES3): build status

Milestone: `ext/sms_gx` **configures and compiles** for `arm64-v8a` with the NDK.
Nothing runs yet, and the GLSL has not been ported — this file records what the
build change does, what Android now does for each desktop-only GL call, and what
the shaders still need.

## Build

    NDK=/home/deck/android/sdk/ndk/26.3.11579264
    cmake -G Ninja -S ext/sms_gx -B /tmp/smsgx-android \
      -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
      -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
      -DCMAKE_BUILD_TYPE=RelWithDebInfo -DSMS_GX_BUILD_TESTS=OFF -DSMS_GX_VULKAN=OFF
    ninja -C /tmp/smsgx-android -j4      # 27/27, exit 0

Desktop is unchanged: the same cmake without the toolchain file configures as
before. At the time of this report there was no `ANDROID` branch in
`CMakeLists.txt`: the NDK toolchain defines `__ANDROID__`, and every Android
change is behind it (one exception: `GXPC_GameInputBlocked` now builds without
SDL2, which was already broken). **Since then** the SDL2 lane added a 68-line
`if(ANDROID)` block that builds SDL2 from a pinned tarball and turns on
`SMS_GX_HAVE_SDL2`; the desktop path still skips it, so the statement above
describes the GL-only milestone rather than the current CMakeLists.

## How the GL loader is bridged

* `src/gl_funcs.h` includes `src/gl_gles3_compat.h` under `__ANDROID__`
  instead of `<GL/glcorearb.h>`; the X-macro table itself is identical on
  every platform.
* `src/gl_gles3_typedefs.h` is **generated** by
  `tools/gen_gles_typedefs.py` from that same X-macro table, so the typedefs
  cannot drift from the list. The script takes each missing `PFNGL*PROC`
  signature from the GLES header that declares the entry point (`gl32.h` for
  `glDrawElementsBaseVertex`); the handful of entry points GLES has no
  prototype for at all are in the script's `FALLBACK` table, marked as such in
  the generated file. Re-run after editing `SMS_GX_GL_FUNCS`.
* `src/gl_loader.cpp` fills the rest with shims under `__ANDROID__`, so every
  call site in the renderer compiles unchanged.

## Shims: what each desktop-only call does on Android

| GL entry point / token | GLES3 | Android behaviour |
| --- | --- | --- |
| `glClearDepth(GLdouble)` | none (`glClearDepthf` only) | shim: `glClearDepthf((GLfloat)d)` — same 0..1 range, float precision |
| `glDepthRange(GLdouble,GLdouble)` | none (`glDepthRangef` only) | shim: `glDepthRangef` |
| `glPointSize(GLfloat)` | none (points are `gl_PointSize`) | **stub**: no-op, logs once. Points draw `gl_PointSize` (1.0) wide, so GX point size is lost |
| `glLogicOp(GLenum)` | no colour logic op | **stub**: no-op, logs once. The GX logic-op render mode draws with blending off, i.e. as a plain copy |
| `glBindFragDataLocation` | sole output is location 0 | no-op (correct for colour 0); logs once if a higher index is asked for |
| `glEnable(GL_COLOR_LOGIC_OP)`, `GL_CLIP_DISTANCE0/1`, `GL_DEPTH_CLAMP` | not core in GLES3 | dropped in `glcCap()` (state tracked, never sent, so no `GL_INVALID_ENUM`): no GX logic ops, no GX near/far clip planes (depth test clips instead), no depth clamp |
| `glDrawElementsBaseVertex` | GLES 3.2 / `EXT`/`OES_draw_elements_base_vertex` | real: the loader tries the core name, then `...EXT`, then `...OES`. On a GLES 3.0 driver with none of them, `load()` fails and names the entry point |
| `glMultiDrawElementsBaseVertex` | none in any GLES header | **real emulation**: loops `glDrawElementsBaseVertex` per draw — same picture, more calls |
| `GL_GEOMETRY_SHADER` (GX lines) | GLES3 has no geometry stage | constant defined; the line program cannot link, so GX line draws render nothing (logged once) |
| `glSamplerParameterf(GL_TEXTURE_LOD_BIAS)` | no LOD bias in GLES3 | constant defined, call kept; ES rejects it, so the GX LOD bias and the internal-resolution compensation are lost (textures alias more) |
| `GL_SAMPLES_PASSED` | `GL_ANY_SAMPLES_PASSED` (boolean) | mapped to `GL_ANY_SAMPLES_PASSED`: occlusion queries work, but each reports 0/1 instead of a sample count, so the EFB-access metric is coarser |
| `GL_BGRA` | `GL_BGRA_EXT` (`EXT_texture_format_BGRA8888`) | same value (0x80E1) defined |
| `GL_MAP_PERSISTENT_BIT`, `GL_MAP_COHERENT_BIT`, `glBufferStorage` | ES 3.1 / `EXT_buffer_storage` | constants defined; `glBufferStorage` stays in the optional list, so the persistent-map path is used only where the driver has it |
| `GLdouble` | not in GLES | `typedef double GLdouble` in the compat header (the loader table keeps the desktop signatures) |
| EGL context | Android EGL is GLES-only | headless path uses `EGL_OPENGL_ES_API`, `EGL_OPENGL_ES3_BIT_KHR`, `EGL_CONTEXT_CLIENT_VERSION` 3 instead of `EGL_OPENGL_API` + 3.3 core |
| `<execinfo.h>` (`SMS_GX_TRACE_BT`) | bionic has none | `_Unwind_Backtrace`; stacks print as addresses (resolve with `llvm-symbolizer`), not symbol names |

## Shader sources: 19, none compile under GLES3 as written

18 `#version 330 core` literals make 19 GLSL sources (the line VS reuses
`kVsHeader`). Every one needs `#version 300 es`, and the 11 fragment shaders
also need an explicit `precision` statement (ESSL 3.00 has no default float
precision in fragment shaders).

| # | shader | file:line | why it fails on GLES3 |
| --- | --- | --- | --- |
| 1 | GX main VS | gx_shader.cpp:106 (`kVsHeader` + `genVS`) | `#version 330 core`; writes `gl_ClipDistance[0/1]` (no clip distances in GLES3) |
| 2 | GX main FS | gx_shader.cpp:285 (`kFsHeader` + `genFS`) | `#version`; no `precision`; with early-Z enabled it injects `#extension GL_ARB_shader_image_load_store` and `layout(early_fragment_tests) in` (ES 3.1+) |
| 3 | GX line VS | gx_shader.cpp:106 + `genLineVS` (1057) | same as 1 (`gl_ClipDistance`) |
| 4 | GX line GS | gx_shader.cpp:1069 (`genLineGS`) | geometry shader stage — no GS in GLES3; `layout(lines) in`, `gl_in[]`, `gl_ClipDistance`, `EmitVertex()` |
| 5 | copy VS | gx_render.cpp:446 | `#version` |
| 6 | copy FS | gx_render.cpp:455 | `#version`, no `precision` |
| 7 | EFB encode FS | gx_render.cpp:525 | `#version`, no `precision` |
| 8 | post VS | gx_render.cpp:623 | `#version` |
| 9 | FXAA FS | gx_render.cpp:632 | `#version`, no `precision` |
| 10 | scale FS | gx_render.cpp:658 | `#version`, no `precision` |
| 11 | EASU FS | gx_render.cpp:734 | `#version`, no `precision` |
| 12 | RCAS FS | gx_render.cpp:816 | `#version`, no `precision` |
| 13 | NIS FS | gx_render.cpp:854 | `#version`, no `precision` |
| 14 | overlay VS | gx_render.cpp:3829 | `#version` |
| 15 | overlay FS | gx_render.cpp:3839 | `#version`, no `precision` |
| 16 | mod-layer VS | gx_mod_layer.cpp:60 | `#version` (`layout(location=N)` on inputs is fine in ES 3.0) |
| 17 | mod-layer FS | gx_mod_layer.cpp:73 | `#version`, no `precision` |
| 18 | hires probe VS | gx_hires.cpp:1613 | `#version` |
| 19 | hires probe FS | gx_hires.cpp:1614 | `#version`, no `precision` |

Not blockers: `layout(location=N)` on vertex inputs and fragment outputs,
`layout(std140)` uniform blocks, `uvec4`/integer ops, `textureLod`,
`texelFetch`, `textureSize`, `gl_VertexID`, `round()`, and the sampler-array
indices (all generated as compile-time constants).

## TODO (next milestone)

1. Shaders: `#version 330 core` → `#version 300 es`; add `precision highp float;`
   (and `sampler2D`) to the 11 fragment shaders. That is 19 sites, one shared
   header each for the GX pair.
2. `gl_ClipDistance` (GX main VS, line VS, line GS) — either
   `EXT_clip_cull_distance` where present or fold GX's near/far clip into the
   projection/depth test. Until then GX clipping is not applied and `glcCap`
   never enables clip planes.
3. GX lines: replace the geometry shader (`genLineGS`) with CPU-side quad
   expansion or `EXT_geometry_shader` on ES 3.2; today line draws are blank.
4. `layout(early_fragment_tests) in` + `GL_ARB_shader_image_load_store`
   (`genFS`, earlyZ) — needs ES 3.1 or drop early-Z.
5. `glPointSize` — set `gl_PointSize` in the GX vertex shader from the point
   size uniform (BP_LPSIZE) so GX points are not 1 pixel.
6. Logic ops (`glLogicOp` + `GL_COLOR_LOGIC_OP`) — emulate the 16 GX ops in the
   fragment shader, or accept copy-mode rendering.
7. LOD bias (`GL_TEXTURE_LOD_BIAS`) — compensate in the shader
   (`textureGrad`/`textureLod` offset) or accept the aliasing.
8. `glDrawElementsBaseVertex` on GLES 3.0-only drivers — a draw path that does
   not need base-vertex draws (today `load()` refuses to start without it).
9. Runtime: `load()` warns for entry points a GLES 3.0 driver lacks; check the
   version string handling in `gx_render.cpp` (~1412) and the program-binary
   cache (`glGetProgramBinary` formats differ per driver) when the first frame
   is attempted.
10. Occlusion-query metric uses `GL_ANY_SAMPLES_PASSED` (0/1 instead of a
    sample count): make the metric boolean-aware if it should stay meaningful.
