#!/usr/bin/env python3
"""Rebuild the original .f3a catalog as Application Hub .f3x packages."""
import json, os, re, shutil, sys, tempfile

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
MANAGER = os.path.dirname(HERE)
REPO = os.path.dirname(MANAGER)
APPS = os.path.join(REPO, "apps")
TOOLKIT = os.path.abspath(os.path.join(REPO, "..", "fit3-toolkit"))
sys.path.insert(0, os.path.join(TOOLKIT, "src", "f3x"))
import f3x

CATALOG = [
    ("snake", "Snake", "Snake", "BFEFC4", "1E7A3A"),
    ("flappy", "Flappy", "Flappy", "BFE3F8", "1F6FA8"),
    ("tetris", "Tetris", "Tetris", "E0CCF6", "6A38B0"),
    ("g2048", "2048", "2048", "F8DDB8", "B0661C"),
    ("pong", "Pong", "Pong", "C8EAD8", "1F7A52"),
    ("velha", "Jogo da velha", "Tic-tac-toe", "F8C8D2", "B03856"),
    ("memoria", "Memória", "Memory", "FBE6A8", "9A7410"),
    ("sudoku", "Sudoku", "Sudoku", "C9D6F8", "34509E"),
    ("campomin", "Campo minado", "Minesweeper", "D8DCE6", "4A5368"),
    ("breakout", "Breakout", "Breakout", "F8CFC4", "B04A2E"),
    ("respirar", "Respirar", "Breathe", "BDEBEE", "1F7C86"),
    ("timer", "Timer", "Timer", "D6DAF8", "3A44A8"),
    ("contador", "Contador", "Counter", "E6E0C8", "7A6A28"),
    ("sorteio", "Sorteio", "Draw", "F4E2B0", "A87818"),
    ("reflexo", "Reflexo", "Reaction", "C6EFCB", "2A8A3E"),
    ("simon", "Simon", "Simon", "F2C8EE", "9A3A8E"),
    ("lanterna", "Lanterna", "Flashlight", "F6F2C4", "8A8420"),
    ("hello", "Olá", "Hello", "F8D8B0", "A85A20"),
    ("paint", "Desenho", "Paint", "D0F0E0", "208050"),
    ("dice", "Dados", "Dice", "C8F0D8", "107048"),
    ("relogio", "Relógio", "Clock", "CFE0FB", "2A55A8"),
    ("alarme", "Alarme", "Alarm", "FBD0D0", "A83030"),
]

def font_table():
    paths = ["/System/Library/Fonts/Monaco.ttf", "/System/Library/Fonts/Menlo.ttc", "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"]
    font = None
    for path in paths:
        try:
            font = ImageFont.truetype(path, 10)
            break
        except OSError:
            pass
    if font is None:
        font = ImageFont.load_default()
    rows = []
    for cp in range(32, 256):
        im = Image.new("1", (8, 12), 0)
        ImageDraw.Draw(im).text((1, -1), bytes([cp]).decode("latin-1"), font=font, fill=1)
        rows.append([sum((int(im.getpixel((x, y))) & 1) << (7 - x) for x in range(8)) for y in range(12)])
    out = ["static const u8 lr_font[224][12] = {"]
    out += ["    {" + ",".join("0x%02x" % v for v in row) + "}," for row in rows]
    out.append("};")
    return "\n".join(out)

def patch_state(text, required=False):
    replacement = 'static const F3Api *A __attribute__((section(".rodata.legacy_state")));'
    if "static const F3Api *A;" not in text:
        if not required:
            return text
        raise RuntimeError("legacy API state declaration not found")
    return text.replace("static const F3Api *A;", replacement, 1)

def old_icon(gid, color):
    meta = open(os.path.join(APPS, "dist", gid + ".meta"), encoding="utf-8").read().strip().split(";")
    bits = meta[5] if len(meta) > 5 else ""
    ink = tuple(int(color[i:i + 2], 16) for i in (0, 2, 4))
    pixels = [[0 for _ in range(64)] for _ in range(64)]
    if re.fullmatch(r"[0-9A-Fa-f]{256}", bits):
        raw = bytes.fromhex(bits)
        for y in range(32):
            for x in range(32):
                if raw[y * 4 + x // 8] & (0x80 >> (x & 7)):
                    pixels[y * 2][x * 2] = pixels[y * 2][x * 2 + 1] = 1
                    pixels[y * 2 + 1][x * 2] = pixels[y * 2 + 1][x * 2 + 1] = 1
    palette = bytearray(64)
    palette[4:8] = bytes((ink[2], ink[1], ink[0], 255))
    body = bytearray()
    for row in pixels:
        for x in range(0, 64, 2):
            body.append((row[x] << 4) | row[x + 1])
    return bytes(palette + body)

def build_one(gid, pt, en, bg, fg, font, outdir):
    wd = tempfile.mkdtemp(prefix="fit3_legacy_")
    try:
        source = patch_state(open(os.path.join(APPS, "src", gid + ".c"), encoding="utf-8").read())
        f3game = patch_state(open(os.path.join(APPS, "f3game.h"), encoding="utf-8").read(), required=True)
        open(os.path.join(wd, "legacy_source.c"), "w", encoding="utf-8").write(source)
        open(os.path.join(wd, "f3game.h"), "w", encoding="utf-8").write(f3game)
        shutil.copy(os.path.join(APPS, "f3app.h"), os.path.join(wd, "f3app.h"))
        wrapper = """\
#define fill8 ui_fill8
#define put ui_put
#define putn ui_putn
#include "ui.h"
#undef fill8
#undef put
#undef putn
#undef C_MUTED
#undef H
#include "f3app.h"
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wunused-function"
#pragma GCC diagnostic ignored "-Wmisleading-indentation"
#include "legacy_source.c"
#pragma GCC diagnostic pop
%s
#include %s
APP_EXPORT(legacy, %s, 0, lr_create, lr_back, lr_destroy)
""" % (font, json.dumps(os.path.join(HERE, "legacy_runtime.h")), json.dumps(en))
        app_c = os.path.join(wd, gid + "_f3x.c")
        open(app_c, "w", encoding="utf-8").write(wrapper)
        image, off, relocs = f3x.compile_app(app_c, wd, [wd])
        data = f3x.pack(en, image, off, relocs, old_icon(gid, fg))
        open(os.path.join(outdir, gid + ".f3x"), "wb").write(data)
        original_meta = open(os.path.join(APPS, "dist", gid + ".meta"), encoding="utf-8").read()
        open(os.path.join(outdir, gid + ".meta"), "w", encoding="utf-8").write(original_meta)
        parsed = f3x.parse(data)
        print("%-10s %6d bytes  image %5d  reloc %3d" % (gid, len(data), len(parsed["image"]), len(parsed["relocs"])))
    finally:
        shutil.rmtree(wd, ignore_errors=True)

def main():
    outdir = os.path.join(MANAGER, "f3x-assets")
    os.makedirs(outdir, exist_ok=True)
    for gid, *_ in CATALOG:
        for suffix in (".f3x", ".meta"):
            path = os.path.join(outdir, gid + suffix)
            if os.path.exists(path):
                os.unlink(path)
    font = font_table()
    for row in CATALOG:
        build_one(*row, font, outdir)
    print("built %d original apps into %s" % (len(CATALOG), outdir))

if __name__ == "__main__":
    main()
