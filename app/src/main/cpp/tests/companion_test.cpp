#include "companion.hpp"
#include <cassert>
#include <fstream>
#include <iostream>
#include <string>

using namespace orre;

static constexpr std::string_view sample =
    "ORRE\t1\tGC6E01\t0\t217\t5000\n"
    "F\t1\t0\t1\tOutskirt Stand\n"
    "M\t10000\n"
    "B\n"
    "P\t0\t197\t161288704\t26\t89\t89\t0\tUMBREON\n"
    "I\t1\t17\t3\tPOTION\n"
    "E\n";

static void ppm(const Canvas& c, const std::string& path) {
    std::ofstream f(path, std::ios::binary);
    f << "P6\n" << kWidth << ' ' << kHeight << "\n255\n";
    for (Pixel p : c.pixels) {
        const char rgb[] = {char(p), char(p >> 8), char(p >> 16)};
        f.write(rgb, 3);
    }
    assert(f.good());
}

int main(int argc, char** argv) {
    const auto good = parse_live(sample, 217, 5100);
    assert(good.link == Link::Live);
    assert(good.floor == 1 && good.place == "Outskirt Stand" && good.money == 10000);
    assert(good.party.size() == 1 && good.party[0].species == 197 && good.party[0].hp == 89);
    assert(good.bag && good.items.size() == 1 && good.items[0].name == "POTION" && good.items[0].count == 3);
    assert(parse_live(sample, 218, 5100).link == Link::Waiting);
    assert(parse_live(sample, 217, 10000).link == Link::Stale);
    assert(parse_live(sample, 217, 4999).link == Link::Stale);
    assert(parse_live(sample.substr(0, sample.size() - 2), 217, 5100).link == Link::Invalid);
    auto bad = std::string(sample);
    bad.replace(5, 1, "2");
    assert(parse_live(bad, 217, 5100).link == Link::Unsupported);
    bad = std::string(sample);
    bad.replace(bad.find("89\t89"), 5, "90\t89");
    assert(parse_live(bad, 217, 5100).link == Link::Invalid);
    assert(parse_live({}, 217, 5100).link == Link::Waiting);

    // WES's 48/48 save, captured from the game thread on the Thor. The wallet is a u32.
    const auto endgame = parse_live(
        "ORRE\t1\tGC6E01\t0\t3618\t21941079\nF\t119\t2\t1\tPHENAC CITY\n"
        "M\t99999999\nP\t0\t341\t161157632\t100\t273\t273\t0\tESPEON\n"
        "P\t1\t342\t161288704\t100\t323\t323\t0\tUMBREON\nB\n"
        "I\t1\t1\t99\tMASTER BALL\nI\t2\t20\t99\tMAX POTION\nE\n", 3618, 21941080);
    assert(endgame.link == Link::Live && endgame.money == 99999999);
    assert(endgame.place == "PHENAC CITY" && endgame.area == 2 && endgame.party.size() == 2);
    assert(endgame.bag && endgame.items.size() == 2);

    const auto fit = viewport(1600, 1080);
    assert(fit.x == 180 && fit.y == 0 && fit.w == 1240 && fit.h == 1080);
    assert(!fit.unproject(179, 10));
    const auto point = fit.unproject(800, 540);
    assert(point && point->x == 310 && point->y == 270);
    assert(!viewport(0, 50).unproject(0, 0));

    if (argc > 1) {
        Retail retail;
        assert(retail.open(argv[1]) == DiscStatus::Ready);
        const auto& mon = retail.sprite(0x099b1200);
        assert(mon.w == 64 && mon.h == 64 && mon.at(32,32) == rgba(206,156,222));
        assert(mon.at(0,0) >> 24 == 0);
        assert(retail.sprite(0xdeadbeef).empty());
        const auto& map = retail.image(Art::Map);
        assert(map.w == 640 && map.h == 480 && map.at(320,240) == rgba(200,185,134));
        assert(retail.image(Art::Banner).w == 96);
        assert(retail.font().at('A').w == 15 && retail.font().at('A').h == 22);
        assert(retail.font().at('A').has_ink());

        Canvas frame;
        Panel panel;
        PanelInput inputs{true, false, Mode::All, 1, 0};
        panel.draw(frame, retail, good, inputs);
        const auto first = frame.pixels;
        assert(panel.tap({312,112}) == Action::None && panel.page() == Page::Bag);
        panel.draw(frame, retail, good, inputs);
        assert(first != frame.pixels);
        if (argc > 2) ppm(frame, std::string(argv[2]) + "/bag.ppm");
        assert(panel.tap({530,112}) == Action::None && panel.page() == Page::Map);
        panel.draw(frame, retail, good, inputs);
        if (argc > 2) ppm(frame, std::string(argv[2]) + "/map.ppm");
        assert(panel.tap({100,112}) == Action::None && panel.page() == Page::Party);
        panel.draw(frame, retail, good, inputs);
        if (argc > 2) ppm(frame, std::string(argv[2]) + "/party.ppm");
        auto hurt = good;
        hurt.party[0].hp = 1;
        panel.draw(frame, retail, hurt, inputs);
        assert(first != frame.pixels);
        auto stale = parse_live(sample, 217, 10000);
        panel.draw(frame, retail, stale, inputs);
        assert(first != frame.pixels && stale.party.empty());
        assert(panel.tap({535,38}) == Action::OpenMenu);
        inputs.menu = 1;
        panel.draw(frame, retail, good, inputs);
        assert(panel.tap({260,477}) == Action::CloseMenu);
        Qol controls;
        controls.available = true;
        // Five rows, two columns. The control hits must emit separate commands.
        for (int i = 0; i < 9; ++i) {
            panel.draw(frame, retail, good, inputs, controls);
            assert(int(panel.tap({150 + (i % 2) * 292, 128 + (i / 2) * 66})) == 20 + i);
        }
        inputs.menu = 0;
        panel.draw(frame, retail, endgame, inputs);
        assert(panel.tap({312,112}) == Action::None && panel.page() == Page::Bag);
        panel.draw(frame, retail, endgame, inputs);
        const auto allPockets = frame.pixels;
        panel.tap({567,199}); // Balls, from All
        panel.draw(frame, retail, endgame, inputs);
        const auto balls = frame.pixels;
        assert(balls != allPockets);
        panel.tap({567,199}); // Items
        panel.draw(frame, retail, endgame, inputs);
        assert(frame.pixels != balls);
        inputs = {false, true, Mode::All, 1, 0};
        panel.draw(frame, retail, {}, inputs);
        assert(panel.tap({260,477}) == Action::Play);
        inputs.mode = Mode::Saves;
        panel.draw(frame, retail, {}, inputs);
        assert(panel.tap({260,477}) == Action::OpenSaves);
        if (argc > 2) ppm(frame, std::string(argv[2]) + "/saves.ppm");
    }
    std::cout << "PASS: versioned live feed, geometry, retail pixels and native interaction\n";
}