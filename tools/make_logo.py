"""Builds the FreshCIT logo from the CIT Resewn pickaxe art: drops the translucent outline, recolors the head purple.

Usage: python -I tools/make_logo.py <source 64x64 png> <purple reference png> <project dir>
Writes src/main/resources/logo.png (128x128, used by mods.toml) and docs/icon-512.png (mod page icon).
"""
import os
import sys

from PIL import Image


def lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def ramp_of(colors):
    """Colors sorted dark to light, without the 5% extremes at each end (blurred edge pixels)."""
    r = sorted(colors, key=lum)
    cut = len(r) // 20
    return r[cut:len(r) - cut] if len(r) > 2 * cut + 1 else r


def main(src, ref, root):
    im = Image.open(src).convert("RGBA")
    w, h = im.size
    px = im.load()

    ref_px = [p[:3] for p in Image.open(ref).convert("RGBA").getdata() if p[3] > 240]
    # Purple (red and blue above green) and wood brown (red > green > blue) ramps from the reference art.
    purple = ramp_of({c for c in ref_px if c[0] > c[1] + 8 and c[2] > c[1] + 15})
    brown = ramp_of({c for c in ref_px if c[0] > c[1] + 10 and c[1] > c[2] + 10})

    # The head is the cool (green >= red) part, the handle and binding the warm part.
    head = [(x, y) for y in range(h) for x in range(w) if px[x, y][3] >= 200 and px[x, y][1] >= px[x, y][0]]
    wood = [(x, y) for y in range(h) for x in range(w) if px[x, y][3] >= 200 and px[x, y][1] < px[x, y][0]]
    for pixels, ramp in ((head, purple), (wood, brown)):
        src_l = sorted(lum(px[p]) for p in pixels)
        s_lo, s_hi = src_l[0], src_l[-1]
        t_lo, t_hi = lum(ramp[0]), lum(ramp[-1])
        for p in pixels:
            t = t_lo + (lum(px[p]) - s_lo) / max(1e-6, s_hi - s_lo) * (t_hi - t_lo)
            px[p] = (*min(ramp, key=lambda c: abs(lum(c) - t)), 255)
    for y in range(h):
        for x in range(w):
            if px[x, y][3] < 200:
                px[x, y] = (0, 0, 0, 0)  # outline / halo

    # Trim, then center on a square canvas with a small margin.
    box = im.getbbox()
    art = im.crop(box)
    side = max(art.size) + 4
    canvas = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    canvas.paste(art, ((side - art.size[0]) // 2, (side - art.size[1]) // 2))

    out = os.path.join(root, "src", "main", "resources", "logo.png")
    canvas.resize((128, 128), Image.NEAREST).save(out, optimize=True)
    os.makedirs(os.path.join(root, "docs"), exist_ok=True)
    canvas.resize((512, 512), Image.NEAREST).save(os.path.join(root, "docs", "icon-512.png"), optimize=True)
    print("wrote", out, os.path.getsize(out), "bytes; art", art.size, "on", side)


if __name__ == "__main__":
    main(*sys.argv[1:4])
