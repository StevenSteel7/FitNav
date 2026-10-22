/* SPDX-License-Identifier: Apache-2.0 */
#ifndef FITNAV_F3A_TEXT_H
#define FITNAV_F3A_TEXT_H

typedef struct {
    u16 offset;
    u8 advance, width, height;
    signed char left, top;
} FitNavGlyph;
#include "fitnav_roboto.h"

static u32 fitnav_codepoint(const char **text) {
    const u8 *p = (const u8 *)*text;
    u32 code = *p++;
    if (code >= 0xc2 && code <= 0xf4) {
        int n = code < 0xe0 ? 1 : code < 0xf0 ? 2 : 3;
        code &= (1u << (6 - n)) - 1u;
        for (int i = 0; i < n; i++) {
            if ((*p & 0xc0u) != 0x80u) { code = '?'; break; }
            code = (code << 6) | (*p++ & 0x3fu);
        }
    } else if (code >= 0x80u) code = '?';
    *text = (const char *)p;
    return code;
}

static u16 fitnav_blend(u16 dst, u16 ink, u32 alpha, u32 max) {
    u32 remain = max - alpha;
    u32 red = ((dst >> 11) * remain + (ink >> 11) * alpha) / max;
    u32 green = (((dst >> 5) & 63u) * remain + ((ink >> 5) & 63u) * alpha) / max;
    u32 blue = ((dst & 31u) * remain + (ink & 31u) * alpha) / max;
    return (u16)((red << 11) | (green << 5) | blue);
}

static const FitNavGlyph *body_glyph(u32 code) {
    if (code >= 32 && code <= 126) return &body_glyphs[code - 32];
    if (code >= 160 && code <= 255) return &body_glyphs[95 + code - 160];
    return &body_glyphs['?' - 32];
}

static void fitnav_draw_glyph(u16 *fb, const FitNavGlyph *g, const u8 *bitmap,
                              int x, int baseline, int left, int right, u16 ink) {
    const u8 *packed = bitmap + g->offset;
    for (int row = 0; row < g->height; row++) {
        int y = baseline + g->top + row;
        if (y < 0 || y >= F3_H) continue;
        for (int col = 0; col < g->width; col++) {
            int px = x + g->left + col;
            if (px < left || px >= right) continue;
            u32 pixel = (u32)row * g->width + col;
            u32 alpha = (packed[pixel >> 1] >> ((pixel & 1u) ? 0 : 4)) & 15u;
            if (alpha) {
                u16 *dst = fb + y * F3_W + px;
                *dst = alpha == 15 ? ink : fitnav_blend(*dst, ink, alpha, 15);
            }
        }
    }
}

static void fitnav_text(u16 *fb, const char *text, int x, int y, int width, u16 ink) {
    const char *end = text;
    int used = 0;
    while (*end) {
        const char *next = end;
        const FitNavGlyph *g = body_glyph(fitnav_codepoint(&next));
        if (used + g->advance > width) break;
        used += g->advance;
        end = next;
    }
    int pen = x + (width - used) / 2;
    while (text < end) {
        const FitNavGlyph *g = body_glyph(fitnav_codepoint(&text));
        fitnav_draw_glyph(fb, g, body_pixels, pen, y + body_ascent, x, x + width, ink);
        pen += g->advance;
    }
}
static const FitNavGlyph *summary_glyph(u32 code) {
    for (u32 i = 0; summary_chars[i]; i++) {
        if ((u8)summary_chars[i] == code) return &summary_glyphs[i];
    }
    return 0;
}

static void fitnav_summary(u16 *fb, const char *text, int x, int y, int width, u16 ink) {
    int used = 0;
    for (const char *p = text; *p;) {
        const FitNavGlyph *glyph = summary_glyph(fitnav_codepoint(&p));
        if (!glyph || used + glyph->advance > width) {
            fitnav_text(fb, text, x, y + summary_ascent - body_ascent, width, ink);
            return;
        }
        used += glyph->advance;
    }
    int pen = x + (width - used) / 2;
    while (*text) {
        const FitNavGlyph *glyph = summary_glyph(fitnav_codepoint(&text));
        fitnav_draw_glyph(fb, glyph, summary_pixels, pen, y + summary_ascent, x, x + width, ink);
        pen += glyph->advance;
    }
}

#endif
