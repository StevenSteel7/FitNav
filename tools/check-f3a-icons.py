"""Execute the F3A menu and stock LVGL image decoder in the ARM firmware emulator.

Tests original five-field entries, Manager artwork, malformed artwork, unknown
apps, localized names, all twelve slots, stock row geometry and icon lifetimes.
Device filesystem/heap/window-manager calls are stubbed; physical timing and
the band display are not emulated.
"""
import os, pathlib, struct, sys, tempfile
ROOT = pathlib.Path(__file__).resolve().parents[1]
os.chdir(ROOT)
os.environ.update(F3_WINDOW='0x8c', F3_CREATE='0x2c1617b8', F3_EVENT='0x2c161aac')
sys.path[:0] = ['third_party/fit3-toolkit/src/emu', 'third_party/fit3-toolkit/src/firmware']
from fwx import components, MAIN
from rig import Rig
from probe_lvgl import A
from PIL import Image

firmware = sys.argv[1] if len(sys.argv) > 1 else 'local/firmware/fitnav-link/v0.8.7/FitNav-Link-v0.8.7-R390XXU0AZA3.bin'
out = ROOT / 'local/validation/f3a-metadata-icons'
out.mkdir(parents=True, exist_ok=True)
catalog = ROOT / 'third_party/fit3-store-apps-games/apps/dist'
dice = (catalog / 'dice.meta').read_text().strip()
timer = (catalog / 'timer.meta').read_text().strip().split(';')
fitnav_metadata = (ROOT/'tests/fixtures/fitnav.meta').read_text().strip()
assert len(fitnav_metadata.split(';')) == 6, 'Run the Android metadata check and export fitnav.meta first'
rows = [fitnav_metadata, dice,
        'tetris;E3D7FA;7142AC;Tetris;Tetris',
        'custom;FFFFFF;1A73E8;Novo app;Custom app',
        ';'.join(timer[:5]) + ';bad-icon']
payload = (catalog / 'dice.f3a').read_bytes()


def icon_image(data):
    palette = [tuple(data[i+2:i+3] + data[i+1:i+2] + data[i:i+1] + data[i+3:i+4]) for i in range(0,64,4)]
    image = Image.new('RGBA', (64,64))
    for y in range(64):
        for x in range(64):
            packed = data[64+y*32+x//2]
            image.putpixel((x,y), palette[(packed >> (0 if x & 1 else 4)) & 15])
    return image


with tempfile.NamedTemporaryFile() as image:
    image.write(components(firmware)[MAIN]); image.flush()

    def menu(lines, lang=0):
        r = Rig(image.name)
        r.e.max_insns = 50_000_000
        r.e.write(0x200fafe0, bytes([lang]))
        r.files['/user/apps/index.txt'] = ('\n'.join(lines)+'\n').encode()
        for line in lines:r.files['/user/apps/'+line.split(';')[0]+'.f3a'] = payload
        screen = r.create()
        r.e.call(A['update_layout'], screen)
        return r,screen

    r,screen = menu(rows)
    assert r.alltext(screen) == ['Applications','Fit Nav','Dice','Tetris','Custom app',timer[4]], r.alltext(screen)
    listing = r.children(screen)[1]
    owners, images = [], []
    for row in r.children(listing):
        children = r.children(row)
        assert len(children) == 2, 'a row still has no icon'
        icon,label = children
        assert r.e.u32(icon) == A['img_class']
        assert (r.e.call(A['get_width'],row),r.e.call(A['get_height'],row)) == (254,90)
        assert (r.e.call(A['get_width'],icon),r.e.call(A['get_height'],icon)) == (64,64)
        assert r.e.call(A['get_width'],label) == 152
        ix1,iy1,ix2,iy2 = struct.unpack('<iiii',r.e.read(icon+0x14,16))
        lx1,ly1,lx2,ly2 = struct.unpack('<iiii',r.e.read(label+0x14,16))
        assert lx1-ix2-1 == 8, 'label is not beside its icon'
        header,size,data,_ = struct.unpack('<IIII',r.e.read(icon+0x50,16))
        assert (header & 31, header >> 10 & 2047, header >> 21, size) == (9,64,64,2112)
        owner = next(a for a,n in r.sizes.items() if a <= data and data+2112 <= a+n)
        assert owner not in r.freed
        owners.append(owner)
        decoder = r.e.alloc(40,0)
        assert r.e.call(0x2c27ec28,decoder,icon+0x50,0,0) == 1, 'stock decoder rejected the generated icon'
        image_data = r.e.read(data,2112)
        assert image_data[:4] == bytes(4), 'icon corners must be transparent'
        decoded = icon_image(image_data)
        if r.text(label) == 'Fit Nav':
            rgba = decoded.tobytes()
            colors = {tuple(rgba[i:i+3]) for i in range(0,len(rgba),4) if rgba[i+3]}
            assert (15,163,160) in colors and (255,255,255) in colors, 'Fit Nav must show the white arrow on teal'
        else:
            assert 1 in [(p >> 4) & 15 for p in image_data[64:]], 'glyph is empty'
        images.append(decoded)
    assert len({im.tobytes() for im in images}) == len(images), 'all apps received the same placeholder'
    strip = Image.new('RGBA',(64*len(images),64))
    for i,im in enumerate(images):
        im.save(out/(rows[i].split(';')[0]+'.png'));strip.paste(im,(i*64,0))
    strip.save(out/'icons.png')
    r.e.call(A['obj_del'],screen)
    assert all(r.freed.count(a)==1 for a in owners), 'menu icon allocations were leaked or freed twice'
    print('PASS: five-field fallbacks, sixth-field Manager icons, malformed/unknown fallbacks, stock 64px icons and row geometry, stock decoder and cleanup')

    localized,screen = menu([dice],45)
    assert localized.alltext(screen) == ['Applications','Dados']
    custom,screen = menu(['custom;FFFFFF;1A73E8;Arte;Custom art;'+'F'*256])
    assert custom.alltext(screen) == ['Applications','Custom art']
    custom_icon = custom.children(custom.children(custom.children(screen)[1])[0])[0]
    data = custom.e.u32(custom_icon+0x58)
    assert custom.e.u8(data+64+16*32+8) >> 4 == 1, 'valid supplied artwork was replaced by a generic fallback'
    malformed,screen = menu(['broken;AB;XX;App;Broken artwork;00'])
    assert malformed.alltext(screen) == ['Applications','Broken artwork']
    assert len(malformed.children(malformed.children(malformed.children(screen)[1])[0])) == 2
    print('PASS: explicit custom artwork takes precedence; short colors and short artwork fall back safely')
    changed_metadata = ';'.join(fitnav_metadata.split(';')[:5])+';'+'F'*256
    changed,screen = menu([changed_metadata])
    changed_icon = changed.children(changed.children(changed.children(screen)[1])[0])[0]
    changed_data = changed.e.u32(changed_icon+0x58)
    assert changed.e.u8(changed_data+64+16*32+8) >> 4 == 1
    assert images[0].getpixel((16,16))[:3] != (255,255,255), 'Test needs a clear pixel outside the arrow'
    old,screen = menu(['fitnav;B0D4F8;305AAC;Fit Nav;Fit Nav'])
    old_icon = old.children(old.children(old.children(screen)[1])[0])[0]
    old_data = old.e.u32(old_icon+0x58)
    assert old.e.read(old_data+4,3) == bytes((248,212,176)), 'Legacy fallback must use supplied colors, not firmware branding'
    print('PASS: changing only Fit Nav metadata changes its icon on the identical firmware; no Fit Nav branding override')
    many,screen = menu(['a%d;FFFFFF;1A73E8;App %d;App %d' % (i,i,i) for i in range(12)])
    assert len(many.children(many.children(screen)[1])) == 12
    print('PASS: Portuguese label and all twelve installed-app slots')
    print('Exact generated icon pixels:',out/'icons.png')
