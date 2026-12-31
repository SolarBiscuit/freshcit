package com.solarbiscuit.freshcit.dev;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.solarbiscuit.freshcit.FreshCIT;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Dev only (excluded from release jars). With -Dfreshcit.bench=<label>, measures CIT costs on the title screen, writes
 * bench-<label>.json in the game folder and quits. tools/bench.py starts it once per configuration and round.
 *
 * Fields are found by type, not by name, so that this also works in a real install, where names are SRG or intermediary.
 */
public final class Bench {
    private static final com.sun.management.ThreadMXBean TMX = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final JsonObject OUT = new JsonObject(), TIMES = new JsonObject();
    private static final Set<Object> SEEN = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
    private static final List<Double> RELOAD_MS = new ArrayList<>();
    /** Only the drawing grids: no per-call figures and no reloads. */
    private static final boolean QUICK = Boolean.getBoolean("freshcit.bench.quick");
    private static final int GRID_WARMUP_MS = Integer.getInteger("freshcit.bench.warmup", 2500), CALL_WARMUP_MS = 400, CYCLES = Integer.getInteger("freshcit.bench.cycles", 15);
    private static final List<Metric> GROUP = new ArrayList<>();
    private static final int BATCH_MS = 80, RELOADS = QUICK ? 0 : Integer.getInteger("freshcit.bench.reloads", 8);
    private static int tick;
    private static long sink, started = System.nanoTime();
    private static boolean done;
    private static CompletableFuture<Void> reload;

    public static void init() {
        // Not FreshCIT's own tick hook: baseline runs leave its mixins out.
        Thread timer = new Thread(() -> {
            try {
                while (!done) {
                    Thread.sleep(50);
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) mc.submit(() -> step(mc)).join();
                }
            } catch (InterruptedException ignored) {
            } catch (Throwable t) {
                FreshCIT.LOG.error("[bench] failed", t);
                Minecraft.getInstance().execute(Minecraft.getInstance()::stop);
            }
        }, "FreshCIT bench");
        timer.setDaemon(true);
        timer.start();
    }

    private interface Op {
        long run(int n);
    }

    /** One operation of a group: how many make a batch, and what the batches measured. */
    private static final class Metric {
        final String name;
        final Op op;
        final double[] ns = new double[CYCLES], bytes = new double[CYCLES];
        int n = 1;

        Metric(String name, Op op) {
            this.name = name;
            this.op = op;
        }

        long batch() {
            long t = System.nanoTime();
            sink ^= op.run(n);
            return Math.max(1, System.nanoTime() - t);
        }
    }

    private static void add(String name, Op op) {
        GROUP.add(new Metric(name, op));
    }

    /**
     * Median time and allocation of each operation of the group. The operations take turns, {@code CYCLES} batches each, so
     * that a late recompilation or a slow moment of the PC hits all of them and not one. Before that they take turns for
     * {@code warmupMs} each, which also finds the batch size: measured on warm code, or it comes out far too small.
     */
    private static void measureGroup(int warmupMs) {
        for (long begin = System.nanoTime(); System.nanoTime() - begin < GROUP.size() * warmupMs * 1_000_000L; )
            for (Metric m : GROUP) {
                long took = m.batch();
                m.n = (int) Math.max(1, Math.min(m.n * 8L, Math.round(m.n * (BATCH_MS * 1e6 / took))));
            }
        for (int c = 0; c < CYCLES; c++)
            for (Metric m : GROUP) {
                GL11.glFinish(); // what the driver still has to do for the batch before is not this one's
                long a0 = TMX.getCurrentThreadAllocatedBytes(), t0 = System.nanoTime();
                sink ^= m.op.run(m.n);
                long t1 = System.nanoTime(), a1 = TMX.getCurrentThreadAllocatedBytes();
                m.ns[c] = (t1 - t0) / (double) m.n;
                m.bytes[c] = (a1 - a0) / (double) m.n;
            }
        for (Metric m : GROUP) {
            JsonObject o = new JsonObject();
            o.addProperty("ns", round(median(m.ns)));
            o.addProperty("bytes", round(median(m.bytes)));
            o.addProperty("n", m.n);
            JsonArray series = new JsonArray();
            for (double v : m.ns) series.add(round(v));
            o.add("series", series);
            TIMES.add(m.name, o);
        }
        GROUP.clear();
    }

    private static double median(double[] values) {
        double[] v = values.clone();
        Arrays.sort(v);
        return v[v.length / 2];
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static void step(Minecraft mc) {
        if (done || !(mc.screen instanceof TitleScreen)) return;
        if (reload != null) {
            if (!reload.isDone()) return;
            reload = null;
            mc.setOverlay(null); // the loading screen would fade out for two more seconds
            renderGrid(mc, testGrid()); // let lazily created glint buffers appear after every reload
            trackBuffers(mc, "after_reload_" + RELOAD_MS.size());
        } else if (mc.getOverlay() != null || ++tick < 40) {
            return;
        } else if (tick == 40) {
            OUT.addProperty("title_screen_s", round((System.nanoTime() - started) / 1e9));
            runGrids(mc, mc.getItemRenderer());
            if (!QUICK) runCalls(mc.getItemRenderer());
        }
        if (RELOAD_MS.size() < RELOADS) startReload(mc);
        else finish(mc);
    }

    /**
     * What F3+T does, timed until every listener is done. Not until the game's own future: the loading screen completes
     * that one a second after the start at the earliest, and closes two seconds later, however fast the reload was.
     */
    private static void startReload(Minecraft mc) {
        long t0 = System.nanoTime();
        CompletableFuture<Void> shown = mc.reloadResourcePacks();
        CompletableFuture<?> work = find(mc.getOverlay(), ReloadInstance.class).done().thenRun(() -> {
            double ms = (System.nanoTime() - t0) / 1e6;
            synchronized (RELOAD_MS) {
                RELOAD_MS.add(round(ms));
            }
        });
        reload = CompletableFuture.allOf(shown, work);
    }

    private static void finish(Minecraft mc) {
        done = true;
        JsonArray ms = new JsonArray();
        RELOAD_MS.forEach(ms::add);
        OUT.add("reload_ms", ms);
        atlas(mc);
        OUT.addProperty("gpu", GL11.glGetString(GL11.GL_RENDERER) + ", " + GL11.glGetString(GL11.GL_VERSION));
        OUT.addProperty("java", System.getProperty("java.vm.version"));
        OUT.addProperty("total_s", round((System.nanoTime() - started) / 1e9));
        write(mc);
        mc.stop();
    }

    private static ItemStack[] testGrid() {
        ItemStack excalibur = Dev.stack("diamond_sword", "{display:{Name:'{\"text\":\"The Excalibur\"}'},Enchantments:[{id:\"minecraft:sharpness\",lvl:5s}]}");
        ItemStack ruby = Dev.stack("iron_pickaxe", "{Enchantments:[{id:\"minecraft:efficiency\",lvl:2s}]}");
        ItemStack healing = Dev.stack("potion", "{Potion:\"minecraft:healing\"}");
        ItemStack book = Dev.stack("enchanted_book", "{StoredEnchantments:[{id:\"minecraft:sharpness\",lvl:3s}]}");
        ItemStack both = glintSword(1);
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
        for (int i = 0; i < 36; i++) grid[i] = glintSword(1 + i % 5);
        return grid;
    }

    private static ItemStack glintSword(int level) {
        return Dev.stack("golden_sword", "{Enchantments:[{id:\"minecraft:sharpness\",lvl:" + level + "s},{id:\"minecraft:unbreaking\",lvl:3s}]}");
    }

    private static long renderGrid(Minecraft mc, ItemStack[] grid) {
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        for (int i = 0; i < grid.length; i++) g.renderItem(grid[i], 8 + (i % 9) * 18, 8 + (i / 9) * 18);
        g.flush();
        return grid.length;
    }

    private static void runCalls(ItemRenderer ir) {
        ItemStack excalibur = testGrid()[0], plainSword = new ItemStack(Items.DIAMOND_SWORD), stick = new ItemStack(Items.STICK);
        ItemStack[] keep = new ItemStack[4096];
        add("itemstack_new", n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = new ItemStack(Items.DIAMOND_SWORD);
            return keep[0].getCount();
        });
        add("itemstack_copy_named", n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = excalibur.copy();
            return keep[0].getCount();
        });
        add("getModel_cached_cit_match", n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(excalibur, null, null, 0));
            return h;
        });
        add("getModel_cached_cit_nomatch", n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(plainSword, null, null, 0));
            return h;
        });
        add("getModel_item_without_cits", n -> {
            long h = 0;
            for (int i = 0; i < n; i++) h += System.identityHashCode(ir.getModel(stick, null, null, 0));
            return h;
        });
        // Cold: a brand-new stack every time (like stacks re-sent by a server), net of the copy itself.
        add("getModel_cold_cit_match_incl_copy", n -> {
            long h = 0;
            for (int i = 0; i < n; i++) {
                ItemStack s = excalibur.copy();
                keep[i & 4095] = s;
                h += System.identityHashCode(ir.getModel(s, null, null, 0));
            }
            return h;
        });
        add("getModel_cold_nomatch_incl_copy", n -> {
            long h = 0;
            for (int i = 0; i < n; i++) {
                ItemStack s = plainSword.copy();
                keep[i & 4095] = s;
                h += System.identityHashCode(ir.getModel(s, null, null, 0));
            }
            return h;
        });
        add("itemstack_copy_plain", n -> {
            for (int i = 0; i < n; i++) keep[i & 4095] = plainSword.copy();
            return keep[0].getCount();
        });
        measureGroup(CALL_WARMUP_MS);
    }

    private static void runGrids(Minecraft mc, ItemRenderer ir) {
        ItemStack[] cit = testGrid(), plain = plainGrid(), glint = glintGrid();
        add("render_grid36_cit_mix", n -> {
            long c = 0;
            for (int i = 0; i < n; i++) c += renderGrid(mc, cit);
            return c;
        });
        add("render_grid36_plain", n -> {
            long c = 0;
            for (int i = 0; i < n; i++) c += renderGrid(mc, plain);
            return c;
        });
        add("render_grid36_enchanted_2glints", n -> {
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
            swords[i] = Dev.stack("iron_sword", Dev.nameTag(name));
        }
        add("render_grid36_named_swords_ticking", n -> {
            long c = 0;
            for (int i = 0; i < n; i++) {
                com.solarbiscuit.freshcit.CitManager.clientTick();
                c += renderGrid(mc, swords);
            }
            return c;
        });
        measureGroup(GRID_WARMUP_MS);
        trackBuffers(mc, "after_startup");

        // Correctness: CIT models that actually changed the item, and how many of those show the missing texture.
        int applied = 0, missing = 0, books = 0;
        BakedModel vanillaBook = ir.getItemModelShaper().getItemModel(Items.ENCHANTED_BOOK);
        List<String> enchantments = Dev.enchantmentIds();
        for (String e : enchantments) {
            BakedModel m = ir.getModel(Dev.stack("enchanted_book", "{StoredEnchantments:[{id:\"" + e + "\",lvl:1s}]}"), null, null, 0);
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
        OUT.addProperty("cit_books_applied", books);
        OUT.addProperty("cit_books", enchantments.size());
        OUT.addProperty("cit_items_applied", applied);
        OUT.addProperty("cit_models_missing_texture", missing);
    }

    private static boolean isMissing(BakedModel m) {
        List<BakedQuad> quads = m.getQuads(null, null, RandomSource.create(0));
        return !quads.isEmpty() && quads.get(0).getSprite().contents().name().getPath().equals("missingno");
    }

    /** Native vertex buffers: every one ever registered as fixed, and those dropped (never freed). */
    private static void trackBuffers(Minecraft mc, String when) {
        Map<?, ?> fixed = find(mc.renderBuffers().bufferSource(), Map.class); // the first map is fixedBuffers in both versions
        Set<Object> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        live.addAll(fixed.values());
        SEEN.addAll(live);
        long bytes = 0;
        int count = 0;
        for (Object b : SEEN)
            if (!live.contains(b)) {
                count++;
                bytes += Dev.capacity(b);
            }
        JsonObject o = new JsonObject();
        o.addProperty("live", fixed.size());
        o.addProperty("orphaned", count);
        o.addProperty("orphaned_bytes", bytes);
        OUT.add("buffers_" + when, o);
    }

    private static void atlas(Minecraft mc) {
        TextureAtlas a = mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        OUT.addProperty("block_atlas_sprites", find(a, Map.class).size());
    }

    /** The first field of the type in the object's class or its parents. */
    private static <T> T find(Object owner, Class<T> type) {
        try {
            for (Class<?> c = owner.getClass(); c != null; c = c.getSuperclass())
                for (Field f : c.getDeclaredFields())
                    if (type.isAssignableFrom(f.getType()) && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        return type.cast(f.get(owner));
                    }
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no " + type.getName() + " in " + owner.getClass().getName());
    }

    private static void write(Minecraft mc) {
        String label = System.getProperty("freshcit.bench");
        OUT.addProperty("label", label);
        OUT.addProperty("sink", sink & 1);
        OUT.add("times", TIMES);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("bench-" + label + ".json"), OUT.toString());
        } catch (IOException e) {
            FreshCIT.LOG.error("[bench] write failed", e);
        }
        FreshCIT.LOG.info("[bench] finished {}", label);
    }
}
