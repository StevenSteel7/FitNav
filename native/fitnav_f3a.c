/* SPDX-License-Identifier: Apache-2.0 */
#include "f3app.h"
#include "fitnav_f3a_text.h"
#include "fitnav_display.h"

static u32 crc32_update(u32 seed, const u8 *data, u32 length) {
    u32 crc = ~seed;
    while (length--) {
        crc ^= *data++;
        for (int bit = 0; bit < 8; bit++)
            crc = (crc >> 1) ^ ((crc & 1u) ? 0xedb88320u : 0);
    }
    return ~crc;
}
#include "fitnav_records.h"

#define HEADER_Y 8
#define BADGE_W 67
#define MAP_X ((F3_W - MAP_W) / 2)
#define MAP_Y 44
#define MAP_W 250
#define MAP_H 288
#define LIVE_WINDOW_MS 12000u
#define RESET_HOLD_MS 2000u
#define KEEP_AWAKE_MS 3500u
#define DISPLAY_CHECK_MS 250u
#define GREEN RGB(80, 222, 150)
#define BACKGROUND RGB(0, 0, 0)
#define CARD RGB(56, 56, 56)
#define WHITE RGB(255, 255, 255)
#define MUTED RGB(157, 176, 194)
#define BLUE RGB(76, 183, 255)

typedef struct {
    F3App app;
    const F3Api *api;
    u32 last_poll, opened_at;
    u16 status_color;
    u32 last_data, nav_sequence, map_sequence, press_started;
    u8 drawn, sampled, saw_nav, saw_map, live_data, holding, reset_open, suppress_tap;
#ifdef __arm__
    u32 last_awake, last_display_check, brightness_was;
    u8 display_control, screen_off_was_disabled, adaptive_was_running;
#endif
    MapMirror maps[2];
} FitNav;

static int read_record(const F3Api *api, const char *path, void *dst, u32 size) {
    int fd = api->fopen(path, "r");
    if (fd < 0) return 0;
    u32 done = 0;
    while (done < size) {
        int got = api->fread(fd, (u8 *)dst + done, size - done);
        if (got <= 0 || (u32)got > size - done) break;
        done += (u32)got;
    }
    api->fclose(fd);
    return done == size;
}

static void draw_map(u16 *fb, const MapMirror *map) {
    for (u32 y = 0; y < MAP_H; y++) {
        u32 src_row = y * MIRROR_H / MAP_H * MIRROR_W;
        u16 *dst = fb + (y + MAP_Y) * F3_W + MAP_X;
        for (u32 x = 0; x < MAP_W; x++) {
            u32 src = src_row + x * MIRROR_W / MAP_W;
            dst[x] = map->palette[(map->pixels[src >> 1] >> (4u * (src & 1u))) & 15u];
        }
    }
}

static void render_reset_menu(const F3Api *api) {
    u16 *fb = api->fb;
    api->rect(fb, 0, 0, F3_W, F3_H, BACKGROUND);
    fitnav_text(fb, "Close Fit Nav?", 8, 86, 240, WHITE);
    fitnav_text(fb, "Reset closes the app.", 8, 130, 240, MUTED);
    fitnav_text(fb, "Reopen it from Apps.", 8, 160, 240, MUTED);

    api->rrect(fb, 12, 244, 232, 60, 25, RGB(80, 31, 34));
    api->rrect(fb, 13, 245, 230, 58, 24, RGB(174, 52, 56));
    fitnav_text(fb, "Reset and close", 12, 259, 232, WHITE);
    api->rrect(fb, 12, 316, 232, 60, 25, RGB(83, 83, 83));
    api->rrect(fb, 13, 317, 230, 58, 24, CARD);
    fitnav_text(fb, "Cancel", 12, 331, 232, WHITE);
}

static void render_header(const F3Api *api) {
    u16 *fb = api->fb;
    const int left = 8;
    const int right = F3_W - left - BADGE_W;

    char label[5] = "--%";
    int level = api->battery ? api->battery() : -1;
    if (level >= 0 && level <= 100) {
        char *p = label;
        if (level == 100) *p++ = '1';
        if (level >= 10) *p++ = (char)('0' + level / 10 % 10);
        *p++ = (char)('0' + level % 10);
        *p++ = '%';
        *p = 0;
    }
    api->rrect(fb, right, HEADER_Y, BADGE_W, 31, 14, CARD);
    fitnav_text(fb, label, right, HEADER_Y, BADGE_W, WHITE);
}

static void refresh(FitNav *s, u32 now) {
    const F3Api *api = s->api;
    NavRecord a, b;
    int na = read_record(api, NAV_PATH_0, &a, sizeof a) && valid_nav(&a);
    int nb = read_record(api, NAV_PATH_1, &b, sizeof b) && valid_nav(&b);
    const NavRecord *nav = na && (!nb || newer(a.sequence, b.sequence)) ? &a : nb ? &b : 0;
    if (nav) {
        if (s->sampled && (!s->saw_nav || s->nav_sequence != nav->sequence) && (nav->flags & FLAG_ACTIVE)) {
            s->last_data = now;
            s->live_data = 1;
        }
        s->nav_sequence = nav->sequence;
        s->saw_nav = 1;
        if (!(nav->flags & FLAG_ACTIVE)) nav = 0;
    }

    MapMirror *m0 = &s->maps[0], *m1 = &s->maps[1];
    int ma = read_record(api, MIRROR_PATH_0, m0, sizeof *m0) && valid_mirror(m0);
    int mb = read_record(api, MIRROR_PATH_1, m1, sizeof *m1) && valid_mirror(m1);
    const MapMirror *map = ma && (!mb || newer(m0->sequence, m1->sequence)) ? m0 : mb ? m1 : 0;
    if (map) {
        if (s->sampled && (!s->saw_map || s->map_sequence != map->sequence) && (map->flags & FLAG_ACTIVE)) {
            s->last_data = now;
            s->live_data = 1;
        }
        s->map_sequence = map->sequence;
        s->saw_map = 1;
        if (!(map->flags & FLAG_ACTIVE)) map = 0;
    }

    s->sampled = 1;
    int live = (map || nav) && s->live_data && now - s->last_data < LIVE_WINDOW_MS;

    u16 *fb = api->fb;
    api->rect(fb, 0, 0, F3_W, F3_H, BACKGROUND);
    s->status_color = live ? GREEN
            : !s->live_data && now - s->opened_at < LIVE_WINDOW_MS ? BLUE : RGB(246, 90, 90);
    render_header(api);

    if (map) {
        draw_map(fb, map);
        if (nav) {
            api->rect(fb, 111, 344, 2, 34, RGB(114, 114, 114));
            fitnav_summary(fb, nav->distance[0] ? nav->distance : "--", 11, 344, 98, BLUE);
            fitnav_summary(fb, nav->eta[0] ? nav->eta : "--", 115, 344, 130, WHITE);
        }
    } else if (nav) {
        fitnav_text(fb, nav->line1[0] ? nav->line1 : "Google Maps", 8, 115, 240, WHITE);
        fitnav_text(fb, nav->line2, 8, 145, 240, MUTED);
        api->rect(fb, 8, 178, 240, 1, MUTED);
        fitnav_text(fb, nav->distance[0] ? nav->distance : "--", 8, 190, 116, BLUE);
        fitnav_text(fb, nav->eta[0] ? nav->eta : "--", 132, 190, 116, WHITE);
        fitnav_text(fb, "Hold to reset", 8, 357, 240, MUTED);
    } else {
        fitnav_text(fb, "Waiting for a route", 8, 154, 240, WHITE);
        fitnav_text(fb, "Open Fit Nav on phone", 8, 188, 240, MUTED);
        fitnav_text(fb, "Hold to reset", 8, 357, 240, MUTED);
    }
}

/* A 2.8-second smoothstep pulse stays visible at its dimmest point. */
static void render_status_dot(FitNav *s, u32 now) {
    u32 phase = (now - s->opened_at) % 2800u;
    u32 ramp = phase < 1400u ? phase : 2800u - phase;
    u32 t = ramp * 255u / 1400u;
    u32 eased = t * t * (765u - 2u * t) / 65025u;
    u16 color = fitnav_blend(BACKGROUND, s->status_color, 70u + eased * 185u / 255u, 255u);
    s->api->disc(s->api->fb, 20, HEADER_Y + 15, 6, color);
}

static int fitnav_tick(F3App *app, int pressed, int x, int y, int tap) {
    FitNav *s = (FitNav *)app;
    u32 now = s->api->ticks();
#ifdef __arm__
    if (s->display_control && now - s->last_display_check >= DISPLAY_CHECK_MS) {
        s->last_display_check = now;
        if (!screen_off_disabled()) screen_set_off_disabled(1);
        if (screen_brightness_current() != FITNAV_BRIGHTNESS) {
            screen_brightness_live(FITNAV_BRIGHTNESS);
        }
    }
    if (s->display_control && now - s->last_awake >= KEEP_AWAKE_MS) {
        screen_note_activity();
        s->last_awake = now;
    }
#endif
    if (s->reset_open) {
        if (pressed && !s->holding) s->suppress_tap = 0;
        s->holding = pressed != 0;
        if (tap && !s->suppress_tap && x >= 12 && x < 244) {
            if (y >= 244 && y < 304) {
                s->api->vibrate(4);
#ifdef __arm__
                /* wm_open can synchronously delete this window, freeing both
                 * this code and the runtime that is still calling tick().
                 * Queue the stock back request instead. The runtime first
                 * closes the app after return 0; the manager later deletes
                 * the host and releases its framebuffer and loaded code. */
                if (*(const volatile u32 *)0x2c225198u == 0x4ff0e92du) {
                    FITNAV_FW_FN(0x2c225198, void,
                            (int, int, int, int, int, int, int))
                            (3, -1, 0, 0x14, 0x10, 0x10, 1);
                }
#endif
                return 0;
            } else if (y >= 316 && y < 376) {
                s->api->vibrate(1);
            } else {
                return 1;
            }
            s->reset_open = s->drawn = 0;
        } else {
            return 1;
        }
    }

    if (pressed && !s->holding) s->press_started = now;
    s->holding = pressed != 0;
    if (pressed && now - s->press_started >= RESET_HOLD_MS) {
        s->reset_open = s->suppress_tap = 1;
        s->api->vibrate(1);
        render_reset_menu(s->api);
        return 1;
    }
    if (!s->drawn || now - s->last_poll >= 750u) {
        s->drawn = 1;
        s->last_poll = now;
        refresh(s, now);
    }
    render_status_dot(s, now);
    return 1;
}

static void fitnav_close(F3App *app) {
    FitNav *s = (FitNav *)app;
#ifdef __arm__
    if (s->display_control) {
        if (s->adaptive_was_running && screen_adaptive_enabled()) screen_adaptive_resume();
        screen_brightness_live(s->brightness_was);
        screen_set_off_disabled(s->screen_off_was_disabled);
    }
#endif
    s->api->free(s);
}

F3App *f3app_main(const F3Api *api) {
    if (api->version != F3_API_VERSION || api->w != F3_W || api->h != F3_H) return 0;
    FitNav *s = api->malloc(sizeof *s);
    if (!s) return 0;
    s->app.tick = fitnav_tick;
    s->app.close = fitnav_close;
    s->api = api;
    s->opened_at = api->ticks();
    s->status_color = BLUE;
    s->drawn = s->sampled = s->saw_nav = s->saw_map = s->live_data = 0;
    s->holding = s->reset_open = s->suppress_tap = 0;
#ifdef __arm__
    s->display_control = fitnav_display_available();
    if (s->display_control) {
        s->screen_off_was_disabled = screen_off_disabled();
        s->brightness_was = screen_brightness_saved();
        s->adaptive_was_running = screen_adaptive_running() != 0;
        if (s->adaptive_was_running) screen_adaptive_pause();
        screen_set_off_disabled(1);
        screen_brightness_live(FITNAV_BRIGHTNESS);
        screen_note_activity();
        s->last_display_check = s->last_awake = api->ticks();
    }
#endif
    return &s->app;
}
