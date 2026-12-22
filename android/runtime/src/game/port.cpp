#include "port.h"

#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstring>
#include <string>

#include "../elf_loader.h"
#include "../hle/hle.h"
#include "../mem.h"
#include "edition.h"  // written by build.sh
#include "span.h"

namespace zb::game {
namespace {

// ------------------------------------------------------------ OBB files

struct Obb {
    const char* name;
    Span span;
};
Obb g_obbs[] = {
    {"main.25.com.playstation.runsackboyrun.obb", {-1, 0, 0, 0}},
    {"patch.42.com.playstation.runsackboyrun.obb", {-1, 0, 0, 0}},
};

int span_read(void* s, char* buf, int n) { return static_cast<Span*>(s)->read(buf, n); }
fpos64_t span_seek(void* s, fpos64_t off, int whence) { return static_cast<Span*>(s)->seek(off, whence); }
int span_close(void* s) {
    delete static_cast<Span*>(s);  // the descriptor is shared and stays open
    return 0;
}

// ------------------------------------------------------------ player name

// Guest address of the chosen name; 0 keeps the game's "Me". Names are never freed, so the game may keep a pointer.
std::atomic<gaddr> g_name{0};
constexpr size_t kMaxName = 63;  // the results screen copies the name into 64 bytes

// Leaderboard::getName(int) and LeaderboardMain::getName(int): rows of 0x1c bytes, name at 0xc, "is the player" at 0x10.
template <u32 kCount, u32 kRows>
u32 row_name(u32 self, i32 i) {
    if (i >= rd<i32>(self + kCount)) return hle::static_string("");
    u32 row = rd<u32>(self + kRows) + static_cast<u32>(i) * 0x1c;
    u32 name = g_name.load();
    return name && rd<u8>(row + 0x10) ? name : rd<u32>(row + 0xc);
}

// GetLoc(int id, int language), with own labels for the buttons that used to open Facebook and the analytics settings.
gaddr g_texts_slot = 0;  // holds the table's address once the game has loaded its texts
u32 get_loc(i32 id, i32 language) {
    static const gaddr options = hle::static_string("PLAYER NAME");
    static const gaddr start = hle::static_string("CHANGE NAME");
    static const gaddr results = hle::static_string("CHANGE YOUR\r\nPLAYER NAME");
    static const gaddr edition = hle::static_string(EDITION_NAME " v" EDITION_VERSION);
    static const gaddr support = hle::static_string(EDITION_SUPPORT "\r\n" EDITION_LINK);
    if (id == 0x1d3) return options;
    if (id == 0x287) return start;
    if (id == 0x29d) return results;
    if (id == 0x1d1) return edition;
    if (id == 0x22e) return support;
    u32 table = rd<u32>(g_texts_slot);
    u32 at = rd<u32>(table + 0x10) * static_cast<u32>(id) + (rd<u32>(table + 4) + static_cast<u32>(language)) * 4;
    const gaddr text = table + rd<u32>(table + at + 0x24);
    if (language > 1 || (id != 0x269 && id != 0x240 && (id < 0x2c5 || id > 0x2cd))) return text;
    // English that is too long for its ribbon or card in the shop, now that the letters are larger.
    std::string s = hp<char>(text);
    for (auto [from, to] : {std::pair{" left!", "!"}, {"SAVE-ME HEARTS", "HEARTS"}, {"MEGA-LUCKY", "MEGA"}})
        if (size_t i = s.find(from); i != s.npos) s.replace(i, strlen(from), to);
    return hle::static_string(s);
}

// ------------------------------------------------------------ options page

gaddr g_update_bounds = 0;  // Menu::Widget::UpdateBounds()

void update(u32 widget) { cpu::call(g_update_bounds, cpu::Args().u32v(widget)); }

void set_image(u32 widget, u32 image, float scale) {
    wr<u32>(widget + 0xcc, image);
    wr<float>(widget + 0x14, scale);
    update(widget);
}

// Runs before MenuOptions::OnBeginEnter(). The row holds six items of 100 bytes at 0x68, each with its icon at 0x20, the
// box and the picture of its tick at 0x38 and 0x50. The first was the analytics switch, the fifth the Facebook switch.
u32 options_enter(u32 self, u32 r1) {
    const u32 first = self + 0x68, fifth = first + 4 * 100;
    for (u32 slot : {first + 0x38, first + 0x50, fifth + 0x38, fifth + 0x50}) {
        u32 widget = rd<u32>(slot);
        wr<u32>(widget, rd<u32>(widget) & ~0x10u);  // hidden, as the game does for the picture quality
        update(widget);
    }
    set_image(rd<u32>(first + 0x20), 0x16a, 1.0f);  // icon_game_info
    wr<float>(first + 0x2c, 86.0f / 130.0f);        // to the size of the other icons in the row
    set_image(rd<u32>(self + 0x60), 0x74, 130.0f / 148.0f);  // icon_hearts, for the link

    // The link stands off a bit: its text is wider than the others. Three widgets each: button, picture, text.
    for (u32 i : {0u, 4u, 8u}) {
        const float credits = rd<float>(rd<u32>(self + 0x44 + i) + 0x38), info = rd<float>(rd<u32>(self + 0x50 + i) + 0x38);
        const u32 link = rd<u32>(self + 0x5c + i);
        wr<float>(link + 0x38, 2 * info - credits + 55);
        update(link);
    }

    // The text of the link takes a tap like the round button above it.
    const u32 text = rd<u32>(self + 0x64);
    wr<u32>(text, rd<u32>(text) | 0x400);
    wr<u32>(text + 0xf0, 3);   // touch area around the middle of the text, where it is drawn
    wr<u32>(text + 0x118, 1);  // the tap sound of the button
    update(text);
    return r1;
}

// Runs before MenuOptions::OnRelease(Widget*): a tap on the edition entry counts as one on GAME INFO, a tap on the text
// of the link as one on its button.
u32 options_release(u32 self, u32 widget) {
    if (widget == rd<u32>(self + 0x64)) return rd<u32>(self + 0x5c);
    bool edition = widget == rd<u32>(self + 0x68) || widget == rd<u32>(self + 0x68 + 0x38);
    return edition ? rd<u32>(self + 0x50) : widget;
}

// ------------------------------------------------------------ credits

// Runs before World::RenderCredits(float): puts our lines above the original ones, which all stay.
// Rows of 8 bytes at 0x268c: u16 style (0 name, 1 role, 2 heading), u16 flags, u32 text from the base at 0x2690.
u32 credits(u32 self, u32 r1) {
    static const struct { u16 style; gaddr text; } ours[] = {
        {2, hle::static_string(EDITION_NAME " v" EDITION_VERSION)}, {0, hle::static_string("\n")},
        {1, hle::static_string("Android port")}, {0, hle::static_string("MattFor")}, {0, hle::static_string("\n")},
        {1, hle::static_string("ARM64 runtime")}, {0, hle::static_string("KLM-corporation")},
        {0, hle::static_string("with Dynarmic, Boost and dlmalloc")}, {0, hle::static_string("\n")},
        {1, hle::static_string("Original game")}, {0, hle::static_string("\n")},
    };
    constexpr u32 n = std::size(ours);
    u32 rows = rd<u32>(self + 0x268c), base = rd<u32>(self + 0x2690), count = rd<u32>(self + 0x2698);
    if (!count || base + rd<u32>(rows + 4) == ours[0].text) return r1;
    // shortcut: 2 KB stay allocated for each world that shows its credits, free them if that ever adds up
    gaddr all = mem::gmalloc((n + count) * 8);
    if (!all) return r1;
    for (u32 i = 0; i < n; i++) {
        wr<u32>(all + i * 8, ours[i].style);
        wr<u32>(all + i * 8 + 4, ours[i].text - base);
    }
    memcpy(hp<void>(all + n * 8), hp<void>(rows), count * 8);
    wr<u32>(self + 0x268c, all);
    wr<u32>(self + 0x2698, n + count);
    return r1;
}

// ------------------------------------------------------------ safe area

// The game lays out menus and counters from the screen size. It now gets the size without the edges, and the picture of
// all 2D things moves in by the same distance. The 3D scenery and full-screen colours keep the whole screen.
// Distances in surface pixels, from Java before the first surface.
std::atomic<i32> g_side{0}, g_top{0};
gaddr g_lib = 0;

constexpr u32 kScalar = 0x227840, kScalarRecip = 0x227844;  // layout units for a pixel, pixels for a layout unit
constexpr u32 kWidth = 0x227fc8, kHeight = 0x227fcc, kPrimBuffer = 0x2412cc;
constexpr float kDesignWidth = 960, kDesignHeight = 640;  // the smallest screen that the game was made for
constexpr float kReach = 16;  // a touch nearer to the edge than this many layout units counts as one at this distance

struct Range { u32 start, size; };

bool called_from(JitCtx& j, std::initializer_list<Range> callers) {
    u32 at = j.r()[14] - g_lib;
    return std::any_of(callers.begin(), callers.end(), [at](Range r) { return at - r.start < r.size; });
}

struct Screen {
    float width = static_cast<float>(rd<i32>(g_lib + kWidth)), height = static_cast<float>(rd<i32>(g_lib + kHeight));
    float side = static_cast<float>(g_side), top = static_cast<float>(g_top);
    float unit = rd<float>(g_lib + kScalar);
    float right() const { return (width - 2 * side) * unit; }  // the safe area in layout units is 0, 0, right, bottom
    float bottom() const { return (height - 2 * top) * unit; }
};

// Resource::GetScreenWidth() and GetScreenHeight()
template <u32 kSize, std::atomic<i32>* kEdge>
i32 screen_size(JitCtx& j) {
    bool whole = called_from(j, {
        {0x119574, 272}, {0x11a8b4, 248},  // AppMain::Unproject, Project
        {0x11a9d0, 1140}, {0x11ae50, 5572},  // InitGraphics, InitialiseStep
        {0x11f2dc, 400}, {0x11f930, 4664}, {0x121fac, 2044},  // SetReflectParams, Render3D, UpdateFrame
        {0x1aa94c, 256}, {0x1aaf00, 4268}, {0x1ac6f0, 1124}, {0x1cbbf8, 356},  // ComputeClip, World, PostEffects::Comp
    });
    return rd<i32>(g_lib + kSize) - (whole ? 0 : 2 * *kEdge);
}

// Resource::TouchGetPosition(int): in pixels of the safe area. A thumb on the edge still hits the button beside it.
void touch_position(JitCtx& j, u32 out, i32 finger) {
    cpu::call(g_lib + 0x1c3e30, cpu::Args().u32v(out).i32v(finger));
    if (called_from(j, {{0x121fac, 2044}})) return;  // UpdateFrame: any touch
    Screen s;
    const float reach = kReach / s.unit;
    wr<float>(out, std::clamp(rd<float>(out) - s.side, reach, s.width - 2 * s.side - reach));
    wr<float>(out + 4, std::clamp(rd<float>(out + 4) - s.top, reach, s.height - 2 * s.top - reach));
}

// AppMain::Project(FVec3 const&, FVec2&) and Unproject(FVec3 const&, FVec3&)
u32 project(u32 from, u32 to) {
    u32 visible = static_cast<u32>(cpu::call(g_lib + 0x11a8b4, cpu::Args().u32v(from).u32v(to)));
    Screen s;
    if (visible) {
        wr<float>(to, rd<float>(to) - s.side * s.unit);
        wr<float>(to + 4, rd<float>(to + 4) - s.top * s.unit);
    }
    return visible;
}
u32 unproject(u32 from, u32 to) {
    static const gaddr moved = mem::gmalloc(12);  // game thread only
    Screen s;
    wr<float>(moved, rd<float>(from) + s.side * s.unit);
    wr<float>(moved + 4, rd<float>(from + 4) + s.top * s.unit);
    wr<u32>(moved + 8, rd<u32>(from + 8));
    return static_cast<u32>(cpu::call(g_lib + 0x119574, cpu::Args().u32v(moved).u32v(to)));
}

// Runs before AppMain::InitGraphics(): the smallest design size fills the safe area. The game itself had five steps, and
// everything above 1200 lines got the same small one.
u32 scale(u32, u32 r1) {
    Screen s;
    float pixels = std::min((s.width - 2 * s.side) / kDesignWidth, (s.height - 2 * s.top) / kDesignHeight);
    wr<float>(g_lib + kScalar, 1 / pixels);
    wr<float>(g_lib + kScalarRecip, pixels);
    return r1;
}

// Runs before PrimitiveBuffer::AddQuadClip() and AddQuadClipFast(): what passes the safe area is cut at the screen edge.
u32 clip(u32 buffer, u32 r1) {
    if (buffer != rd<u32>(g_lib + kPrimBuffer)) return r1;
    Screen s;
    const u32 box = buffer + 0x54;  // left, top, right, bottom
    if (rd<u32>(box) || rd<u32>(box + 4) || std::abs(rd<float>(box + 8) - s.right()) > 0.5f) return r1;
    if (std::abs(rd<float>(box + 12) - s.bottom()) > 0.5f) return r1;
    wr<float>(box, -s.side * s.unit);
    wr<float>(box + 4, -s.top * s.unit);
    wr<float>(box + 8, (s.width - s.side) * s.unit);
    wr<float>(box + 12, (s.height - s.top) * s.unit);
    return r1;
}

struct Box { float left, top, right, bottom; };
constexpr float kNear = 0.01f;  // a picture turned by 180 degrees misses its corners by a hair

// What spans the safe area or touches its border exactly is scenery: its sides there go to the screen edge, and beyond.
bool spread(const Screen& s, Box& b, float beyond = 0) {
    const float width = s.right(), height = s.bottom(), side = s.side * s.unit + beyond, top = s.top * s.unit + beyond;
    const bool left = b.left < kNear, right = b.right > width - kNear;
    const bool up = b.top < kNear, down = b.bottom > height - kNear;
    const bool touches = std::abs(b.left) < kNear || std::abs(b.right - width) < kNear || std::abs(b.top) < kNear ||
                         std::abs(b.bottom - height) < kNear;
    if (!touches && !(left && right) && !(up && down)) return false;
    if (left) b.left = std::min(b.left, -side);
    if (right) b.right = std::max(b.right, width + side);
    if (up) b.top = std::min(b.top, -top);
    if (down) b.bottom = std::max(b.bottom, height + top);
    return true;
}

// Runs before Hud::AddBorderSprite() and AddBorderSpriteClip(): a box that covers the screen has its round corners outside.
// r2 and r3 are x and y, saved at 8; width, height and border follow at 24.
u32 cover(JitCtx& j, u32, u32 buffer) {
    if (buffer != rd<u32>(g_lib + kPrimBuffer)) return buffer;
    const u32 at = j.r()[13] + 8, size = j.r()[13] + 24;
    const float x = rd<float>(at), y = rd<float>(at + 4);
    Box b{x, y, x + rd<float>(size), y + rd<float>(size + 4)};
    if (!spread(Screen(), b, rd<float>(size + 8))) return buffer;
    wr<float>(at, b.left);
    wr<float>(at + 4, b.top);
    wr<float>(size, b.right - b.left);
    wr<float>(size + 4, b.bottom - b.top);
    return buffer;
}

// Runs before PrimitiveBuffer::Render(): moves the picture into the safe area, and scenery to the screen edge.
u32 render(u32 buffer, u32 r1) {
    if (buffer != rd<u32>(g_lib + kPrimBuffer)) return r1;
    Screen s;
    wr<float>(buffer + 0x34, 2 / (s.width * s.unit));
    wr<float>(buffer + 0x38, -2 / (s.height * s.unit));
    wr<float>(buffer + 0x44, 2 * s.side / s.width - 1);
    wr<float>(buffer + 0x48, 1 - 2 * s.top / s.height);

    // Rows of 20 bytes: a command with the number of its corners at 6 and "lines" at 9, then the corners.
    struct Corner { float x, y, u, v; u32 color; };
    Corner* row = hp<Corner>(rd<u32>(buffer + 0x68));
    for (Corner *end = row + rd<u32>(buffer + 8); row < end;) {
        const bool lines = reinterpret_cast<u8*>(row)[9];
        Corner* next = std::min(row + 1 + reinterpret_cast<u16*>(row)[3], end);
        for (Corner* c = row + 1; !lines && c + 3 <= next; c += 3) {
            const auto [left, right] = std::minmax({c[0].x, c[1].x, c[2].x});
            const auto [top, bottom] = std::minmax({c[0].y, c[1].y, c[2].y});
            Box b{left, top, right, bottom};
            if (!spread(s, b)) continue;
            for (Corner* i = c; i < c + 3; i++) {
                i->x = i->x < left + kNear ? b.left : i->x > right - kNear ? b.right : i->x;
                i->y = i->y < top + kNear ? b.top : i->y > bottom - kNear ? b.bottom : i->y;
            }
        }
        row = next;
    }
    return r1;
}

// ------------------------------------------------------------ text and touch size

constexpr u32 kFonts = 0x241348, kFontSizes = 0x2277bc;
constexpr float kFinger = 66;  // layout units: 7 mm on a 6.8 inch phone
constexpr float kRoom = 106, kShift = 36;

// AppMain::GetTrueTypeFont(FontStyle) and GetTrueTypeFontSize(FontStyle). Styles 16 to 19 are small hand-written capitals,
// hard to read and too wide to grow: they get the menu font.
i32 font_style(i32 style) { return style >= 16 && style <= 19 ? 0 : style; }
u32 font(i32 style) { return rd<u32>(g_lib + kFonts + font_style(style) * 4); }
// The size, in layout units, that gives capitals 1.6 mm high on the same phone. Some fonts have lower letters.
i32 least_size(i32 style) { return style == 12 || style == 15 ? 27 : style == 21 ? 25 : 24; }
i32 font_size(i32 style) {
    style = font_style(style);
    return std::max(rd<i32>(g_lib + kFontSizes + style * 4), least_size(style));
}

// Runs before Menu::Page::RenderButtons(PrimitiveBuffer*): no scale makes a text smaller than least_size. Only what is too
// wide for a card of the shop shrinks: half of it may take kRoom, and kShift more to the left, over the picture.
u32 readable(u32 page, u32 r1) {
    const u32 kind = rd<u32>(page) - g_lib;
    const bool shop = kind == 0x2243c8 || kind == 0x224388;  // vtables of ShopBubbles (every list) and ShopCostumes
    for (u32 w = rd<u32>(page + 0xc); w; w = rd<u32>(w + 0x11c)) {
        const u32 flags = rd<u32>(w);
        const float scale = rd<float>(w + 0x14);
        if (!(flags & 0x10) || !rd<u32>(w + 0xf0) || scale < 0.5f) continue;  // hidden, no text, or still growing
        const i32 style = rd<i32>(w + 0x10c);
        const bool small_print = font_style(style) != style;
        const bool picture = flags & 7;  // keeps its size, and may pulse: only the scale of its text counts
        const float now = (picture ? 1 : scale) * rd<float>(w + 0xec);
        float least = static_cast<float>(least_size(style)) / font_size(style);
        if (kind == 0x223f18 && picture) least = 1.12f;  // NagPage, the info pages: buttons at 0.6 of their size
        float want = small_print ? 1 : std::max(now, least);
        if (shop && small_print && !picture && (flags & 0x200)) {
            const float room = kind == 0x224388 ? kRoom - 10 : kRoom;  // the text of a costume stands more to the right
            const float half = rd<float>(w + 0x104) * want / 2, shift = std::clamp(half - room, 0.0f, kShift);
            want *= std::min(1.0f, (room + shift) / std::max(half, 1.0f));
            wr<float>(w + 0x138, -shift);
        }
        if (now <= 0 || want == now) continue;
        const u32 at = w + (picture ? 0xec : 0x14);
        wr<float>(at, rd<float>(at) * want / now);
    }
    return r1;
}

// Runs before IntroScreen::OnBeginEnter(): "touch anywhere to play" gets the font of the menu button.
u32 intro_enter(u32 self, u32 r1) {
    const u32 text = rd<u32>(self + 0x2190);
    wr<u32>(text + 0x10c, 13);
    wr<float>(text + 0xec, 0.62f);
    wr<u32>(text, rd<u32>(text) | 0x40000);
    update(text);
    return r1;
}

// Runs before AppMain::TouchTestRect(FVec2 const&, FVec2 const&, FVec2*, bool): a small picture gets a touch area of
// kFinger around it. The rows of the title page stand only 50 units apart: with more, one takes taps of the next.
// r0 is saved at 0.
u32 finger(JitCtx& j, u32 at, u32 size) {
    static const gaddr rect = mem::gmalloc(16);  // game thread only
    const u32 page = static_cast<u32>(cpu::call(g_lib + 0x1d73ac, cpu::Args().i32v(0)));  // Menu::GetPage
    const float least = page && rd<u32>(page) == g_lib + 0x224198 ? 50 : kFinger;  // vtable of IntroScreen
    for (u32 i : {0u, 4u}) {
        const float length = rd<float>(size + i), more = std::max(least - length, 0.0f);
        wr<float>(rect + i, rd<float>(at + i) - more / 2);
        wr<float>(rect + 8 + i, length + more);
    }
    wr<u32>(j.r()[13], rect);
    return rect + 8;
}

// ------------------------------------------------------------ patches

constexpr u32 kMovR0False = 0xE3A00000, kMovR0True = 0xE3A00001;

bool patch(elf::Module* m, u32 addr, u32 from, u32 to) {
    u32 now = rd<u32>(m->bias + addr);
    if (now != from) {
        ZLOGE("patch 0x%x: found 0x%08x instead of 0x%08x", addr, now, from);
        return false;
    }
    wr<u32>(m->bias + addr, to);
    return true;
}

void replace(elf::Module* m, u32 addr, u32 first, ThunkFn fn, const char* name) {
    if (patch(m, addr, first, 0xE51FF004)) wr<u32>(m->bias + addr + 4, cpu::make_thunk(fn, name));  // ldr pc, [pc, #-4]
}

// Runs fn(r0, r1) before the function at addr; its result becomes r1. The first two instructions, which must not depend
// on their place, move to the stub.
void before(elf::Module* m, u32 addr, u32 first, u32 second, ThunkFn fn, const char* name) {
    u32 at = m->bias + addr;
    if (rd<u32>(at + 4) != second) {
        ZLOGE("hook 0x%x: unknown code", addr);
        return;
    }
    const u32 code[] = {
        0xE92D500F,              // push {r0-r3, r12, lr}
        0xE59FC018,              // ldr r12, [pc, #24]
        0xE12FFF3C,              // blx r12
        0xE58D0004,              // str r0, [sp, #4]
        0xE8BD500F,              // pop {r0-r3, r12, lr}
        first, second,
        0xE51FF004, at + 8,      // ldr pc, [pc, #-4]
        cpu::make_thunk(fn, name),
    };
    gaddr stub = mem::gmalloc(sizeof code);
    memcpy(hp<void>(stub), code, sizeof code);
    if (patch(m, addr, first, 0xE51FF004)) wr<u32>(at + 4, stub);
}

// Sends the calls of an exported function to fn: slot is its place in the import table, target its own address.
void import_hook(elf::Module* m, u32 slot, u32 target, ThunkFn fn, const char* name) {
    patch(m, slot, m->bias + target, cpu::make_thunk(fn, name));
}

void apply(elf::Module* m) {
    g_lib = m->bias;
    // PlayerState::LoadState: load a save whatever device ID it carries. The old app made the ID from ANDROID_ID,
    // Build.SERIAL and the network operator, and a save with another ID is thrown away. Never start the game without this one.
    if (!patch(m, 0x123028, 0x0A000013, 0xEA000013)) fatal("this is not the game library that the save patch is for");

    g_texts_slot = m->bias + 0x10b9e8 + rd<u32>(m->bias + 0x10ba0c) + rd<u32>(m->bias + 0x10ba10);
    replace(m, 0x10b9d8, 0xE59F202C, &adapt<get_loc>, "GetLoc");
    replace(m, 0x187f98, 0xE590203C, &adapt<row_name<0x3c, 0x4>>, "Leaderboard::getName");
    replace(m, 0x188d1c, 0xE5902080, &adapt<row_name<0x80, 0x48>>, "LeaderboardMain::getName");

    // The Facebook logo becomes Sackboy with a signed sheet, in every place. The images are looked up by this string.
    char* icon = hp<char>(m->bias + 0x20f470);
    if (!strcmp(icon, "button_facebook")) strcpy(icon, "icon_analytics");

    // Options: the analytics switch becomes the edition entry, the link to Google's privacy page the one to our page.
    g_update_bounds = m->bias + 0x1d996c;
    before(m, 0x13a7f8, 0xE92D4070, 0xED2D8B06, &adapt<options_enter>, "MenuOptions::OnBeginEnter");
    before(m, 0x13ae54, 0xE92D48F0, 0xE24DD020, &adapt<options_release>, "MenuOptions::OnRelease");
    before(m, 0x1ae640, 0xE92D4FF0, 0xED2D8B0A, &adapt<credits>, "World::RenderCredits");
    patch(m, 0x13cacc, 0xE2157901, 0xE2157000);  // the edition entry looks active whatever the old switch was
    patch(m, 0x134dbc, 0x42A00000, 0x42C40000);  // labels of the three round buttons: 98 below the icon, not 80
    char* url = hp<char>(m->bias + 0x207498);
    if (!strcmp(url, "http://www.google.com/policies/privacy/partners/")) strcpy(url, "https://" EDITION_LINK);

    patch(m, 0x13a930, 0xEBFBEDF9, kMovR0True);   // options: show the name entry as active
    patch(m, 0x151008, 0xEBFB99FE, kMovR0False);  // no "connect to Facebook" page after every fifth level,
    patch(m, 0x1ad0cc, 0xEBFA29CD, kMovR0False);  // after a new best score,
    patch(m, 0x15ace0, 0x1AFFFF6C, 0xEAFFFF6C);   // and after every fourth run

    import_hook(m, 0x225280, 0x1c1f30, &adapt<screen_size<kWidth, &g_side>>, "GetScreenWidth");
    import_hook(m, 0x226048, 0x1c1f50, &adapt<screen_size<kHeight, &g_top>>, "GetScreenHeight");
    import_hook(m, 0x224f2c, 0x1c3e30, &adapt<touch_position>, "TouchGetPosition");
    import_hook(m, 0x22557c, 0x11a8b4, &adapt<project>, "Project");
    import_hook(m, 0x224d3c, 0x119574, &adapt<unproject>, "Unproject");
    before(m, 0x11a9d0, 0xE92D41F0, 0xED2D8B0C, &adapt<scale>, "InitGraphics");
    before(m, 0x126b08, 0xE92D4FF0, 0xE24DD024, &adapt<clip>, "AddQuadClipFast");
    before(m, 0x1cf7c0, 0xE92D4FF0, 0xE24DD024, &adapt<clip>, "AddQuadClip");
    before(m, 0x1cc750, 0xE92D4FF0, 0xE24DD03C, &adapt<render>, "PrimitiveBuffer::Render");
    before(m, 0x1d62f8, 0xE92D4BF0, 0xED2D8B10, &adapt<cover>, "AddBorderSprite");
    before(m, 0x1d6ff8, 0xE92D4FF0, 0xED2D8B10, &adapt<cover>, "AddBorderSpriteClip");

    replace(m, 0x118138, 0xE59F1010, &adapt<font>, "GetTrueTypeFont");
    replace(m, 0x118158, 0xE59F1010, &adapt<font_size>, "GetTrueTypeFontSize");
    before(m, 0x1d88ac, 0xE92D4FF0, 0xED2D8B10, &adapt<readable>, "Page::RenderButtons");
    before(m, 0x160b04, 0xE92D4FF0, 0xED2D8B04, &adapt<intro_enter>, "IntroScreen::OnBeginEnter");
    before(m, 0x121de4, 0xE92D48F0, 0xED2D8B08, &adapt<finger>, "TouchTestRect");

    // The LittleBigPlanet 3 button leads to web pages that are gone. Bit 0x10 of a widget is "visible"; a hidden one
    // takes no touch. The start screen sets the bit at every visit, the results screen only when it is made.
    patch(m, 0x161284, 0x0A000007, 0xEA000007);  // start screen, picture
    patch(m, 0x1612cc, 0x0A000007, 0xEA000007);  // start screen, box
    patch(m, 0x14eff0, 0xE5801004, 0xE5801000);  // results, picture: flags = 0x20
    patch(m, 0x14f04c, 0xE3800B01, 0xE3C00010);  // results, box
}

}  // namespace

void install_patches() { elf::add_patch_hook(&apply); }

void attach_obbs(AAssetManager* assets) {
    for (Obb& o : g_obbs) {
        if (o.span.fd >= 0) continue;
        AAsset* a = AAssetManager_open(assets, (std::string("obb/") + o.name).c_str(), AASSET_MODE_UNKNOWN);
        off64_t start = 0, len = 0;
        int fd = a ? AAsset_openFileDescriptor64(a, &start, &len) : -1;
        if (a) AAsset_close(a);
        if (fd < 0) fatal("%s is missing from the APK, or compressed", o.name);
        o.span = {fd, start, len, 0};
        ZLOGI("%s: %lld bytes at %lld in the APK", o.name, static_cast<long long>(len), static_cast<long long>(start));
    }
}

FILE* open_obb(const char* path) {
    const char* slash = strrchr(path, '/');
    for (const Obb& o : g_obbs) {
        if (o.span.fd < 0 || strcmp(slash ? slash + 1 : path, o.name) != 0) continue;
        FILE* f = funopen64(new Span(o.span), span_read, nullptr, span_seek, span_close);
        if (f) setvbuf(f, nullptr, _IOFBF, 64 * 1024);
        return f;
    }
    return nullptr;
}

}  // namespace zb::game

extern "C" JNIEXPORT void JNICALL Java_com_playstation_runsackboyrun_JNI_SetEdges(JNIEnv*, jclass, jint side, jint top) {
    zb::game::g_side = side;
    zb::game::g_top = top;
}

extern "C" JNIEXPORT void JNICALL Java_com_playstation_runsackboyrun_JNI_SetPlayerName(JNIEnv* env, jclass, jstring name) {
    const char* s = env->GetStringUTFChars(name, nullptr);
    if (!s) return;
    // The game measures a name as a printf format, so a '%' must never get through.
    bool ok = *s && strlen(s) <= zb::game::kMaxName && !strchr(s, '%');
    zb::game::g_name = ok ? zb::hle::static_string(s) : 0;
    env->ReleaseStringUTFChars(name, s);
}
