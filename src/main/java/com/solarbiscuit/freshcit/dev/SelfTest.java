package com.solarbiscuit.freshcit.dev;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import com.solarbiscuit.freshcit.Glint;
import com.solarbiscuit.freshcit.compat.ItemData;
import com.solarbiscuit.freshcit.compat.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * Dev only (excluded from release jars): with -Dfreshcit.selftest=true, opens a flat test world, sets up armor stands
 * and items that exercise every CIT type, logs pass/fail checks, saves screenshots to run/screenshots and quits.
 */
public final class SelfTest {
    private static final String WORLD = "freshcit_selftest";
    private static int tick, fails;
    private static boolean worldRequested, leftOpen;

    public static void init() {
        FreshCIT.devTick = () -> step(Minecraft.getInstance());
    }

    private static void step(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                worldRequested = true;
                Dev.openWorld(mc, WORLD);
            }
            return;
        }
        tick++;
        MinecraftServer server = mc.getSingleplayerServer();
        if (tick == 40) {
            for (String cmd : new String[]{"time set 6000", "gamerule doDaylightCycle false", "weather clear", "gamerule doWeatherCycle false",
                    "kill @e[type=!player]", "fill -4 -60 2 5 -57 2 air", "tp @p 0.5 -60 -1.5 0 12", "gamemode creative @p", "gamerule announceAdvancements false"})
                run(server, cmd);
            String royal = Dev.nameTag("Royal");
            stand(server, -2.5, "feet", "diamond_boots", royal, "legs", "diamond_leggings", royal, "chest", "diamond_chestplate", royal,
                    "head", "diamond_helmet", royal, "mainhand", "diamond_sword", EXCALIBUR);
            stand(server, -0.5, "feet", "diamond_boots", "{}", "legs", "diamond_leggings", "{}",
                    "chest", "diamond_chestplate", "{Enchantments:[{id:\"minecraft:unbreaking\",lvl:3s}]}", "head", "diamond_helmet", "{}");
            stand(server, 1.5, "chest", "elytra", "{display:{Name:'{\"text\":\"Blue\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:1s}]}");
            stand(server, 3.5, "chest", "elytra", "{}");
            stand(server, -4.5, "chest", "diamond_chestplate", "{Enchantments:[{id:\"minecraft:unbreaking\",lvl:3s},{id:\"minecraft:sharpness\",lvl:1s}]}");
        }
        if (tick == 45) fillInventory(mc);
        if (tick == 110 || tick == 160 || tick == 210) {
            // The frame captured later must not show these.
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
        }
        if (tick == 120) {
            checks(mc);
            shot(mc, "freshcit-world.png");
        }
        if (tick == 122 && leftOpen) {
            leftOpen = false;
            check("render state left open is cleared by the next frame", Integer.valueOf(0).equals(field(Glint.class, null, "frames"))
                    && Integer.valueOf(0).equals(field(Glint.class, null, "pushed")));
            Object[] armor = glintTypes("glint/green.png", Glint.ARMOR_ENTITY);
            check("custom glint drawn on worn armor", armor != null);
            check("armor with other enchantment levels gets its own glint strength",
                    armor != null && java.util.Arrays.stream(armor).filter(java.util.Objects::nonNull).count() == 2);
        }
        // A custom glint behind stained glass: the picture must change when the glint strength option does.
        if (tick == 123) {
            run(server, "kill @e[type=armor_stand]");
            stand(server, 0.5, "chest", "elytra", "{Enchantments:[{id:\"minecraft:sharpness\",lvl:5s}]}");
            run(server, "fill -4 -60 2 5 -57 2 minecraft:light_blue_stained_glass");
            mc.options.hideGui = true;
        }
        if (tick == 165) {
            mc.options.glintStrength().set(0.0);
            mc.options.glintSpeed().set(0.0);
        }
        if (tick == 170) {
            noGlint = pixels(mc);
            mc.options.glintStrength().set(1.0);
        }
        if (tick == 175) {
            int[] glint = pixels(mc);
            int changed = 0;
            for (int i = 0; i < glint.length; i++) if (glint[i] != noGlint[i]) changed++;
            check("custom glint visible behind stained glass (" + changed + " pixels)", changed > 100);
            shot(mc, "freshcit-glass.png");
            mc.options.glintSpeed().set(0.5);
            mc.options.glintStrength().set(0.75);
            mc.options.hideGui = false;
        }
        if (tick == 185) mc.setScreen(new InventoryScreen(mc.player));
        if (tick == 200) {
            run(server, "gamemode survival @p");
            mc.setScreen(new InventoryScreen(mc.player));
        }
        if (tick == 220) shot(mc, "freshcit-inventory.png");
        if (tick == 230) {
            FreshCIT.LOG.info("[selftest] finished with {} failure(s)", fails);
            mc.stop();
        }
    }

    private static int[] noGlint;

    private static int[] pixels(Minecraft mc) {
        try (com.mojang.blaze3d.platform.NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int[] out = new int[img.getWidth() * img.getHeight()];
            for (int i = 0; i < out.length; i++) out[i] = img.getPixelRGBA(i % img.getWidth(), i / img.getWidth());
            return out;
        }
    }

    private static Object field(Class<?> type, Object owner, String name) {
        try {
            java.lang.reflect.Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(owner);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** The render types made so far for a glint texture: one per strength drawn; null when it was never drawn this way. */
    private static Object[] glintTypes(String texture, int kind) {
        for (Object style : ((java.util.Map<?, ?>) field(Glint.class, null, "STYLES")).values())
            if (field(style.getClass(), style, "texture").toString().endsWith(texture)
                    && ((Object[]) field(style.getClass(), style, "types"))[kind] instanceof Object[] steps) return steps;
        return null;
    }

    private static void run(MinecraftServer server, String cmd) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd));
    }

    /** An armor stand facing the player; {@code equipment} is slot, item, 1.20.1 NBT, slot, item, NBT ... */
    private static void stand(MinecraftServer server, double x, String... equipment) {
        run(server, "summon armor_stand " + x + " -60 4.5 {Rotation:[180f],ShowArms:1b,NoGravity:1b}");
        server.execute(() -> {
            for (ArmorStand a : server.overworld().getEntitiesOfClass(ArmorStand.class, new AABB(x - 0.1, -61, 4, x + 0.1, -57, 5)))
                for (int i = 0; i < equipment.length; i += 3)
                    a.setItemSlot(EquipmentSlot.byName(equipment[i]), Dev.stack(server.registryAccess(), equipment[i + 1], 1, equipment[i + 2]));
        });
    }

    private static ItemStack named(String id, String name) {
        return Dev.stack(id, Dev.nameTag(name));
    }

    private static final String EXCALIBUR = "{display:{Name:'{\"text\":\"The Excalibur\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:5s}]}";
    private static final String BOTH = "{Enchantments:[{id:\"minecraft:sharpness\",lvl:1s},{id:\"minecraft:unbreaking\",lvl:3s}]}";

    /** Item, count, NBT, and whether the test pack has a CIT for it. */
    private record Case(String id, int count, String nbt, boolean cit) {}

    private static final Case[] CASES = {
            new Case("diamond_sword", 1, EXCALIBUR, true), new Case("diamond_sword", 1, "{}", false),
            new Case("iron_pickaxe", 1, "{Enchantments:[{id:\"minecraft:efficiency\",lvl:2s}]}", true), new Case("iron_pickaxe", 1, "{}", false),
            new Case("diamond", 64, "{}", true), new Case("diamond", 63, "{}", false),
            new Case("potion", 1, "{Potion:\"minecraft:healing\"}", true), new Case("pig_spawn_egg", 1, "{}", true),
            new Case("trident", 1, "{}", true), new Case("bow", 1, "{}", true),
            new Case("enchanted_book", 1, "{StoredEnchantments:[{id:\"minecraft:sharpness\",lvl:3s}]}", true),
            new Case("golden_sword", 1, BOTH, false), new Case("potion", 1, "{}", false)};

    /** On the server, so the stacks survive the game-mode switch. */
    private static void fillInventory(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            Inventory inv = server.getPlayerList().getPlayers().get(0).getInventory();
            for (int i = 0; i < CASES.length; i++) inv.setItem(i, Dev.stack(server.registryAccess(), CASES[i].id, CASES[i].count, CASES[i].nbt));
            inv.setItem(38, Dev.stack(server.registryAccess(), "diamond_chestplate", 1, Dev.nameTag("Royal"))); // chest slot
        });
    }

    private static void check(String what, boolean ok) {
        if (!ok) fails++;
        FreshCIT.LOG.info("[selftest] {} {}", ok ? "PASS" : "FAIL", what);
    }

    private static void checks(Minecraft mc) {
        ItemStack[] s = new ItemStack[CASES.length];
        for (int i = 0; i < s.length; i++) {
            Case c = CASES[i];
            s[i] = Dev.stack(Dev.registries(), c.id, c.count, c.nbt);
            check("item CIT " + (c.cit ? "applies to " : "skips ") + c.count + " " + c.id + " " + c.nbt, (CitManager.itemModel(s[i], mc.level, mc.player, 0) != null) == c.cit);
        }
        // Model identity: getModel must hand back the CIT model.
        check("ItemRenderer.getModel returns the CIT model", mc.getItemRenderer().getModel(s[0], mc.level, mc.player, 0)
                != mc.getItemRenderer().getModel(s[1], mc.level, mc.player, 0));

        ItemStack royal = named("diamond_chestplate", "Royal");
        ResourceLocation vanilla1 = Mc.id("textures/models/armor/diamond_layer_1.png");
        ResourceLocation tex = CitManager.armorTexture(royal, mc.player, vanilla1);
        check("armor CIT layer 1 -> " + tex, tex != null && tex.getPath().endsWith("royal_1.png"));
        ResourceLocation tex2 = CitManager.armorTexture(named("diamond_leggings", "Royal"), mc.player,
                Mc.id("textures/models/armor/diamond_layer_2.png"));
        check("armor CIT layer 2 -> " + tex2, tex2 != null && tex2.getPath().endsWith("royal_2.png"));
        check("armor CIT skips unnamed", CitManager.armorTexture(Dev.stack("diamond_chestplate"), mc.player, vanilla1) == null);
        ResourceLocation wings = CitManager.elytraTexture(named("elytra", "Blue"), mc.player);
        check("elytra CIT -> " + wings, wings != null && wings.getPath().endsWith("blue_elytra.png"));
        check("elytra CIT skips unnamed", CitManager.elytraTexture(Dev.stack("elytra"), mc.player) == null);
        check("enchanted book CIT from EBE pack (if installed)", CitManager.itemModel(s[10], mc.level, mc.player, 0) != null);
        // Pack mistakes from RatPack's log that FreshCIT tolerates (test pack "fixups" folder).
        BakedModel caseRef = CitManager.itemModel(Dev.stack("golden_shovel"), mc.level, mc.player, 0);
        check("texture named item/CaseTex finds casetex.png", caseRef != null && CitManager.missingFaces(caseRef) == 0);
        BakedModel badTex = CitManager.itemModel(Dev.stack("golden_axe"), mc.level, mc.player, 0);
        check("model with an invalid texture name loads, only its one face missing -> "
                + (badTex == null ? "null" : CitManager.missingFaces(badTex)), badTex != null && CitManager.missingFaces(badTex) == 1);
        BakedModel typo = CitManager.itemModel(Dev.stack("golden_pickaxe"), mc.level, mc.player, 0);
        check("model= typo falls back to the file named like the properties", typo != null && CitManager.missingFaces(typo) == 0);
        check("CIT listing newer-version items still applies to golden_hoe", CitManager.itemModel(Dev.stack("golden_hoe"), mc.level, mc.player, 0) != null);
        // 1.0.6: hand= results depend on the holder within one tick (test pack "context")
        ItemStack shield = Dev.stack("shield");
        mc.player.setItemInHand(InteractionHand.OFF_HAND, shield);
        boolean inOffHand = CitManager.itemModel(shield, mc.level, mc.player, 0) != null;
        boolean inGui = CitManager.itemModel(shield, null, null, 0) != null;
        mc.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        check("hand=off CIT: off hand " + inOffHand + ", GUI " + inGui + " in the same tick", inOffHand && !inGui);
        // section-sign colour codes (test pack "colors")
        ItemStack gilded = Dev.stack("paper", "{display:{Name:'{\"text\":\"Gilded\",\"color\":\"gold\"}'}}");
        check("rule with colour codes matches a JSON-coloured name", CitManager.itemModel(gilded, null, null, 0) != null);
        ItemStack ruby = named("book", "§cRuby");
        check("plain rule matches a name with embedded colour codes", CitManager.itemModel(ruby, null, null, 0) != null);
        // cache: changed data or a changed count is seen immediately, without waiting for a tick
        ItemStack blade = named("iron_sword", "Blade 005");
        boolean before = CitManager.itemModel(blade, null, null, 0) != null;
        Dev.rename(blade, "Plain");
        boolean after = CitManager.itemModel(blade, null, null, 0) != null;
        check("renamed stack re-tested at once (" + before + " -> " + after + ")", before && !after);
        ItemStack diamonds = Dev.stack(Dev.registries(), "diamond", 64, "{}");
        boolean full = CitManager.itemModel(diamonds, null, null, 0) != null;
        diamonds.setCount(63);
        check("changed count re-tested at once", full && CitManager.itemModel(diamonds, null, null, 0) == null);
        checks107(mc);
        checks110(mc);
        checks112();
        // A render that never reaches its RETURN hook (an exception a mod caught) leaves state open; checked next tick.
        ItemStack enchanted = Dev.stack("golden_sword", BOTH);
        Glint.renderStart(enchanted, mc.level, mc.player);
        Glint.renderStart(enchanted, mc.level, mc.player);
        leftOpen = true;
        check("armor stand 1 wears CIT armor", mc.level.getEntitiesOfClass(ArmorStand.class,
                mc.player.getBoundingBox().inflate(10)).stream().anyMatch(a -> a.getItemBySlot(EquipmentSlot.CHEST).getHoverName().getString().equals("Royal")));
    }

    /** File name of the texture an item's CIT model shows; "none" without a CIT. */
    private static String sprite(Minecraft mc, ItemStack stack) {
        BakedModel m = CitManager.itemModel(stack, mc.level, mc.player, 0);
        if (m == null) return "none";
        String name = m.getParticleIcon().contents().name().getPath();
        return name.substring(name.lastIndexOf('/') + 1);
    }

    private static void checkSprite(Minecraft mc, String what, ItemStack stack, String expected) {
        String got = sprite(mc, stack);
        check(what + " -> " + got, got.equals(expected));
    }

    /** One check per bug fixed in 1.0.7 (test pack section of the same name). */
    private static void checks107(Minecraft mc) {
        checkSprite(mc, "root_fallback removes the optifine/ twin", Dev.stack("feather"), "feather_new");
        checkSprite(mc, "sub-model for potion", named("potion", "Trio"), "trio_a");
        checkSprite(mc, "sub-model for splash_potion", named("splash_potion", "Trio"), "trio_b");
        checkSprite(mc, "sub-model for lingering_potion", named("lingering_potion", "Trio"), "trio_c");
        checkSprite(mc, "crossbow with a firework, sub-models listed in reverse", Dev.stack("crossbow",
                "{Charged:1b,ChargedProjectiles:[{id:\"minecraft:firework_rocket\",Count:1b}]}"), "x_firework");
        checkSprite(mc, "crossbow with an arrow", Dev.stack("crossbow", "{Charged:1b,ChargedProjectiles:[{id:\"minecraft:arrow\",Count:1b}]}"), "x_arrow");
        checkSprite(mc, "texture.bow_standby", named("bow", "Standby"), "standby");
        checkSprite(mc, "range:5-10 with 7", Dev.stack("carrot_on_a_stick", "{CustomModelData:7}"), "v_range");
        checkSprite(mc, "range:5-10 with 11", Dev.stack("carrot_on_a_stick", "{CustomModelData:11}"), "none");
        checkSprite(mc, "exists:false without the tag", Dev.stack("warped_fungus_on_a_stick"), "v_exists");
        checkSprite(mc, "exists:false with the tag", Dev.stack("warped_fungus_on_a_stick", "{Foo:1b}"), "none");
        checkSprite(mc, "!ipattern on another name", named("lead", "Fancy"), "v_not");
        checkSprite(mc, "!ipattern on a matching name", named("lead", "Plain one"), "none");
        checkSprite(mc, "raw: SNBT text", Dev.stack("name_tag", "{Foo:\"bar\"}"), "v_raw");
        checkSprite(mc, "file with a byte order mark", Dev.stack("saddle"), "v_bom");
        long start = System.nanoTime();
        String slow = sprite(mc, Dev.stack("brick", "{Foo:\"" + "a".repeat(60) + "\"}"));
        long ms = (System.nanoTime() - start) / 1_000_000;
        check("pattern with many stars takes " + ms + " ms", slow.equals("none") && ms < 50);
        // A plain item drawn inside an enchanted one (backpacks, racks) must not take over its glint.
        ItemStack outer = Dev.stack("golden_sword", BOTH);
        Glint.renderStart(outer, mc.level, mc.player);
        Glint.renderStart(Dev.stack("stick"), mc.level, mc.player);
        boolean clean = Glint.foilBuffer(mc.renderBuffers().bufferSource(), Sheets.cutoutBlockSheet(), Glint.ITEM, null, null) == null;
        Glint.renderEnd();
        boolean own = Glint.foilBuffer(mc.renderBuffers().bufferSource(), Sheets.cutoutBlockSheet(), Glint.ITEM, null, null) != null;
        Glint.renderEnd();
        check("plain item inside an enchanted one gets no glint, the outer one keeps it", clean && own);
    }

    /** components. rules (1.21) and files with both kinds of rules; test pack section "components". */
    private static void checks110(Minecraft mc) {
        boolean c = ItemData.COMPONENTS;
        checkSprite(mc, "components.custom_name", named("string", "Compo"), c ? "c_name" : "none");
        checkSprite(mc, "components.~custom_model_data=range:3-4 with 3", Dev.stack("flint", "{CustomModelData:3}"), c ? "c_model" : "none");
        checkSprite(mc, "components.~custom_model_data=range:3-4 with 5", Dev.stack("flint", "{CustomModelData:5}"), "none");
        checkSprite(mc, "components.minecraft\\:custom_data.Foo", Dev.stack("leather", "{Foo:\"bar\"}"), c ? "c_data" : "none");
        checkSprite(mc, "file with both kinds, stack fits components.", Dev.stack("clay_ball", "{Foo:\"new\"}"), c ? "c_both" : "none");
        checkSprite(mc, "file with both kinds, stack fits nbt.", Dev.stack("clay_ball", "{Foo:\"old\"}"), c ? "none" : "c_both");
        checkSprite(mc, "nbt.display.Lore.0", Dev.stack("sugar", "{display:{Lore:['{\"text\":\"First line\"}','{\"text\":\"Second\"}']}}"), "c_lore");
        checkSprite(mc, "nbt.Enchantments.*.id", Dev.stack("bone", "{Enchantments:[{id:\"minecraft:unbreaking\",lvl:2s}]}"), "c_ench");
        String sweeping = "{Enchantments:[{id:\"minecraft:sweeping\",lvl:2s}]}"; // 1.21 calls it sweeping_edge
        checkSprite(mc, "items=scute, enchantments=sweeping", Dev.stack("scute", sweeping), "c_oldnames");
        checkSprite(mc, "items=grass, enchantments=sweeping", Dev.stack("grass", sweeping), "c_oldnames");
        checkSprite(mc, "nbt.Enchantments.0.id=minecraft:sweeping", Dev.stack("rabbit_hide", sweeping), "c_oldnames_nbt");
    }

    /** The loader opens a model file once, or twice when CITs use it both as it is and with other textures. */
    private static void checks112() {
        com.google.gson.JsonObject report = CitManager.report();
        int most = report.get("model_reads_max").getAsInt();
        check("model files read: " + report.get("model_reads") + ", one file at most " + most + " time(s)", most > 0 && most <= 2);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), c -> FreshCIT.LOG.info("[selftest] {}", c.getString()));
    }
}
