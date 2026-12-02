#pragma once

#include <array>
#include <cstdint>
#include <memory>
#include <optional>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace orre {

constexpr int kWidth = 620, kHeight = 540;
constexpr size_t kSnapshotCap = 16384;
using Pixel = uint32_t; // RGBA bytes, top row first
constexpr Pixel rgba(unsigned r, unsigned g, unsigned b, unsigned a = 255) {
    return r | (g << 8) | (b << 16) | (a << 24);
}
struct Point { int x, y; };
struct Rect {
    int x, y, w, h;
    bool contains(Point p) const;
    std::optional<Point> unproject(float x, float y) const;
};
Rect viewport(int width, int height);

struct Image {
    int w = 0, h = 0;
    std::vector<Pixel> pixels;
    bool empty() const { return pixels.empty(); }
    Pixel at(int x, int y) const { return pixels[size_t(y) * w + x]; }
};
struct Glyph {
    int w = 0, h = 0;
    std::vector<uint8_t> alpha;
    bool has_ink() const;
};
struct Font {
    std::unordered_map<uint16_t, Glyph> glyphs;
    const Glyph& at(uint16_t code) const;
};

enum class DiscStatus { Absent, Unsupported, Invalid, Ready };
enum class Art { Banner, Plate, Selected, Balls, Map, LocationFrame, Status, Pda, Count };

// Each renderer owns one lazy, read-only retail disc catalogue. Never makes files or loads code.
class Retail {
public:
    Retail();
    ~Retail();
    Retail(const Retail&) = delete;
    Retail& operator=(const Retail&) = delete;
    DiscStatus open(const std::string& path);
    DiscStatus status() const;
    const Image& image(Art asset) const;
    const Image& sprite(uint32_t fsys_id);
    const Font& font() const;
private:
    struct Data;
    std::unique_ptr<Data> data_;
};

enum class Link { Waiting, Unsupported, Invalid, Stale, Live };
struct Mon {
    unsigned slot, species, sprite, level, hp, maxHp, status;
    std::string name;
    bool operator==(const Mon&) const = default;
};
struct Item {
    unsigned pocket, id, count;
    std::string name;
    bool operator==(const Item&) const = default;
};
struct Snapshot {
    Link link = Link::Waiting;
    unsigned floor = 0, area = 0, phase = 0;
    std::string place;
    std::optional<unsigned> money;
    bool bag = false;
    std::vector<Mon> party;
    std::vector<Item> items;
    bool operator==(const Snapshot&) const = default;
};
Snapshot parse_live(std::string_view bytes, unsigned pid, uint64_t boot_ms);

enum class Mode { All = 0, Status = 1, Saves = 2 };
enum class Page { Party, Bag, Map };
enum class Action { None, Play, PickDisc, OpenSaves, OpenSettings, BackupSaves, CloseMenu, OpenMenu };
constexpr int kOptionCount = 9, kOptionAction = 20;
struct Qol {
    bool available = false;
    std::array<int, kOptionCount> value{};
    int fps = 0, retraces = 0;
    bool operator==(const Qol&) const = default;
};
struct PanelInput {
    bool running = false, playable = false;
    Mode mode = Mode::All;
    int saves = 0;
    int menu = 0; // 0: closed, 1: the host's pause menu owns the panel
    bool operator==(const PanelInput&) const = default;
};
struct Canvas {
    std::array<Pixel, kWidth * kHeight> pixels{};
    void fill(Rect b, Pixel c);
    void sprite(const Image& src, Rect to, Rect from = {});
    void text(const Font& font, std::string_view s, Rect bounds, int px, Pixel tint,
              bool centered = false);
};

class Panel {
public:
    Page page() const { return page_; }
    void draw(Canvas& c, Retail& art, const Snapshot& live, const PanelInput& in, const Qol& qol = {});
    Action tap(Point point);
    Action menuKey(int key);
    void drag(Point start, int dx, int dy);
private:
    enum class Hit { Party, Bag, Map, Play, PickDisc, Saves, Settings, Backup, OpenMenu, CloseMenu, Prev, Next,
        PocketPrev, PocketNext, ZoomOut, ZoomIn, MapReset, Option0 };
    void hit(Hit id, Rect rect) { hits_.emplace_back(id, rect); }
    Page page_ = Page::Party;
    int firstItem_ = 0, maxFirstItem_ = 0;
    int pocket_ = 0, zoom_ = 0, panX_ = 0, panY_ = 0, menuFocus_ = 0;
    bool menuOpen_ = false, menuReady_ = false;
    std::vector<std::pair<Hit, Rect>> hits_;
};

} // namespace orre