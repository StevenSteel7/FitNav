/* SPDX-License-Identifier: Apache-2.0 */
/* Application Hub storage monitor for R390XXU0AZA3.
 *
 * Shows the real YAFFS free-space value for /user, counts the 16 Hub slots,
 * estimates how many average-sized installed packages still fit, and leaves a
 * compact snapshot for Fit3 Manager at /user/storage.dat. */
#include "ui.h"

#define STORAGE_REPORT_PATH "/user/storage.dat"
#define STORAGE_MAGIC 0x54533346u /* bytes "F3ST" */
#define STORAGE_VERSION 1u

typedef struct {
    u32 magic, version, free_bytes, used_slots, free_slots;
    u32 installed_bytes, average_app_bytes, approximate_installs;
} StorageReport;

typedef struct {
    lv_obj_t *refresh, *free_value, *slots_value, *approx_value;
    char free_text[TXT_MAX], slots_text[TXT_MAX], approx_text[TXT_MAX];
} StorageState;

static int storage_read_header(const char *path, F3xHeader *h) {
    i32 fd = f_open(path, "r");
    if (fd < 0) return 0;
    u32 got = 0;
    while (got < sizeof(*h)) {
        i32 n = f_read(fd, (u8 *)h + got, sizeof(*h) - got);
        if (n <= 0) break;
        got += (u32)n;
    }
    f_close(fd);
    if (got != sizeof(*h)) return 0;
    return h->magic == F3X_MAGIC && h->version == 1 && h->flags == 0 && h->fw_id == F3X_FW &&
        h->image_size >= 16 && h->image_size <= 0x8000 && !(h->image_size & 3) &&
        h->app_off + 20 <= h->image_size && h->reloc_len <= 0x2000;
}

static void storage_path(char *path, u32 slot) {
    char *p = put(path, "/user/hub/a");
    p = putn(p, slot, 2);
    put(p, ".f3x");
}

static char *storage_size(char *b, u32 bytes) {
    if (bytes >= 1024u * 1024u) {
        u32 whole = bytes / (1024u * 1024u);
        u32 tenth = ((bytes % (1024u * 1024u)) * 10u) / (1024u * 1024u);
        b = putn(b, whole, 1); b = put(b, "."); b = putn(b, tenth, 1); return put(b, " MB");
    }
    b = putn(b, bytes / 1024u, 1); return put(b, " KB");
}

static void storage_refresh(StorageState *s) {
    u32 used = 0, installed = 0;
    for (u32 i = 0; i < F3X_SLOTS; i++) {
        char path[24]; F3xHeader h; storage_path(path, i);
        if (storage_read_header(path, &h)) {
            used++;
            installed += (u32)sizeof(F3xHeader) + F3X_ICON_SIZE + h.image_size + h.reloc_len;
        }
    }
    u32 free_slots = F3X_SLOTS - used;
    u32 average = used ? installed / used : 8192u;
    if (average < 4096u) average = 4096u;
    u32 free_bytes = fs_free_bytes("/user");
    u32 approx = free_slots;
    if (free_bytes <= 0x10000000u) {
        u32 by_space = free_bytes / average;
        if (by_space < approx) approx = by_space;
    }

    char b[TXT_MAX], *p;
    if (free_bytes <= 0x10000000u) storage_size(b, free_bytes); else put(b, "Unavailable");
    set_txt(s->free_value, s->free_text, b);
    p = putn(b, used, 1); p = put(p, " used / "); p = putn(p, free_slots, 1); put(p, " free");
    set_txt(s->slots_value, s->slots_text, b);
    p = put(b, "About "); p = putn(p, approx, 1); put(p, " more apps");
    set_txt(s->approx_value, s->approx_text, b);

    StorageReport report;
    report.magic = STORAGE_MAGIC; report.version = STORAGE_VERSION; report.free_bytes = free_bytes;
    report.used_slots = used; report.free_slots = free_slots; report.installed_bytes = installed;
    report.average_app_bytes = average; report.approximate_installs = approx;
    blob_save(STORAGE_REPORT_PATH, &report, sizeof(report));
}

static void storage_click(lv_event_t *e) {
    if (lv_event_get_code(e) != EV_CLICKED) return;
    StorageState *s = (StorageState *)lv_event_get_user_data(e);
    motor_once(1, 1); storage_refresh(s);
}

static void *storage_create(lv_obj_t *root) {
    StorageState *s = (StorageState *)app_malloc(sizeof(StorageState)); if (!s) return 0;
    fill8(s, 0, sizeof(StorageState));
    mk_text(root, 0, 8, 256, FT_SMALL, C_MUTED, ALIGN_CENTER, "Storage");
    lv_obj_t *card = mk_box(root, 6, 42, 244, 270, 24, C_CARD);
    mk_text(card, 0, 14, 244, FT_SMALL, C_MUTED, ALIGN_CENTER, "Free on /user");
    s->free_value = mk_text(card, 0, 50, 244, FT_NAME, C_WHITE, ALIGN_CENTER, "");
    s->slots_value = mk_text(card, 0, 126, 244, FT_SMALL, C_WHITE, ALIGN_CENTER, "");
    s->approx_value = mk_text(card, 0, 216, 244, FT_SMALL, C_MUTED, ALIGN_CENTER, "");
    s->refresh = mk_pill(root, 34, 330, 188, "Refresh", 0, storage_click, s);
    storage_refresh(s);
    return s;
}

static int storage_back(void *state) { (void)state; return 0; }
static void storage_destroy(void *state) { app_free(state); }
APP_EXPORT(storage, "Storage", 0, storage_create, storage_back, storage_destroy)
