// Can an Android app execute code that it mapped itself?
//
// The port this probe exists for links its game into one image at a fixed address and then maps
// that image at a chosen base, makes it executable and jumps into it. Android 10+ refuses
// anonymous executable memory for apps that target API 29 or newer, so the whole approach is
// unproven on Android until something runs these three experiments on a real device:
//
//   1. memfd_create + mmap(MAP_FIXED) + mprotect(PROT_EXEC) — the "no file in the way" path.
//   2. a file in getFilesDir() + mmap + mprotect(PROT_EXEC) — Android normally denies execute on
//      app data files, so this is expected to fail; it is here to prove the denial, not to hope.
//   3. a .so installed under lib/<abi>/ + mmap of that same file + mprotect(PROT_EXEC) — the
//      linker already mapped it executable once, so this asks whether a *second* fixed mapping of
//      the same file may also execute.
//
// Each experiment calls the mapped byte (a single `ret`) so a successful mprotect is not mistaken
// for a successful *call*. Results go to logcat under the tag ExecProbe.
#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/syscall.h>
#include <unistd.h>

#define TAG "ExecProbe"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

// A fixed base that fits every arm64 Android user address space (39-bit, so below 0x8000000000)
// while being far above anything the linker or the heap would pick on its own.
static const uintptr_t kBase = 0x400000000ULL;  // 16 GiB
static const size_t kPage = 65536;

// The single instruction the probe executes. It has to be the host's own `ret`, because the point
// is to jump into memory the app wrote and mapped itself, not to run a fixed test byte string.
#if defined(__aarch64__)
static const unsigned char kRet[] = {0xc0, 0x03, 0x5f, 0xd6};  // aarch64: ret
#elif defined(__x86_64__)
static const unsigned char kRet[] = {0xc3};  // x86-64: ret
#else
#error "unsupported ABI for this probe"
#endif

// Copies the code into freshly mapped memory at kBase, makes it executable and calls it.
// Returns 0 when the call happened, or the errno of the first step that failed.
static int mapAndCall(int fd, const char* what) {
    void* at = mmap(reinterpret_cast<void*>(kBase), kPage, PROT_READ | PROT_WRITE,
                    MAP_PRIVATE | (fd >= 0 ? 0 : MAP_ANONYMOUS), fd, 0);
    if (at == MAP_FAILED) {
        LOGI("%s: mmap failed: %s", what, strerror(errno));
        return errno;
    }
    memcpy(at, kRet, sizeof(kRet));
    if (mprotect(at, kPage, PROT_READ | PROT_EXEC) != 0) {
        int e = errno;
        LOGI("%s: mprotect(RX) refused: %s", what, strerror(e));
        munmap(at, kPage);
        return e;
    }
    auto fn = reinterpret_cast<void (*)()>(at);
    fn();  // if this returns, the bytes were really executed
    LOGI("%s: EXECUTED at %p", what, at);
    return 0;
}

// The port needs its game *data* at a fixed address too (every global is emitted at
// BASE + <retail address>), but data only ever needs read/write — never execute. If that mapping is
// allowed, the port survives as "code in a real .so, data in a fixed window", which is a design a
// normal Android app can ship.
static int mapFixedRw(uintptr_t base, const char* what) {
    void* at = mmap(reinterpret_cast<void*>(base), kPage, PROT_READ | PROT_WRITE,
                    MAP_PRIVATE | MAP_ANONYMOUS | MAP_FIXED_NOREPLACE, -1, 0);
    if (at == MAP_FAILED) {
        LOGI("%s: mmap(RW) at 0x%llx failed: %s", what,
             static_cast<unsigned long long>(base), strerror(errno));
        return errno;
    }
    auto* p = static_cast<volatile unsigned char*>(at);
    p[0] = 0x5a;                       // prove it is really writable
    int saw = p[0];
    // Reading and writing are the whole requirement for the data window: no mprotect, no exec.
    LOGI("%s: RW at 0x%llx ok (wrote and read back 0x%02x)", what,
         static_cast<unsigned long long>(base), saw);
    munmap(at, kPage);
    return 0;
}

extern "C" JNIEXPORT jstring JNICALL
Java_dev_stonedmodder_execprobe_Probe_run(JNIEnv* env, jclass, jstring filesDir, jstring libDir) {
    const char* files = env->GetStringUTFChars(filesDir, nullptr);
    const char* libs = env->GetStringUTFChars(libDir, nullptr);
    char out[1024];
    int n = 0;

    // 1. memfd: an anonymous file, so any permission check must be about the mapping, not the path.
    int fd = static_cast<int>(syscall(SYS_memfd_create, "colo-probe", 0));
    int r1 = -1;
    if (fd < 0) {
        LOGI("memfd_create failed: %s", strerror(errno));
    } else {
        if (ftruncate(fd, kPage) != 0) LOGI("memfd ftruncate failed: %s", strerror(errno));
        r1 = mapAndCall(fd, "memfd");
    }

    // 2. A file the app owns in its own data directory.
    char path[512];
    snprintf(path, sizeof path, "%s/probe.bin", files);
    int f2 = open(path, O_RDWR | O_CREAT | O_TRUNC, 0600);
    int r2 = -1;
    if (f2 < 0) {
        LOGI("files-dir open failed: %s", strerror(errno));
    } else {
        if (write(f2, kRet, sizeof(kRet)) != sizeof(kRet)) LOGI("files-dir write failed: %s", strerror(errno));
        r2 = mapAndCall(f2, "files-dir");
    }

    // 3. A .so that the dynamic linker already maps executable, mapped a second time at kBase.
    //    The probe ships libprobe_payload.so next to this library for exactly this test.
    char soPath[512];
    snprintf(soPath, sizeof soPath, "%s/libprobe_payload.so", libs);
    void* h = dlopen(soPath, RTLD_NOW);
    int r3 = -2;  // -2 means the payload was not there at all, which is not a verdict
    if (!h) {
        LOGI("payload dlopen failed: %s", dlerror());
    } else {
        int f3 = open(soPath, O_RDONLY);
        if (f3 < 0) LOGI("lib open failed: %s", strerror(errno));
        else r3 = mapAndCall(f3, "lib-dir");
    }

    n += snprintf(out + n, sizeof out - n, "memfd=%d files=%d lib=%d (0 means the call ran)", r1, r2, r3);

    // The data-window question, at the port's own base and at a base that fits 39-bit arm64.
    int d1 = mapFixedRw(0x10000000000ULL, "data@1TiB(port COLO_BASE)");
    int d2 = mapFixedRw(0x400000000ULL, "data@16GiB");
    n += snprintf(out + n, sizeof out - n, "\ndata: 1TiB=%d 16GiB=%d", d1, d2);
    env->ReleaseStringUTFChars(filesDir, files);
    env->ReleaseStringUTFChars(libDir, libs);
    return env->NewStringUTF(out);
}
