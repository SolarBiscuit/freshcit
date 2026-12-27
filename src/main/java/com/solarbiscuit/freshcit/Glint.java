package com.solarbiscuit.freshcit;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.solarbiscuit.freshcit.compat.Mc;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * type=enchantment rendering. Extends RenderType only to reach its protected shader/state shards.
 * <p>
 * Render types (and the fixed vertex buffers they need) are created lazily per glint kind actually drawn and kept in
 * {@link #STYLES} across resource reloads, so reloading never allocates new native buffers for unchanged packs.
 */
public abstract class Glint extends RenderType {
    public static final int ARMOR = 0, ARMOR_ENTITY = 1, TRANSLUCENT = 2, ITEM = 3, ITEM_DIRECT = 4, ENTITY = 5, ENTITY_DIRECT = 6;
    private static final float[] SCALES = {8f, 0.16f, 8f, 8f, 8f, 0.16f, 0.16f};

    public static final int MERGE_NONE = 0, MERGE_AVERAGE = 1, MERGE_LAYERED = 2, MERGE_CYCLE = 3;

    private static final Map<String, Style> STYLES = new HashMap<>();
    private static final Map<String, TransparencyStateShard> BLENDS = new HashMap<>();
    private static final List<RenderType> TYPES = new ArrayList<>(); // every type created so far, for flushWorld
    /** Strengths are rounded to 1/STEPS; each step drawn gets its own render type, see {@link #type}. */
    private static final int STEPS = 32;

    private Glint() {
        super(null, null, null, 0, false, false, null, null);
    }

    /** Visual parameters of one enchantment CIT. How strongly it shows on a stack is decided per stack, see {@link #merge}. */
    public static final class Style {
        final ResourceLocation texture;
        final boolean blur, useGlint;
        final TransparencyStateShard blend;
        final float speed, rotation, r, g, b, a, duration;
        final int layer;
        final String[] enchantments; // ids from the CIT's enchantments key, used by the merge methods; may be null
        final RenderType[][] types = new RenderType[7][]; // [kind][strength step], filled when first drawn

        private Style(ResourceLocation texture, boolean blur, boolean useGlint, TransparencyStateShard blend, float speed, float rotation,
                      float r, float g, float b, float a, float duration, int layer, String[] enchantments) {
            this.texture = texture;
            this.blur = blur;
            this.useGlint = useGlint;
            this.blend = blend;
            this.speed = speed;
            this.rotation = rotation;
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
            this.duration = duration;
            this.layer = layer;
            this.enchantments = enchantments;
        }
    }

    /** Called during reload (off-thread): returns a style, reusing an identical one from an earlier reload. */
    static Style style(ResourceLocation texture, boolean blur, boolean useGlint, String blend, float speed, float rotationDeg,
                       float r, float g, float b, float a, float duration, int layer, String[] enchantments) {
        TransparencyStateShard t = blend(blend);
        String key = texture + "|" + blur + "|" + useGlint + "|" + blend.toLowerCase(Locale.ROOT) + "|" + speed + "|" + rotationDeg + "|"
                + r + "|" + g + "|" + b + "|" + a + "|" + duration + "|" + layer + "|" + (enchantments == null ? "" : String.join(",", enchantments));
        synchronized (STYLES) {
            return STYLES.computeIfAbsent(key, k -> new Style(texture, blur, useGlint, t, speed, (float) Math.toRadians(rotationDeg),
                    r, g, b, a, duration, layer, enchantments));
        }
    }

    private static TransparencyStateShard blend(String spec) {
        String key = spec.trim().toLowerCase(Locale.ROOT);
        synchronized (BLENDS) {
            TransparencyStateShard cached = BLENDS.get(key);
            if (cached != null) return cached;
            int[] f = switch (key) {
                case "replace" -> null;
                case "glint" -> new int[]{GL11.GL_SRC_COLOR, GL11.GL_ONE};
                case "alpha" -> new int[]{GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA};
                case "add" -> new int[]{GL11.GL_SRC_ALPHA, GL11.GL_ONE};
                case "subtract" -> new int[]{GL11.GL_ONE_MINUS_DST_COLOR, GL11.GL_ZERO};
                case "multiply" -> new int[]{GL11.GL_DST_COLOR, GL11.GL_ONE_MINUS_SRC_ALPHA};
                case "dodge" -> new int[]{GL11.GL_ONE, GL11.GL_ONE};
                case "burn" -> new int[]{GL11.GL_ZERO, GL11.GL_ONE_MINUS_SRC_COLOR};
                case "screen" -> new int[]{GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR};
                case "overlay" -> new int[]{GL11.GL_DST_COLOR, GL11.GL_SRC_COLOR};
                default -> custom(spec);
            };
            TransparencyStateShard shard;
            if (f == null) {
                shard = new TransparencyStateShard("freshcit_replace", RenderSystem::disableBlend, () -> {});
            } else {
                int src = f[0], dst = f[1], srcA = f.length > 2 ? f[2] : GL11.GL_ZERO, dstA = f.length > 2 ? f[3] : GL11.GL_ONE;
                shard = new TransparencyStateShard("freshcit_blend_" + key.replace(' ', '_'), () -> {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFuncSeparate(src, dst, srcA, dstA);
                }, () -> {
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                });
            }
            BLENDS.put(key, shard);
            return shard;
        }
    }

    /** "SRC DST" or "SRC DST SRC_ALPHA DST_ALPHA", each a GL11 constant name or a number. */
    private static int[] custom(String spec) {
        String[] parts = Cond.split(spec);
        if (parts.length != 2 && parts.length != 4) throw new IllegalArgumentException("unknown blend " + spec);
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            try {
                out[i] = GL11.class.getField(p.toUpperCase(Locale.ROOT)).getInt(null);
            } catch (ReflectiveOperationException e) {
                out[i] = p.startsWith("0x") ? Integer.parseInt(p.substring(2), 16) : Integer.parseInt(p);
            }
        }
        return out;
    }

    /**
     * The render type of a glint at a strength of {@code step / STEPS}. The strength is part of the type because buffers
     * are drawn later than they are filled: in the world, glints of many stacks share one draw at the end of the frame.
     */
    private static RenderType type(Style s, int kind, int step) {
        RenderType[] steps = s.types[kind];
        if (steps == null) steps = s.types[kind] = new RenderType[STEPS + 1];
        RenderType t = steps[step];
        if (t != null) return t;
        float scale = SCALES[kind], strength = (float) step / STEPS;
        CompositeState.CompositeStateBuilder b = CompositeState.builder()
                .setShaderState(switch (kind) {
                    //? if <1.21 {
                    case ARMOR -> RENDERTYPE_ARMOR_GLINT_SHADER;
                    case ITEM_DIRECT -> RENDERTYPE_GLINT_DIRECT_SHADER;
                    //?}
                    case ARMOR_ENTITY -> RENDERTYPE_ARMOR_ENTITY_GLINT_SHADER;
                    case TRANSLUCENT -> RENDERTYPE_GLINT_TRANSLUCENT_SHADER;
                    case ITEM -> RENDERTYPE_GLINT_SHADER;
                    case ENTITY -> RENDERTYPE_ENTITY_GLINT_SHADER;
                    default -> RENDERTYPE_ENTITY_GLINT_DIRECT_SHADER;
                })
                .setTextureState(new TextureStateShard(s.texture, s.blur, false))
                .setWriteMaskState(COLOR_WRITE)
                .setCullState(NO_CULL)
                .setDepthTestState(EQUAL_DEPTH_TEST)
                .setTransparencyState(s.blend)
                .setTexturingState(new TexturingStateShard("freshcit_glint_texturing", () -> setupTexturing(s, scale, strength), () -> {
                    RenderSystem.resetTextureMatrix();
                    RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                }));
        if (kind == ARMOR || kind == ARMOR_ENTITY) b.setLayeringState(VIEW_OFFSET_Z_LAYERING);
        if (kind == TRANSLUCENT || kind == ENTITY) b.setOutputState(ITEM_ENTITY_TARGET);
        t = create("freshcit_glint_" + TYPES.size(), DefaultVertexFormat.POSITION_TEX, VertexFormat.Mode.QUADS, 256,
                false, false, b.createCompositeState(false));
        // Multiple glint layers are written at the same time, which only works with a dedicated (fixed) buffer per type.
        Mc.addFixedBuffer(Minecraft.getInstance().renderBuffers().bufferSource(), t);
        TYPES.add(t);
        steps[step] = t;
        return t;
    }

    /**
     * Draws the custom glints of the world's items and entities, right after vanilla draws its own. Left to the final
     * endBatch they would come after water, ice and stained glass, whose depth hides everything drawn behind them.
     */
    public static void flushWorld(MultiBufferSource.BufferSource src) {
        for (int i = 0, n = TYPES.size(); i < n; i++) src.endBatch(TYPES.get(i));
    }

    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f(); // render thread only; RenderSystem copies it

    private static void setupTexturing(Style s, float scale, float strength) {
        // speed=1 matches CIT Resewn; the vanilla glint speed accessibility option still scales it (0.5 is its default).
        double speed = s.speed * Minecraft.getInstance().options.glintSpeed().get() * 2.0;
        long t = (long) (Util.getMillis() * speed);
        float x = (t % 110000L) / 110000f, y = (t % 30000L) / 30000f;
        RenderSystem.setTextureMatrix(TEXTURE_MATRIX.translation(-x, y, 0f).rotateZ(s.rotation).scale(scale));
        RenderSystem.setShaderColor(s.r, s.g, s.b, s.a * strength);
    }

    // ---- per-render context: which glints apply to the stack being drawn right now (render thread only) ----

    // Nesting of the item, armor and elytra render hooks (items can render inside items). Bit f of "pushed" is set when the
    // stack of level f can get a custom glint; only then are the arrays filled for that level.
    private static final int MAX_DEPTH = 16;
    private static final Cit[][] CITS = new Cit[MAX_DEPTH][];
    private static final int[][] STRENGTH = new int[MAX_DEPTH][8]; // step per matched CIT
    private static final boolean[] DEFAULT_GLINT = new boolean[MAX_DEPTH];
    private static int frames, pushed;
    private static boolean resetLogged;

    // Who the last ItemRenderer.getModel call was for; render() itself does not get the holder. Cleared every tick.
    private static ItemStack heldStack;
    private static Level heldLevel;
    private static LivingEntity heldEntity;

    public static void noteHolder(ItemStack stack, Level level, LivingEntity entity) {
        if (!RenderSystem.isOnRenderThread()) return;
        heldStack = stack;
        heldLevel = level;
        heldEntity = entity;
    }

    static void forgetHolder() {
        heldStack = null;
        heldLevel = null;
        heldEntity = null;
    }

    // Set on the render thread when a CIT set becomes active (see CitManager.apply); read by the per-item fast check.
    private static boolean active, needEnchant = true, useGlint = true;

    static void configure(CitManager.State s) {
        useGlint = s.useGlint;
        needEnchant = s.glintsNeedEnchant;
        active = s.glintLayers.length > 0 || !s.useGlint;
    }

    /** Cheap per-item check: can this stack get a custom glint, or lose the default one? Only then is a context pushed. */
    public static boolean wants(ItemStack s) {
        return active && (s.isEnchanted() || !needEnchant || s.is(Items.ENCHANTED_BOOK) || !useGlint && s.hasFoil());
    }

    /** HEAD of ItemRenderer.render, with the holder from the matching getModel call. Pair with {@link #renderEnd()}. */
    public static void renderStart(ItemStack stack) {
        int f = frames++;
        if (f < MAX_DEPTH && wants(stack)) {
            if (stack == heldStack) push(f, stack, heldLevel, heldEntity);
            else push(f, stack, null, null);
        }
    }

    /**
     * Start of drawing an armor piece or elytra; pair with {@link #renderEnd()}. These run for every item drawn and are
     * kept tiny on purpose: benchmarks showed extra work here slows vanilla's own item rendering. Only stacks that can
     * get a custom glint pay for the bookkeeping (push checks the thread). A count left wrong by an off-thread render or
     * an exception is reset every frame.
     */
    public static void renderStart(ItemStack stack, Level level, LivingEntity entity) {
        int f = frames++;
        if (f < MAX_DEPTH && wants(stack)) push(f, stack, level, entity);
    }

    public static void renderEnd() {
        if (frames == 0) return;
        int f = --frames;
        if (f < MAX_DEPTH && (pushed & 1 << f) != 0) pop(f);
    }

    /**
     * Start of every frame. Nothing is open between frames, unless a render threw and a mod caught the exception
     * (JEI and EMI do for broken items) so the RETURN hooks never ran; then the leftover state is dropped here instead of
     * giving later items the wrong glint.
     */
    public static void resetFrame() {
        if (frames == 0 && pushed == 0) return;
        if (!resetLogged) {
            resetLogged = true;
            FreshCIT.LOG.debug("Glint render state left open by an interrupted item render; cleared");
        }
        frames = 0;
        pushed = 0;
        java.util.Arrays.fill(CITS, null);
    }

    private static void push(int f, ItemStack stack, Level level, LivingEntity entity) {
        if (!RenderSystem.isOnRenderThread()) return;
        Cit[] cits = CitManager.glints(stack, level, entity);
        pushed |= 1 << f;
        CITS[f] = cits;
        boolean dg = false;
        if (cits != null) {
            for (Cit c : cits) dg |= c.glint.useGlint;
            if (STRENGTH[f].length < cits.length) STRENGTH[f] = new int[cits.length];
            merge(cits, STRENGTH[f], stack, level, entity);
        }
        DEFAULT_GLINT[f] = dg;
    }

    private static void pop(int f) {
        if (!RenderSystem.isOnRenderThread()) return;
        pushed &= ~(1 << f);
        CITS[f] = null;
    }

    /**
     * Level of the stack being drawn, or -1 when it gets no custom glint. Only the innermost stack counts: a plain item
     * drawn inside an enchanted one (backpacks, bundles, racks) must not take over the outer item's glint.
     */
    private static int current() {
        if (pushed == 0 || !RenderSystem.isOnRenderThread()) return -1;
        int f = frames - 1;
        return f >= 0 && f < MAX_DEPTH && (pushed & 1 << f) != 0 ? f : -1;
    }

    /** Replacement for a vanilla foil buffer, or null to keep it. {@code pose} is set for compass-style decal glints. */
    public static VertexConsumer foilBuffer(MultiBufferSource src, RenderType base, int kind, VertexConsumer vanilla, PoseStack.Pose pose) {
        int f = current();
        if (f < 0) return null;
        Cit[] cits = CITS[f];
        // No glint CIT matched; cit.properties useGlint=false then drops the vanilla glint.
        if (cits == null) return useGlint ? null : src.getBuffer(base);
        int n = cits.length;
        VertexConsumer[] layers = n <= LAYER_SCRATCH.length ? LAYER_SCRATCH : new VertexConsumer[n];
        for (int i = 0; i < n; i++) {
            int step = STRENGTH[f][i];
            if (step == 0) {
                layers[i] = null;
                continue;
            }
            VertexConsumer vc = src.getBuffer(type(cits[i].glint, kind, step));
            layers[i] = pose == null ? vc : Mc.decal(vc, pose);
        }
        // Our buffers are fixed ones; requesting them ended a non-fixed base batch, so restart it before writing to it.
        VertexConsumer baseBuffer = src.getBuffer(base);
        VertexConsumer out = DEFAULT_GLINT[f] ? vanilla : baseBuffer;
        // Chained two-way consumers, the same type vanilla's glint uses. A VertexMultiConsumer.Multiple would be a third
        // VertexConsumer type at vanilla's vertex call sites, which stops the JIT inlining them for every item drawn after.
        for (int i = n - 1; i >= 0; i--) {
            if (layers[i] == null) continue;
            out = VertexMultiConsumer.create(layers[i], out);
            layers[i] = null;
        }
        return out;
    }

    private static final VertexConsumer[] LAYER_SCRATCH = new VertexConsumer[8]; // render thread only

    /** Worn armor glint. Returns true when the vanilla glint must not be drawn. */
    public static boolean armorGlint(PoseStack pose, MultiBufferSource src, int light, Model model) {
        int f = current();
        if (f < 0) return false;
        Cit[] cits = CITS[f];
        if (cits == null) return !useGlint;
        for (int i = 0; i < cits.length; i++) {
            int step = STRENGTH[f][i];
            if (step > 0)
                Mc.draw(model, pose, src.getBuffer(type(cits[i].glint, ARMOR_ENTITY, step)), light);
        }
        return !DEFAULT_GLINT[f];
    }

    // ---- cit.properties "method": how strongly each of several matched glints shows ----

    private static int step(float strength) {
        return Math.max(0, Math.min(STEPS, Math.round(strength * STEPS)));
    }

    private static void merge(Cit[] cits, int[] out, ItemStack stack, Level level, LivingEntity entity) {
        CitManager.State s = CitManager.state();
        int method = s.method;
        if (method == MERGE_CYCLE) {
            cycle(cits, out, s.fade, CitManager.ticks);
            return;
        }
        Ctx c = CitManager.ctx(stack, level, entity);
        try {
            int sum = 0, max = 0;
            if (method != MERGE_NONE)
                for (int i = 0, n = c.enchCount(); i < n; i++) {
                    sum += c.enchLevel(i);
                    max = Math.max(max, c.enchLevel(i));
                }
            for (int i = 0; i < cits.length; i++) {
                Style st = cits[i].glint;
                if (method == MERGE_NONE || st.enchantments == null) {
                    out[i] = STEPS;
                    continue;
                }
                int level0 = -1;
                for (String e : st.enchantments) {
                    level0 = c.levelOf(e);
                    if (level0 >= 0) break;
                }
                int div = method == MERGE_AVERAGE ? sum : max;
                out[i] = level0 < 0 || div <= 0 ? 0 : step((float) level0 / div);
            }
        } finally {
            CitManager.release(c);
        }
    }

    /** Fades between the matched glints in order, each shown for its duration (seconds) with fade seconds between. */
    private static void cycle(Cit[] cits, int[] out, float fade, int ticks) {
        if (cits.length == 1) {
            out[0] = STEPS;
            return;
        }
        float total = 0f;
        for (int i = 0; i < cits.length; i++) {
            out[i] = 0;
            total += cits[i].glint.duration + fade;
        }
        if (total <= 0f) return;
        float t = (ticks % (20f * total)) / 20f;
        for (int i = 0; i < cits.length; i++) {
            float duration = cits[i].glint.duration;
            if (t < duration) {
                out[i] = STEPS;
                return;
            }
            t -= duration;
            if (t < fade) {
                float f = t / fade;
                out[i] = step(1f - f);
                out[(i + 1) % cits.length] = step(f);
                return;
            }
            t -= fade;
        }
    }
}
