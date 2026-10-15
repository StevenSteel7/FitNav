/* SPDX-License-Identifier: Apache-2.0 */
#ifndef FITNAV_RECORDS_H
#define FITNAV_RECORDS_H

#define NAV_PATH_0 "/user/fitnav0.dat"
#define NAV_PATH_1 "/user/fitnav1.dat"
#define MIRROR_PATH_0 "/user/fitmapb0.dat"
#define MIRROR_PATH_1 "/user/fitmapb1.dat"
#define NAV_MAGIC 0x31564e46u
#define MIRROR_MAGIC 0x31424d46u
#define MIRROR_VERSION 2u
#define NAV_VERSION 1u
#define FLAG_ACTIVE 1u
#define FLAG_CODE_BRIDGE 4u
#define NAV_CRC_OFFSET 124u
#define MIRROR_W 192
#define MIRROR_H 184
#define MIRROR_BYTES (MIRROR_W * MIRROR_H / 2)
#define MIRROR_CRC_OFFSET (52u + MIRROR_BYTES)

typedef struct {
    u32 magic, version, sequence, flags;
    char distance[16], line1[28], line2[28], eta[16];
    u8 reserved[20]; u32 crc;
} NavRecord;

typedef struct {
    u32 magic, version, sequence, flags;
    u16 width, height, palette[16];
    u8 pixels[MIRROR_BYTES];
    u32 crc;
} MapMirror;

typedef char nav_size_check[(sizeof(NavRecord) == 128) ? 1 : -1];
typedef char mirror_size_check[(sizeof(MapMirror) == 17720) ? 1 : -1];

static int terminated(const char *text, u32 size) {
    for (u32 i = 0; i < size; i++) if (!text[i]) return 1;
    return 0;
}
static int newer(u32 candidate, u32 current) { return candidate != current && candidate - current < 0x80000000u; }

static int valid_nav(const NavRecord *r) {
    return r->magic == NAV_MAGIC && r->version == NAV_VERSION
        && terminated(r->distance, sizeof r->distance) && terminated(r->line1, sizeof r->line1)
        && terminated(r->line2, sizeof r->line2) && terminated(r->eta, sizeof r->eta)
        && crc32_update(0, (const u8 *)r, NAV_CRC_OFFSET) == r->crc;
}
static int valid_mirror(const MapMirror *m) {
    return m->magic == MIRROR_MAGIC && m->version == MIRROR_VERSION
        && m->width == MIRROR_W && m->height == MIRROR_H
        && crc32_update(0, (const u8 *)m, MIRROR_CRC_OFFSET) == m->crc;
}

#endif
