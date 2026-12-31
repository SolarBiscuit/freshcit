package com.solarbiscuit.freshcit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Either;
import com.solarbiscuit.freshcit.compat.ItemData;
import com.solarbiscuit.freshcit.compat.Mc;
import com.solarbiscuit.freshcit.mixin.BlockModelAccessor;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverride;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads every CIT from the resource packs. Runs once per resource reload on a worker thread, in parallel with vanilla
 * model and atlas loading; everything it produces is handed over in a {@link Result}.
 */
final class CitLoader {
    /** CIT roots in increasing priority, as in MCPatcher, OptiFine and CIT Resewn. */
    static final String[] ROOTS = {"mcpatcher", "optifine", "citresewn"};
    static final String MARKER_NS = "freshcit";

    /** What one reload produced. Item CITs get their baked models later, when the vanilla model bake is done. */
    static final class Result {
        final ResourceManager rm;
        final List<Cit> cits;
        final Map<ResourceLocation, BlockModel> models; // marker id -> prepared unbaked model
        final Set<ResourceLocation> roots; // marker ids of item CIT root models
        final Map<ResourceLocation, Resource> sprites; // block atlas sprite id -> png
        final boolean useGlint;
        final int cap, method;
        final float fade;
        int skipped; // properties files with a mistake that kept them from loading
        int modelReads, modelReadsMax; // model files opened, and the most often one file was

        Result(ResourceManager rm, List<Cit> cits, Map<ResourceLocation, BlockModel> models, Set<ResourceLocation> roots,
               Map<ResourceLocation, Resource> sprites, Map<String, String> global) {
            this.rm = rm;
            this.cits = cits;
            this.models = models;
            this.roots = roots;
            this.sprites = sprites;
            this.useGlint = !"false".equalsIgnoreCase(global.getOrDefault("useglint", "true").trim());
            this.cap = parseInt(global.get("cap"), Integer.MAX_VALUE);
            this.method = switch (global.getOrDefault("method", "average").trim().toLowerCase(Locale.ROOT)) {
                case "none" -> Glint.MERGE_NONE;
                case "layered" -> Glint.MERGE_LAYERED;
                case "cycle" -> Glint.MERGE_CYCLE;
                default -> Glint.MERGE_AVERAGE;
            };
            float fade = 0.5f;
            try {
                if (global.containsKey("fade")) fade = Float.parseFloat(global.get("fade").trim());
            } catch (NumberFormatException ignored) {
            }
            this.fade = fade;
        }

        static Result empty(ResourceManager rm) {
            return new Result(rm, List.of(), Map.of(), Set.of(), Map.of(), Map.of());
        }
    }

    private static final ResourceLocation NONE = Mc.id(MARKER_NS, "none");

    private final ResourceManager rm;
    private final Map<ResourceLocation, ResourceLocation> found = new HashMap<>(); // requested file -> file present, or NONE
    private final Map<ResourceLocation, Resource> resources = new HashMap<>(); // file present -> its resource
    private final Map<ResourceLocation, BlockModel> models = new HashMap<>();
    private final Map<ResourceLocation, ResourceLocation> sharedModels = new HashMap<>();
    private final Map<ResourceLocation, Resource> sprites = new LinkedHashMap<>();
    // Unknown ids per pack (item or enchantment id -> the files naming it), logged once per pack at the end.
    private final Map<String, Map<String, List<ResourceLocation>>> unknownItems = new LinkedHashMap<>(), unknownEnchantments = new LinkedHashMap<>();
    private String currentPack; // pack of the CIT being parsed: the only place capitalised paths are looked up
    private Map<String, PackResources> packsById;
    private final Map<ResourceLocation, Map<String, Either<Material, String>>> chainCache = new HashMap<>();
    private final Set<ResourceLocation> loading = new HashSet<>();
    private final Set<ResourceLocation> roots = new LinkedHashSet<>();
    private int markers;
    private final boolean[] typeOn; // indexed by Cit type
    private final TextReader reader = new TextReader();
    private final Set<String> warned = new HashSet<>(); // see warnOnce

    private CitLoader(ResourceManager rm, boolean[] switches) {
        this.rm = rm;
        this.typeOn = new boolean[]{switches[Config.ITEMS], switches[Config.ARMOR], switches[Config.ELYTRA], switches[Config.ENCHANTMENTS]};
    }

    static Result load(ResourceManager rm) {
        boolean[] switches = FreshCIT.switches();
        if (!switches[Config.ENABLED]) return Result.empty(rm);
        long start = System.nanoTime();
        try {
            return new CitLoader(rm, switches).run(start);
        } catch (RuntimeException e) {
            FreshCIT.LOG.error("Failed to load CITs", e);
            return Result.empty(rm);
        }
    }

    private Result run(long start) {
        Map<String, String> global = loadGlobal();
        List<Cit> cits = new ArrayList<>();
        Set<String> packs = new HashSet<>();
        int failed = 0;
        int[] files = new int[4]; // per type, for the log
        for (String root : ROOTS) {
            for (Map.Entry<ResourceLocation, Resource> e : rm.listResources(root + "/cit", id -> id.getPath().endsWith(".properties")).entrySet()) {
                ResourceLocation id = e.getKey();
                // Some packs put the global cit.properties inside the cit folder; it targets no item.
                if (id.getPath().equals(root + "/cit/cit.properties")) continue;
                String pack = e.getValue().sourcePackId();
                currentPack = pack;
                try (InputStream in = e.getValue().open()) {
                    List<Cit> parsed = parseCit(Props.read(id, pack, reader.read(in)));
                    if (!parsed.isEmpty()) {
                        cits.addAll(parsed);
                        packs.add(pack);
                        files[parsed.get(0).type]++;
                    }
                } catch (IOException | RuntimeException ex) {
                    failed++;
                    FreshCIT.warn("Skipped CIT {} from {}: {}", id, pack, ex.getMessage() == null ? ex.toString() : ex.getMessage());
                }
            }
        }
        currentPack = null;
        logUnknown(unknownItems, "items");
        logUnknown(unknownEnchantments, "enchantments");
        applyFallbacks(cits, "true".equalsIgnoreCase(global.getOrDefault("rootfallback", "false").trim()));
        cits.sort(Comparator.comparingInt((Cit c) -> -c.weight).thenComparing(c -> c.id.toString() + c.pack));
        FreshCIT.LOG.info("Loaded {} item, {} armor, {} elytra and {} enchantment CITs from {} pack(s) in {} ms{}",
                files[0], files[1], files[2], files[3], packs.size(), (System.nanoTime() - start) / 1_000_000,
                failed > 0 ? " (" + failed + " skipped, see warnings)" : "");
        Result result = new Result(rm, cits, models, roots, sprites, global);
        result.skipped = failed;
        for (int n : modelReads.values()) {
            result.modelReads += n;
            result.modelReadsMax = Math.max(result.modelReadsMax, n);
        }
        return result;
    }

    /** Reads whole files as UTF-8 text through one buffer, so the many small files of a pack don't each allocate their own. */
    static final class TextReader {
        private byte[] buffer = new byte[1 << 14];

        String read(InputStream in) throws IOException {
            int n = 0;
            while ((n += in.readNBytes(buffer, n, buffer.length - n)) == buffer.length) buffer = Arrays.copyOf(buffer, n * 2);
            return new String(buffer, 0, n, StandardCharsets.UTF_8);
        }
    }

    /** For mistakes in a model file, which every CIT using that model would report again. */
    private void warnOnce(String msg, Object... args) {
        if (warned.add(msg + Arrays.toString(args))) FreshCIT.warn(msg, args);
    }

    // ------------------------------------------------------------------------------------------------ properties

    /** A parsed .properties file. Keys are normalised (lower case, no '_' and no "citresewn:" prefix). */
    static final class Props {
        final ResourceLocation id;
        final String pack;
        final Map<String, List<String[]>> map = new LinkedHashMap<>(); // key -> {metadata or null, value}

        Props(ResourceLocation id, String pack) {
            this.id = id;
            this.pack = pack;
        }

        static Props read(ResourceLocation id, String pack, String text) {
            Props p = new Props(id, pack);
            if (text.startsWith("\uFEFF")) text = text.substring(1); // byte order mark, from Windows editors
            Iterator<String> lines = text.lines().iterator();
            while (lines.hasNext()) {
                String line = lines.next().stripLeading();
                if (line.isEmpty() || line.charAt(0) == '#' || line.charAt(0) == '!') continue;
                while (endsWithContinuation(line)) {
                    line = line.substring(0, line.length() - 1) + (lines.hasNext() ? lines.next().stripLeading() : "");
                }
                p.parseLine(line.strip());
            }
            return p;
        }

        private static boolean endsWithContinuation(String s) {
            int n = 0;
            for (int i = s.length() - 1; i >= 0 && s.charAt(i) == '\\'; i--) n++;
            return (n & 1) == 1;
        }

        private void parseLine(String line) {
            boolean colon = line.indexOf('=') < 0;
            StringBuilder b = new StringBuilder();
            String key = null;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '\\' && i + 1 < line.length()) {
                    c = line.charAt(++i);
                    switch (c) {
                        case 'n' -> c = '\n';
                        case 't' -> c = '\t';
                        case 'r' -> c = '\r';
                        case 'f' -> c = '\f';
                        case 'u' -> {
                            if (i + 4 < line.length()) {
                                try {
                                    c = (char) Integer.parseInt(line.substring(i + 1, i + 5), 16);
                                    i += 4;
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                        default -> {
                        }
                    }
                    b.append(c);
                } else if (key == null && (c == '=' || colon && c == ':')) {
                    key = b.toString().strip();
                    b.setLength(0);
                    while (i + 1 < line.length() && Character.isWhitespace(line.charAt(i + 1))) i++;
                } else {
                    b.append(c);
                }
            }
            if (key == null || key.isEmpty()) throw new IllegalArgumentException("line without key=value: " + line);
            int ns = key.indexOf(':'), dot = key.indexOf('.');
            if (ns >= 0 && (dot < 0 || ns < dot)) {
                key = key.substring(ns + 1);
                dot = key.indexOf('.');
            }
            String meta = null;
            if (dot >= 0) {
                meta = key.substring(dot + 1);
                key = key.substring(0, dot);
            }
            map.computeIfAbsent(norm(key), k -> new ArrayList<>()).add(new String[]{meta, b.toString().strip()});
        }

        static String norm(String key) {
            return key.toLowerCase(Locale.ROOT).replace("_", "");
        }

        /** Last value without metadata among the given keys. */
        String last(String... keys) {
            String v = null;
            for (String k : keys) {
                List<String[]> l = map.get(k);
                if (l != null)
                    for (String[] e : l)
                        if (e[0] == null) v = e[1];
            }
            return v;
        }

        List<String[]> all(String... keys) {
            List<String[]> out = new ArrayList<>();
            for (String k : keys) {
                List<String[]> l = map.get(k);
                if (l != null) out.addAll(l);
            }
            return out;
        }

        String fileName() {
            String p = id.getPath();
            return p.substring(p.lastIndexOf('/') + 1, p.length() - ".properties".length());
        }
    }

    private Map<String, String> loadGlobal() {
        Map<String, String> out = new HashMap<>();
        // Most often there is none. Packs are not asked for their namespaces: zips go through all their entries for that.
        List<ResourceLocation> ids = new ArrayList<>();
        for (String ns : rm.getNamespaces()) {
            for (String root : ROOTS) {
                ResourceLocation id = ResourceLocation.tryBuild(ns, root + "/cit.properties");
                if (id != null && rm.getResource(id).isPresent()) ids.add(id);
            }
        }
        if (ids.isEmpty()) return out;
        // Every pack's file counts; for a key in several, the highest pack wins.
        for (PackResources pack : rm.listPacks().toList()) {
            for (ResourceLocation id : ids) {
                IoSupplier<InputStream> sup = pack.getResource(PackType.CLIENT_RESOURCES, id);
                if (sup == null) continue;
                try (InputStream in = sup.get()) {
                    Props p = Props.read(id, pack.packId(), reader.read(in));
                    for (Map.Entry<String, List<String[]>> e : p.map.entrySet())
                        for (String[] v : e.getValue())
                            if (v[0] == null) out.put(e.getKey(), v[1]);
                } catch (IOException | RuntimeException ex) {
                    FreshCIT.warn("Skipped {} from {}: {}", id, pack.packId(), ex.getMessage());
                }
            }
        }
        return out;
    }

    /** cit_fallback / root_fallback (CIT Resewn): a CIT can remove another one from the same pack. */
    private static void applyFallbacks(List<Cit> cits, boolean rootFallback) {
        Map<String, Set<ResourceLocation>> remove = new HashMap<>();
        for (Cit c : cits) {
            if (c.fallback != null) remove.computeIfAbsent(c.pack, k -> new HashSet<>()).add(c.fallback);
            else if (rootFallback && c.id.getPath().startsWith("citresewn/")) {
                String sub = c.id.getPath().substring("citresewn/".length());
                Set<ResourceLocation> s = remove.computeIfAbsent(c.pack, k -> new HashSet<>());
                s.add(Mc.id(c.id.getNamespace(), "optifine/" + sub));
                s.add(Mc.id(c.id.getNamespace(), "mcpatcher/" + sub));
            }
        }
        if (!remove.isEmpty()) cits.removeIf(c -> remove.getOrDefault(c.pack, Set.of()).contains(c.id));
    }

    // ------------------------------------------------------------------------------------------------ CITs

    private static final Set<String> TYPE_KEYS = Set.of("type", "items", "matchitems", "texture", "tile", "model", "weight", "citweight",
            "citfallback", "damagemask", "layer", "speed", "rotation", "duration", "r", "g", "b", "a", "useglint", "blur", "blend");

    /** The file's CIT; several with the same conditions when its items need different models; none when its type is switched off. */
    private List<Cit> parseCit(Props p) {
        String typeName = p.last("type");
        int type = typeName == null ? Cit.ITEM : switch (strip(typeName)) {
            case "item" -> Cit.ITEM;
            case "armor" -> Cit.ARMOR;
            case "elytra" -> Cit.ELYTRA;
            case "enchantment" -> Cit.ENCHANTMENT;
            default -> throw new IllegalArgumentException("unknown type " + typeName);
        };
        if (!typeOn[type]) return List.of();

        Item[] items = parseItems(p, type);
        String weight = p.last("weight", "citweight");
        String fallback = p.last("citfallback");

        // Conditions: every value of every key is its own condition; all must match.
        List<Cond> conds = new ArrayList<>();
        String[] enchIds = null;
        for (String[] e : p.all("enchantments", "enchantmentids")) {
            List<String> ids = new ArrayList<>();
            for (String s : Cond.split(e[1])) {
                String id = Cond.enchantmentId(s);
                if (!Mc.knownEnchantment(id)) unknown(unknownEnchantments, p, id);
                ids.add(id);
            }
            String[] arr = ids.toArray(String[]::new);
            conds.add(Cond.enchantments(arr));
            enchIds = enchIds == null ? arr : concat(enchIds, arr);
        }
        int mask = 0;
        String maskValue = p.last("damagemask");
        if (maskValue != null) mask = Integer.parseInt(maskValue.trim());
        boolean needsEnchant = enchIds != null;
        // A file can have both kinds of item data rules, for old and new Minecraft versions; only one kind counts.
        boolean components = p.map.containsKey("components"), skipNbt = components && ItemData.COMPONENTS && p.map.containsKey("nbt");
        if (skipNbt) FreshCIT.warn("{} from {}: has components. and nbt. rules, only the components. ones are used", p.id, p.pack);
        for (Map.Entry<String, List<String[]>> entry : p.map.entrySet()) {
            String key = entry.getKey();
            if (TYPE_KEYS.contains(key) || key.equals("enchantments") || key.equals("enchantmentids")) continue;
            for (String[] e : entry.getValue()) {
                switch (key) {
                    case "damage" -> conds.add(Cond.damage(e[1], mask));
                    case "stacksize", "amount" -> conds.add(Cond.stackSize(e[1]));
                    case "enchantmentlevels" -> {
                        conds.add(Cond.enchantmentLevels(e[1], enchIds));
                        needsEnchant = true;
                    }
                    case "hand" -> conds.add(Cond.hand(e[1]));
                    case "nbt" -> {
                        if (!skipNbt) conds.add(Cond.nbt(e[0], e[1]));
                    }
                    case "components" -> {
                        if (ItemData.COMPONENTS) conds.add(Cond.component(e[0], e[1]));
                        else if (!p.map.containsKey("nbt")) {
                            FreshCIT.warn("{} from {}: components. rules need Minecraft 1.20.5 or newer, this CIT will never apply", p.id, p.pack);
                            conds.add(Cond.FALSE);
                        }
                    }
                    default -> {
                        // Like CIT Resewn: a condition we cannot evaluate must never match, rather than match everything.
                        FreshCIT.warn("{} from {}: unknown key {}, this CIT will never apply", p.id, p.pack, key);
                        conds.add(Cond.FALSE);
                    }
                }
            }
        }

        Cit cit = new Cit(type, p.id, p.pack, weight == null ? 0 : Integer.parseInt(weight.trim()), items, conds.toArray(Cond[]::new));
        cit.fallback = fallback == null ? null : ResourceLocation.tryParse(fallback.trim());
        cit.needsEnchant = needsEnchant;
        cit.contextual = p.map.containsKey("hand");
        switch (type) {
            case Cit.ITEM -> {
                List<Cit> out = new ArrayList<>();
                buildItemModels(p, items).forEach((marker, group) -> {
                    Cit c = cit.withItems(group.toArray(Item[]::new));
                    c.modelId = marker;
                    roots.add(marker);
                    out.add(c);
                });
                return out;
            }
            case Cit.ARMOR -> {
                Map<String, ResourceLocation> tex = new HashMap<>();
                for (String[] e : p.all("texture", "tile")) tex.put(e[0], require(p, e[1], "textures", ".png", e[0] == null));
                if (tex.isEmpty()) tex.put(null, require(p, null, "textures", ".png", false));
                cit.textures = tex;
            }
            case Cit.ELYTRA -> {
                Map<String, ResourceLocation> tex = new HashMap<>();
                tex.put(null, require(p, p.last("texture", "tile"), "textures", ".png", true));
                cit.textures = tex;
            }
            default -> {
                ResourceLocation texture = require(p, p.last("texture", "tile"), "textures", ".png", true);
                cit.glint = Glint.style(texture,
                        !"false".equalsIgnoreCase(str(p, "blur", "true")),
                        "true".equalsIgnoreCase(str(p, "useglint", "false")),
                        str(p, "blend", "add"),
                        flt(p, "speed", 1f), flt(p, "rotation", 10f),
                        Math.max(0f, flt(p, "r", 1f)), Math.max(0f, flt(p, "g", 1f)), Math.max(0f, flt(p, "b", 1f)), Math.max(0f, flt(p, "a", 1f)),
                        Math.max(0f, flt(p, "duration", 0f)),
                        Integer.parseInt(str(p, "layer", "0")),
                        enchIds);
            }
        }
        return List.of(cit);
    }

    private static String strip(String s) {
        s = s.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("citresewn:") ? s.substring("citresewn:".length()) : s;
    }

    private static String str(Props p, String key, String def) {
        String v = p.last(key);
        return v == null ? def : v.trim();
    }

    private static float flt(Props p, String key, float def) {
        String v = p.last(key);
        return v == null ? def : Float.parseFloat(v.trim());
    }

    private static int parseInt(String v, int def) {
        try {
            return v == null ? def : Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static String[] concat(String[] a, String[] b) {
        String[] out = new String[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    /** Packs often list items from other Minecraft versions; these are collected and logged once per pack. */
    private static void unknown(Map<String, Map<String, List<ResourceLocation>>> into, Props p, String id) {
        into.computeIfAbsent(p.pack, k -> new LinkedHashMap<>()).computeIfAbsent(id, k -> new ArrayList<>()).add(p.id);
    }

    private static void logUnknown(Map<String, Map<String, List<ResourceLocation>>> byPack, String kind) {
        byPack.forEach((pack, ids) -> {
            FreshCIT.LOG.debug("{}: unknown {} and the files naming them: {}", pack, kind, ids);
            int total = ids.values().stream().mapToInt(List::size).sum();
            StringBuilder list = new StringBuilder();
            ids.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue().size())).limit(8)
                    .forEach(e -> list.append(list.length() == 0 ? "" : ", ").append(e.getKey()).append(" x").append(e.getValue().size()));
            if (ids.size() > 8) list.append(", ...");
            FreshCIT.warn("{}: ignored {} references to {} {} this game doesn't have ({}), probably made for another Minecraft version. "
                    + "Those CITs still apply to the other {} they list.", pack, total, ids.size(), kind, list, kind);
        });
    }

    private Item[] parseItems(Props p, int type) {
        Set<Item> items = new LinkedHashSet<>();
        boolean given = false;
        for (String[] e : p.all("items", "matchitems")) {
            for (String s : Cond.split(e[1])) {
                given = true;
                ResourceLocation id = Mc.packId(s);
                if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                    unknown(unknownItems, p, s);
                    continue;
                }
                items.add(BuiltInRegistries.ITEM.get(id));
            }
        }
        if (!given) {
            if (type == Cit.ELYTRA || type == Cit.ENCHANTMENT) return null;
            // No items key: the file name names the item (diamond_sword.properties).
            ResourceLocation id = Mc.packId(p.fileName());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) items.add(BuiltInRegistries.ITEM.get(id));
        }
        if (type == Cit.ARMOR) items.removeIf(i -> !(i instanceof ArmorItem));
        items.remove(Items.AIR);
        if (items.isEmpty()) throw new IllegalArgumentException("not targeting any (valid) item");
        return items.toArray(Item[]::new);
    }

    // ------------------------------------------------------------------------------------------------ paths

    private boolean exists(ResourceLocation id) {
        return find(id) != null;
    }

    /**
     * The file actually present for {@code id}: itself, or its lowercase form. Resource paths must be lowercase,
     * but some packs reference {@code item/Aress} for {@code aress.png}, or keep CITs in folders like {@code cit/Aress/}.
     * A capitalised path is never handed to the resource manager, because folder and vanilla packs log an ERROR for each
     * such lookup; it is only looked up in the zip of the CIT being loaded, where the file must then be.
     */
    private ResourceLocation find(ResourceLocation id) {
        if (id == null) return null;
        ResourceLocation r = found.get(id);
        if (r == null) {
            r = lookup(id);
            found.put(id, r == null ? NONE : r);
        }
        return r == NONE ? null : r;
    }

    private ResourceLocation lookup(ResourceLocation id) {
        String path = id.getPath(), lower = path.toLowerCase(Locale.ROOT);
        ResourceLocation candidate = lower.equals(path) ? id : ResourceLocation.tryBuild(id.getNamespace(), lower);
        if (candidate != null) {
            Resource res = rm.getResource(candidate).orElse(null);
            if (res != null) {
                resources.put(candidate, res);
                return candidate;
            }
        }
        if (candidate == id) return null;
        PackResources pack = ownPack();
        if (!(pack instanceof FilePackResources)) return null;
        IoSupplier<InputStream> stream = pack.getResource(PackType.CLIENT_RESOURCES, id);
        if (stream == null) return null;
        ResourceLocation meta = ResourceLocation.tryBuild(id.getNamespace(), path + ".mcmeta");
        IoSupplier<InputStream> metaStream = meta == null ? null : pack.getResource(PackType.CLIENT_RESOURCES, meta);
        resources.put(id, new Resource(pack, stream, metaStream == null ? ResourceMetadata.EMPTY_SUPPLIER : () -> {
            try (InputStream in = metaStream.get()) {
                return ResourceMetadata.fromJsonStream(in);
            }
        }));
        return id;
    }

    private PackResources ownPack() {
        if (currentPack == null) return null;
        if (packsById == null) {
            packsById = new HashMap<>();
            rm.listPacks().forEach(p -> packsById.putIfAbsent(p.packId(), p));
        }
        return packsById.get(currentPack);
    }

    /** Like resolveProp, but the CIT is skipped when nothing is found. A missing explicit file falls back to the one named like the properties file. */
    private ResourceLocation require(Props p, String value, String dir, String ext, boolean sameNameFallback) {
        ResourceLocation r = resolveProp(p.id, value, dir, ext);
        if (r == null && value != null && sameNameFallback) {
            r = resolveProp(p.id, null, dir, ext);
            if (r != null) FreshCIT.warn("{} from {}: {} not found, using {} (named like the properties file)", p.id, p.pack, value, r);
        }
        if (r == null) throw new IllegalArgumentException("cannot find " + (value == null ? "default " + dir.substring(0, dir.length() - 1) : value));
        return r;
    }

    /**
     * A file named by a properties value (CIT Resewn rules plus OptiFine's "~/"). {@code value == null} means the file with
     * the same name as the properties file.
     */
    ResourceLocation resolveProp(ResourceLocation propsId, String value, String dir, String ext) {
        String ns = propsId.getNamespace();
        if (value == null) {
            String path = propsId.getPath();
            path = path.substring(0, path.length() - ".properties".length()) + ext;
            return find(ResourceLocation.tryBuild(ns, path));
        }
        value = value.trim().replace('\\', '/');
        if (value.startsWith("~/")) value = "optifine/" + value.substring(2);
        ResourceLocation parsed = ResourceLocation.tryParse(value);
        if (parsed == null) parsed = ResourceLocation.tryParse(value.toLowerCase(Locale.ROOT));
        if (parsed == null) return null;
        String path = parsed.getPath();
        if (!path.endsWith(ext)) path += ext;
        if (path.startsWith("./")) {
            path = path.substring(2);
        } else if (!path.contains("..")) {
            // No namespace written: the properties file's own namespace first (as CIT Resewn), then minecraft.
            List<String> spaces = value.indexOf(':') >= 0 || ns.equals(parsed.getNamespace())
                    ? List.of(parsed.getNamespace()) : List.of(ns, parsed.getNamespace());
            for (String space : spaces) {
                ResourceLocation id = find(ResourceLocation.tryBuild(space, path));
                if (id != null) return id;
            }
            if (path.startsWith("assets/")) {
                String rest = path.substring(7);
                int sep = rest.indexOf('/');
                if (sep > 0) {
                    ResourceLocation id = find(ResourceLocation.tryBuild(rest.substring(0, sep), rest.substring(sep + 1)));
                    if (id != null) return id;
                }
            }
            for (String space : spaces) {
                ResourceLocation id = find(ResourceLocation.tryBuild(space, dir + "/" + path));
                if (id != null) return id;
            }
        }
        return find(relative(propsId, path));
    }

    /** {@code path} relative to the folder of {@code base} ("." and ".." allowed, "~/" is the optifine folder). */
    private static ResourceLocation relative(ResourceLocation base, String path) {
        Deque<String> parts = new ArrayDeque<>();
        if (path.startsWith("~/")) {
            parts.add("optifine");
            path = path.substring(2);
        } else {
            String bp = base.getPath();
            int slash = bp.lastIndexOf('/');
            if (slash > 0) for (String s : bp.substring(0, slash).split("/")) parts.addLast(s);
        }
        for (String s : path.split("/")) {
            if (s.isEmpty() || s.equals(".")) continue;
            if (s.equals("..")) {
                if (parts.isEmpty()) return null;
                parts.removeLast();
            } else parts.addLast(s);
        }
        return ResourceLocation.tryBuild(base.getNamespace(), String.join("/", parts));
    }

    /** A texture referenced from inside a CIT model json; returns the png file or null to leave the reference alone. */
    private ResourceLocation resolveTexture(ResourceLocation modelFile, ResourceLocation ref) {
        String p = ref.getPath();
        if (p.endsWith(".png")) p = p.substring(0, p.length() - 4);
        if (p.startsWith("./") || p.startsWith("../") || p.startsWith("~/")) return find(relative(modelFile, p + ".png"));
        ResourceLocation id = find(ResourceLocation.tryBuild(ref.getNamespace(), "textures/" + p + ".png"));
        if (id != null) return id;
        id = find(ResourceLocation.tryBuild(ref.getNamespace(), p + ".png"));
        if (id != null) return id;
        return find(relative(modelFile, p + ".png"));
    }

    /** Registers a png (already found by {@link #find}) for the block atlas and returns the sprite id models must use for it. */
    private ResourceLocation sprite(ResourceLocation png) {
        String p = png.getPath();
        p = p.substring(p.startsWith("textures/") ? 9 : 0, p.length() - 4).toLowerCase(Locale.ROOT);
        ResourceLocation id = Mc.id(png.getNamespace(), p);
        Resource res = resources.get(png);
        if (res != null) sprites.putIfAbsent(id, res);
        return id;
    }

    private Either<Material, String> material(ResourceLocation png) {
        return Either.left(new Material(TextureAtlas.LOCATION_BLOCKS, sprite(png)));
    }

    // ------------------------------------------------------------------------------------------------ item models

    private static Map<String, Either<Material, String>> textures(BlockModel m) {
        return ((BlockModelAccessor) m).freshcit$textures();
    }

    private static ResourceLocation parent(BlockModel m) {
        return ((BlockModelAccessor) m).freshcit$parent();
    }

    private ResourceLocation newMarker(BlockModel m) {
        ResourceLocation id = Mc.id(MARKER_NS, "cit/" + (markers++));
        m.name = id.toString();
        models.put(id, m);
        return id;
    }

    /** Prepares the CIT's models: marker id -> the items it is for. Items whose own models only differ in replaced textures share one. */
    private Map<ResourceLocation, List<Item>> buildItemModels(Props p, Item[] items) {
        Map<String, ResourceLocation> named = new HashMap<>();
        boolean anyTexture = false;
        for (String[] e : p.all("texture", "tile")) {
            anyTexture = true;
            if (e[0] != null) named.put(e[0], require(p, e[1], "textures", ".png", false));
        }
        String defValue = p.last("texture", "tile");
        ResourceLocation defTex = defValue == null ? null : require(p, defValue, "textures", ".png", true);
        Map<String, ResourceLocation> subModels = new LinkedHashMap<>();
        for (String[] e : p.all("model"))
            if (e[0] != null) subModels.put(e[0], require(p, e[1], "models", ".json", false));

        String modelValue = p.last("model");
        ResourceLocation modelFile = null;
        if (modelValue != null) modelFile = require(p, modelValue, "models", ".json", true);
        else if (!anyTexture) {
            modelFile = resolveProp(p.id, null, "models", ".json");
            if (modelFile == null) defTex = resolveProp(p.id, null, "textures", ".png");
        }
        if (modelFile == null && defTex == null && named.isEmpty() && subModels.isEmpty())
            throw new IllegalArgumentException("no model or texture found");

        Map<Object, ResourceLocation> byShape = new HashMap<>();
        Map<ResourceLocation, List<Item>> out = new LinkedHashMap<>();
        RuntimeException failure = null;
        for (Item item : items) {
            Object shape = items.length == 1 ? null : shape(item, modelFile, defTex, named, subModels);
            ResourceLocation marker = byShape.get(shape);
            if (marker == null) {
                try {
                    marker = modelFile != null ? buildModelCit(modelFile, item, defTex, named, subModels) : buildTextureModel(item, defTex, named, subModels);
                } catch (IllegalArgumentException e) {
                    if (failure == null) failure = e;
                    continue;
                }
                byShape.put(shape, marker);
            }
            out.computeIfAbsent(marker, k -> new ArrayList<>()).add(item);
        }
        if (out.isEmpty()) throw failure;
        if (failure != null) FreshCIT.warn("{} from {}: skipped some of its items: {}", p.id, p.pack, failure.getMessage());
        return out;
    }

    /** Items with an equal shape get the same CIT model: only what the CIT keeps of the item's own model counts. */
    private Object shape(Item item, ResourceLocation modelFile, ResourceLocation defTex, Map<String, ResourceLocation> named, Map<String, ResourceLocation> subs) {
        ResourceLocation file = itemModelFile(item);
        boolean ownSubs = !subs.isEmpty() && !subModels(item, subs).isEmpty();
        if (ownSubs) return file;
        if (modelFile != null) return "model";
        JsonObject json = itemJson(file);
        if (json == null) return "no model";
        // Textures are compared as the CIT leaves them: iron_sword and gold_sword are alike once layer0 is replaced.
        JsonObject shape = new JsonObject();
        json.entrySet().forEach(e -> {
            if (!e.getKey().equals("textures")) shape.add(e.getKey(), e.getValue());
        });
        Map<String, String> textures = new HashMap<>();
        if (json.get("textures") instanceof JsonObject t) {
            for (Map.Entry<String, JsonElement> e : t.entrySet()) {
                String v = e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : "";
                ResourceLocation id = v.startsWith("#") ? null : ResourceLocation.tryParse(v);
                ResourceLocation rep = id == null ? null : pick(id, named, defTex);
                textures.put(e.getKey(), rep != null ? ">" + rep : v);
            }
        }
        return List.of(shape, textures);
    }

    private final Map<ResourceLocation, JsonObject> itemJson = new HashMap<>();
    private final Map<ResourceLocation, Integer> modelReads = new HashMap<>(); // file -> times opened, for the report

    private JsonObject itemJson(ResourceLocation file) {
        if (itemJson.containsKey(file)) return itemJson.get(file);
        JsonObject json = null;
        ResourceLocation at = find(file);
        if (at != null) {
            try {
                if (JsonParser.parseString(modelText(at, true)) instanceof JsonObject o) json = o;
            } catch (IOException | RuntimeException ignored) {
                // reported when the model itself is read
            }
        }
        itemJson.put(file, json);
        return json;
    }

    /** model= CIT, with its textures and sub-models replaced when the CIT also gives those. */
    private ResourceLocation buildModelCit(ResourceLocation modelFile, Item item, ResourceLocation defTex, Map<String, ResourceLocation> named, Map<String, ResourceLocation> subs) {
        boolean modify = defTex != null || !named.isEmpty() || !subs.isEmpty();
        ResourceLocation marker = loadCitModel(modelFile, !modify);
        if (marker == null) throw new IllegalArgumentException("cannot load model " + modelFile);
        if (modify) {
            BlockModel m = models.get(marker);
            if (defTex != null || !named.isEmpty()) {
                boolean changed = false;
                for (Map.Entry<String, Either<Material, String>> e : textures(m).entrySet()) {
                    if (e.getValue().left().isEmpty()) continue;
                    ResourceLocation rep = pick(e.getValue().left().get().texture(), named, defTex);
                    if (rep != null) {
                        e.setValue(material(rep));
                        changed = true;
                    }
                }
                if (!changed && textures(m).isEmpty() && defTex != null) textures(m).put("layer0", material(defTex));
            }
            addSubModels(m, item, subs);
        }
        return marker;
    }

    /** Texture names packs use besides the file's own, from OptiFine's documentation and older Minecraft versions. */
    private static final Map<String, List<String>> TEXTURE_NAMES = Map.of(
            "bow", List.of("bow_standby"),
            "crossbow_standby", List.of("crossbow"),
            "potion", List.of("potion_bottle_drinkable", "potion_bottle"),
            "splash_potion", List.of("potion_bottle_splash", "potion_bottle"),
            "lingering_potion", List.of("potion_bottle_lingering", "potion_bottle"));

    /** OptiFine texture rule: texture.<name> for a texture called name, else the plain texture=, else no change. */
    private static ResourceLocation pick(ResourceLocation texture, Map<String, ResourceLocation> named, ResourceLocation defTex) {
        String path = texture.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (name.endsWith(".png")) name = name.substring(0, name.length() - 4);
        ResourceLocation r = named.get(name);
        if (r == null && !named.isEmpty())
            for (String other : TEXTURE_NAMES.getOrDefault(name, List.of()))
                if ((r = named.get(other)) != null) break;
        return r != null ? r : defTex;
    }

    private static ResourceLocation itemModelFile(Item item) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        return Mc.id(id.getNamespace(), "models/item/" + id.getPath() + ".json");
    }

    private static ResourceLocation modelFile(ResourceLocation modelId) {
        return ResourceLocation.tryBuild(modelId.getNamespace(), "models/" + modelId.getPath() + ".json");
    }

    private static final int MAX_KEPT = 16_000_000; // characters; packs beyond it read some files again

    private final Map<ResourceLocation, String> modelTexts = new HashMap<>();
    private int kept; // characters in modelTexts

    /**
     * The text of a model file that {@link #find} found. {@code keep} it when other CITs may need it: they each parse their
     * own copy to change, and a pack can have hundreds of CITs for one item.
     */
    private String modelText(ResourceLocation at, boolean keep) throws IOException {
        String text = modelTexts.get(at);
        if (text != null) return text;
        modelReads.merge(at, 1, Integer::sum);
        try (InputStream in = resources.get(at).open()) {
            text = reader.read(in);
        }
        if (keep && text.length() <= MAX_KEPT - kept) {
            modelTexts.put(at, text);
            kept += text.length();
        }
        return text;
    }

    private BlockModel readModel(ResourceLocation file) {
        return readModel(file, false, true);
    }

    /**
     * Parses a model json. {@code lenient} (models in CIT folders): if vanilla's parser rejects a texture, parent or
     * override name, retry with it lowercased, or without it when it can never be valid (Blockbench exports sometimes
     * keep a path from the author's PC). Faces that used a dropped texture show the missing texture, as in any loader.
     */
    private BlockModel readModel(ResourceLocation file, boolean lenient, boolean keep) {
        ResourceLocation at = find(file);
        Resource res = at == null ? null : resources.get(at);
        if (res == null) return null;
        String text = null;
        try {
            text = modelText(at, keep);
            return BlockModel.fromStream(new StringReader(text));
        } catch (IOException | RuntimeException e) {
            if (lenient && text != null && e instanceof JsonParseException) {
                try {
                    JsonElement json = JsonParser.parseString(text);
                    if (json.isJsonObject() && cleanNames(json.getAsJsonObject(), file, res.sourcePackId()))
                        return BlockModel.fromString(json.toString());
                } catch (RuntimeException retry) {
                    // fall through to the warning below
                }
            }
            warnOnce("Bad model json {} in {}: {}", file, res.sourcePackId(), e.getMessage());
            return null;
        }
    }

    /** Fixes or removes invalid resource names in a model json; returns whether anything changed. */
    private boolean cleanNames(JsonObject json, ResourceLocation file, String pack) {
        boolean changed = false;
        if (json.get("textures") instanceof JsonObject textures) {
            for (String key : new ArrayList<>(textures.keySet())) {
                if (!(textures.get(key) instanceof JsonPrimitive v) || !v.isString() || v.getAsString().startsWith("#")) continue;
                String fixed = validName(v.getAsString());
                if (fixed == null) {
                    textures.remove(key);
                    warnOnce("{} in {}: dropped texture {}=\"{}\" (not a valid resource name); faces using it show the missing texture",
                            file, pack, key, v.getAsString());
                    changed = true;
                } else if (!fixed.equals(v.getAsString())) {
                    textures.addProperty(key, fixed);
                    changed = true;
                }
            }
        }
        if (json.get("parent") instanceof JsonPrimitive parent && parent.isString()) {
            String fixed = validName(parent.getAsString());
            if (fixed == null) json.remove("parent");
            else json.addProperty("parent", fixed);
            changed |= fixed == null || !fixed.equals(parent.getAsString());
        }
        if (json.get("overrides") instanceof JsonArray overrides) {
            for (int i = overrides.size() - 1; i >= 0; i--) {
                if (!(overrides.get(i) instanceof JsonObject o) || !(o.get("model") instanceof JsonPrimitive m) || !m.isString()) continue;
                String fixed = validName(m.getAsString());
                if (fixed == null) overrides.remove(i);
                else o.addProperty("model", fixed);
                changed |= fixed == null || !fixed.equals(m.getAsString());
            }
        }
        return changed;
    }

    /** The name itself if valid, else lowercased if that makes it valid, else null. */
    private static String validName(String name) {
        String n = name.replace('\\', '/');
        if (ResourceLocation.tryParse(n) != null) return n;
        n = n.toLowerCase(Locale.ROOT);
        return ResourceLocation.tryParse(n) != null ? n : null;
    }

    /** Texture CIT: the item's own model with its textures swapped, including the models its overrides point at (bow pulling etc.). */
    private ResourceLocation buildTextureModel(Item item, ResourceLocation defTex, Map<String, ResourceLocation> named, Map<String, ResourceLocation> subs) {
        BlockModel base = readModel(itemModelFile(item));
        if (base != null && Mc.id("item/template_spawn_egg").equals(parent(base))) {
            // Like CIT Resewn: a spawn egg texture CIT is one plain layer, without the egg overlay.
            Map<String, Either<Material, String>> tex = new HashMap<>();
            tex.put("layer0", Either.left(new Material(TextureAtlas.LOCATION_BLOCKS, Mc.id("item/spawn_egg"))));
            base = new BlockModel(Mc.id("item/generated"), new ArrayList<>(), tex, null, null, ItemTransforms.NO_TRANSFORMS, new ArrayList<>());
        }
        if (base == null) {
            if (defTex == null) throw new IllegalArgumentException("item has no model to apply texture." + named.keySet() + " to");
            Map<String, Either<Material, String>> tex = new HashMap<>();
            tex.put("layer0", material(defTex));
            base = new BlockModel(Mc.id("item/generated"), new ArrayList<>(), tex, null, null, ItemTransforms.NO_TRANSFORMS, new ArrayList<>());
        } else {
            if (!retexture(base, defTex, named) && defTex != null) textures(base).put("layer0", material(defTex));
            base.getOverrides().replaceAll(o -> {
                BlockModel om = readModel(modelFile(o.getModel()));
                if (om == null || !retexture(om, defTex, named)) return o;
                om.getOverrides().clear();
                return new ItemOverride(newMarker(om), o.getPredicates().toList());
            });
        }
        addSubModels(base, item, subs);
        return newMarker(base);
    }

    /** Applies {@link #pick} to every texture the model (or its parents) defines. Returns false when nothing changed. */
    private boolean retexture(BlockModel m, ResourceLocation defTex, Map<String, ResourceLocation> named) {
        Map<String, Either<Material, String>> all = new HashMap<>(textures(m));
        ResourceLocation parent = parent(m);
        if (parent != null) chainTextures(parent, 0).forEach(all::putIfAbsent);
        boolean changed = false;
        for (Map.Entry<String, Either<Material, String>> e : all.entrySet()) {
            if (e.getValue().left().isEmpty()) continue;
            ResourceLocation rep = pick(e.getValue().left().get().texture(), named, defTex);
            if (rep != null) {
                textures(m).put(e.getKey(), material(rep));
                changed = true;
            }
        }
        return changed;
    }

    private Map<String, Either<Material, String>> chainTextures(ResourceLocation modelId, int depth) {
        Map<String, Either<Material, String>> cached = chainCache.get(modelId);
        if (cached != null) return cached;
        Map<String, Either<Material, String>> out = new HashMap<>();
        if (depth < 32 && !modelId.getPath().startsWith("builtin/")) {
            BlockModel m = readModel(modelFile(modelId));
            if (m != null) {
                out.putAll(textures(m));
                if (parent(m) != null) chainTextures(parent(m), depth + 1).forEach(out::putIfAbsent);
            }
        }
        chainCache.put(modelId, out);
        return out;
    }

    /**
     * model.<name>=: replaces the override model of that name in the item's own model (model.bow_pulling_0 ...). They are
     * added in the item model's order, whatever order the file lists them in, because the last override that fits wins.
     */
    private void addSubModels(BlockModel m, Item item, Map<String, ResourceLocation> subs) {
        if (subs.isEmpty()) return;
        for (Map.Entry<ItemOverride, ResourceLocation> e : subModels(item, subs).entrySet()) {
            ResourceLocation marker = loadCitModel(e.getValue(), true);
            if (marker == null) continue;
            List<ItemOverride.Predicate> when = e.getKey().getPredicates().toList();
            // The item's own model: lowest priority, applies when no other override does.
            if (when.isEmpty()) m.getOverrides().add(0, new ItemOverride(marker, when));
            else m.getOverrides().add(new ItemOverride(marker, when));
        }
    }

    /** The parts of an item's model (itself without predicates, then its overrides) that {@code subs} replaces, with the files to use. */
    private Map<ItemOverride, ResourceLocation> subModels(Item item, Map<String, ResourceLocation> subs) {
        Map<ItemOverride, ResourceLocation> out = new LinkedHashMap<>(); // ItemOverride has identity equality
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
        List<ItemOverride> parts = new ArrayList<>();
        parts.add(new ItemOverride(Mc.id(id.getNamespace(), "item/" + id.getPath()), List.of()));
        BlockModel own = readModel(itemModelFile(item));
        if (own != null) parts.addAll(own.getOverrides());
        for (ItemOverride part : parts)
            for (Map.Entry<String, ResourceLocation> sub : subs.entrySet())
                if (matchesSub(part.getModel(), subModelName(sub.getKey()))) out.put(part, sub.getValue());
        return out;
    }

    private static String subModelName(String key) {
        return switch (key) {
            case "bow_standby" -> "bow";
            case "crossbow_standby" -> "crossbow";
            case "potion_bottle_drinkable" -> "potion";
            case "potion_bottle_splash" -> "splash_potion";
            case "potion_bottle_lingering" -> "lingering_potion";
            default -> key;
        };
    }

    private static boolean matchesSub(ResourceLocation model, String name) {
        int colon = name.indexOf(':');
        String ns = colon >= 0 ? name.substring(0, colon) : null;
        String path = colon >= 0 ? name.substring(colon + 1) : name;
        if (!path.startsWith("item/")) path = "item/" + path;
        return model.getPath().equals(path) && (ns == null || ns.equals(model.getNamespace()));
    }

    /**
     * Loads a model json that lives in a CIT folder, fixing its relative texture, parent and override references.
     * Shared models are loaded once per reload; unshared ones are private copies the caller may modify.
     */
    private ResourceLocation loadCitModel(ResourceLocation file, boolean shared) {
        if (shared) {
            ResourceLocation m = sharedModels.get(file);
            if (m != null) return m;
        }
        if (!loading.add(file)) {
            FreshCIT.warn("Model {} references itself", file);
            return null;
        }
        try {
            BlockModel m = readModel(file, true, !shared);
            if (m == null) return null;
            for (Map.Entry<String, Either<Material, String>> e : textures(m).entrySet()) {
                if (e.getValue().left().isEmpty()) continue;
                ResourceLocation png = resolveTexture(file, e.getValue().left().get().texture());
                if (png != null) e.setValue(material(png));
            }
            ResourceLocation parent = parent(m);
            if (parent != null) ((BlockModelAccessor) m).freshcit$parent(resolveModelRef(file, parent));
            m.getOverrides().replaceAll(o -> {
                ResourceLocation r = resolveModelRef(file, o.getModel());
                return r.equals(o.getModel()) ? o : new ItemOverride(r, o.getPredicates().toList());
            });
            ResourceLocation marker = newMarker(m);
            if (shared) sharedModels.put(file, marker);
            return marker;
        } finally {
            loading.remove(file);
        }
    }

    /** A parent or override reference inside a CIT model: a normal model id stays, a CIT-folder model is loaded and replaced by its marker. */
    private ResourceLocation resolveModelRef(ResourceLocation modelFile, ResourceLocation ref) {
        String p = ref.getPath();
        if (p.startsWith("builtin/")) return ref;
        if (p.endsWith(".json")) p = p.substring(0, p.length() - 5);
        ResourceLocation file;
        if (p.startsWith("./") || p.startsWith("../") || p.startsWith("~/")) {
            file = find(relative(modelFile, p + ".json"));
        } else {
            ResourceLocation std = find(modelFile(Mc.id(ref.getNamespace(), p)));
            // A normal model: refer to it by model id (models/x/y.json -> x/y), in whatever case the file has.
            if (std != null) return Mc.id(std.getNamespace(), std.getPath().substring(7, std.getPath().length() - 5));
            file = find(ResourceLocation.tryBuild(ref.getNamespace(), p + ".json"));
            if (file == null) file = find(relative(modelFile, p + ".json"));
        }
        if (file == null) return ref;
        ResourceLocation marker = loadCitModel(file, true);
        return marker != null ? marker : ref;
    }
}
