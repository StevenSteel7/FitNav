/* Compatibility host for the original Fit3 .f3a app sources.
 *
 * The old apps render a 256x402 RGB565 framebuffer through F3Api and receive a
 * 33 ms tick. Application Hub apps use LVGL create/back/destroy callbacks.
 * This adapter hosts the old API in one .f3x app without changing the game
 * logic. It is intentionally specific to R390XXU0AZA3, like ui.h itself.
 */
#ifndef FIT3_LEGACY_RUNTIME_H
#define FIT3_LEGACY_RUNTIME_H

#define LR_PIXELS ((u32)F3_W * (u32)F3_H)
#define LR_IMAGE_CF_TRUE_COLOR 4u

typedef struct { i32 x, y; } LrPoint;
#define lr_indev_get_point(i, p) F(0x2c279310, void, (lv_indev_t *, LrPoint *))(i, p)
#define lr_obj_invalidate(o) F(0x2c2782a8, void, (lv_obj_t *))(o)
#define lr_rtc_get(p) F(0x2c0cb8f5, void, (void *))(p)
#define lr_battery_get(t, p) F(0x2c0a9e25, i32, (i32, i32 *))(t, p)

typedef struct {
    lv_obj_t *root, *image;
    lv_timer_t *timer;
    lv_indev_t *indev;
    F3App *app;
    F3Api api;
    Icon image_dsc;
    u16 *fb;
    i32 pressed, x, y, tap;
} LrState;

static void lr_zero(void *p, u32 n) { u8 *b = (u8 *)p; while (n--) *b++ = 0; }
static void *lr_malloc(u32 n) { return app_malloc(n); }
static void lr_free(void *p) { app_free(p); }
static u32 lr_ticks(void) { return lv_tick_get(); }
static void lr_vibrate(i32 id) { motor_once((u32)id, 0); }

static void lr_rect(u16 *fb, i32 x, i32 y, i32 w, i32 h, u16 c) {
    if (w <= 0 || h <= 0 || x >= F3_W || y >= F3_H || x + w <= 0 || y + h <= 0) return;
    i32 x0 = x < 0 ? 0 : x, y0 = y < 0 ? 0 : y;
    i32 x1 = x + w > F3_W ? F3_W : x + w, y1 = y + h > F3_H ? F3_H : y + h;
    for (i32 yy = y0; yy < y1; yy++) {
        u16 *d = fb + yy * F3_W + x0;
        for (i32 xx = x0; xx < x1; xx++) *d++ = c;
    }
}

static void lr_disc(u16 *fb, i32 cx, i32 cy, i32 r, u16 c) {
    if (r < 0) return;
    for (i32 yy = -r; yy <= r; yy++) {
        i32 y = cy + yy; if (y < 0 || y >= F3_H) continue;
        for (i32 xx = -r; xx <= r; xx++) {
            i32 x = cx + xx; if (x >= 0 && x < F3_W && xx * xx + yy * yy <= r * r) fb[y * F3_W + x] = c;
        }
    }
}

static void lr_rrect(u16 *fb, i32 x, i32 y, i32 w, i32 h, i32 r, u16 c) {
    if (w <= 0 || h <= 0) return;
    i32 lim = (w < h ? w : h) / 2; if (r < 0) r = 0; if (r > lim) r = lim;
    if (!r) { lr_rect(fb, x, y, w, h, c); return; }
    lr_rect(fb, x + r, y, w - 2 * r, h, c);
    lr_rect(fb, x, y + r, r, h - 2 * r, c);
    lr_rect(fb, x + w - r, y + r, r, h - 2 * r, c);
    lr_disc(fb, x + r, y + r, r, c); lr_disc(fb, x + w - r - 1, y + r, r, c);
    lr_disc(fb, x + r, y + h - r - 1, r, c); lr_disc(fb, x + w - r - 1, y + h - r - 1, r, c);
}

static u32 lr_char(const char **sp) {
    const u8 *s = (const u8 *)*sp; u32 cp;
    if (s[0] < 0x80) { cp = s[0]; *sp += 1; }
    else if ((s[0] & 0xe0) == 0xc0 && (s[1] & 0xc0) == 0x80) { cp = ((u32)(s[0] & 0x1f) << 6) | (u32)(s[1] & 0x3f); *sp += 2; }
    else { cp = '?'; *sp += 1; }
    return cp >= 32 && cp <= 255 ? cp : (u32)'?';
}

static i32 lr_text_len(const char *s) { i32 n = 0; while (*s) { (void)lr_char(&s); n++; } return n; }
static void lr_text(u16 *fb, i32 x, i32 y, const char *s, i32 scale, u16 c) {
    if (scale < 1) scale = 1;
    if (scale > 12) scale = 12;
    while (*s) {
        u32 cp = lr_char(&s); const u8 *glyph = lr_font[cp - 32];
        for (i32 row = 0; row < 12; row++) for (i32 bit = 0; bit < 8; bit++) if (glyph[row] & (0x80u >> bit))
            lr_rect(fb, x + bit * scale, y + row * scale, scale, scale, c);
        x += 8 * scale;
    }
}
static void lr_ctext(u16 *fb, i32 cx, i32 y, const char *s, i32 scale, u16 c) { lr_text(fb, cx - lr_text_len(s) * 4 * scale, y, s, scale, c); }
static void lr_num(u16 *fb, i32 x, i32 y, i32 value, i32 scale, u16 c) {
    char b[16], t[12]; i32 n = 0, k = 0; u32 v;
    if (value < 0) { b[k++] = '-'; v = (u32)(-(value + 1)) + 1u; } else v = (u32)value;
    do { t[n++] = (char)('0' + v % 10u); v /= 10u; } while (v && n < 11);
    while (n) b[k++] = t[--n];
    b[k] = 0; lr_text(fb, x, y, b, scale, c);
}

static i32 lr_fopen(const char *p, const char *m) { return f_open(p, m); }
static i32 lr_fread(i32 fd, void *p, u32 n) { return f_read(fd, p, n); }
static i32 lr_fwrite(i32 fd, const void *p, u32 n) { return f_write(fd, p, n); }
static i32 lr_fclose(i32 fd) { return (i32)f_close(fd); }
static void lr_time(F3Time *t) {
    i32 w[9]; for (i32 i = 0; i < 9; i++) w[i] = 0; lr_rtc_get(w);
    t->sec = w[1]; t->min = w[2]; t->hour = w[3]; t->day = w[4]; t->month = w[5]; t->year = w[6]; t->wday = w[7];
}
static i32 lr_battery(void) { i32 v = 0; lr_battery_get(1, &v); return v < 0 ? 0 : v > 100 ? 100 : v; }

static void lr_update_point(LrState *s) {
    LrPoint p; if (!s->indev) return;
    lr_indev_get_point(s->indev, &p); s->x = p.x; s->y = p.y;
}

static void lr_event(lv_event_t *e) {
    LrState *s = (LrState *)lv_event_get_user_data(e); u32 code = lv_event_get_code(e);
    if (code == EV_PRESSED || code == 2) {
        s->indev = lv_indev_get_act(); lr_update_point(s); s->pressed = 1;
    } else if (code == EV_CLICKED) {
        if (!s->indev) s->indev = lv_indev_get_act();
        lr_update_point(s); s->tap = 1; s->pressed = 0;
    } else if (code == 3 || code == 8) { lr_update_point(s); s->pressed = 0; }
}

static void lr_timer(lv_timer_t *timer) {
    LrState *s = (LrState *)timer_user_data(timer); if (!s || !s->app) return;
    if (s->pressed) lr_update_point(s);
    i32 tap = s->tap; s->tap = 0;
    if (!s->app->tick(s->app, s->pressed, s->x, s->y, tap)) { if (s->app->close) s->app->close(s->app); s->app = 0; }
    lr_obj_invalidate(s->image);
}

static void *lr_start(lv_obj_t *root, F3App *(*entry)(const F3Api *)) {
    u32 bytes = (u32)sizeof(LrState) + LR_PIXELS * 2u;
    LrState *s = (LrState *)app_malloc(bytes); if (!s) return 0; lr_zero(s, bytes);
    s->root = root; s->fb = (u16 *)((u8 *)s + sizeof(LrState));
    s->api.version = F3_API_VERSION; s->api.fb = s->fb; s->api.w = F3_W; s->api.h = F3_H;
    s->api.malloc = lr_malloc; s->api.free = lr_free; s->api.ticks = lr_ticks; s->api.vibrate = lr_vibrate;
    s->api.rect = lr_rect; s->api.rrect = lr_rrect; s->api.disc = lr_disc; s->api.text = lr_text; s->api.ctext = lr_ctext; s->api.num = lr_num;
    s->api.fopen = lr_fopen; s->api.fread = lr_fread; s->api.fwrite = lr_fwrite; s->api.fclose = lr_fclose;
    { u8 lang = *(volatile u8 *)0x200fafe0; s->api.lang_pt = (lang == 45 || lang == 46); }
    s->api.time = lr_time; s->api.battery = lr_battery;
    s->image_dsc.hdr = LR_IMAGE_CF_TRUE_COLOR | ((u32)F3_W << 10) | ((u32)F3_H << 21);
    s->image_dsc.data_size = LR_PIXELS * 2u; s->image_dsc.data = s->fb; s->image_dsc.pad = 0;
    s->app = entry(&s->api); if (!s->app) { app_free(s); return 0; }
    s->image = lv_img_create(root); lv_img_set_src(s->image, &s->image_dsc); lv_obj_set_pos(s->image, 0, 0); lv_obj_add_flag(s->image, FL_CLICKABLE);
    lv_obj_add_event_cb(s->image, lr_event, 0, s);
    s->timer = lv_timer_create(lr_timer, 33, s); return s;
}
#ifndef LR_EXTERNAL_ENTRY
static void *lr_create(lv_obj_t *root) { return lr_start(root, f3app_main); }
#endif
static i32 lr_back(void *state) { (void)state; return 0; }
static void lr_destroy(void *state) {
    LrState *s = (LrState *)state; if (!s) return;
    if (s->timer) lv_timer_del(s->timer);
    if (s->app && s->app->close) s->app->close(s->app);
    app_free(s);
}

#endif
