# SPDX-License-Identifier: Apache-2.0
"""Run the ARM F3A shutdown regression against the current custom AZA3 firmware.

The real deferred window request runs; device I/O and logging are stubbed.
Window deletion is delivered after the tick to check cleanup ordering.
"""
import os, pathlib, sys
ROOT = pathlib.Path(__file__).resolve().parents[1]
os.chdir(ROOT)
os.environ.setdefault("F3_WINDOW", "0x8c")
os.environ.setdefault("F3_CREATE", "0x2c1617b8")
os.environ.setdefault("F3_EVENT", "0x2c161aac")
sys.path[:0] = ['third_party/fit3-toolkit/src/emu', 'third_party/fit3-toolkit/src/firmware']
from fwx import components, MAIN
from rig import Rig, bl_target
from tempfile import NamedTemporaryFile

firmware = sys.argv[1] if len(sys.argv) > 1 else "local/firmware/triple5/fitnav-apps-f3a-metadata-icons-triple-aza3.bin"
raw = components(firmware)[MAIN]
with NamedTemporaryFile() as image:
    image.write(raw); image.flush()
    r = Rig(image.name)
    rec = 0x200fb4e4 + 0x10 * 0x30
    index = b'fitnav;B0D4F8;305AAC;Fit Nav;Fit Nav\ndice;C8F0D8;107048;Dados;Dice\n'
    r.files['/user/apps/index.txt'] = index
    r.files['/user/apps/fitnav.f3a'] = pathlib.Path('native/build/fitnav.f3a').read_bytes()
    r.files['/user/apps/dice.f3a'] = pathlib.Path('third_party/fit3-store-apps-games/apps/dist/dice.f3a').read_bytes()
    r.files['/user/hub/a00.f3x'] = pathlib.Path('native/build/fitnav.f3x').read_bytes()
    screen = r.create()
    assert r.alltext(screen) == ['Applications', 'Fit Nav', 'Dice'], r.alltext(screen)
    triple = bl_target(raw, 0x2c225f9e)
    def press():
        for _ in range(3):
            r.e.call(triple); r.tick += 250
        return [c for c in r.calls if c[0]=='wm_open'][-1]
    assert press() == ('wm_open',2,0x8c,0,15)
    host = r.e.u32(rec + 0x1c) & ~1
    picker = r.e.call(host, 0x200)
    assert r.alltext(picker) == ['Triple press','Apps menu','Fit Nav','Dice'], r.alltext(picker)
    r.click(r.children(r.children(picker)[1])[1])
    assert b'fitnav\0' in r.files['/user/apps.triple']
    assert press() == ('wm_open',2,16,0x100,15)
    r.files['/user/apps/index.txt'] = b'\n'.join(reversed(index.strip().split(b'\n'))) + b'\n'
    assert press() == ('wm_open',2,16,0x101,15)
    display = []
    observer = []
    r.e.hook(0x2c0e4150, lambda em: 1)
    r.e.write(0x2010d0c8, bytes([1]))
    def pause_als(em):
        r.e.write(0x2010d0c8, bytes([0]))
        observer.append(0)
        return 0
    def resume_als(em):
        r.e.write(0x2010d0c8, bytes([1]))
        observer.append(1)
        return 0
    r.e.hook(0x2c14deac, pause_als)
    r.e.hook(0x2c14df80, resume_als)
    inhibited = [0]
    r.e.hook(0x2c224d6c, lambda em: inhibited[0])
    r.e.hook(0x2c0e4570, lambda em: 155)
    def inhibit(em):
        inhibited[0] = em.arg(0)
        display.append(("inhibit", inhibited[0]))
        return 0
    r.e.hook(0x2c224d60, inhibit)
    def brightness(em):
        level = em.arg(0)
        r.e.write(0x20102cc3, bytes([level]))
        display.append(("brightness", level))
        return 0
    r.e.hook(0x2c0ac30c, brightness)
    r.e.hook(0x2c224f18, lambda em: display.append(("awake",)) or 0)
    opened = r.e.call(host, 0x101)
    state = r.e.u32(opened + 0x10)
    assert r.e.u32(state + 12) and r.e.u32(state + 16), r.alltext(opened)
    # Exercise a real ARM app tick through the LVGL timer callback.
    lr = r.e.u32(state + 16)
    timer = r.e.u32(lr + 8)
    r.e.call(r.e.u32(timer + 8) & ~1, timer)
    assert display == [("inhibit", 1), ("brightness", 230), ("awake",)], display
    loaded_code = r.e.u32(state + 20)
    def frame(time, pressed, x=0, y=0, tap=0):
        r.tick = time
        for off,value in [(148,pressed),(152,x),(156,y),(160,tap)]:
            r.e.w32(lr+off,value)
        r.e.call(r.e.u32(timer + 8) & ~1, timer)
    # ARM LrState input fields follow its API, image descriptor and framebuffer pointer.
    frame(5000,1,100,100)
    app_state = r.e.u32(lr+16)
    frame(6999,1,100,100)
    assert r.e.u8(app_state+46)==0, "hold opened before 2 seconds"
    frame(7000,1,100,100)
    assert r.e.u8(app_state+46)==1, "hold did not open at 2 seconds"
    frame(7050,0,100,100,1)
    assert r.e.u32(lr+16)==app_state, "release activated Reset"
    # Run the actual deferred firmware routine with a two-window history.
    # Only its logging is stubbed; the direct wm_open hook must not be called.
    r.e.w32(0x200fd410, rec)
    r.e.call(0x2c28b032, 0x200fd4dc, 12)
    for window in (16, 0x8c):
        node = r.e.call(0x2c28b042, 0x200fd4dc)
        r.e.write(node, window.to_bytes(2, 'little') + bytes(10))
    r.e.hook(0x2c2974f8, lambda em: 0)
    direct_before = len([c for c in r.calls if c[0]=="wm_open"])
    frame(7100,1,100,270)
    frame(7150,0,100,270,1)
    assert r.e.u32(lr+16)==0, "app state still running after Reset"
    assert len([c for c in r.calls if c[0]=="wm_open"]) == direct_before, "synchronous close called"
    assert loaded_code not in r.freed and lr not in r.freed, "host deleted inside tick"
    head = r.e.call(0x2c28b18a, 0x200fd4dc)
    assert r.e.u16(head)==0x8c and r.e.u8(head+8)==3, "back request not queued"
    assert r.e.u8(head+9)==20, "wrong back animation"
    assert observer == [0,1], observer
    assert inhibited[0] == 0 and display[-2:] == [("brightness",155),("inhibit",0)], display
    r.e.call(0x2c27b164, opened)
    assert loaded_code in r.freed and lr in r.freed
    assert r.freed.count(app_state)==1, "app double freed"
    assert r.freed.count(loaded_code)==1 and r.freed.count(lr)==1, "host double freed"
    print("2-second hold; actual firmware queues back; app closes once; host frees after tick")
    die = bytearray(r.files['/user/apps/fitnav.f3a'])
    die[70] ^= 1
    r.files['/user/apps/fitnav.f3a'] = bytes(die)
    assert press() == ('wm_open',2,0x8c,0,15)
    print('Passed: F3A-only list, picker, saved selection, index reorder, ARM lifecycle, CRC fallback')
