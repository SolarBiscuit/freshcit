package com.solarbiscuit.freshcit.dev;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.solarbiscuit.freshcit.FreshCIT;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.StringTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Dev only (excluded from release jars). With -Dfreshcit.bench=<label>, measures CIT costs on the title screen, writes
 * run/bench-<label>.txt and quits. Run once per configuration (vanilla, CIT Reforged, FreshCIT) for 1:1 numbers.
 */
public final class Bench {
    private static final com.sun.management.ThreadMXBean TMX = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final Map<String, String> OUT = new LinkedHashMap<>();
    private static final Set<BufferBuilder> SEEN = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private static int tick, reloads;
    private static long reloadStart;
    private static CompletableFuture<Void> reload;
    private static final List<Double> RELOAD_MS = new ArrayList<>();
    private static long sink;

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) step(Minecraft.getInstance());
        });
    }

    private interface Op {
        long run(int n);
    }

    /** Median ns/op and bytes/op over {@code reps} runs of {@code n} operations, after warm-up. */
    private static void measure(String name, int n, int reps, Op op) {
        for (int i = 0; i < 3; i++) sink ^= op.run(n);
        double[] ns = new double[reps], bytes = new double[reps];
        for (int r = 0; r < reps; r++) {
            long a0 = TMX.getCurrentThreadAllocatedBytes(), t0 = System.nanoTime();
            sink ^= op.run(n);
            long t1 = System.nanoTime(), a1 = TMX.getCurrentThreadAllocatedBytes();
            ns[r] = (t1 - t0) / (double) n;
            bytes[r] = (a1 - a0) / (double) n;
        }
        Arrays.sort(ns);
        Arrays.sort(bytes);
        OUT.put(name + ".ns", String.format("%.1f", ns[reps / 2]));
        OUT.put(name + ".bytes", String.format("%.1f", bytes[reps / 2]));
    }

    private static ItemStack named(ItemStack s, String name) {
        s.getOrCreateTagElement("display").put("Name", StringTag.valueOf(Component.Serializer.toJson(Component.literal(name))));
        return s;
    }

    private static void step(Minecraft mc) {
        if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null) return;
        tick++;
        if (tick == 60) runCpu(mc);
        if (tick >= 70 && reloads < 3) {
            if (reload == null) {
                reloadStart = System.nanoTime();
                reload = mc.reloadResourcePacks();
            } else if (reload.isDone()) {
                RELOAD_MS.add((System.nanoTime() - reloadStart) / 1e6);
                reload = null;
                reloads++;
                renderGrid(mc, testGrid()); // let lazily created glint buffers appear after every reload
                trackBuffers(mc, "after_reload_" + reloads);
            }
        }
        if (reloads == 3 && reload == null && tick < 100000) {
            tick = 100000;
            OUT.put("reload.ms", RELOAD_MS.toString());
            atlas(mc);
            write(mc);
            mc.stop();
        }
    }

    private static ItemStack[] testGrid() {
        ItemStack excalibur = named(new ItemStack(Items.DIAMOND_SWORD), "The Excalibur");
        excalibur.enchant(Enchantments.SHARPNESS, 5);
        ItemStack ruby = new ItemStack(Items.IRON_PICKAXE);
        ruby.enchant(Enchantments.BLOCK_EFFICIENCY, 2);
        ItemStack healing = new ItemStack(Items.POTION);
        healing.getOrCreateTag().putString("Potion", "minecraft:healing");
        ItemStack book = EnchantedBookItem.createForEnchantment(new EnchantmentInstance(Enchantments.SHARPNESS, 3));
        ItemStack both = new ItemStack(Items.GOLDEN_SWORD);
        both.enchant(Enchantments.SHARPNESS, 1);
        both.enchant(Enchantments.UNBREAKING, 3);
        ItemStack[] base = {excalibur, new ItemStack(Items.DIAMOND_SWORD), ruby, new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.DIAMOND, 64),
                new ItemStack(Items.DIAMOND, 63), healing, new ItemStack(Items.PIG_SPAWN_EGG), new ItemStack(Items.TRIDENT),
                new ItemStack(Items.BOW), book, both};
        ItemStack[] grid = new ItemStack[36];
        for (int i = 0; i < 36; i++) grid[i] = base[i % base.length];
        return grid;
    }

    private static ItemStack[] plainGrid() {
        ItemStack[] base = {new ItemStack(Items.STONE), new ItemStack(Items.DIRT, 32), new ItemStack(Items.OAK_LOG, 16), new ItemStack(Items.STICK),
                new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.BREAD, 3), new ItemStack(Items.TORCH, 64), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Items.STONE_PICKAXE), new ItemStack(Items.APPLE), new ItemStack(Items.COAL, 12), new ItemStack(Items.GLASS)};
        ItemStack[] grid = new ItemStack[36];
        for (int i = 0; i < 36; i++) grid[i] = base[i % base.length];
        return grid;
    }

    private static ItemStack[] glintGrid() {
        ItemStack[] grid = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            grid[i] = new ItemStack(Items.GOLDEN_SWORD);
            grid[i].enchant(Enchantments.SHARPNESS, 1 + i % 5);
            grid[i].enchant(Enchantments.UNBREAKING, 3);
        }
        return grid;
    }

    private static long renderGrid(Minecraft mc, ItemStack[] grid) {
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        for (int i = 0; i < grid.length; i++) g.renderItem(grid[i], 8 + (i % 9) * 18, 8 + (i / 9) * 18);
        g.flush();
        return grid.length;
    }

    private static void runCpu(Minecraft mc) {
        ItemRenderer ir = mc.getItemRenderer();
        ItemStack excalibur = testGrid()[0];
        ItemStack plainSword = new ItemStack(Items.DIAMOND_SWORD);
        ItemStack stick = new ItemStack(Items.STICK);
        ItemStack[] keep = new ItemStack[4096];

        measure("itemstack_new", 1_000_000, 5, n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = new ItemStack(Items.DIAMOND_SWORD);
            return keep[0].getCount();
        });
        measure("itemstack_copy_named", 500_000, 5, n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = excalibur.copy();
            return keep[0].getCount();
        });
        measure("getModel_cached_cit_match", 1_000_000, 5, n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(excalibur, null, null, 0));
            return h;
        });
        measure("getModel_cached_cit_nomatch", 1_000_000, 5, n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(plainSword, null, null, 0));
            return h;
        });
        measure("getModel_item_without_cits", 1_000_000, 5, n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(stick, null, null, 0));
            return h;
        });
        // Cold: a brand-new stack every time (like stacks re-sent by a server), net of the copy itself.
        measure("getModel_cold_cit_match_incl_copy", 200_000, 5, n -> {
            long h = 0;
            for (int i = 0; i < n; i++) {
                ItemStack s = excalibur.copy();
                keep[i & 4095] = s;
                h += System.identityHashCode(ir.getModel(s, null, null, 0));
            }
            return h;
        });
        measure("getModel_cold_nomatch_incl_copy", 200_000, 5, n -> {
            long h = 0;
            for (int i = 0; i < n; i++) {
                ItemStack s = plainSword.copy();
                keep[i & 4095] = s;
                h += System.identityHashCode(ir.getModel(s, null, null, 0));
            }
            return h;
        });
        measure("itemstack_copy_plain", 200_000, 5, n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = plainSword.copy();
            return keep[0].getCount();
        });

        ItemStack[] cit = testGrid(), plain = plainGrid(), glint = glintGrid();
        measure("render_grid36_cit_mix", 2000, 5, n -> {
            long c = 0;
            for (int i = 0; i < n; i++) c += renderGrid(mc, cit);
            return c;
        });
        measure("render_grid36_plain", 2000, 5, n -> {
            long c = 0;
            for (int i = 0; i < n; i++) c += renderGrid(mc, plain);
            return c;
        });
        measure("render_grid36_enchanted_2glints", 2000, 5, n -> {
            long c = 0;
            for (int i = 0; i < n; i++) c += renderGrid(mc, glint);
            return c;
        });
        // 100 name-pattern CITs on iron_sword (test pack "names"): names matching an early candidate, a late one, or none,
        // with a client tick between grids, as in game where the screen is redrawn across ticks.
        ItemStack[] swords = new ItemStack[36];
        for (int i = 0; i < 36; i++) {
            String name = switch (i % 3) {
                case 0 -> String.format("Blade %03d", i);
                case 1 -> String.format("Blade %03d", 99 - i);
                default -> "Plain Sword " + i;
            };
            swords[i] = named(new ItemStack(Items.IRON_SWORD), name);
        }
        measure("render_grid36_named_swords_ticking", 2000, 5, n -> {
            long c = 0;
            for (int i = 0; i < n; i++) {
                com.solarbiscuit.freshcit.CitManager.clientTick();
                c += renderGrid(mc, swords);
            }
            return c;
        });
        trackBuffers(mc, "after_startup");

        // Correctness: CIT models that actually changed the item, and how many of those show the missing texture.
        int applied = 0, missing = 0, books = 0;
        BakedModel vanillaBook = ir.getItemModelShaper().getItemModel(Items.ENCHANTED_BOOK);
        for (Enchantment e : BuiltInRegistries.ENCHANTMENT) {
            BakedModel m = ir.getModel(EnchantedBookItem.createForEnchantment(new EnchantmentInstance(e, 1)), null, null, 0);
            if (m != vanillaBook) books++;
            if (m != vanillaBook && isMissing(m)) missing++;
        }
        for (ItemStack s : new ItemStack[]{cit[0], cit[2], cit[4], cit[6], cit[7], cit[9]}) {
            BakedModel m = ir.getModel(s, null, null, 0);
            if (m != ir.getItemModelShaper().getItemModel(s)) {
                applied++;
                if (isMissing(m)) missing++;
            }
        }
        OUT.put("cit_books_applied", books + "/" + BuiltInRegistries.ENCHANTMENT.size());
        OUT.put("cit_testpack_items_applied", applied + "/6");
        OUT.put("cit_models_with_missing_texture", String.valueOf(missing));
        OUT.put("sink", String.valueOf(sink & 1));
    }

    private static boolean isMissing(BakedModel m) {
        List<BakedQuad> quads = m.getQuads(null, null, RandomSource.create(0));
        return !quads.isEmpty() && quads.get(0).getSprite().contents().name().getPath().equals("missingno");
    }

    /** Native vertex buffers: every BufferBuilder ever registered as fixed, and those dropped (1.20.1 never frees them). */
    private static void trackBuffers(Minecraft mc, String when) {
        try {
            Field f = RenderBuffers.class.getDeclaredField("fixedBuffers");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") Map<RenderType, BufferBuilder> fixed = (Map<RenderType, BufferBuilder>) f.get(mc.renderBuffers());
            Field buf = BufferBuilder.class.getDeclaredField("buffer");
            buf.setAccessible(true);
            Set<BufferBuilder> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
            live.addAll(fixed.values());
            SEEN.addAll(live);
            long leaked = 0;
            int leakedCount = 0;
            for (BufferBuilder b : SEEN)
                if (!live.contains(b)) {
                    leakedCount++;
                    leaked += ((ByteBuffer) buf.get(b)).capacity();
                }
            OUT.put("fixed_buffers." + when, fixed.size() + " live, " + leakedCount + " orphaned, " + leaked + " bytes orphaned native");
        } catch (ReflectiveOperationException e) {
            OUT.put("fixed_buffers." + when, "n/a " + e);
        }
    }

    private static void atlas(Minecraft mc) {
        TextureAtlas a = mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        try {
            Field w = TextureAtlas.class.getDeclaredField("width"), h = TextureAtlas.class.getDeclaredField("height");
            w.setAccessible(true);
            h.setAccessible(true);
            OUT.put("block_atlas", w.getInt(a) + "x" + h.getInt(a) + ", " + a.getTextureLocations().size() + " sprites");
        } catch (ReflectiveOperationException e) {
            OUT.put("block_atlas", "n/a");
        }
    }

    private static void write(Minecraft mc) {
        String label = System.getProperty("freshcit.bench");
        StringBuilder sb = new StringBuilder("config=" + label + "\n");
        OUT.forEach((k, v) -> sb.append(k).append('=').append(v).append('\n'));
        try {
            Files.writeString(Path.of(mc.gameDirectory.getPath(), "bench-" + label + ".txt"), sb.toString());
        } catch (IOException e) {
            FreshCIT.LOG.error("bench write failed", e);
        }
        FreshCIT.LOG.info("[bench]\n{}", sb);
    }
}
