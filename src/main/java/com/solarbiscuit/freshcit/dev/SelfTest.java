package com.solarbiscuit.freshcit.dev;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

/**
 * Dev only (excluded from release jars): with -Dfreshcit.selftest=true, opens a flat test world, sets up armor stands
 * and items that exercise every CIT type, logs pass/fail checks, saves screenshots to run/screenshots and quits.
 */
public final class SelfTest {
    private static final String WORLD = "freshcit_selftest";
    private static int tick, fails;
    private static boolean worldRequested, leftOpen;

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) step(Minecraft.getInstance());
        });
    }

    private static void step(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                worldRequested = true;
                if (mc.getLevelSource().levelExists(WORLD)) {
                    mc.createWorldOpenFlows().loadLevel(mc.screen, WORLD);
                } else {
                    LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1L, false, false),
                            ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                }
            }
            return;
        }
        tick++;
        MinecraftServer server = mc.getSingleplayerServer();
        if (tick == 40) {
            for (String cmd : new String[]{"time set 6000", "gamerule doDaylightCycle false", "weather clear", "gamerule doWeatherCycle false",
                    "kill @e[type=!player]", "tp @p 0.5 -60 -1.5 0 12", "gamemode creative @p", "gamerule announceAdvancements false"})
                run(server, cmd);
            String royal = "{display:{Name:'{\"text\":\"Royal\"}'}}";
            String sword = "{id:\"minecraft:diamond_sword\",Count:1b,tag:{display:{Name:'{\"text\":\"Excalibur\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:5s}]}}";
            stand(server, -2.5, "[{id:\"minecraft:diamond_boots\",Count:1b,tag:" + royal + "},{id:\"minecraft:diamond_leggings\",Count:1b,tag:" + royal
                    + "},{id:\"minecraft:diamond_chestplate\",Count:1b,tag:" + royal + "},{id:\"minecraft:diamond_helmet\",Count:1b,tag:" + royal + "}]", sword);
            stand(server, -0.5, "[{id:\"minecraft:diamond_boots\",Count:1b},{id:\"minecraft:diamond_leggings\",Count:1b},"
                    + "{id:\"minecraft:diamond_chestplate\",Count:1b,tag:{Enchantments:[{id:\"minecraft:unbreaking\",lvl:3s}]}},{id:\"minecraft:diamond_helmet\",Count:1b}]", null);
            stand(server, 1.5, "[{},{},{id:\"minecraft:elytra\",Count:1b,tag:{display:{Name:'{\"text\":\"Blue\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:1s}]}},{}]", null);
            stand(server, 3.5, "[{},{},{id:\"minecraft:elytra\",Count:1b},{}]", null);
        }
        if (tick == 45) fillInventory(mc);
        if (tick == 110 || tick == 150) {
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
            try {
                java.lang.reflect.Field f = com.solarbiscuit.freshcit.Glint.class.getDeclaredField("frames");
                java.lang.reflect.Field d = com.solarbiscuit.freshcit.Glint.class.getDeclaredField("depth");
                f.setAccessible(true);
                d.setAccessible(true);
                check("render state left open is cleared by the next frame", f.getInt(null) == 0 && d.getInt(null) == 0);
            } catch (ReflectiveOperationException e) {
                check("render state reflection: " + e, false);
            }
        }
        if (tick == 125) mc.setScreen(new InventoryScreen(mc.player));
        if (tick == 140) {
            run(server, "gamemode survival @p");
            mc.setScreen(new InventoryScreen(mc.player));
        }
        if (tick == 160) shot(mc, "freshcit-inventory.png");
        if (tick == 170) {
            FreshCIT.LOG.info("[selftest] finished with {} failure(s)", fails);
            mc.stop();
        }
    }

    private static void run(MinecraftServer server, String cmd) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd));
    }

    private static void stand(MinecraftServer server, double x, String armor, String hand) {
        run(server, "summon armor_stand " + x + " -60 4.5 {Rotation:[180f],ShowArms:1b,NoGravity:1b,ArmorItems:" + armor
                + (hand == null ? "" : ",HandItems:[" + hand + ",{}]") + "}");
    }

    private static ItemStack named(ItemStack s, String name) {
        s.getOrCreateTagElement("display").put("Name", StringTag.valueOf(Component.Serializer.toJson(Component.literal(name))));
        return s;
    }

    private static ItemStack[] testStacks() {
        ItemStack excalibur = named(new ItemStack(Items.DIAMOND_SWORD), "The Excalibur");
        excalibur.enchant(Enchantments.SHARPNESS, 5);
        ItemStack ruby = new ItemStack(Items.IRON_PICKAXE);
        ruby.enchant(Enchantments.BLOCK_EFFICIENCY, 2);
        ItemStack healing = new ItemStack(Items.POTION);
        healing.getOrCreateTag().putString("Potion", "minecraft:healing");
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        net.minecraft.world.item.EnchantedBookItem.addEnchantment(book, new net.minecraft.world.item.enchantment.EnchantmentInstance(Enchantments.SHARPNESS, 3));
        ItemStack both = new ItemStack(Items.GOLDEN_SWORD);
        both.enchant(Enchantments.SHARPNESS, 1);
        both.enchant(Enchantments.UNBREAKING, 3);
        return new ItemStack[]{
                excalibur, new ItemStack(Items.DIAMOND_SWORD), ruby, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.DIAMOND, 64),
                new ItemStack(Items.DIAMOND, 63), healing, new ItemStack(Items.PIG_SPAWN_EGG), new ItemStack(Items.TRIDENT),
                new ItemStack(Items.BOW), book, both, new ItemStack(Items.POTION)
        };
    }

    private static void fillInventory(Minecraft mc) {
        Inventory inv = mc.player.getInventory();
        ItemStack[] stacks = testStacks();
        for (int i = 0; i < stacks.length; i++) {
            // Through the integrated server so the stacks survive the game-mode switch.
            String nbt = stacks[i].getTag() == null ? "" : stacks[i].getTag().toString();
            run(mc.getSingleplayerServer(), "item replace entity @p " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with "
                    + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stacks[i].getItem()) + nbt + " " + stacks[i].getCount());
        }
        run(mc.getSingleplayerServer(), "item replace entity @p armor.chest with minecraft:diamond_chestplate{display:{Name:'{\"text\":\"Royal\"}'}}");
    }

    private static void check(String what, boolean ok) {
        if (!ok) fails++;
        FreshCIT.LOG.info("[selftest] {} {}", ok ? "PASS" : "FAIL", what);
    }

    private static void checks(Minecraft mc) {
        ItemStack[] s = testStacks();
        boolean[] expectCit = {true, false, true, false, true, false, true, true, true, true, true, false, false};
        for (int i = 0; i < s.length; i++)
            check("item CIT " + (expectCit[i] ? "applies to " : "skips ") + s[i] + " " + (s[i].getTag() == null ? "" : s[i].getTag()),
                    (CitManager.itemModel(s[i], mc.level, mc.player, 0) != null) == expectCit[i]);
        // Model identity: getModel must hand back the CIT model.
        check("ItemRenderer.getModel returns the CIT model", mc.getItemRenderer().getModel(s[0], mc.level, mc.player, 0)
                != mc.getItemRenderer().getModel(s[1], mc.level, mc.player, 0));

        ItemStack royal = named(new ItemStack(Items.DIAMOND_CHESTPLATE), "Royal");
        ResourceLocation vanilla1 = new ResourceLocation("textures/models/armor/diamond_layer_1.png");
        ResourceLocation tex = CitManager.armorTexture(royal, mc.player, vanilla1);
        check("armor CIT layer 1 -> " + tex, tex != null && tex.getPath().endsWith("royal_1.png"));
        ResourceLocation tex2 = CitManager.armorTexture(named(new ItemStack(Items.DIAMOND_LEGGINGS), "Royal"), mc.player,
                new ResourceLocation("textures/models/armor/diamond_layer_2.png"));
        check("armor CIT layer 2 -> " + tex2, tex2 != null && tex2.getPath().endsWith("royal_2.png"));
        check("armor CIT skips unnamed", CitManager.armorTexture(new ItemStack(Items.DIAMOND_CHESTPLATE), mc.player, vanilla1) == null);
        ResourceLocation wings = CitManager.elytraTexture(named(new ItemStack(Items.ELYTRA), "Blue"), mc.player);
        check("elytra CIT -> " + wings, wings != null && wings.getPath().endsWith("blue_elytra.png"));
        check("elytra CIT skips unnamed", CitManager.elytraTexture(new ItemStack(Items.ELYTRA), mc.player) == null);
        check("enchanted book CIT from EBE pack (if installed)", CitManager.itemModel(s[10], mc.level, mc.player, 0) != null);
        // Pack mistakes from RatPack's log that FreshCIT tolerates (test pack "fixups" folder).
        net.minecraft.client.resources.model.BakedModel caseRef = CitManager.itemModel(new ItemStack(Items.GOLDEN_SHOVEL), mc.level, mc.player, 0);
        check("texture named item/CaseTex finds casetex.png", caseRef != null && CitManager.missingFaces(caseRef) == 0);
        net.minecraft.client.resources.model.BakedModel badTex = CitManager.itemModel(new ItemStack(Items.GOLDEN_AXE), mc.level, mc.player, 0);
        check("model with an invalid texture name loads, only its one face missing -> "
                + (badTex == null ? "null" : CitManager.missingFaces(badTex)), badTex != null && CitManager.missingFaces(badTex) == 1);
        net.minecraft.client.resources.model.BakedModel typo = CitManager.itemModel(new ItemStack(Items.GOLDEN_PICKAXE), mc.level, mc.player, 0);
        check("model= typo falls back to the file named like the properties", typo != null && CitManager.missingFaces(typo) == 0);
        check("CIT listing newer-version items still applies to golden_hoe", CitManager.itemModel(new ItemStack(Items.GOLDEN_HOE), mc.level, mc.player, 0) != null);
        // 1.0.6: hand= results depend on the holder within one tick (test pack "context")
        ItemStack shield = new ItemStack(Items.SHIELD);
        mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, shield);
        boolean inOffHand = CitManager.itemModel(shield, mc.level, mc.player, 0) != null;
        boolean inGui = CitManager.itemModel(shield, null, null, 0) != null;
        mc.player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
        check("hand=off CIT: off hand " + inOffHand + ", GUI " + inGui + " in the same tick", inOffHand && !inGui);
        // section-sign colour codes (test pack "colors")
        ItemStack gilded = new ItemStack(Items.PAPER);
        gilded.getOrCreateTagElement("display").putString("Name", "{\"text\":\"Gilded\",\"color\":\"gold\"}");
        check("rule with colour codes matches a JSON-coloured name", CitManager.itemModel(gilded, null, null, 0) != null);
        ItemStack ruby = new ItemStack(Items.BOOK);
        ruby.getOrCreateTagElement("display").putString("Name", "{\"text\":\"§cRuby\"}");
        check("plain rule matches a name with embedded colour codes", CitManager.itemModel(ruby, null, null, 0) != null);
        // cache: a replaced tag or changed count is seen immediately, without waiting for a tick
        ItemStack blade = named(new ItemStack(Items.IRON_SWORD), "Blade 005");
        boolean before = CitManager.itemModel(blade, null, null, 0) != null;
        CompoundTag other = new CompoundTag();
        other.put("display", new CompoundTag());
        other.getCompound("display").putString("Name", "{\"text\":\"Plain\"}");
        blade.setTag(other);
        boolean after = CitManager.itemModel(blade, null, null, 0) != null;
        check("replaced tag re-tested at once (" + before + " -> " + after + ")", before && !after);
        ItemStack diamonds = new ItemStack(Items.DIAMOND, 64);
        boolean full = CitManager.itemModel(diamonds, null, null, 0) != null;
        diamonds.setCount(63);
        check("changed count re-tested at once", full && CitManager.itemModel(diamonds, null, null, 0) == null);
        // A render that never reaches its RETURN hook (an exception a mod caught) leaves state open; checked next tick.
        ItemStack enchanted = new ItemStack(Items.GOLDEN_SWORD);
        enchanted.enchant(Enchantments.SHARPNESS, 1);
        com.solarbiscuit.freshcit.Glint.renderStart(enchanted, mc.level, mc.player);
        com.solarbiscuit.freshcit.Glint.renderStart(enchanted, mc.level, mc.player);
        leftOpen = true;
        check("armor stand 1 wears CIT armor", mc.level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class,
                mc.player.getBoundingBox().inflate(10)).stream().anyMatch(a -> a.getItemBySlot(EquipmentSlot.CHEST).hasCustomHoverName()));
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), c -> FreshCIT.LOG.info("[selftest] {}", c.getString()));
    }
}
