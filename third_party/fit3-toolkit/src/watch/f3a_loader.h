/* SPDX-License-Identifier: Apache-2.0 */
#include "f3app.h"
#include "legacy_font.h"
#define LR_EXTERNAL_ENTRY
#include "legacy_runtime.h"

#define HUB_DIR "/user/apps"
#define F3A_INDEX HUB_DIR "/index.txt"
#define F3A_INDEX_CAP 4600u
#define F3A_SLOTS 12
typedef F3App *(*F3Entry)(const F3Api *);

struct Inst { Icon icon; char name[24], id[24]; u8 slot; u32 size; u8 data[F3X_ICON_SIZE]; };
typedef struct { char name[24], id[24]; u32 disc, glyph; u8 bits[128]; } F3aInfo;
#include "f3a_icons.h"
typedef struct {
    u32 magic;
    u16 version, flags;
    u32 image, bss, entry, crc, relocations, reserved;
    char pt[16], en[16];
} F3aHeader;
typedef char f3a_header_size[(sizeof(F3aHeader) == 64) ? 1 : -1];

static int read_all(i32 fd, void *out, u32 size) {
    u32 done = 0;
    while (done < size) {
        i32 got = f_read(fd, (u8 *)out + done, size - done);
        if (got <= 0 || (u32)got > size - done) return 0;
        done += (u32)got;
    }
    return 1;
}

static int f3a_id_ok(const char *id) {
    int n = 0;
    for (; id[n]; n++) {
        char c = id[n];
        if (n == 11 || !((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-')) return 0;
    }
    return n > 0;
}

static void f3a_path(char *path, const char *id) {
    put(put(put(path, HUB_DIR "/"), id), ".f3a");
}

static int f3a_hex(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
}

static u32 f3a_color(const char *s, u32 fallback) {
    u32 value = 0;
    for (int i = 0; i < 6; i++) {
        int h = f3a_hex(s[i]);
        if (h < 0) return fallback;
        value = (value << 4) | (u32)h;
    }
    return s[6] ? fallback : value;
}

static int f3a_bits(const char *s, u8 *bits) {
    for (int i = 0; i < 128; i++) {
        int hi = f3a_hex(s[i * 2]);
        if (hi < 0) return 0;
        int lo = f3a_hex(s[i * 2 + 1]);
        if (lo < 0) return 0;
        bits[i] = (u8)((hi << 4) | lo);
    }
    return !s[256];
}

static void f3a_fallback(F3aInfo *app) {
    const u8 *bits = F3A_GLYPHS[0].bits; /* generic app grid */
    for (u32 i = 1; i < sizeof F3A_GLYPHS / sizeof F3A_GLYPHS[0]; i++) {
        const char *a = app->id, *b = F3A_GLYPHS[i].id;
        while (*a && *a == *b) { a++; b++; }
        if (*a == *b) { bits = F3A_GLYPHS[i].bits; break; }
    }
    mcopy(app->bits, bits, sizeof app->bits);
}

/* A stock-size disc, a subtle vertical gradient, and the Manager's glyph.
 * Keep it indexed (2,112 bytes) rather than allocating a full RGB canvas per row. */
static void f3a_icon(Inst *out, const F3aInfo *app) {
    fill8(out->data, 0, sizeof out->data);
    u8 *palette = out->data, *pixels = out->data + 64;
    u32 disc = app->disc, glyph = app->glyph;
    for (int i = 1; i <= 15; i++) {
        u32 c = i == 1 ? glyph : disc;
        int light = i == 1 ? 0 : i >= 2 && i <= 9 ? (9 - i) * 2 : 7;
        int r = (int)((c >> 16) & 255) + light;
        int g = (int)((c >> 8) & 255) + light;
        int b = (int)(c & 255) + light;
        if (r > 255) r = 255;
        if (g > 255) g = 255;
        if (b > 255) b = 255;
        if (i >= 13) {
            int blend = i - 12;
            r = (r*(4-blend) + (int)((glyph >> 16) & 255)*blend)/4;
            g = (g*(4-blend) + (int)((glyph >> 8) & 255)*blend)/4;
            b = (b*(4-blend) + (int)(glyph & 255)*blend)/4;
        }
        palette[i*4] = (u8)b;
        palette[i*4+1] = (u8)g;
        palette[i*4+2] = (u8)r;
        palette[i*4+3] = i >= 10 && i <= 12 ? (u8)((i - 9) * 64) : 255;
    }
    for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
        int coverage = 0;
        for (int sy = 0; sy < 2; sy++) for (int sx = 0; sx < 2; sx++) {
            int dx = x*4 + sx*2 - 127, dy = y*4 + sy*2 - 127;
            if (dx*dx + dy*dy <= 128*128) coverage++;
        }
        int index = coverage == 4 ? 2 + y/8 : coverage ? 9 + coverage : 0;
        if (coverage == 4 && x >= 8 && x < 56 && y >= 8 && y < 56) {
            int ink = 0;
            for (int sy = 0; sy < 2; sy++) for (int sx = 0; sx < 2; sx++) {
                int gx = ((x-8)*4 + sx*2 + 1)/6, gy = ((y-8)*4 + sy*2 + 1)/6;
                if (app->bits[gy*4 + gx/8] & (0x80 >> (gx & 7))) ink++;
            }
            if (ink) index = ink == 4 ? 1 : 12 + ink;
        }
        pixels[y*32 + x/2] |= (u8)(index << ((x & 1) ? 0 : 4));
    }
    out->icon.hdr = ICON_HDR_I4(64, 64);
    out->icon.data_size = sizeof out->data;
    out->icon.data = out->data;
    out->icon.pad = 0;
}

/* Parse the same index written by the original Fit3 Manager. The app ID is
 * stable across index edits, while slot is only a position in this snapshot. */
static int f3a_index(int slot, F3aInfo *app) {
    i32 fd = f_open(F3A_INDEX, "r");
    if (fd < 0) return 0;
    char *buf = (char *)app_malloc(F3A_INDEX_CAP + 1);
    if (!buf) { f_close(fd); return 0; }
    u32 n = 0;
    while (n < F3A_INDEX_CAP) {
        i32 got = f_read(fd, buf + n, F3A_INDEX_CAP - n);
        if (got <= 0 || (u32)got > F3A_INDEX_CAP - n) break;
        n += (u32)got;
    }
    f_close(fd);
    buf[n] = 0;
    int found = 0;
    for (char *line = buf; line < buf + n;) {
        char *field[6] = {line, 0, 0, 0, 0, 0}, *end = line;
        int count = 1;
        while (end < buf + n && *end != '\n') {
            if (*end == '\r' || *end == ';') {
                char sep = *end;
                *end = 0;
                if (sep == ';' && count < 6) field[count++] = end + 1;
            }
            end++;
        }
        *end = 0;
        line = end + 1;
        if (count < 5 || !f3a_id_ok(field[0]) || slot-- != 0) continue;
        fill8(app, 0, sizeof *app);
        put(app->id, field[0]);
        u8 lang = *(volatile u8 *)0x200fafe0;
        const char *name = (lang == 45 || lang == 46) ? field[3] : field[4];
        if (!*name) name = app->id;
        for (u32 i = 0; name[i] && i < sizeof app->name - 1; i++) app->name[i] = name[i];
        app->glyph = f3a_color(field[1], 0xffffff);
        app->disc = f3a_color(field[2], 0x1a73e8);
        if (count < 6 || !f3a_bits(field[5], app->bits)) f3a_fallback(app);
        found = 1;
        break;
    }
    app_free(buf);
    return found;
}

static int f3a_header(i32 fd, F3aHeader *h) {
    return read_all(fd, h, sizeof *h) && h->magic == 0x31413346u &&
           h->version == F3_API_VERSION && !h->flags && !h->reserved &&
           h->image >= 16 && h->image <= 40000 && h->bss <= 16384 &&
           h->entry < h->image && !(h->entry & 1) && h->relocations <= 4096;
}

static Inst *inst_scan(int slot) {
    F3aInfo item;
    if (!f3a_index(slot, &item)) return 0;
    char path[32];
    f3a_path(path, item.id);
    i32 fd = f_open(path, "r");
    if (fd < 0) return 0;
    F3aHeader h;
    int ok = f3a_header(fd, &h);
    f_close(fd);
    if (!ok) return 0;
    Inst *out = (Inst *)app_malloc(sizeof *out);
    if (!out) return 0;
    fill8(out, 0, sizeof *out);
    mcopy(out->name, item.name, sizeof out->name);
    mcopy(out->id, item.id, sizeof out->id);
    out->slot = (u8)slot;
    out->size = sizeof h + h.image + 4 * h.relocations;
    f3a_icon(out, &item);
    return out;
}

static void *f3a_load(int slot, F3Entry *entry) {
    F3aInfo item;
    if (!f3a_index(slot, &item)) return 0;
    char path[32]; f3a_path(path, item.id);
    i32 fd = f_open(path, "r");
    if (fd < 0) return 0;
    F3aHeader h;
    u8 *code = 0;
    if (!f3a_header(fd, &h)) goto bad;
    u32 mem = (h.image + h.bss + 7) & ~7u;
    code = (u8 *)app_malloc(mem);
    if (!code || ((u32)code & 7u) || !read_all(fd, code, h.image) ||
        crc32_update(0, code, h.image) != h.crc) goto bad;
    fill8(code + h.image, 0, mem - h.image);
    for (u32 i = 0; i < h.relocations; i++) {
        u32 off;
        if (!read_all(fd, &off, sizeof off) || (off & 3) || off > h.image - 4) goto bad;
        u32 *word = (u32 *)(code + off);
        if (*word > h.image + h.bss) goto bad;
        *word += (u32)code;
    }
    f_close(fd);
    __asm__ volatile("dsb\n\tisb" ::: "memory");
    *entry = (F3Entry)((u32)(code + h.entry) | 1u);
    return code;
bad:
    f_close(fd);
    if (code) app_free(code);
    return 0;
}

static const App f3a_app = {"", 0, 0, lr_back, lr_destroy};
