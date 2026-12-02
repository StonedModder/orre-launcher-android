// A one-file C++ shared object whose only job is to build a namespace-scope std::unordered_map at
// load time. It exists to answer one question: when the game core crashes inside a static
// initialiser, is that the link recipe's fault or the dependency's?
//
// Build it exactly like the core (see the command below), push it into the app's jniLibs for
// armeabi-v7a, and run CtorProbeTest. It loads clean on the Thor, which rules out the recipe:
// `-shared -fPIC -static-libstdc++`, armv7a-linux-androideabi26, API 26, no shared libc++.
//
//   TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
//   $TC/bin/clang++ --target=armv7a-linux-androideabi26 --sysroot=$TC/sysroot \
//       -shared -fPIC -static-libstdc++ -O2 tools/probes/ctortest.cpp -llog \
//       -o app/src/main/jniLibs/armeabi-v7a/libctortest.so
//
// The contrast it establishes: glslang's _GLOBAL__sub_I_Scan.cpp null-derefs during dlopen on the
// same device with the same flags, so the fault is in that dependency (or in how the core's 3,335
// absolutely-pinned symbols interact with it), not in the toolchain setup.
#include <unordered_map>

static const std::unordered_map<const char*, int> m = {{"a", 1}, {"b", 2}, {"c", 3}};

extern "C" int ctor_probe() { return (int)m.size(); }
