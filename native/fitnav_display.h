/* SPDX-License-Identifier: Apache-2.0 */
#ifndef FITNAV_DISPLAY_H
#define FITNAV_DISPLAY_H
#define FITNAV_FW_FN(addr, ret, args) ((ret (*) args)((addr) | 1u))

/* 0x2c224f18 unconditionally writes the current firmware tick to the display
 * activity timestamp.  The nearby 0x2c224f2c helper skips that write whenever
 * the firmware's +0xb6 state flag is set, so it cannot reliably keep an app on.
 * The screen-off inhibit is also checked by the LCD-off policy, which covers
 * wrist-down in addition to the ordinary inactivity timeout. */
#define screen_note_activity() FITNAV_FW_FN(0x2c224f18, void, (void))()
#define screen_off_disabled() FITNAV_FW_FN(0x2c224d6c, u8, (void))()
#define screen_set_off_disabled(value) FITNAV_FW_FN(0x2c224d60, void, (u32))(value)
/* The saved display brightness is an 8-bit 0..255 value.  The firmware's
 * normal ten-step scale uses 30, 55, ... 255, making step 9 (230) the 90%
 * level.  Use the live HAL wrapper here, not the KV setter, so FitNav does not
 * change the user's system brightness setting. */
#define FITNAV_BRIGHTNESS 230u
#define screen_brightness_saved() FITNAV_FW_FN(0x2c0e4570, u32, (void))()
#define screen_brightness_live(value) FITNAV_FW_FN(0x2c0ac30c, void, (u32))(value)

#if defined(__arm__)
/* Pause the actual ALS controller. The separate 500 ms observer only reports brightness. */
#define screen_adaptive_enabled() FITNAV_FW_FN(0x2c0e4150, u32, (void))()
#define screen_adaptive_running() (*(const volatile u8 *)0x2010d0c8u)
#define screen_adaptive_pause() FITNAV_FW_FN(0x2c14deac, void, (void))()
#define screen_adaptive_resume() FITNAV_FW_FN(0x2c14df80, void, (void))()
#define screen_brightness_current() (*(const volatile u8 *)0x20102cc3u)

static inline int fitnav_display_available(void) {
    /* F3A can be loaded by other firmware. Call only the verified AZA3 entry points. */
    return *(const volatile u32 *)0x2c224f18u == 0xf063b508u
        && *(const volatile u32 *)0x2c224d6cu == 0xf8934b01u
        && *(const volatile u32 *)0x2c224d60u == 0xf8834b01u
        && *(const volatile u32 *)0x2c0e4570u == 0x4b0eb500u
        && *(const volatile u32 *)0x2c0ac30cu == 0x4604b510u
        && *(const volatile u32 *)0x2c0ac360u == 0x20102cc3u
        && *(const volatile u32 *)0x2c14deacu == 0xf0d7b5f8u
        && *(const volatile u32 *)0x2c14df80u == 0x4d12b5f7u
        && *(const volatile u32 *)0x2c14df14u == 0x2010d0c8u
        && *(const volatile u32 *)0x2c14dfd0u == 0x2010d0c8u
        && *(const volatile u32 *)0x2c0e4150u == 0x4b10b500u;
}
#endif
#endif
