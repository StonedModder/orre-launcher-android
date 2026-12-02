#include "companion.hpp"

#include <algorithm>
#include <array>
#include <cstdio>
#include <cstring>
#include <span>

namespace orre {
namespace {
using Bytes = std::vector<uint8_t>;
using View = std::span<const uint8_t>;
constexpr size_t kMaxArchive = 8u * 1024 * 1024;
constexpr size_t kFontFromDol = 0x277508, kFontBytes = 0x14ebc;

bool fits(uint64_t off, uint64_t len, uint64_t end) { return off <= end && len <= end - off; }
uint32_t be16(View b, size_t i) { return (uint32_t(b[i]) << 8) | b[i + 1]; }
uint32_t be32(View b, size_t i) { return (be16(b, i) << 16) | be16(b, i + 2); }

struct Range { uint32_t start, size; };
struct Entry { uint32_t id, start, size, stored; bool packed; };
struct File {
    FILE* f = nullptr;
    uint64_t size = 0;
    ~File() { if (f) fclose(f); }
    bool open(const std::string& path) {
        f = fopen(path.c_str(), "rb");
        if (!f || fseeko(f, 0, SEEK_END) != 0) return false;
        const auto n = ftello(f);
        if (n < 0) return false;
        size = uint64_t(n);
        return true;
    }
    Bytes read(uint64_t off, size_t len, size_t cap = kMaxArchive) const {
        if (!len || len > cap || !fits(off, len, size) || fseeko(f, off, SEEK_SET) != 0) return {};
        Bytes v(len);
        if (fread(v.data(), 1, len, f) != len) return {};
        return v;
    }
};

std::unordered_map<std::string, Range> index_disc(const File& f, View h) {
    auto fst = f.read(be32(h, 0x424), be32(h, 0x428), 1024 * 1024);
    if (fst.size() < 12 || be32(fst, 0) != 0x01000000) return {};
    const size_t count = be32(fst, 8);
    if (!count || count > 16384 || !fits(0, count * 12, fst.size())) return {};
    const size_t strings = count * 12;
    std::unordered_map<std::string, Range> out;
    for (size_t i = 1; i < count; ++i) {
        const size_t at = i * 12;
        const auto entry = be32(fst, at), a = be32(fst, at + 4), b = be32(fst, at + 8);
        // These assets are root files; never allow a nested duplicate to shadow a pinned name.
        if (entry >> 24) {
            if (entry >> 24 != 1 || b <= i || b > count) return {};
            i = b - 1;
            continue;
        }
        const size_t name = strings + (entry & 0xffffff);
        if (name >= fst.size() || !fits(a, b, f.size)) return {};
        const auto* begin = reinterpret_cast<const char*>(fst.data() + name);
        const auto* end = static_cast<const char*>(memchr(begin, 0, fst.size() - name));
        if (!end || end - begin > 256 || !out.emplace(std::string(begin, end), Range{a, b}).second)
            return {};
    }
    return out;
}

std::vector<Entry> index_archive(View v) {
    if (v.size() < 0x40 || be32(v, 0) != 0x46535953) return {}; // FSYS
    const size_t count = be32(v, 0x0c), table = be32(v, 0x18);
    if (count > 4096 || !fits(table, 4, v.size())) return {};
    const size_t list = be32(v, table);
    if (!fits(list, count * 4, v.size())) return {};
    std::vector<Entry> entries;
    entries.reserve(count);
    for (size_t i = 0; i < count; ++i) {
        const size_t r = be32(v, list + 4*i);
        if (!fits(r, 40, v.size())) return {};
        const bool packed = (be32(v, r + 12) & 0x80000000u) != 0;
        const uint32_t size = be32(v, r + 8);
        Entry e{be32(v, r), be32(v, r + 4), size, packed ? be32(v, r + 20) : size, packed};
        if (!fits(e.start, e.stored, v.size())) return {};
        entries.push_back(e);
    }
    return entries;
}
Bytes resource(View arc, const Entry& entry) {
    if (!entry.size || entry.size > kMaxArchive) return {};
    const View v = arc.subspan(entry.start, entry.stored);
    if (!entry.packed) return Bytes(v.begin(), v.end());
    if (v.size() < 16 || be32(v, 0) != 0x4c5a5353 || be32(v, 4) != entry.size) return {}; // LZSS
    Bytes output(entry.size);
    std::array<uint8_t, 4096> ring{};
    size_t src = 16, dst = 0, pos = 0xfee;
    auto write = [&](uint8_t byte) {
        output[dst++] = byte;
        ring[pos] = byte;
        pos = (pos + 1) & 0xfff;
    };
    while (dst < output.size()) {
        if (src == v.size()) return {};
        const auto flags = v[src++];
        for (unsigned bit = 0; bit < 8 && dst < output.size(); ++bit) {
            if (flags & (1u << bit)) {
                if (src == v.size()) return {};
                write(v[src++]);
            } else {
                if (v.size() - src < 2) return {};
                const unsigned lo = v[src++], hi = v[src++];
                const unsigned count = 3 + (hi & 15), at = lo | ((hi & 0xf0) << 4);
                for (unsigned j = 0; j < count && dst < output.size(); ++j)
                    write(ring[(at + j) & 0xfff]);
            }
        }
    }
    return output;
}

unsigned u5(unsigned v) { return (v << 3) | (v >> 2); }
unsigned u6(unsigned v) { return (v << 2) | (v >> 4); }
Pixel rgb5a3(unsigned v) {
    if (v & 0x8000) return rgba(u5((v >> 10) & 31), u5((v >> 5) & 31), u5(v & 31));
    const unsigned a = v >> 12;
    return rgba(((v >> 8) & 15) * 17, ((v >> 4) & 15) * 17, (v & 15) * 17,
                (a << 5) | (a << 2) | (a >> 1));
}
Pixel rgb565(unsigned v) { return rgba(u5(v >> 11), u6((v >> 5) & 63), u5(v & 31)); }
Pixel mix(Pixel a, Pixel b, unsigned wa, unsigned wb) {
    auto channel = [&](unsigned shift) {
        return (wa * ((a >> shift) & 255) + wb * ((b >> shift) & 255)) / (wa + wb);
    };
    return rgba(channel(0), channel(8), channel(16));
}
Image decode(View v, int w, int h, unsigned format) {
    if (w <= 0 || h <= 0 || w > 1024 || h > 1024) return {};
    if (format != 0x90 && format != 0x45 && format != 0xb0 && format != 0x44) return {};
    const int tile = format == 0xb0 ? 8 : 4, bytes = format == 0x45 ? 64 : 32;
    const size_t needed = size_t((w + tile - 1) / tile) * ((h + tile - 1) / tile) * bytes;
    if (needed > v.size()) return {};
    Image image{w, h, std::vector<Pixel>(size_t(w) * h)};
    auto set = [&](int x, int y, Pixel pixel) {
        if (x < w && y < h) image.pixels[size_t(y) * w + x] = pixel;
    };
    size_t p = 0;
    for (int y = 0; y < h; y += tile) for (int x = 0; x < w; x += tile, p += bytes) {
        if (format == 0xb0) {
            for (int i = 0; i < 4; ++i) {
                const size_t at = p + i * 8;
                const auto a = be16(v, at), b = be16(v, at + 2);
                const auto ca = rgb565(a), cb = rgb565(b);
                const Pixel colors[] = {ca, cb, a > b ? mix(ca, cb, 2, 1) : mix(ca, cb, 1, 1),
                    a > b ? mix(ca, cb, 1, 2) : 0u};
                for (int dy = 0; dy < 4; ++dy) for (int dx = 0; dx < 4; ++dx)
                    set(x + (i & 1)*4 + dx, y + (i >> 1)*4 + dy, colors[(v[at + 4 + dy] >> (6 - 2*dx)) & 3]);
            }
        } else {
            for (int i = 0; i < 16; ++i) {
                const size_t o = p + 2*i;
                const Pixel c = format == 0x45 ? rgba(v[o + 1], v[o + 32], v[o + 33], v[o]) :
                    format == 0x44 ? rgba(v[o + 1], v[o + 1], v[o + 1], v[o]) : rgb5a3(be16(v, o));
                set(x + (i & 3), y + (i >> 2), c);
            }
        }
    }
    return image;
}

Image texture(View arc, const Entry& entry) {
    const auto data = resource(arc, entry);
    if (data.size() < 0x80) return {};
    return decode(View(data).subspan(0x80), be16(data, 0), be16(data, 2), data[0x0b]);
}

Font retail_font(View bank) {
    if (bank.size() != kFontBytes || be16(bank, 0) != 408 || be32(bank, 4) != 0xcd0) return {};
    Font font;
    uint32_t prev = 0;
    for (size_t i = 0; i < 408; ++i) {
        const size_t at = 16 + 8*i;
        const auto code = be16(bank, at);
        const int w = bank[at + 2], h = bank[at + 3], stride = (w + 1) / 2;
        const size_t from = 0xcd0 + (be32(bank, at + 4) & 0xffffff);
        if ((i && code <= prev) || w > 64 || h <= 0 || h > 64 || !fits(from, stride*h, bank.size()))
            return {};
        prev = code;
        Glyph g{w, h, std::vector<uint8_t>(size_t(w) * h)};
        for (int y = 0; y < h; ++y) for (int x = 0; x < w; ++x)
            g.alpha[size_t(y)*w + x] = ((bank[from + y*stride + x/2] >> ((x & 1) ? 0 : 4)) & 15) * 17;
        font.glyphs.emplace(uint16_t(code), std::move(g));
    }
    return font;
}
} // namespace

struct Retail::Data {
    DiscStatus status = DiscStatus::Absent;
    File file;
    std::unordered_map<std::string, Range> catalog;
    std::array<Image, static_cast<size_t>(Art::Count)> art{};
    Font font;
    Bytes bodies;
    std::vector<Entry> bodyIndex;
    std::unordered_map<uint32_t, Image> bodyCache;
    bool bodiesLoaded = false;
    Bytes read(const char* name) const {
        auto it = catalog.find(name);
        return it == catalog.end() ? Bytes{} : file.read(it->second.start, it->second.size);
    }
    void load(const char* archive, std::initializer_list<std::pair<Art, uint32_t>> requested) {
        const auto buf = read(archive);
        const auto entries = index_archive(buf);
        for (auto [key, id] : requested) {
            const auto it = std::find_if(entries.begin(), entries.end(), [id](const auto& e) { return e.id == id; });
            if (it != entries.end()) art[static_cast<size_t>(key)] = texture(buf, *it);
        }
    }
};

const Glyph& Font::at(uint16_t code) const {
    static const Glyph empty;
    auto it = glyphs.find(code);
    if (it == glyphs.end()) it = glyphs.find('?');
    return it == glyphs.end() ? empty : it->second;
}
bool Glyph::has_ink() const { return std::any_of(alpha.begin(), alpha.end(), [](auto a) { return a != 0; }); }
Retail::Retail() : data_(std::make_unique<Data>()) {}
Retail::~Retail() = default;
DiscStatus Retail::open(const std::string& path) {
    data_ = std::make_unique<Data>();
    auto& d = *data_;
    if (path.empty() || !d.file.open(path)) return d.status;
    const auto h = d.file.read(0, 0x440);
    if (h.empty() || be32(h, 28) != 0xc2339f3d) return d.status = DiscStatus::Invalid;
    if (memcmp(h.data(), "GC6E01", 6) || h[6] || h[7]) return d.status = DiscStatus::Unsupported;
    d.catalog = index_disc(d.file, h);
    if (d.catalog.empty()) return d.status = DiscStatus::Invalid;
    const auto dol = be32(h, 0x420);
    const auto dh = d.file.read(dol, 0x100);
    if (dh.empty() || be32(dh, 4*10) != 0x277500 || be32(dh, 0x48 + 4*10) != 0x8027a500 ||
        be32(dh, 0x90 + 4*10) != 0x1201e0) return d.status = DiscStatus::Unsupported;
    d.font = retail_font(d.file.read(uint64_t(dol) + kFontFromDol, kFontBytes));
    auto banner = d.read("opening.bnr");
    if (banner.size() >= 0x1860 && be32(banner, 0) == 0x424e5231)
        d.art[static_cast<size_t>(Art::Banner)] = decode(View(banner).subspan(0x20), 96, 32, 0x90);
    d.load("pocket_menu.fsys", {{Art::Plate, 0x02071200}, {Art::Selected, 0x02061200},
                               {Art::Balls, 0x05ed1200}, {Art::Status, 0x020a1200}});
    d.load("world_map.fsys", {{Art::Map, 0x0c681200}, {Art::LocationFrame, 0x0c691200}});
    d.load("pda_menu.fsys", {{Art::Pda, 0x05cd1200}});
    if (d.font.glyphs.empty() || image(Art::Banner).empty() || image(Art::Plate).empty() ||
        image(Art::Selected).empty() || image(Art::Map).empty()) return d.status = DiscStatus::Invalid;
    return d.status = DiscStatus::Ready;
}
DiscStatus Retail::status() const { return data_->status; }
const Font& Retail::font() const { return data_->font; }
const Image& Retail::image(Art asset) const { return data_->art[static_cast<size_t>(asset)]; }
const Image& Retail::sprite(uint32_t id) {
    static const Image empty;
    auto& d = *data_;
    if (!id || d.status != DiscStatus::Ready) return empty;
    if (!d.bodiesLoaded) {
        d.bodies = d.read("poke_body.fsys");
        d.bodyIndex = index_archive(d.bodies);
        d.bodiesLoaded = true;
    }
    auto found = d.bodyCache.find(id);
    if (found != d.bodyCache.end()) return found->second;
    const auto it = std::find_if(d.bodyIndex.begin(), d.bodyIndex.end(), [id](const auto& e) { return e.id == id; });
    if (it == d.bodyIndex.end()) return empty;
    if (d.bodyCache.size() >= 48) d.bodyCache.clear();
    return d.bodyCache.emplace(id, texture(d.bodies, *it)).first->second;
}
} // namespace orre
