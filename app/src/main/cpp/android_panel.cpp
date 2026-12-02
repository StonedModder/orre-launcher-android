#include "companion.hpp"

#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <jni.h>
#include <time.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstring>
#include <limits>
#include <mutex>
#include <thread>

namespace {
using namespace orre;
constexpr char kLog[] = "OrreCompanion";
using Copy = size_t (*)(char*, size_t);
using Option = int (*)(int, int);
using Metric = int (*)(int);

int change_option(int id, int value) {
    if (id < 0 || id >= kOptionCount) return -1;
    auto* core = dlopen("libsms_port.so", RTLD_NOW | RTLD_NOLOAD);
    if (!core) return -1;
    const auto option = reinterpret_cast<Option>(dlsym(core, "colo_companion_option_v1"));
    const auto result = option ? option(id, value) : -1;
    dlclose(core);
    return result;
}

uint64_t boot_ms() {
    timespec now{};
    if (clock_gettime(CLOCK_BOOTTIME, &now)) return 0;
    return uint64_t(now.tv_sec) * 1000 + now.tv_nsec / 1000000;
}

struct Feed {
    void* core = nullptr;
    Copy copy = nullptr;
    Option option = nullptr;
    Metric metric = nullptr;
    Qol controls() const {
        Qol q;
        if (!option) return q;
        for (int i = 0; i < kOptionCount; ++i) {
            q.value[size_t(i)] = option(i, -1);
            if (q.value[size_t(i)] < 0) return {};
        }
        q.available = true;
        if (q.value[7] && metric) {
            q.fps = std::max(0, metric(0));
            q.retraces = std::max(0, metric(1));
        }
        return q;
    }
    ~Feed() { close(); }
    void close() {
        if (core) dlclose(core);
        core = nullptr;
        copy = nullptr;
        option = nullptr;
        metric = nullptr;
    }
    Snapshot read() {
        if (!core) {
            // Both activities share a process. Never load/initialize the game from the companion.
            core = dlopen("libsms_port.so", RTLD_NOW | RTLD_NOLOAD);
            if (!core) return {};
            copy = reinterpret_cast<Copy>(dlsym(core, "colo_companion_copy_v1"));
            option = reinterpret_cast<Option>(dlsym(core, "colo_companion_option_v1"));
            metric = reinterpret_cast<Metric>(dlsym(core, "colo_companion_metric_v1"));
            __android_log_print(ANDROID_LOG_INFO, kLog, "Game core: live ABI %s, play tools %s",
                                copy ? "v1" : "absent", option ? "v1" : "absent");
        }
        if (!copy) { Snapshot s; s.link = Link::Unsupported; return s; }
        std::array<char, kSnapshotCap> buffer;
        const size_t n = copy(buffer.data(), buffer.size());
        if (n > buffer.size()) { Snapshot s; s.link = Link::Invalid; return s; }
        return parse_live(std::string_view(buffer.data(), n), unsigned(getpid()), boot_ms());
    }
};

class Session {
public:
    Session() : worker_([this] { run(); }) {}
    ~Session() {
        {
            std::lock_guard gate(mutex_);
            stop_ = true;
        }
        changed_.notify_one();
        worker_.join();
        if (window_) ANativeWindow_release(window_);
    }
    void surface(ANativeWindow* window) {
        // Waits only for a buffer submission, never for asset I/O or game-state sampling.
        std::lock_guard gate(mutex_);
        if (window_) ANativeWindow_release(window_);
        window_ = window;
        if (window_) ANativeWindow_setBuffersGeometry(window_, 0, 0, WINDOW_FORMAT_RGBA_8888);
        ++revision_;
        shown_ = false;
        changed_.notify_one();
    }
    void update(std::string disc, jint mode, bool running, bool ready, int saves, bool menu) {
        const auto next = PanelInput{running, ready, static_cast<Mode>(mode), saves, int(menu)};
        std::lock_guard gate(mutex_);
        if (input_ == next && path_ == disc) return;
        if (input_.running != next.running || path_ != disc) panel_ = Panel{};
        input_ = next;
        path_ = std::move(disc);
        ++revision_;
        changed_.notify_one();
    }
    jint touch(float x1, float y1, float x2, float y2, int w, int h, bool tap) {
        std::lock_guard gate(mutex_);
        if (!shown_ || lastShown_ != revision_ || w <= 0 || h <= 0) return 0;
        const auto x = x1 * bufferW_ / w, y = y1 * bufferH_ / h;
        const auto point = clip_.unproject(x, y);
        if (!point) return 0;
        if (tap && !clip_.unproject(x2 * bufferW_ / w, y2 * bufferH_ / h)) return 0;
        Action action = Action::None;
        if (tap) action = panel_.tap(*point);
        else {
            const auto dy = (y2-y1) * bufferH_ / h * kHeight / clip_.h;
            const auto dx = (x2-x1) * bufferW_ / w * kWidth / clip_.w;
            if (!std::isfinite(dy) || !std::isfinite(dx) || std::abs(dy) > 2*kHeight || std::abs(dx) > 2*kWidth) return 0;
            panel_.drag(*point, int(dx), int(dy));
        }
        ++revision_;
        changed_.notify_one();
        return jint(action);
    }
    jint menu_key(int key) {
        std::lock_guard gate(mutex_);
        if (!window_ || !input_.menu || !shown_) return 0;
        const auto action = panel_.menuKey(key);
        ++revision_;
        changed_.notify_one();
        return jint(action);
    }
private:
    void run() {
        try { loop(); }
        catch (const std::exception& e) {
            __android_log_print(ANDROID_LOG_ERROR, kLog, "Native renderer stopped: %s", e.what());
        }
    }
    void loop() {
        Retail art;
        Feed feed;
        auto pixels = std::make_unique<Canvas>();
        std::string disc;
        Snapshot last;
        Qol lastQol;
        uint64_t painted = std::numeric_limits<uint64_t>::max();
        uint64_t seen = painted;
        std::unique_lock gate(mutex_);
        while (!stop_) {
            const auto until = [&] { return stop_ || revision_ != seen; };
            if (window_ && input_.running) changed_.wait_for(gate, std::chrono::milliseconds(240), until);
            else changed_.wait(gate, until);
            if (stop_) break;
            seen = revision_;
            if (!window_) {
                gate.unlock();
                feed.close();
                gate.lock();
                continue;
            }
            const auto rev = seen;
            const auto path = path_;
            const auto in = input_;
            Panel next = panel_;
            gate.unlock();
            if (disc != path) {
                disc = path;
                const auto status = art.open(disc);
                __android_log_print(ANDROID_LOG_INFO, kLog, "Retail disc assets: %s (GC6E01 rev 0)",
                    status == DiscStatus::Ready ? "ready" : status == DiscStatus::Absent ? "absent" : "refused");
            }
            if (!in.running) feed.close();
            auto snap = in.running && art.status() == DiscStatus::Ready ? feed.read() : Snapshot{};
            const auto qol = feed.controls();
            if (painted == rev && snap == last && qol == lastQol) { gate.lock(); continue; }
            next.draw(*pixels, art, snap, in, qol);
            gate.lock();
            if (!stop_ && window_ && revision_ == rev && present(*pixels)) {
                shown_ = true;
                lastShown_ = painted = rev;
                panel_ = std::move(next);
                if (last != snap || !logged_ || loggedPage_ != panel_.page() || loggedRunning_ != in.running ||
                    loggedMenu_ != in.menu || lastQol != qol) {
                    __android_log_print(ANDROID_LOG_INFO, kLog,
                        "Posted %dx%d: running=%d page=%d link=%d phase=%u floor=%u party=%zu items=%zu menu=%d controls=%d fps=%d hz=%d",
                        bufferW_, bufferH_, int(in.running), int(panel_.page()), int(snap.link),
                        snap.phase, snap.floor, snap.party.size(), snap.items.size(), in.menu, int(qol.available), qol.fps, qol.retraces);
                    logged_ = true;
                    loggedPage_ = panel_.page();
                    loggedRunning_ = in.running;
                    loggedMenu_ = in.menu;
                }
                last = std::move(snap);
                lastQol = qol;
            } else if (!stop_ && window_ && revision_ == rev && !in.running) {
                // A freshly created consumer may not accept its first buffer until layout runs.
                changed_.wait_for(gate, std::chrono::milliseconds(240), until);
                if (revision_ == rev) seen = std::numeric_limits<uint64_t>::max();
            }
        }
    }
    bool present(const Canvas& frame) {
        ANativeWindow_Buffer b{};
        if (ANativeWindow_lock(window_, &b, nullptr) != 0) return false;
        const auto fit = viewport(b.width, b.height);
        const bool ok = b.bits && b.stride >= b.width && fit.w > 0 && fit.h > 0 &&
            (b.format == WINDOW_FORMAT_RGBA_8888 || b.format == WINDOW_FORMAT_RGBX_8888);
        if (ok) {
            auto* output = static_cast<Pixel*>(b.bits);
            constexpr auto black = rgba(8,17,23);
            for (int y = 0; y < b.height; ++y) {
                auto* row = output + size_t(y)*b.stride;
                if (y < fit.y || y >= fit.y+fit.h) { std::fill_n(row, b.width, black); continue; }
                std::fill_n(row, fit.x, black);
                const auto* src = frame.pixels.data() + size_t((y-fit.y)*kHeight/fit.h)*kWidth;
                if (fit.w == kWidth) std::memcpy(row+fit.x, src, kWidth*sizeof(Pixel));
                else for (int x = 0; x < fit.w; ++x) row[fit.x+x] = src[x*kWidth/fit.w];
                std::fill(row+fit.x+fit.w, row+b.width, black);
            }
        }
        const auto posted = ANativeWindow_unlockAndPost(window_);
        if (!ok || posted) return false;
        clip_ = fit;
        bufferW_ = b.width;
        bufferH_ = b.height;
        return true;
    }

    std::mutex mutex_;
    std::condition_variable changed_;
    bool stop_ = false, shown_ = false;
    ANativeWindow* window_ = nullptr;
    int bufferW_ = 0, bufferH_ = 0;
    Rect clip_{};
    std::string path_;
    PanelInput input_;
    Panel panel_;
    uint64_t revision_ = 0, lastShown_ = 0;
    bool logged_ = false, loggedRunning_ = false;
    Page loggedPage_ = Page::Party;
    int loggedMenu_ = 0;
    std::thread worker_;
};

Session* instance(jlong ref) { return reinterpret_cast<Session*>(static_cast<uintptr_t>(ref)); }
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_create(JNIEnv*, jobject) {
    try { return static_cast<jlong>(reinterpret_cast<uintptr_t>(new Session)); }
    catch (const std::exception& e) {
        __android_log_print(ANDROID_LOG_ERROR, kLog, "Native renderer unavailable: %s", e.what());
        return 0;
    }
}
extern "C" JNIEXPORT void JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_destroy(JNIEnv*, jobject, jlong ref) {
    delete instance(ref);
}
extern "C" JNIEXPORT void JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_surface(JNIEnv* env, jobject, jlong ref, jobject surface) {
    if (auto* s = instance(ref)) s->surface(surface ? ANativeWindow_fromSurface(env, surface) : nullptr);
}
extern "C" JNIEXPORT void JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_update(JNIEnv* env, jobject, jlong ref,
    jstring path, jint mode, jboolean running, jboolean ready, jint saves, jboolean menu) {
    auto* s = instance(ref);
    if (!s || !path || mode < 0 || mode > 2) return;
    const char* chars = env->GetStringUTFChars(path, nullptr);
    if (!chars) return;
    try { s->update(chars, mode, running, ready, saves, menu); }
    catch (const std::exception& e) { __android_log_print(ANDROID_LOG_ERROR, kLog, "Update refused: %s", e.what()); }
    env->ReleaseStringUTFChars(path, chars);
}
extern "C" JNIEXPORT jint JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_touch(JNIEnv*, jobject, jlong ref,
    jfloat x1, jfloat y1, jfloat x2, jfloat y2, jint width, jint height, jboolean tap) {
    auto* s = instance(ref);
    return s ? s->touch(x1,y1,x2,y2,width,height,tap) : 0;
}
extern "C" JNIEXPORT jint JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_option(JNIEnv*, jobject, jint id, jint value) {
    return change_option(id, value);
}
extern "C" JNIEXPORT jint JNICALL
Java_dev_stonedmodder_colosseum_display_NativeCompanionApi_menuKey(JNIEnv*, jobject, jlong ref, jint key) {
    auto* s = instance(ref);
    return s ? s->menu_key(key) : 0;
}