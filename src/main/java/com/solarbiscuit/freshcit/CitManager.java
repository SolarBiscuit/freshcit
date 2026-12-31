package com.solarbiscuit.freshcit;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import com.solarbiscuit.freshcit.compat.ItemData;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Function;

/**
 * Owns the active CITs and answers "which CIT applies to this stack". Lookups are cached on the stack (see
 * {@link StackCache}); a reload bumps the generation so caches never point into an old CIT set.
 */
public final class CitManager {
    private CitManager() {}

    private static final Cit[] NONE = new Cit[0];

    /** Immutable set of active CITs; replaced as a whole on the render thread after each reload. */
    public static final class State {
        static final State EMPTY = new State();

        final Cit[] items, armor, elytra, glints;
        final Cit[][] glintLayers;
        final Map<Item, Cit[]> itemMap, armorMap;
        final boolean glintsNeedEnchant;
        final boolean elytraContextual, glintContextual; // a hand= condition among them: results are never cached
        final boolean useGlint;
        final int cap, method;
        final float fade;

        private State() {
            items = armor = elytra = glints = NONE;
            glintLayers = new Cit[0][];
            itemMap = armorMap = Map.of();
            glintsNeedEnchant = true;
            elytraContextual = glintContextual = false;
            useGlint = true;
            cap = Integer.MAX_VALUE;
            method = Glint.MERGE_AVERAGE;
            fade = 0.5f;
        }

        State(CitLoader.Result r) {
            List<List<Cit>> byType = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
            for (Cit c : r.cits) {
                if (c.type == Cit.ITEM && c.model == null) continue; // model failed to bake
                c.index = byType.get(c.type).size();
                byType.get(c.type).add(c);
            }
            items = byType.get(Cit.ITEM).toArray(NONE);
            armor = byType.get(Cit.ARMOR).toArray(NONE);
            elytra = byType.get(Cit.ELYTRA).toArray(NONE);
            glints = byType.get(Cit.ENCHANTMENT).toArray(NONE);
            itemMap = byItem(items);
            armorMap = byItem(armor);
            TreeMap<Integer, List<Cit>> layers = new TreeMap<>();
            boolean needEnchant = true;
            for (Cit c : glints) {
                layers.computeIfAbsent(c.glint.layer, k -> new ArrayList<>()).add(c);
                needEnchant &= c.needsEnchant;
            }
            glintLayers = layers.values().stream().map(l -> l.toArray(NONE)).toArray(Cit[][]::new);
            glintsNeedEnchant = needEnchant;
            elytraContextual = contextual(elytra);
            glintContextual = contextual(glints);
            useGlint = r.useGlint;
            cap = Math.max(0, r.cap);
            method = r.method;
            fade = r.fade;
        }

        private static Map<Item, Cit[]> byItem(Cit[] cits) {
            Map<Item, List<Cit>> map = new IdentityHashMap<>();
            for (Cit c : cits)
                for (Item i : c.items) map.computeIfAbsent(i, k -> new ArrayList<>()).add(c);
            Map<Item, Cit[]> out = new IdentityHashMap<>();
            map.forEach((k, v) -> out.put(k, v.toArray(NONE)));
            return out;
        }
    }

    /**
     * Per-stack lookup cache. Results stay valid while the stack keeps the same data (see {@link ItemData#key}) and count, for
     * at most {@link #REFRESH_TICKS} (in-place NBT edits on client stacks are rare; server updates arrive as new stacks).
     * Holds indices, not CIT objects, so stale stacks never keep old baked models alive.
     */
    public static final class StackCache {
        int generation, count, expires, version;
        Object data;
        int item = UNSET, armor = UNSET, elytra = UNSET;
        boolean glintsSet;
        Cit[] glints; // enchantment CITs only reference small, reload-shared glint styles
    }

    private static final int UNSET = -2, REFRESH_TICKS = 20;
    private static volatile State state = State.EMPTY;
    private static int generation = 1; // bumped when a new CIT set becomes active
    public static int ticks;

    private static volatile CompletableFuture<CitLoader.Result> pending;
    private static ResourceManager pendingFor;
    private static volatile State baked;
    private static final Ctx RENDER_CTX = new Ctx();
    private static boolean renderCtxBusy;

    /** What the last bake found, for {@link #report}. */
    private record Bake(int skipped, int modelsFailed, Map<String, List<String>> missing, int modelReads, int modelReadsMax) {}

    private static volatile Bake lastBake = new Bake(0, 0, Map.of(), 0, 0);

    public static State state() {
        return state;
    }

    /** The CITs in use and what the last reload could not load, as numbers and names for automated tests. */
    public static JsonObject report() {
        State s = state;
        Bake bake = lastBake;
        JsonObject out = new JsonObject(), missing = new JsonObject();
        out.addProperty("items", s.items.length);
        out.addProperty("armor", s.armor.length);
        out.addProperty("elytra", s.elytra.length);
        out.addProperty("enchantments", s.glints.length);
        out.addProperty("reloads", generation - 1);
        out.addProperty("skipped", bake.skipped);
        out.addProperty("models_failed", bake.modelsFailed);
        out.addProperty("model_reads", bake.modelReads);
        out.addProperty("model_reads_max", bake.modelReadsMax);
        int faces = 0;
        for (Map.Entry<String, List<String>> e : bake.missing.entrySet()) {
            JsonArray names = new JsonArray();
            e.getValue().forEach(names::add);
            missing.add(e.getKey(), names);
            faces += names.size();
        }
        out.addProperty("models_missing_faces", faces);
        out.add("missing_faces", missing);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ reloads, in calling order

    /**
     * ModelManager.reload start: read CITs in parallel with vanilla model and atlas loading. Called again for the same
     * reload (Fabric's model plugin does), it returns the read already going on.
     */
    public static synchronized CompletableFuture<?> beginReload(ResourceManager rm, Executor executor) {
        if (pending != null && pendingFor == rm) return pending;
        pendingFor = rm;
        return pending = CompletableFuture.supplyAsync(() -> CitLoader.load(rm), executor);
    }

    /** The current reload's CITs, waiting for them if needed. {@code rm} (when given) must be that reload's manager. */
    static CitLoader.Result result(ResourceManager rm) {
        CompletableFuture<CitLoader.Result> f = pending;
        if (f == null) return null;
        CitLoader.Result r = f.join();
        return rm == null || r.rm == rm ? r : null;
    }

    /** Models the game has to load and bake besides its own: one per item CIT, under marker ids. */
    public static Collection<ResourceLocation> rootModels() {
        CitLoader.Result r = result(null);
        return r == null ? List.of() : r.roots;
    }

    /** ModelBakery.loadBlockModel hook: our prepared models for marker ids. */
    public static BlockModel unbaked(ResourceLocation id) {
        if (!CitLoader.MARKER_NS.equals(id.getNamespace())) return null;
        CitLoader.Result r = result(null);
        return r == null ? null : r.models.get(id);
    }

    /** The bake is done: {@code models} gives the baked model of each id from {@link #rootModels}, or null if it failed. */
    public static void baked(Function<ResourceLocation, BakedModel> models) {
        CitLoader.Result r = result(null);
        if (r == null) return;
        Map<String, List<String>> missing = new LinkedHashMap<>();
        int noModel = 0;
        for (Cit c : r.cits) {
            if (c.type != Cit.ITEM) continue;
            BakedModel m = models.apply(c.modelId);
            if (m == null) {
                noModel++;
                FreshCIT.warn("Model for CIT {} failed to bake", c);
            }
            c.model = m;
            int faces = missingFaces(m);
            if (faces > 0) missing.computeIfAbsent(c.pack, k -> new ArrayList<>()).add(c.id.getPath() + " (" + faces + ")");
        }
        missing.forEach((pack, list) -> FreshCIT.warn("{}: {} CIT model(s) show the missing texture on some faces, "
                + "because the pack references textures it doesn't contain: {}", pack, list.size(), list));
        lastBake = new Bake(r.skipped, noModel, missing, r.modelReads, r.modelReadsMax);
        baked = new State(r);
        pending = null; // unbaked models are no longer needed
        pendingFor = null;
    }

    /** The reload reached the render thread: use the new CITs from here on. */
    public static void activate() {
        State s = baked;
        baked = null;
        if (s != null) apply(s);
    }

    /** Start of a client tick (also called by the dev benchmark to simulate ticks). */
    public static void clientTick() {
        ticks++;
        Glint.forgetHolder();
    }

    private static final Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** Faces of a baked CIT model drawn with the missing texture; once per reload, for the log. */
    public static int missingFaces(BakedModel m) {
        if (m == null) return 0;
        int n = 0;
        RandomSource rand = RandomSource.create(42L);
        try {
            for (Direction side : SIDES)
                for (BakedQuad q : m.getQuads(null, side, rand))
                    if (MissingTextureAtlasSprite.getLocation().equals(q.getSprite().contents().name())) n++;
        } catch (RuntimeException ignored) {
            // custom models may need block state data; nothing to report then
        }
        return n;
    }

    private static void apply(State s) {
        RenderSystem.assertOnRenderThread();
        for (Item i : state.itemMap.keySet()) ((Ext.ItemCits) i).freshcit$set(null, null, false);
        for (Item i : state.armorMap.keySet()) ((Ext.ItemCits) i).freshcit$set(null, null, false);
        s.itemMap.forEach((i, c) -> set(s, i));
        s.armorMap.forEach((i, c) -> set(s, i));
        state = s;
        Glint.configure(s);
        generation++;
    }

    private static void set(State s, Item item) {
        Cit[] items = s.itemMap.get(item), armor = s.armorMap.get(item);
        ((Ext.ItemCits) item).freshcit$set(items, armor, contextual(items) || contextual(armor));
    }

    static boolean contextual(Cit[] cits) {
        if (cits != null)
            for (Cit c : cits)
                if (c.contextual) return true;
        return false;
    }

    // ------------------------------------------------------------------------------------------------ lookups

    static Ctx ctx(ItemStack stack, Level level, LivingEntity entity) {
        if (!renderCtxBusy && RenderSystem.isOnRenderThread()) {
            renderCtxBusy = true;
            return RENDER_CTX.set(stack, level, entity);
        }
        return new Ctx().set(stack, level, entity);
    }

    static void release(Ctx c) {
        c.clear();
        if (c == RENDER_CTX) renderCtxBusy = false;
    }

    /** The stack's cache, with every result cleared if the stack (data, count), the CIT set or the refresh window changed. */
    private static StackCache cache(ItemStack stack) {
        Ext.Stack s = (Ext.Stack) (Object) stack;
        StackCache c = s.freshcit$cache();
        if (c == null) {
            c = new StackCache();
            s.freshcit$cache(c);
        }
        Object data = ItemData.key(stack);
        int count = stack.getCount(), version = ItemData.version(data);
        if (c.generation != generation || c.data != data || c.version != version || c.count != count || ticks - c.expires >= 0) {
            c.generation = generation;
            c.data = data;
            c.version = version;
            c.count = count;
            c.expires = ticks + REFRESH_TICKS;
            c.item = c.armor = c.elytra = UNSET;
            c.glintsSet = false;
            c.glints = null;
        }
        return c;
    }

    private static Cit first(Cit[] cits, ItemStack stack, Level level, LivingEntity entity) {
        Ctx c = ctx(stack, level, entity);
        try {
            for (Cit cit : cits)
                if (cit.test(c)) return cit;
            return null;
        } finally {
            release(c);
        }
    }

    private static Cit at(Cit[] all, int i) {
        return i >= 0 && i < all.length ? all[i] : null;
    }

    /** The CIT model for an item stack, or null to keep the vanilla model. */
    public static BakedModel itemModel(ItemStack stack, Level level, LivingEntity entity, int seed) {
        Ext.ItemCits ext = (Ext.ItemCits) stack.getItem();
        Cit[] cits = ext.freshcit$items();
        if (cits == null) return null;
        Cit cit;
        if (ext.freshcit$contextual()) {
            cit = first(cits, stack, level, entity); // hand= CITs depend on who holds the stack: never cached
        } else {
            StackCache sc = cache(stack);
            if (sc.item == UNSET) {
                cit = first(cits, stack, level, entity);
                sc.item = cit == null ? -1 : cit.index;
            } else cit = at(state.items, sc.item);
        }
        return cit == null ? null : cit.resolveModel(stack, level, entity, seed);
    }

    /** Worn armor texture for a stack, or null to keep {@code vanilla} (the texture the game or the armor item chose). */
    public static ResourceLocation armorTexture(ItemStack stack, Entity entity, ResourceLocation vanilla) {
        Ext.ItemCits ext = (Ext.ItemCits) stack.getItem();
        Cit[] cits = ext.freshcit$armor();
        if (cits == null) return null;
        LivingEntity holder = entity instanceof LivingEntity le ? le : null;
        Cit cit;
        if (ext.freshcit$contextual()) {
            cit = first(cits, stack, null, holder);
        } else {
            StackCache sc = cache(stack);
            if (sc.armor == UNSET) {
                cit = first(cits, stack, null, holder);
                sc.armor = cit == null ? -1 : cit.index;
            } else cit = at(state.armor, sc.armor);
        }
        if (cit == null) return null;
        // Keys are texture names: diamond_layer_1, leather_layer_1_overlay, mymod_steel_layer_2 ...
        String path = vanilla.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.endsWith(".png")) name = name.substring(0, name.length() - 4);
        ResourceLocation t = cit.textures.get(name);
        return t != null || name.endsWith("_overlay") ? t : cit.textures.get(null);
    }

    /** Worn elytra texture for the chest stack, or null to keep the vanilla one. */
    public static ResourceLocation elytraTexture(ItemStack stack, LivingEntity entity) {
        State s = state;
        if (s.elytra.length == 0 || stack.isEmpty()) return null;
        Cit cit;
        if (s.elytraContextual) {
            cit = first(s.elytra, stack, null, entity);
        } else {
            StackCache sc = cache(stack);
            if (sc.elytra == UNSET) {
                cit = first(s.elytra, stack, null, entity);
                sc.elytra = cit == null ? -1 : cit.index;
            } else cit = at(s.elytra, sc.elytra);
        }
        return cit == null ? null : cit.textures.get(null);
    }

    /** Matched enchantment CITs, one per layer (capped by cit.properties), or null when none apply. */
    static Cit[] glints(ItemStack stack, Level level, LivingEntity entity) {
        State s = state;
        if (s.glintLayers.length == 0 || stack.isEmpty()) return null;
        if (s.glintsNeedEnchant && !stack.isEnchanted() && !stack.is(Items.ENCHANTED_BOOK)) return null;
        if (s.glintContextual) return matchGlints(s, stack, level, entity);
        StackCache sc = cache(stack);
        if (!sc.glintsSet) {
            sc.glints = matchGlints(s, stack, level, entity);
            sc.glintsSet = true;
        }
        return sc.glints;
    }

    private static Cit[] matchGlints(State s, ItemStack stack, Level level, LivingEntity entity) {
        Cit[] found = null;
        int n = 0;
        Ctx c = ctx(stack, level, entity);
        try {
            for (Cit[] layer : s.glintLayers) {
                if (n >= s.cap) break;
                for (Cit cit : layer) {
                    if (!cit.test(c)) continue;
                    if (found == null) found = new Cit[Math.min(s.glintLayers.length, s.cap)];
                    found[n++] = cit;
                    break;
                }
            }
        } finally {
            release(c);
        }
        if (found != null && n < found.length) {
            Cit[] trimmed = new Cit[n];
            System.arraycopy(found, 0, trimmed, 0, n);
            found = trimmed;
        }
        return found;
    }
}
