"""Builds the FreshCIT dev test resource pack (one CIT of every kind) into run/resourcepacks/FreshCIT Test Pack.

Usage: python -I tools/make_testpack.py <project dir>
"""
import os
import struct
import sys
import zlib


def png(path, w, h, pixel):
    rows = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(w)) for y in range(h))
    def chunk(t, d):
        return struct.pack(">I", len(d)) + t + d + struct.pack(">I", zlib.crc32(t + d) & 0xFFFFFFFF)
    data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data)


def text(path, s):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(s)


def item_icon(color):
    # A filled diamond shape with a dark outline, so replaced icons are obvious.
    def px(x, y):
        d = abs(x - 7.5) + abs(y - 7.5)
        if d < 6:
            return (*color, 255)
        if d < 7.5:
            return (20, 20, 20, 255)
        return (0, 0, 0, 0)
    return px


def stripes(color):
    return lambda x, y: (*color, 255) if (x // 4 + y // 4) % 2 == 0 else (color[0] // 3, color[1] // 3, color[2] // 3, 255)


def main(root):
    pack = os.path.join(root, "run", "resourcepacks", "FreshCIT Test Pack")
    cit = os.path.join(pack, "assets", "minecraft", "optifine", "cit")
    text(os.path.join(pack, "pack.mcmeta"), '{"pack":{"pack_format":15,"description":"FreshCIT test CITs"}}\n')
    text(os.path.join(pack, "assets", "minecraft", "optifine", "cit.properties"), "method=average\ncap=4\n")

    # type=item, texture, nbt name pattern
    png(os.path.join(cit, "swords", "excalibur.png"), 16, 16, item_icon((220, 30, 30)))
    text(os.path.join(cit, "swords", "excalibur.properties"),
         "items=diamond_sword\ntexture=excalibur\nnbt.display.Name=ipattern:*excalibur*\n")
    # type=item, model with relative parent and relative texture, enchantment condition
    png(os.path.join(cit, "tools", "ruby_pick_tex.png"), 16, 16, item_icon((200, 0, 200)))
    text(os.path.join(cit, "tools", "ruby_base.json"), '{"parent":"item/handheld"}\n')
    text(os.path.join(cit, "tools", "ruby_pick.json"), '{"parent":"./ruby_base","textures":{"layer0":"./ruby_pick_tex"}}\n')
    text(os.path.join(cit, "tools", "ruby_pick.properties"),
         "type=item\nitems=minecraft:iron_pickaxe\nmodel=ruby_pick\nenchantments=efficiency\n")
    # stack size range, file-name item fallback (no items=)
    png(os.path.join(cit, "misc", "diamond.png"), 16, 16, item_icon((0, 230, 230)))
    text(os.path.join(cit, "misc", "diamond.properties"), "stackSize=64\n")
    # layered model: only the overlay layer replaced
    png(os.path.join(cit, "misc", "healing_overlay.png"), 16, 16, item_icon((40, 220, 40)))
    text(os.path.join(cit, "misc", "healing.properties"),
         "items=potion\ntexture.potion_overlay=healing_overlay\nnbt.Potion=minecraft:healing\n")
    # spawn egg, damage-less item
    png(os.path.join(cit, "misc", "egg.png"), 16, 16, item_icon((240, 220, 0)))
    text(os.path.join(cit, "misc", "egg.properties"), "items=pig_spawn_egg\ntexture=egg\n")
    # trident: CIT must show in GUI (vanilla swaps the GUI model)
    png(os.path.join(cit, "misc", "trident.png"), 16, 16, item_icon((255, 140, 0)))
    text(os.path.join(cit, "misc", "trident.properties"), "items=trident\ntexture=trident.png\n")
    # bow: sub textures for the pulling override models
    png(os.path.join(cit, "bow", "bow_idle.png"), 16, 16, item_icon((120, 70, 20)))
    png(os.path.join(cit, "bow", "bow_pull.png"), 16, 16, item_icon((255, 255, 255)))
    text(os.path.join(cit, "bow", "bow.properties"),
         "items=bow\ntexture.bow=bow_idle\ntexture.bow_pulling_0=bow_pull\ntexture.bow_pulling_1=bow_pull\ntexture.bow_pulling_2=bow_pull\n")
    # broken CITs: must be skipped with a warning, not crash
    text(os.path.join(cit, "broken", "missing_texture.properties"), "items=stick\ntexture=does_not_exist\n")
    text(os.path.join(cit, "broken", "bad_item.properties"), "items=not_a_real_item\ntexture=x\n")

    # Pack mistakes FreshCIT tolerates (seen in RatPack):
    # a model naming its texture with capitals (item/CaseTex) for a lowercase file (casetex.png)
    tex = os.path.join(pack, "assets", "minecraft", "textures", "item")
    png(os.path.join(tex, "casetex.png"), 16, 16, item_icon((255, 105, 180)))
    text(os.path.join(cit, "fixups", "case_ref.json"), '{"parent":"item/handheld","textures":{"layer0":"item/CaseTex"}}\n')
    text(os.path.join(cit, "fixups", "case_ref.properties"), "items=golden_shovel\nmodel=case_ref\n")
    # a Blockbench export keeping a texture path from the author's PC, used by one face
    png(os.path.join(tex, "badtex_ok.png"), 16, 16, item_icon((90, 200, 255)))
    faces2 = ",".join('"%s":{"uv":[0,0,16,16],"texture":"#2"}' % f for f in ("north", "south", "east", "west", "up"))
    text(os.path.join(cit, "fixups", "bad_tex.json"),
         '{"textures":{"1":"Pictures/my art/old sword","2":"item/badtex_ok","particle":"item/badtex_ok"},'
         '"elements":[{"from":[7,0,7],"to":[9,16,9],"faces":{' + faces2 + ',"down":{"uv":[0,0,16,16],"texture":"#1"}}}]}\n')
    text(os.path.join(cit, "fixups", "bad_tex.properties"), "items=golden_axe\nmodel=bad_tex\n")
    # model= with a typo; the model file is named like the properties file
    text(os.path.join(cit, "fixups", "typo_model.json"), '{"parent":"item/handheld","textures":{"layer0":"item/casetex"}}\n')
    text(os.path.join(cit, "fixups", "typo_model.properties"), "items=golden_pickaxe\nmodel=./typomodel\n")
    # items from newer Minecraft versions next to a valid one
    png(os.path.join(cit, "fixups", "future.png"), 16, 16, item_icon((255, 255, 0)))
    text(os.path.join(cit, "fixups", "future.properties"), "items=copper_sword mace golden_hoe copper_axe\ntexture=future\n")

    # 100 name-pattern CITs on one item, like nongko's Fantasy Weapons (benchmark: named swords re-tested per tick)
    png(os.path.join(cit, "names", "blade.png"), 16, 16, item_icon((180, 180, 255)))
    for i in range(100):
        text(os.path.join(cit, "names", "blade_%03d.properties" % i),
             "items=iron_sword\ntexture=blade\nnbt.display.Name=ipattern:*blade %03d*\n" % i)
    # context-dependent: only in the off hand
    png(os.path.join(cit, "context", "offhand_shield.png"), 16, 16, item_icon((0, 160, 0)))
    text(os.path.join(cit, "context", "offhand_shield.properties"), "items=shield\ntexture=offhand_shield\nhand=off\n")
    # colour codes: a rule written with section signs, and a plain rule for a name whose JSON text embeds them
    png(os.path.join(cit, "colors", "gilded.png"), 16, 16, item_icon((255, 200, 0)))
    text(os.path.join(cit, "colors", "gilded.properties"), "items=paper\ntexture=gilded\nnbt.display.Name=§6Gilded\n")
    png(os.path.join(cit, "colors", "ruby.png"), 16, 16, item_icon((200, 0, 40)))
    text(os.path.join(cit, "colors", "ruby.properties"), "items=book\ntexture=ruby\nnbt.display.Name=Ruby\n")

    # type=armor
    png(os.path.join(cit, "armor", "royal_1.png"), 64, 32, stripes((255, 200, 0)))
    png(os.path.join(cit, "armor", "royal_2.png"), 64, 32, stripes((255, 120, 0)))
    text(os.path.join(cit, "armor", "royal.properties"),
         "type=armor\nitems=diamond_helmet diamond_chestplate diamond_leggings diamond_boots\n"
         "texture.diamond_layer_1=royal_1\ntexture.diamond_layer_2=royal_2\nnbt.display.Name=Royal\n")

    # type=elytra
    png(os.path.join(cit, "elytra", "blue_elytra.png"), 64, 32, stripes((40, 80, 255)))
    text(os.path.join(cit, "elytra", "blue.properties"), "type=elytra\nitems=elytra\ntexture=blue_elytra\nnbt.display.Name=Blue\n")

    # type=enchantment (two layers so merging and multiple fixed buffers are exercised)
    png(os.path.join(cit, "glint", "red.png"), 64, 64, stripes((255, 0, 0)))
    png(os.path.join(cit, "glint", "green.png"), 64, 64, stripes((0, 255, 0)))
    text(os.path.join(cit, "glint", "sharp.properties"),
         "type=enchantment\nenchantments=sharpness\ntexture=red\nlayer=0\nspeed=2\nblend=add\n")
    text(os.path.join(cit, "glint", "unbreaking.properties"),
         "type=enchantment\nenchantmentIDs=minecraft:unbreaking\nenchantmentLevels=2-\ntexture=green\nlayer=1\nrotation=45\nuseGlint=true\n")
    print("wrote", pack)


if __name__ == "__main__":
    main(sys.argv[1])
