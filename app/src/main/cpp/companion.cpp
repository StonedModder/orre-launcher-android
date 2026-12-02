#include "companion.hpp"

#include <algorithm>
#include <charconv>
#include <cmath>

namespace orre {
namespace {
constexpr Rect kBounds{0, 0, kWidth, kHeight};
constexpr Pixel kInk = rgba(240, 248, 242), kSoft = rgba(163, 193, 181), kSignal = rgba(129, 244, 190);
constexpr Pixel kDeep = rgba(8, 17, 23), kDark = rgba(14, 31, 35), kRule = rgba(51, 83, 78);
constexpr Pixel kAmber = rgba(255, 201, 110);

Rect intersect(Rect a, Rect b) {
    const int x = std::max(a.x, b.x), y = std::max(a.y, b.y);
    return {x, y, std::max(0, std::min(a.x+a.w, b.x+b.w)-x), std::max(0, std::min(a.y+a.h, b.y+b.h)-y)};
}
Pixel over(Pixel d, Pixel s) {
    const unsigned a = s >> 24;
    if (!a) return d;
    if (a == 255) return s;
    auto ch = [&](unsigned k) { return ((((s >> k) & 255) * a + ((d >> k) & 255) * (255-a) + 127) / 255); };
    return rgba(ch(0), ch(8), ch(16));
}

Snapshot failure(Link link) { Snapshot empty; empty.link = link; return empty; }
template<class T> bool number(std::string_view s, T& out) {
    if (s.empty()) return false;
    const auto end = s.data() + s.size();
    const auto parsed = std::from_chars(s.data(), end, out);
    return parsed.ec == std::errc{} && parsed.ptr == end;
}
std::vector<std::string_view> fields(std::string_view line) {
    std::vector<std::string_view> f;
    while (f.size() < 10) {
        const auto delim = line.find('\t');
        f.push_back(line.substr(0,delim));
        if (delim == std::string_view::npos) return f;
        line.remove_prefix(delim+1);
    }
    return {};
}
bool valid_text(std::string_view text) {
    if (text.size() > 64) return false;
    for (unsigned char c : text) if (c < 32 || c == 127) return false;
    return true;
}

// Only used for instructions when there is no readable retail font. No stock game art ships.
const Glyph& fallback(uint16_t c) {
    static const Font font = [] {
        constexpr uint8_t letter[][7] = {
            {14,17,17,31,17,17,17},{30,17,17,30,17,17,30},{14,17,16,16,16,17,14},
            {30,17,17,17,17,17,30},{31,16,16,30,16,16,31},{31,16,16,30,16,16,16},
            {14,17,16,23,17,17,15},{17,17,17,31,17,17,17},{14,4,4,4,4,4,14},
            {7,2,2,2,18,18,12},{17,18,20,24,20,18,17},{16,16,16,16,16,16,31},
            {17,27,21,21,17,17,17},{17,25,21,19,17,17,17},{14,17,17,17,17,17,14},
            {30,17,17,30,16,16,16},{14,17,17,17,21,18,13},{30,17,17,30,20,18,17},
            {15,16,16,14,1,1,30},{31,4,4,4,4,4,4},{17,17,17,17,17,17,14},
            {17,17,17,17,17,10,4},{17,17,17,21,21,27,17},{17,17,10,4,10,17,17},
            {17,17,10,4,4,4,4},{31,1,2,4,8,16,31},
            {14,17,19,21,25,17,14},{4,12,4,4,4,4,14},{14,17,1,2,4,8,31},
            {30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},
            {6,8,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},
            {14,17,17,15,1,2,12},{14,17,1,2,4,0,4},{0,0,0,0,0,0,0}
        };
        constexpr std::string_view codes = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789? ";
        Font out;
        for (size_t i = 0; i < codes.size(); ++i) {
            Glyph g{5, 7, std::vector<uint8_t>(35)};
            for (int y = 0; y < 7; ++y) for (int x = 0; x < 5; ++x)
                g.alpha[size_t(y)*5+x] = ((letter[i][y] >> (4-x)) & 1) ? 255 : 0;
            out.glyphs.emplace(uint16_t(codes[i]), std::move(g));
        }
        return out;
    }();
    if (c >= 'a' && c <= 'z') c -= 'a'-'A';
    return font.at(c);
}

uint16_t utf8(std::string_view& rest) {
    const auto c = static_cast<unsigned char>(rest.front());
    rest.remove_prefix(1);
    if (c < 0x80) return c;
    int n;
    unsigned cp;
    if (c >= 0xc2 && c <= 0xdf) { n = 1; cp = c & 31; }
    else if (c >= 0xe0 && c <= 0xef) { n = 2; cp = c & 15; }
    else return '?';
    if (rest.size() < size_t(n)) return '?';
    for (int i = 0; i < n; ++i) {
        const auto b = static_cast<unsigned char>(rest[i]);
        if ((b & 0xc0) != 0x80) return '?';
        cp = (cp << 6) | (b & 63);
    }
    rest.remove_prefix(n);
    return (n == 2 && cp < 0x800) || (cp >= 0xd800 && cp <= 0xdfff) ? '?' : uint16_t(cp);
}

std::string money_text(const Snapshot& live) {
    if (!live.money) return {};
    auto text = std::to_string(*live.money);
    for (int i = int(text.size()) - 3; i > 0; i -= 3) text.insert(size_t(i), ",");
    return "P " + text;
}

constexpr std::string_view kOptionLabels[] = {"FAST-FORWARD", "BOOST RATE", "L + R BUTTON", "SKIP MOVIES",
    "BATTLE ANIMATIONS", "QUICK MOVES", "QUICK STATUS", "SHOW FPS", "SAVE ANYWHERE"};
static_assert(std::size(kOptionLabels) == kOptionCount);
constexpr std::string_view kPocketNames[] = {"ALL POCKETS", "POKE BALLS", "ITEMS", "BERRIES",
    "TMs", "KEY ITEMS", "SCENTS", "PARTNER ITEMS"};
constexpr Rect kMapBox{102,184,416,312};
Rect option_box(int i) { return {22 + (i % 2) * 292, 102 + (i / 2) * 66, 284, 59}; }

std::string option_text(const Qol& qol, int index) {
    const int v = qol.value[size_t(index)];
    if (index == 1) return std::to_string(v) + "x";
    if (index == 2) return v ? "TOGGLE" : "HOLD";
    if (index == 4) {
        if (!v) return "SKIP";
        return std::to_string(v / 10) + (v % 10 ? "." + std::to_string(v % 10) : "") + "x";
    }
    if (index == 8) return v ? "ON (NEXT RUN)" : "OFF (NEXT RUN)";
    return v ? "ON" : "OFF";
}

} // namespace

bool Rect::contains(Point p) const { return p.x >= x && p.y >= y && p.x - x < w && p.y - y < h; }
Rect viewport(int w, int h) {
    if (w <= 0 || h <= 0) return {};
    if (int64_t(w) * kHeight <= int64_t(h) * kWidth) {
        const auto fitted = int(int64_t(w) * kHeight / kWidth);
        return {0, (h-fitted)/2, w, fitted};
    }
    const auto fitted = int(int64_t(h) * kWidth / kHeight);
    return {(w-fitted)/2, 0, fitted, h};
}
std::optional<Point> Rect::unproject(float px, float py) const {
    if (!(px >= x && py >= y && px < x + w && py < y + h)) return std::nullopt;
    return Point{int((px - x)*kWidth/w), int((py - y)*kHeight/h)};
}

Snapshot parse_live(std::string_view bytes, unsigned pid, uint64_t boot_ms) {
    if (bytes.empty()) return {};
    if (bytes.size() > kSnapshotCap || bytes.back() != '\n') return failure(Link::Invalid);
    auto line = [&] {
        const auto end = bytes.find('\n');
        auto f = fields(bytes.substr(0, end));
        bytes.remove_prefix(end+1); // every remaining nonempty string ends in LF
        return f;
    };
    const auto head = line();
    if (head.size() != 6 || head[0] != "ORRE") return failure(Link::Invalid);
    if (head[1] != "1" || head[2] != "GC6E01" || head[3] != "0") return failure(Link::Unsupported);
    unsigned writer;
    uint64_t stamp;
    if (!number(head[4], writer) || !writer || !number(head[5], stamp)) return failure(Link::Invalid);
    if (writer != pid) return {};
    if (stamp > boot_ms || boot_ms - stamp > 2500) return failure(Link::Stale);

    Snapshot s;
    s.link = Link::Live;
    const auto f = bytes.empty() ? std::vector<std::string_view>() : line();
    if (f.size() != 5 || f[0] != "F" || !number(f[1], s.floor) || s.floor > 65535 ||
        !number(f[2], s.area) || s.area > 255 || !number(f[3], s.phase) || s.phase > 3 ||
        !valid_text(f[4])) return failure(Link::Invalid);
    s.place = f[4];
    unsigned slots = 0;
    while (!bytes.empty()) {
        const auto row = line();
        if (row.empty()) break;
        if (row[0] == "E" && row.size() == 1 && bytes.empty()) return s;
        if (s.phase == 0) break;
        if (row[0] == "M" && row.size() == 2 && !s.money) {
            // The retail getter returns a full u32, including balances in imported saves.
            uint32_t wallet;
            if (!number(row[1], wallet)) break;
            s.money = wallet;
        } else if (row[0] == "P" && row.size() == 9 && s.party.size() < 6) {
            Mon p{};
            if (!number(row[1], p.slot) || p.slot >= 6 || (slots & (1u << p.slot)) ||
                !number(row[2], p.species) || !p.species || p.species > 386 || !number(row[3], p.sprite) ||
                !number(row[4], p.level) || !p.level || p.level > 100 ||
                !number(row[5], p.hp) || !number(row[6], p.maxHp) || !p.maxHp || p.maxHp > 65535 ||
                p.hp > p.maxHp || !number(row[7], p.status) || !valid_text(row[8])) break;
            slots |= 1u << p.slot;
            p.name = row[8];
            s.party.push_back(std::move(p));
        } else if (row[0] == "B" && row.size() == 1 && !s.bag) {
            s.bag = true;
        } else if (row[0] == "I" && row.size() == 5 && s.bag && s.items.size() < 256) {
            Item i{};
            if (!number(row[1], i.pocket) || !i.pocket || i.pocket > 7 || !number(row[2], i.id) ||
                !i.id || i.id > 65535 || !number(row[3], i.count) || !i.count || i.count > 999 ||
                !valid_text(row[4])) break;
            i.name = row[4];
            s.items.push_back(std::move(i));
        } else break;
    }
    return failure(Link::Invalid);
}

void Canvas::fill(Rect b, Pixel c) {
    b = intersect(b, kBounds);
    if (b.w <= 0 || b.h <= 0) return;
    for (int y = b.y; y < b.y + b.h; ++y)
        std::fill_n(pixels.data() + size_t(y)*kWidth + b.x, b.w, c);
}
void Canvas::sprite(const Image& src, Rect to, Rect from) {
    if (src.empty() || to.w <= 0 || to.h <= 0) return;
    if (!from.w || !from.h) from = {0, 0, src.w, src.h};
    if (from.w < 0 || from.h < 0 || from.x < 0 || from.y < 0 || from.x+from.w > src.w || from.y+from.h > src.h) return;
    const Rect show = intersect(to, kBounds);
    for (int y = show.y; y < show.y + show.h; ++y) {
        const auto srcY = from.y + (y-to.y)*from.h/to.h;
        for (int x = show.x; x < show.x + show.w; ++x) {
            auto& dst = pixels[size_t(y)*kWidth + x];
            dst = over(dst, src.at(from.x+(x-to.x)*from.w/to.w, srcY));
        }
    }
}
void Canvas::text(const Font& font, std::string_view s, Rect b, int px, Pixel tint, bool center) {
    const Rect clip = intersect(b,kBounds);
    if (clip.w <= 0 || clip.h <= 0 || px <= 0) return;
    const bool useRetail = !font.glyphs.empty();
    auto glyph = [&](uint16_t code) -> const Glyph& { return useRetail ? font.at(code) : fallback(code); };
    auto width = [&](const Glyph& g) { return g.h > 0 ? std::max(1,g.w*px/g.h) : px/2; };
    const int space = useRetail ? std::max(1,px/16) : std::max(2,px/7);
    int x = b.x;
    if (center) {
        auto rest = s;
        int span = 0;
        while (!rest.empty() && span < b.w) span += width(glyph(utf8(rest))) + space;
        x += std::max(0,(b.w-span)/2);
    }
    const int top = b.y + std::max(0,(b.h-px)/2);
    while (!s.empty()) {
        const auto code = utf8(s);
        const auto& g = glyph(code);
        const int w = width(g);
        if (x + w > b.x+b.w) break;
        if (code != ' ' && g.w > 0 && g.h > 0) {
            for (int yy = std::max(top,clip.y); yy < std::min(top+px,clip.y+clip.h); ++yy) {
                for (int xx = std::max(x,clip.x); xx < std::min(x+w,clip.x+clip.w); ++xx) {
                    const auto a = g.alpha[size_t((yy-top)*g.h/px)*g.w + (xx-x)*g.w/w];
                    auto& p = pixels[size_t(yy)*kWidth+xx];
                    p = over(p, (tint & 0xffffffu) | (uint32_t(a) << 24));
                }
            }
        }
        x += w + space;
    }
}

void Panel::draw(Canvas& c, Retail& art, const Snapshot& live, const PanelInput& in, const Qol& qol) {
    hits_.clear();
    if (!menuOpen_ || !in.menu) menuFocus_ = 0;
    menuOpen_ = in.menu != 0;
    menuReady_ = menuOpen_ && qol.available;
    const auto& font = art.font();
    auto text = [&](std::string_view s, Rect r, int size, Pixel color = kInk, bool center = false) {
        c.text(font, s, r, size, color, center);
    };
    auto button = [&](std::string_view label, Rect box, Hit id, bool selected = false) {
        c.fill({box.x+2, box.y+3, box.w-4, box.h-6}, selected ? rgba(45,40,70) : kDark);
        c.sprite(art.image(selected ? Art::Selected : Art::Plate), box, {4,106,257,56});
        text(label, box, 21, selected ? kInk : kSoft, true);
        hit(id, box);
    };
    auto notice = [&](std::string_view title, std::string_view detail) {
        c.sprite(art.image(Art::Pda), {277, 200, 66, 66});
        text(title, {32,280,556,44}, 25, kInk, true);
        text(detail, {22,327,576,36}, 16, kSoft, true);
    };

    c.fill(kBounds, kDeep);
    c.fill({0,0,kWidth,74}, kDark);
    c.fill({0,71,kWidth,3}, kRule);
    c.fill({0,515,kWidth,25}, kDark);
    c.sprite(art.image(Art::Pda), {22,12,46,46});
    text("ORRE COMPANION", {art.image(Art::Pda).empty() ? 24 : 82,10,360,37}, 25);
    text("POK\xc3\x89MON COLOSSEUM", {82,43,365,19}, 13, kSoft);
    if (in.running && !in.menu) button("MENU", {477,8,121,57}, Hit::OpenMenu);
    else text(in.running ? "GAME" : "LAUNCHER", {472,19,125,35}, 17, kSignal, true);

    if (in.menu) {
        if (!menuReady_) {
            notice("GAME CONTROLS UNAVAILABLE", "Waiting for a compatible running core.");
        } else {
            text("PLAY TOOLS", {25,77,560,23}, 15, kSignal);
            for (int i = 0; i < kOptionCount; ++i) {
                const auto box = option_box(i);
                const bool focused = menuFocus_ == i;
                c.fill(box, focused ? rgba(38,52,47) : kDark);
                c.fill({box.x,box.y,box.w,2}, focused ? kSignal : kRule);
                text(kOptionLabels[i], {box.x+13,box.y+3,box.w-26,24}, 16, kSoft);
                text(option_text(qol,i), {box.x+13,box.y+27,box.w-26,27}, 20, kInk);
                hit(static_cast<Hit>(int(Hit::Option0) + i), box);
            }
            if (qol.value[7])
                text(std::to_string(qol.fps) + " FPS  /  " + std::to_string(qol.retraces) + " Hz",
                    option_box(9), 18, kSignal, true);
        }
        button("RETURN TO COMPANION", {128,443,364,61}, Hit::CloseMenu, !menuReady_ || menuFocus_ == 9);
        text("D-PAD: SELECT     A: CHANGE     B / R3: CLOSE", {25,516,570,22}, 12, kSoft, true);
        return;
    }
    if (!in.running) {
        if (in.mode == Mode::Saves) {
            notice("MEMORY CARD", std::to_string(in.saves) + (in.saves == 1 ? " stored save" : " stored saves"));
            button("MANAGE SAVES", {24,449,280,58}, Hit::Saves, true);
            if (in.saves > 0) button("BACK UP SAVES", {316,449,280,58}, Hit::Backup);
            text("Save management runs in the launcher.", {24,516,580,19}, 13, kSoft);
            return;
        }
        if (art.status() == DiscStatus::Ready) {
            c.sprite(art.image(Art::Banner), {118,139,384,128});
            text("THE ORRE REGION", {32,290,556,50}, 29, kInk, true);
            text(in.playable ? "Ready to play" : "Set up the native game core on the top screen.",
                 {30,344,560,28}, 18, kSoft, true);
        } else {
            notice(art.status() == DiscStatus::Absent ? "NO DISC STAGED" : "RETAIL ASSETS UNAVAILABLE",
                   "The companion needs US Colosseum, revision 0.");
        }
        if (in.playable) button("PLAY", {24,449,280,58}, Hit::Play, true);
        else if (art.status() == DiscStatus::Absent) button("CHOOSE DISC", {24,449,280,58}, Hit::PickDisc, true);
        else button("SETTINGS", {24,449,280,58}, Hit::Settings, true);
        if (in.mode == Mode::All) button("SAVES", {316,449,280,58}, Hit::Saves);
        text("Game art reads from your disc.", {24,516,580,19}, 13, kSoft);
        return;
    }
    if (art.status() != DiscStatus::Ready) {
        notice("RETAIL ASSETS UNAVAILABLE", "Only US Colosseum, revision 0, has a native companion.");
        return;
    }
    if (in.mode == Mode::Saves) {
        notice("MEMORY CARD IN USE", "Manage or back up saves after leaving the game.");
        return;
    }
    const Page face = in.mode == Mode::Status ? Page::Party : page_;
    if (in.mode == Mode::All) {
        button("PARTY", {22,84,186,60}, Hit::Party, face == Page::Party);
        button("BAG", {217,84,186,60}, Hit::Bag, face == Page::Bag);
        button("MAP", {412,84,186,60}, Hit::Map, face == Page::Map);
    }
    if (live.link != Link::Live) {
        switch (live.link) {
        case Link::Unsupported: notice("CORE UPDATE NEEDED", "This core does not provide the Orre live interface."); break;
        case Link::Stale: notice("GAME PAUSED", "The last game snapshot has expired."); break;
        case Link::Invalid: notice("LIVE DATA UNAVAILABLE", "The companion rejected an incomplete game snapshot."); break;
        default: notice("WAITING FOR THE GAME", "Live data appears here when the game starts."); break;
        }
        return;
    }
    const auto place = live.place.empty() ? (live.floor ? "ROOM " + std::to_string(live.floor) : "COLOSSEUM") : live.place;
    if (!live.phase) {
        if (face == Page::Map) {
            text("ORRE REGION", {24,155,572,23}, 19, kSignal, true);
            c.sprite(art.image(Art::Map), {102,186,416,312});
            text("World map from the game disc", {24,516,570,20}, 13, kSoft);
        } else {
            notice("NO ACTIVE STORY SESSION", "Continue your save to see live party and bag data.");
        }
        return;
    }
    text(place, {25,149,430,27}, 19, kSignal);
    text(money_text(live), {437,149,161,27}, 19, kAmber, true);
    text(live.phase == 2 ? "BATTLE" : live.phase == 3 ? "STORY" : "FIELD", {25,516,556,22}, 13, kSoft);
    if (qol.available && qol.value[7])
        text(std::to_string(qol.fps) + " FPS / " + std::to_string(qol.retraces) + " Hz", {165,516,217,22}, 13, kSignal, true);

    if (face == Page::Party) {
        if (live.party.empty()) {
            notice("NO PARTY REPORTED", "This part of the game has not published a party.");
            return;
        }
        for (int slot = 0; slot < 6; ++slot) {
            const int x = 22+(slot%2)*292, y = 183+(slot/2)*106;
            const auto exists = std::find_if(live.party.begin(), live.party.end(), [slot](const Mon& p) { return int(p.slot) == slot; });
            if (exists != live.party.end()) continue;
            c.fill({x+2,y+3,282,96}, rgba(12,25,28));
            c.fill({x+2,y+3,282,1}, kRule);
            text("EMPTY SLOT", {x+20,y+26,244,49}, 16, kSoft, true);
        }
        for (const Mon& p : live.party) {
            const int x = 22+int(p.slot%2)*292, y = 183+int(p.slot/2)*106;
            c.fill({x+2,y+3,282,96}, kDark);
            c.sprite(art.image(Art::Plate), {x,y,284,102}, {0,0,246,105});
            c.sprite(art.sprite(p.sprite), {x+9,y+8,83,83});
            const std::string name = p.name.empty() ? "No. " + std::to_string(p.species) : p.name;
            text(name, {x+98,y+9,122,33}, 21);
            text("Lv " + std::to_string(p.level), {x+221,y+9,55,33}, 16, kSignal);
            const int bar = int(p.hp*165u/p.maxHp);
            c.fill({x+99,y+50,169,12}, kDeep);
            c.fill({x+101,y+52,bar,8}, p.hp*5 < p.maxHp ? rgba(243,100,85) : p.hp*2 < p.maxHp ? kAmber : kSignal);
            text("HP " + std::to_string(p.hp) + "/" + std::to_string(p.maxHp), {x+99,y+66,172,28}, 16, kInk);
        }
    } else if (face == Page::Bag) {
        if (!live.bag || live.items.empty()) {
            notice(live.bag ? "BAG EMPTY" : "BAG NOT REPORTED", "Only items reported by the running game appear here.");
            return;
        }
        button("<", {24,181,70,39}, Hit::PocketPrev);
        button(">", {526,181,70,39}, Hit::PocketNext);
        text(kPocketNames[pocket_], {106,181,408,39}, 20, kSignal, true);
        std::vector<const Item*> list;
        for (const auto& item : live.items) if (!pocket_ || int(item.pocket) == pocket_) list.push_back(&item);
        constexpr int visible = 4;
        maxFirstItem_ = std::max(0, int(list.size())-visible);
        firstItem_ = std::clamp(firstItem_, 0, maxFirstItem_);
        for (int i = 0; i < visible && firstItem_+i < int(list.size()); ++i) {
            const auto& item = *list[size_t(firstItem_+i)];
            const int top = 226+i*52;
            c.fill({26,top+1,568,48}, kDark);
            if (item.pocket == 1) c.sprite(art.image(Art::Balls), {36,top+7,33,33}, {46,0,46,48});
            text(item.name.empty() ? "ITEM " + std::to_string(item.id) : item.name, {86,top+1,390,48}, 22);
            text("x" + std::to_string(item.count), {485,top+1,88,48}, 21, kSignal, true);
            c.fill({27,top+49,566,1}, kRule);
        }
        if (firstItem_ > 0) button("PREV", {24,450,178,57}, Hit::Prev);
        if (firstItem_ < maxFirstItem_) button("NEXT", {418,450,178,57}, Hit::Next);
        text(list.empty() ? "POCKET EMPTY" : std::to_string(firstItem_+1) + "-" +
             std::to_string(std::min(int(list.size()),firstItem_+visible)) + " / " + std::to_string(list.size()),
             {206,450,208,57}, 18, kSoft, true);
    } else {
        const auto& map = art.image(Art::Map);
        if (!map.empty()) {
            const int w = map.w * 2 / (zoom_ + 2), h = map.h * 2 / (zoom_ + 2);
            panX_ = std::clamp(panX_, -(map.w-w)/2, (map.w-w)/2);
            panY_ = std::clamp(panY_, -(map.h-h)/2, (map.h-h)/2);
            c.sprite(map, kMapBox, {(map.w-w)/2+panX_,(map.h-h)/2+panY_,w,h});
            button("+", {522,186,76,55}, Hit::ZoomIn);
            button("-", {522,248,76,55}, Hit::ZoomOut);
            if (zoom_ > 0) button("RESET", {522,310,76,55}, Hit::MapReset);
        }
        text("ROOM " + std::to_string(live.floor), {410,516,184,22}, 13, kSoft, true);
    }
}

Action Panel::tap(Point point) {
    for (const auto& [id, box] : hits_) {
        if (!box.contains(point)) continue;
        const int option = int(id) - int(Hit::Option0);
        if (option >= 0 && option < kOptionCount) {
            menuFocus_ = option;
            return static_cast<Action>(kOptionAction + option);
        }
        switch (id) {
        case Hit::Party: page_ = Page::Party; break;
        case Hit::Bag: page_ = Page::Bag; firstItem_ = 0; break;
        case Hit::Map: page_ = Page::Map; break;
        case Hit::Play: return Action::Play;
        case Hit::PickDisc: return Action::PickDisc;
        case Hit::Saves: return Action::OpenSaves;
        case Hit::Settings: return Action::OpenSettings;
        case Hit::Backup: return Action::BackupSaves;
        case Hit::OpenMenu: return Action::OpenMenu;
        case Hit::CloseMenu: return Action::CloseMenu;
        case Hit::Prev: firstItem_ = std::max(0,firstItem_-4); break;
        case Hit::Next: firstItem_ = std::min(maxFirstItem_,firstItem_+4); break;
        case Hit::PocketPrev: pocket_ = (pocket_ + 7) % 8; firstItem_ = 0; break;
        case Hit::PocketNext: pocket_ = (pocket_ + 1) % 8; firstItem_ = 0; break;
        case Hit::ZoomIn: zoom_ = std::min(2, zoom_+1); break;
        case Hit::ZoomOut: zoom_ = std::max(0, zoom_-1); break;
        case Hit::MapReset: zoom_ = panX_ = panY_ = 0; break;
        case Hit::Option0: break; // handled as a range above
        }
        break;
    }
    return Action::None;
}
Action Panel::menuKey(int key) {
    if (!menuOpen_) return Action::None;
    if (key == 5 || (!menuReady_ && key == 4)) return Action::CloseMenu;
    if (!menuReady_) return Action::None;
    switch (key) {
    case 0: menuFocus_ = std::max(0, menuFocus_ - 2); break;
    case 1: menuFocus_ = std::min(9, menuFocus_ + 2); break;
    case 2: menuFocus_ -= menuFocus_ % 2; break;
    case 3: menuFocus_ |= 1; break;
    case 4: return menuFocus_ == 9 ? Action::CloseMenu : static_cast<Action>(kOptionAction + menuFocus_);
    }
    return Action::None;
}

void Panel::drag(Point start, int dx, int dy) {
    if (menuOpen_) return;
    if (page_ == Page::Map && zoom_ && kMapBox.contains(start)) {
        panX_ -= dx * 640 * 2 / (kMapBox.w * (zoom_+2));
        panY_ -= dy * 480 * 2 / (kMapBox.h * (zoom_+2));
    } else if (page_ == Page::Bag && start.y >= 226 && start.y < 444 && std::abs(dy) >= 18) {
        const int rows = std::max(1, std::abs(dy)/52);
        firstItem_ = std::clamp(firstItem_ + (dy < 0 ? rows : -rows), 0, maxFirstItem_);
    }
}
} // namespace orre