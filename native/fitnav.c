/* SPDX-License-Identifier: Apache-2.0 */
/* Fit Nav for Galaxy Fit3 R390XXU0AZA3 Application Hub.
 * Displays mirrored Google Maps minimap frames and navigation cues from the phone. */
#include "ui.h"

#include "fitnav_records.h"

#define MAP_W 240
#define MAP_H 264
#define MAP_PIXELS (MAP_W * MAP_H)
#define MAP_IMG_HDR (4u | ((u32)MAP_W << 10) | ((u32)MAP_H << 21))
#include "fitnav_display.h"

typedef struct {
    u32 mirror_sequence;
    u8 have_mirror, mirror_active, map_buffer;
    u8 awake_ticks, screen_off_was_disabled, brightness_was, reset_menu_open, reset_ticks;
    lv_obj_t *map, *map_img, *popup, *turn_card, *bottom_line, *bottom_divider;
    lv_obj_t *turn[3], *distance, *instruction, *remaining, *eta, *status_dot;
    lv_obj_t *reset_overlay, *reset_cancel, *reset_confirm;
    lv_timer_t *timer;
    char t_distance[TXT_MAX], t_instruction[TXT_MAX];
    char t_remaining[TXT_MAX], t_eta[TXT_MAX];
    Icon map_desc[2];
    u16 *map_pixels[2];
    MapMirror *mirror_files[2];
} FitMaps;

static int load_blob(const char *path, void *data, u32 size) { return blob_load(path, data, size); }

static int newest_nav(NavRecord *out) {
    NavRecord a, b; int ha = load_blob(NAV_PATH_0, &a, sizeof a) && valid_nav(&a);
    int hb = load_blob(NAV_PATH_1, &b, sizeof b) && valid_nav(&b);
    if (!ha && !hb) return 0;
    mcopy(out, (ha && (!hb || newer(a.sequence, b.sequence))) ? (void *)&a : (void *)&b, sizeof *out); return 1;
}
static const MapMirror *newest_mirror(FitMaps *s) {
    int ha = load_blob(MIRROR_PATH_0, s->mirror_files[0], sizeof(MapMirror))
            && valid_mirror(s->mirror_files[0]);
    int hb = load_blob(MIRROR_PATH_1, s->mirror_files[1], sizeof(MapMirror))
            && valid_mirror(s->mirror_files[1]);
    if (!ha && !hb) return 0;
    return ha && (!hb || newer(s->mirror_files[0]->sequence, s->mirror_files[1]->sequence))
            ? s->mirror_files[0] : s->mirror_files[1];
}

static void visible(lv_obj_t *object, int show) {
    if (show) lv_obj_clear_flag(object, FL_HIDDEN); else lv_obj_add_flag(object, FL_HIDDEN);
}
static void map_mask_corners(u16 *pixels) {
    const i32 radius = 21;
    for (i32 y = 0; y < radius; y++) for (i32 x = 0; x < radius; x++) {
        i32 dx = radius - x, dy = radius - y;
        if (dx * dx + dy * dy > radius * radius) {
            pixels[y * MAP_W + x] = C_BLACK;
            pixels[y * MAP_W + (MAP_W - 1 - x)] = C_BLACK;
            pixels[(MAP_H - 1 - y) * MAP_W + x] = C_BLACK;
            pixels[(MAP_H - 1 - y) * MAP_W + (MAP_W - 1 - x)] = C_BLACK;
        }
    }
}

static void render_mirror(FitMaps *s, const MapMirror *mirror) {
    u32 next = s->map_buffer ^ 1u; u16 *pixels = s->map_pixels[next];
    for (u32 y = 0; y < MAP_H; y++) for (u32 x = 0; x < MAP_W; x++) {
        u32 sx = x * MIRROR_W / MAP_W, sy = y * MIRROR_H / MAP_H;
        u32 source = sy * MIRROR_W + sx;
        u8 packed = mirror->pixels[source >> 1];
        pixels[y * MAP_W + x] = mirror->palette[(packed >> ((source & 1u) * 4u)) & 15u];
    }
    map_mask_corners(pixels);
    s->map_desc[next].hdr = MAP_IMG_HDR; s->map_desc[next].data_size = MAP_PIXELS * 2u;
    s->map_desc[next].data = pixels; s->map_desc[next].pad = 0;
    s->map_buffer = (u8)next; lv_img_set_src(s->map_img, &s->map_desc[next]);
    visible(s->map_img, 1);
    s->mirror_sequence = mirror->sequence; s->have_mirror = 1; s->mirror_active = 1;
}

static void refresh_mirror(FitMaps *s) {
    const MapMirror *mirror = newest_mirror(s);
    if (!mirror || !(mirror->flags & FLAG_ACTIVE)) {
        if (s->mirror_active) visible(s->map_img, 0);
        s->mirror_active = 0;
        return;
    }
    if (!s->mirror_active || !s->have_mirror || mirror->sequence != s->mirror_sequence)
        render_mirror(s, mirror);
}

static void layout_summary(FitMaps *s) {
    lv_obj_set_pos(s->popup, 8, 312); lv_obj_set_size(s->popup, 240, 84);
    lv_obj_set_pos(s->bottom_line, 16, 322); lv_obj_set_size(s->bottom_line, 224, 2);
    lv_obj_set_pos(s->remaining, 12, 340); lv_obj_set_width(s->remaining, 104);
    lv_obj_set_pos(s->bottom_divider, 127, 334); lv_obj_set_size(s->bottom_divider, 2, 38);
    lv_obj_set_pos(s->eta, 140, 340); lv_obj_set_width(s->eta, 104);
}

static void layout_guidance(FitMaps *s) {
    lv_obj_set_pos(s->popup, 8, 276); lv_obj_set_size(s->popup, 240, 120);
    lv_obj_set_pos(s->turn_card, 8, 280); lv_obj_set_size(s->turn_card, 58, 76);
    lv_obj_set_pos(s->instruction, 74, 286); lv_obj_set_width(s->instruction, 166);
    lv_obj_set_pos(s->distance, 74, 322); lv_obj_set_width(s->distance, 166);
    lv_obj_set_pos(s->bottom_line, 16, 358); lv_obj_set_size(s->bottom_line, 224, 2);
    lv_obj_set_pos(s->remaining, 12, 366); lv_obj_set_width(s->remaining, 104);
    lv_obj_set_pos(s->bottom_divider, 127, 364); lv_obj_set_size(s->bottom_divider, 2, 28);
    lv_obj_set_pos(s->eta, 140, 366); lv_obj_set_width(s->eta, 104);
}

static void render_turn(FitMaps *s, u8 maneuver) {
    for (int i = 0; i < 3; i++) { visible(s->turn[i], 1); set_bg_color(s->turn[i], C_BTN); }
    if (maneuver == 2) {
        lv_obj_set_pos(s->turn[0], 25, 14); lv_obj_set_size(s->turn[0], 5, 31);
        lv_obj_set_pos(s->turn[1], 12, 14); lv_obj_set_size(s->turn[1], 18, 5);
        lv_obj_set_pos(s->turn[2], 12, 14); lv_obj_set_size(s->turn[2], 5, 13);
    } else if (maneuver == 3) {
        lv_obj_set_pos(s->turn[0], 22, 14); lv_obj_set_size(s->turn[0], 5, 31);
        lv_obj_set_pos(s->turn[1], 22, 14); lv_obj_set_size(s->turn[1], 18, 5);
        lv_obj_set_pos(s->turn[2], 35, 14); lv_obj_set_size(s->turn[2], 5, 13);
    } else if (maneuver == 4 || maneuver == 6) {
        lv_obj_set_pos(s->turn[0], 14, 14); lv_obj_set_size(s->turn[0], 25, 5);
        lv_obj_set_pos(s->turn[1], 14, 14); lv_obj_set_size(s->turn[1], 5, 27);
        lv_obj_set_pos(s->turn[2], 14, 36); lv_obj_set_size(s->turn[2], 18, 5);
    } else if (maneuver == 5) {
        lv_obj_set_pos(s->turn[0], 17, 12); lv_obj_set_size(s->turn[0], 5, 32);
        lv_obj_set_pos(s->turn[1], 22, 12); lv_obj_set_size(s->turn[1], 18, 5);
        lv_obj_set_pos(s->turn[2], 35, 12); lv_obj_set_size(s->turn[2], 5, 14);
    } else {
        lv_obj_set_pos(s->turn[0], 24, 11); lv_obj_set_size(s->turn[0], 5, 34);
        lv_obj_set_pos(s->turn[1], 17, 11); lv_obj_set_size(s->turn[1], 10, 5);
        lv_obj_set_pos(s->turn[2], 27, 11); lv_obj_set_size(s->turn[2], 10, 5);
    }
}

static int text_has_ci(const char *text, const char *needle) {
    if (!text || !needle || !needle[0]) return 0;
    for (u32 i = 0; text[i]; i++) {
        u32 j = 0;
        while (needle[j] && text[i + j]) {
            char a = text[i + j], b = needle[j];
            if (a >= 'A' && a <= 'Z') a = (char)(a + ('a' - 'A'));
            if (b >= 'A' && b <= 'Z') b = (char)(b + ('a' - 'A'));
            if (a != b) break;
            j++;
        }
        if (!needle[j]) return 1;
    }
    return 0;
}

static u8 maneuver_from_instruction(const char *instruction) {
    if (text_has_ci(instruction, "u-turn")) return 4;
    if (text_has_ci(instruction, "keep right")) return 5;
    if (text_has_ci(instruction, "right")) return 3;
    if (text_has_ci(instruction, "left")) return 2;
    if (text_has_ci(instruction, "arrive")) return 7;
    return 1;
}

static void render_waiting(FitMaps *s, const char *status) {
    layout_guidance(s);
    visible(s->popup, 1); visible(s->turn_card, 1);
    visible(s->instruction, 1); visible(s->distance, 1);
    visible(s->bottom_line, 1); visible(s->bottom_divider, 1);
    visible(s->remaining, 1); visible(s->eta, 1);
    set_bg_color(s->popup, 0x0000); set_bg_color(s->turn_card, 0x0000);
    visible(s->map_img, 0);
    for (int i = 0; i < 3; i++) visible(s->turn[i], 0);
    set_txt(s->distance, s->t_distance, "--");
    set_txt(s->instruction, s->t_instruction,
            status && status[0] ? status : "Waiting for route");
    set_txt(s->remaining, s->t_remaining, "--");
    set_txt(s->eta, s->t_eta, "--");
    set_bg_color(s->status_dot, C_MUTED);
}

static void refresh_fallback(FitMaps *s) {
    NavRecord record;
    int have_directions = newest_nav(&record) && (record.flags & FLAG_ACTIVE);
    if (!have_directions && !s->mirror_active) {
        render_waiting(s, "Open Fit Nav on phone");
        return;
    }
    if (s->mirror_active) {
        /* The minimap supplies the guidance. Keep distance and arrival in the footer. */
        layout_summary(s);
        visible(s->popup, 1); visible(s->turn_card, 0);
        for (int i = 0; i < 3; i++) visible(s->turn[i], 0);
        visible(s->instruction, 0); visible(s->distance, 0);
        visible(s->bottom_line, 1); visible(s->bottom_divider, 1);
        visible(s->remaining, 1); visible(s->eta, 1);
        set_bg_color(s->popup, 0x0000);
        set_txt(s->remaining, s->t_remaining,
                have_directions && record.distance[0] ? record.distance : "--");
        set_txt(s->eta, s->t_eta, have_directions && record.eta[0] ? record.eta : "--");
    } else if (record.flags & FLAG_CODE_BRIDGE) {
        layout_guidance(s);
        visible(s->instruction, 1); visible(s->distance, 1);
        visible(s->popup, 1); visible(s->turn_card, 1);
        visible(s->bottom_line, 0); visible(s->bottom_divider, 0);
        visible(s->remaining, 0); visible(s->eta, 0);
        render_turn(s, maneuver_from_instruction(record.line1));
        set_txt(s->instruction, s->t_instruction,
                record.line1[0] ? record.line1 : "Google Maps");
        set_txt(s->distance, s->t_distance, record.eta[0] ? record.eta : "Navigation active");
    } else {
        layout_guidance(s);
        visible(s->instruction, 1); visible(s->distance, 1);
        visible(s->turn_card, 0); visible(s->bottom_line, 1); visible(s->bottom_divider, 1);
        visible(s->remaining, 1); visible(s->eta, 1);
        set_txt(s->remaining, s->t_remaining, "--");
        set_txt(s->distance, s->t_distance, record.distance[0] ? record.distance : "Now");
        set_txt(s->instruction, s->t_instruction, record.line1);
        set_txt(s->eta, s->t_eta, have_directions && record.eta[0] ? record.eta : "--");
    }
    set_bg_color(s->status_dot, 0x07e0);
}

static void tick(lv_timer_t *timer);

static void reset_menu_hide(FitMaps *s) {
    visible(s->reset_overlay, 0);
    s->reset_menu_open = 0;
}

static void fitnav_reset(FitMaps *s) {
    reset_menu_hide(s);
    if (s->timer) lv_timer_del(s->timer);
    s->timer = 0;
    s->mirror_sequence = 0;
    s->have_mirror = 0;
    s->mirror_active = 0;
    s->map_buffer = 0; s->awake_ticks = 0; s->reset_ticks = 2;
    render_waiting(s, "Listening for phone");
    screen_note_activity();
    s->timer = lv_timer_create(tick, 1000, s);
    motor_once(4, 1);
}

static void reset_menu_click(lv_event_t *event) {
    FitMaps *s = (FitMaps *)lv_event_get_user_data(event);
    if (lv_event_get_code(event) != EV_CLICKED) return;
    if (lv_event_get_target(event) == s->reset_confirm) fitnav_reset(s);
    else if (lv_event_get_target(event) == s->reset_cancel) {
        reset_menu_hide(s); motor_once(1, 1);
    }
}

static void fitnav_hold(lv_event_t *event) {
    FitMaps *s = (FitMaps *)lv_event_get_user_data(event);
    if (lv_event_get_code(event) != EV_LONG_PRESSED || s->reset_menu_open) return;
    visible(s->reset_overlay, 1);
    s->reset_menu_open = 1;
    motor_once(1, 1);
}

static void tick(lv_timer_t *timer) {
    FitMaps *s = (FitMaps *)timer_user_data(timer);
    if (s->reset_ticks) { s->reset_ticks--; return; }
    /* Stay below the band's shortest five-second display timeout. */
    if (++s->awake_ticks >= 4) {
        screen_note_activity();
        s->awake_ticks = 0;
    }
    refresh_mirror(s);
    refresh_fallback(s);
}

static void *fitnav_create(lv_obj_t *root) {
    screen_note_activity();
    FitMaps *s = (FitMaps *)app_malloc(sizeof(FitMaps)); if (!s) return 0;
    fill8(s, 0, sizeof(FitMaps));
    s->map_pixels[0] = (u16 *)app_malloc(MAP_PIXELS * 2u);
    s->map_pixels[1] = (u16 *)app_malloc(MAP_PIXELS * 2u);
    s->mirror_files[0] = (MapMirror *)app_malloc(sizeof(MapMirror));
    s->mirror_files[1] = (MapMirror *)app_malloc(sizeof(MapMirror));
    if (!s->map_pixels[0] || !s->map_pixels[1] || !s->mirror_files[0] || !s->mirror_files[1]) {
        if (s->map_pixels[0]) app_free(s->map_pixels[0]);
        if (s->map_pixels[1]) app_free(s->map_pixels[1]);
        if (s->mirror_files[0]) app_free(s->mirror_files[0]);
        if (s->mirror_files[1]) app_free(s->mirror_files[1]);
        app_free(s); return 0;
    }
    s->screen_off_was_disabled = screen_off_disabled();
    s->brightness_was = (u8)screen_brightness_saved();
    screen_set_off_disabled(1);
    screen_brightness_live(FITNAV_BRIGHTNESS);
    mk_text(root, 12, 7, 140, FT_NAME, C_WHITE, ALIGN_LEFT, "Fit Nav");
    lv_obj_t *live = mk_box(root, 174, 6, 74, 32, 16, 0x0122);
    mk_text(live, 7, 4, 48, FT_SMALL, 0x07e0, ALIGN_CENTER, "LIVE");
    s->status_dot = mk_box(live, 58, 11, 9, 9, 5, C_MUTED);
    s->map = mk_box(root, 8, 44, 240, MAP_H, 22, C_CARD);
    s->map_img = lv_img_create(s->map); lv_obj_set_pos(s->map_img, 0, 0);
    s->popup = mk_box(root, 8, 276, 240, 120, 16, 0x0000);
    s->turn_card = mk_box(root, 8, 280, 58, 76, 16, 0x0000);
    for (int i = 0; i < 3; i++) s->turn[i] = mk_box(s->turn_card, 0, 0, 5, 5, 2, C_WHITE);
    s->instruction = mk_text(root, 74, 286, 166, FT_SMALL, C_WHITE, ALIGN_LEFT, "");
    s->distance = mk_text(root, 74, 322, 166, FT_SMALL, 0x05ff, ALIGN_LEFT, "--");
    s->bottom_line = mk_box(root, 16, 358, 224, 2, 1, C_LINE);
    s->remaining = mk_text(root, 12, 366, 104, FT_SMALL, C_WHITE, ALIGN_CENTER, "--");
    s->bottom_divider = mk_box(root, 127, 362, 2, 28, 1, C_LINE);
    s->eta = mk_text(root, 140, 366, 104, FT_SMALL, C_WHITE, ALIGN_CENTER, "--");
    render_waiting(s, "Open Fit Nav on phone");
    refresh_mirror(s);
    refresh_fallback(s);
    s->reset_overlay = mk_box(root, 0, 0, SCREEN_W, SCREEN_H, 0, C_BLACK);
    mk_text(s->reset_overlay, 0, 58, SCREEN_W, FT_NAME, C_WHITE, ALIGN_CENTER,
            "Reset Fit Nav?");
    mk_text(s->reset_overlay, 16, 196, 224, FT_SMALL, C_MUTED, ALIGN_CENTER,
            "The map will reload");
    s->reset_cancel = mk_pill(s->reset_overlay, 6, 344, 118, "Cancel", 0,
            reset_menu_click, s);
    s->reset_confirm = mk_pill(s->reset_overlay, 132, 344, 118, "Reset", 0,
            reset_menu_click, s);
    set_bg_color(s->reset_confirm, C_WARN);
    visible(s->reset_overlay, 0);
    lv_obj_add_event_cb(root, fitnav_hold, EV_LONG_PRESSED, s);
    lv_obj_add_event_cb(live, fitnav_hold, EV_LONG_PRESSED, s);
    lv_obj_add_event_cb(s->map, fitnav_hold, EV_LONG_PRESSED, s);
    lv_obj_add_event_cb(s->popup, fitnav_hold, EV_LONG_PRESSED, s);
    lv_obj_add_event_cb(s->turn_card, fitnav_hold, EV_LONG_PRESSED, s);
    s->timer = lv_timer_create(tick, 1000, s);
    return s;
}

static int fitnav_back(void *state) {
    FitMaps *s = (FitMaps *)state;
    if (!s->reset_menu_open) return 0;
    reset_menu_hide(s); return 1;
}
static void fitnav_destroy(void *state) {
    FitMaps *s = (FitMaps *)state;
    screen_brightness_live(s->brightness_was);
    screen_set_off_disabled(s->screen_off_was_disabled);
    if (s->timer) lv_timer_del(s->timer);
    s->timer = 0;
    if (s->map_pixels[0]) app_free(s->map_pixels[0]);
    if (s->map_pixels[1]) app_free(s->map_pixels[1]);
    if (s->mirror_files[0]) app_free(s->mirror_files[0]);
    if (s->mirror_files[1]) app_free(s->mirror_files[1]);
    app_free(s);
}

APP_EXPORT(fitnav, "Fit Nav", 0, fitnav_create, fitnav_back, fitnav_destroy)
