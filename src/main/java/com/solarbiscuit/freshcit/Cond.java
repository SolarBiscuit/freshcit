package com.solarbiscuit.freshcit;

import com.solarbiscuit.freshcit.compat.ItemData;
import com.solarbiscuit.freshcit.compat.Mc;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A CIT condition, plus the parsers for every condition key. Parsers throw IllegalArgumentException on bad input. */
@FunctionalInterface
public interface Cond {
    boolean test(Ctx c);

    Cond FALSE = c -> false;

    Pattern SPACES = Pattern.compile("\\s+");

    static String[] split(String value) {
        String v = value.trim();
        return v.isEmpty() ? new String[0] : SPACES.split(v);
    }

    /** Space separated integers and ranges ("3", "1-5", "5-", "-5") as {min0, max0, min1, max1, ...}. */
    static int[] ranges(String value, boolean[] percentOut) {
        String[] tokens = split(value);
        if (tokens.length == 0) throw new IllegalArgumentException("empty value");
        int[] out = new int[tokens.length * 2];
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i];
            if (percentOut != null && t.indexOf('%') >= 0) {
                percentOut[i] = true;
                t = t.replace("%", "");
            }
            int min, max;
            int dash = t.indexOf('-');
            if (dash < 0) {
                min = max = Integer.parseInt(t);
            } else {
                if (t.indexOf('-', dash + 1) >= 0) throw new IllegalArgumentException("bad range " + tokens[i]);
                String a = t.substring(0, dash), b = t.substring(dash + 1);
                min = a.isEmpty() ? Integer.MIN_VALUE : Integer.parseInt(a);
                max = b.isEmpty() ? Integer.MAX_VALUE : Integer.parseInt(b);
                if (min > max) throw new IllegalArgumentException("bad range " + tokens[i]);
            }
            out[i * 2] = min;
            out[i * 2 + 1] = max;
        }
        return out;
    }

    static boolean inRanges(int[] r, int v) {
        for (int i = 0; i < r.length; i += 2)
            if (v >= r[i] && v <= r[i + 1]) return true;
        return false;
    }

    static Cond damage(String value, int mask) {
        boolean[] pct = new boolean[split(value).length];
        int[] r = ranges(value, pct);
        return c -> {
            int dmg = c.stack.isDamageableItem() ? c.stack.getDamageValue() : 0;
            if (mask != 0) dmg &= mask;
            for (int i = 0; i < pct.length; i++) {
                int min = r[i * 2], max = r[i * 2 + 1];
                if (pct[i]) {
                    int total = c.stack.isDamageableItem() ? c.stack.getMaxDamage() : 0;
                    if (total <= 0) continue;
                    double p = 100d * dmg / total;
                    if (min == max ? p == min : p >= min && p <= max) return true;
                } else if (dmg >= min && dmg <= max) return true;
            }
            return false;
        };
    }

    static Cond stackSize(String value) {
        int[] r = ranges(value, null);
        return c -> inRanges(r, c.stack.getCount());
    }

    static String enchantmentId(String s) {
        ResourceLocation id = Mc.packId(s);
        if (id == null) throw new IllegalArgumentException("bad enchantment id " + s);
        return id.toString();
    }

    static Cond enchantments(String[] ids) {
        return c -> {
            for (String id : ids)
                if (c.levelOf(id) >= 0) return true;
            return false;
        };
    }

    /** @param filter enchantment ids from the same file's enchantments key, or null for any enchantment */
    static Cond enchantmentLevels(String value, String[] filter) {
        int[] r = ranges(value, null);
        return c -> {
            for (int i = 0, n = c.enchCount(); i < n; i++) {
                if (filter != null) {
                    boolean listed = false;
                    for (String f : filter)
                        if (f.equals(c.enchId(i))) {
                            listed = true;
                            break;
                        }
                    if (!listed) continue;
                }
                if (inRanges(r, c.enchLevel(i))) return true;
            }
            return false;
        };
    }

    static Cond hand(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "main", "mainhand", "main_hand" -> c -> c.entity == null || c.entity.getOffhandItem() != c.stack;
            case "off", "offhand", "off_hand" -> c -> c.entity != null && c.entity.getOffhandItem() == c.stack;
            case "any", "either", "*" -> c -> true;
            default -> throw new IllegalArgumentException("bad hand " + value);
        };
    }

    /**
     * nbt.path.to.tag=value. The value may start with "!" (negate) and "raw:" (compare the SNBT text), then one of
     * pattern:, ipattern:, regex:, iregex:, range: or exists:, as in OptiFine; otherwise it must be equal.
     */
    static Cond nbt(String path, String value) {
        if (path == null || path.isEmpty()) throw new IllegalArgumentException("missing nbt path");
        String[] parts = segments(path);
        Nbt n = new Nbt(parts, value);
        return c -> n.test(c.data.nbt(parts[0]));
    }

    /** components.id.path.to.tag=value (1.21): like nbt, inside one item component. "~" stands for "minecraft:". */
    static Cond component(String path, String value) {
        if (path == null || path.isEmpty()) throw new IllegalArgumentException("missing component name");
        if (path.startsWith("~")) path = "minecraft:" + path.substring(1);
        String[] parts = segments(path);
        ResourceLocation id = ResourceLocation.tryParse(parts[0]);
        if (id == null || !ItemData.knownComponent(id)) throw new IllegalArgumentException("unknown item component " + parts[0]);
        Nbt n = new Nbt(Arrays.copyOfRange(parts, 1, parts.length), value);
        return c -> n.test(c.data.component(id));
    }

    private static String[] segments(String path) {
        String[] parts = path.split("\\.");
        for (String p : parts)
            if (p.isEmpty()) throw new IllegalArgumentException("empty segment in " + path);
        return parts;
    }

    final class Nbt {
        private static final int EXACT = 0, PATTERN = 1, REGEX = 2, RANGE = 3, EXISTS = 4;

        private final String[] path;
        private final boolean negate, snbt;
        private final int mode;
        private final String text; // the value without its prefixes
        private final Glob glob;
        private final Pattern regex;
        private final double[] range;
        private final Number number;
        private final CompoundTag compound;
        private final boolean codes; // the rule itself contains section-sign colour/format codes

        Nbt(String[] path, String value) {
            this.path = path;
            negate = value.startsWith("!");
            if (negate) value = value.substring(1);
            snbt = value.startsWith("raw:");
            if (snbt) value = value.substring(4);
            int mode = EXACT;
            Glob glob = null;
            Pattern regex = null;
            double[] range = null;
            if (value.startsWith("pattern:")) {
                mode = PATTERN;
                glob = new Glob(value = value.substring(8), false);
            } else if (value.startsWith("ipattern:")) {
                mode = PATTERN;
                glob = new Glob(value = value.substring(9), true);
            } else if (value.startsWith("regex:")) {
                mode = REGEX;
                regex = Pattern.compile(value = value.substring(6));
            } else if (value.startsWith("iregex:")) {
                mode = REGEX;
                regex = Pattern.compile(value = value.substring(7), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            } else if (value.startsWith("range:")) {
                mode = RANGE;
                range = numberRanges(value = value.substring(6));
            } else if (value.startsWith("exists:")) {
                mode = EXISTS;
                value = value.substring(7).trim().toLowerCase(Locale.ROOT);
                if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("bad exists: value " + value);
            }
            this.text = value;
            this.mode = mode;
            this.glob = glob;
            this.regex = regex;
            this.range = range;
            this.number = mode == EXACT ? parseNumber(value) : null;
            CompoundTag compound = null;
            if (mode == EXACT && value.startsWith("{")) {
                try {
                    compound = TagParser.parseTag(value);
                } catch (Exception ignored) {
                }
            }
            this.compound = compound;
            this.codes = value.indexOf('§') >= 0;
        }

        boolean test(Tag root) {
            boolean match = walk(root, 0);
            if (mode == EXISTS && text.equals("false")) match = !match;
            return match != negate;
        }

        /** Like {@link Cond#ranges}, for any number; negative bounds are written in parentheses: "(-9)-(-5)". */
        static double[] numberRanges(String value) {
            String[] tokens = split(value);
            if (tokens.length == 0) throw new IllegalArgumentException("empty range");
            double[] out = new double[tokens.length * 2];
            for (int i = 0; i < tokens.length; i++) {
                Matcher m = RANGE_TOKEN.matcher(tokens[i]);
                if (!m.matches()) throw new IllegalArgumentException("bad range " + tokens[i]);
                String lo = m.group(1) != null ? m.group(1) : m.group(2), hi = m.group(4) != null ? m.group(4) : m.group(5);
                boolean open = m.group(3) != null;
                if (lo == null && hi == null) throw new IllegalArgumentException("bad range " + tokens[i]);
                out[i * 2] = lo == null ? Double.NEGATIVE_INFINITY : Double.parseDouble(lo);
                out[i * 2 + 1] = hi != null ? Double.parseDouble(hi) : open ? Double.POSITIVE_INFINITY : out[i * 2];
                if (out[i * 2] > out[i * 2 + 1]) throw new IllegalArgumentException("bad range " + tokens[i]);
            }
            return out;
        }

        private static final String NUM = "\\d+(?:\\.\\d+)?";
        private static final Pattern RANGE_TOKEN = Pattern.compile("(?:\\((-?" + NUM + ")\\)|(" + NUM + "))?(-)?(?:\\((-?" + NUM + ")\\)|(" + NUM + "))?");

        private boolean inRange(double v) {
            for (int i = 0; i < range.length; i += 2)
                if (v >= range[i] && v <= range[i + 1]) return true;
            return false;
        }

        private static Number parseNumber(String v) {
            try {
                if (v.startsWith("#")) return Long.parseLong(v.substring(1), 16);
                if (v.startsWith("0x")) return Long.parseLong(v.substring(2), 16);
                if (v.indexOf('.') >= 0 || v.indexOf('e') >= 0 || v.indexOf('E') >= 0) return Double.parseDouble(v);
                return Long.parseLong(v);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        boolean walk(Tag tag, int i) {
            if (tag == null) return false;
            if (i >= path.length) return matches(tag);
            String key = path[i];
            if (key.equals("*")) {
                if (tag instanceof CompoundTag ct) {
                    for (String k : ct.getAllKeys())
                        if (walk(ct.get(k), i + 1)) return true;
                } else if (tag instanceof CollectionTag<?> list) {
                    for (Tag t : list)
                        if (walk(t, i + 1)) return true;
                }
                return false;
            }
            if (tag instanceof CompoundTag ct) return walk(ct.get(key), i + 1);
            if (tag instanceof CollectionTag<?> list) {
                if (key.equals("count") && i == path.length - 1) return matchesNumber(list.size());
                int idx = parseIndex(key);
                return idx >= 0 && idx < list.size() && walk(list.get(idx), i + 1);
            }
            return false;
        }

        private static int parseIndex(String s) {
            int v = 0;
            if (s.isEmpty() || s.length() > 9) return -1;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch < '0' || ch > '9') return -1;
                v = v * 10 + (ch - '0');
            }
            return v;
        }

        private boolean matches(Tag tag) {
            if (mode == EXISTS) return true;
            if (snbt) return matchesString(tag.toString());
            if (tag instanceof StringTag st) {
                String s = st.getAsString();
                if (mode == RANGE) return matchesString(s);
                if (matchesString(s)) return true;
                String[] text = JsonText.parse(s); // {plain, with section-sign codes}, or null when not JSON text
                if (text != null && matchesString(text[0])) return true;
                if (codes) return text != null && matchesString(text[1]); // rule written with colour codes
                // Rule without codes, text with codes embedded (e.g. {"text":"§6Excalibur"}): compare without them.
                String plain = text != null ? text[0] : s;
                return plain.indexOf('§') >= 0 && matchesString(ChatFormatting.stripFormatting(plain));
            }
            if (tag instanceof NumericTag nt) {
                if (mode == RANGE) return inRange(nt.getAsDouble());
                if (mode != EXACT) return matchesString(String.valueOf(nt.getAsNumber()));
                if (number == null) return false;
                Number v = nt.getAsNumber();
                if (v instanceof Float) return nt.getAsFloat() == number.floatValue();
                if (v instanceof Double) return nt.getAsDouble() == number.doubleValue();
                return number instanceof Long && nt.getAsLong() == number.longValue();
            }
            if (tag instanceof CompoundTag ct) return compound != null && NbtUtils.compareNbt(compound, ct, true);
            return false;
        }

        private boolean matchesNumber(int v) {
            return switch (mode) {
                case EXACT -> number != null && number.doubleValue() == v;
                case RANGE -> inRange(v);
                case EXISTS -> true;
                default -> matchesString(Integer.toString(v));
            };
        }

        private boolean matchesString(String s) {
            return switch (mode) {
                case EXACT -> text.equals(s);
                case PATTERN -> glob.matches(s);
                case REGEX -> regex.matcher(s).matches();
                case RANGE -> {
                    Number n = parseNumber(s.trim());
                    yield n != null && inRange(n.doubleValue());
                }
                default -> true;
            };
        }
    }

    /**
     * MCPatcher glob: * any run, ? any char, \ escapes. Goes back to the latest * only, so many stars against a long
     * lore line stay fast.
     */
    final class Glob {
        private static final char ANY = 0, ONE = 1; // stand-ins for unescaped * and ?; neither occurs in item text
        private final char[] p;
        private final boolean ignoreCase;

        Glob(String pattern, boolean ignoreCase) {
            this.ignoreCase = ignoreCase;
            if (ignoreCase) pattern = pattern.toLowerCase(Locale.ROOT);
            StringBuilder b = new StringBuilder(pattern.length());
            for (int i = 0; i < pattern.length(); i++) {
                char c = pattern.charAt(i);
                if (c == '\\' && i + 1 < pattern.length()) c = pattern.charAt(++i);
                else if (c == '*') c = ANY;
                else if (c == '?') c = ONE;
                b.append(c);
            }
            p = b.toString().toCharArray();
        }

        boolean matches(String s) {
            int pi = 0, si = 0, star = -1, from = 0;
            while (si < s.length()) {
                if (pi < p.length && p[pi] == ANY) {
                    star = pi++;
                    from = si;
                } else if (pi < p.length && (p[pi] == ONE || p[pi] == (ignoreCase ? Character.toLowerCase(s.charAt(si)) : s.charAt(si)))) {
                    pi++;
                    si++;
                } else if (star >= 0) {
                    pi = star + 1;
                    si = ++from;
                } else return false;
            }
            while (pi < p.length && p[pi] == ANY) pi++;
            return pi == p.length;
        }
    }

    /**
     * JSON text components (display names, lore) as {plain text, text with section-sign colour/format codes}, memoized
     * because the same NBT strings are tested again and again.
     */
    final class JsonText {
        private static final int SIZE = 256;
        private static final String[] KEYS = new String[SIZE];
        private static final String[][] VALUES = new String[SIZE][];

        static String[] parse(String s) {
            int i = 0, n = s.length();
            while (i < n && Character.isWhitespace(s.charAt(i))) i++;
            if (i >= n) return null;
            char first = s.charAt(i);
            if (first != '{' && first != '[' && first != '"') return null;
            int slot = (s.hashCode() & 0x7fffffff) % SIZE;
            synchronized (KEYS) {
                if (s.equals(KEYS[slot])) return VALUES[slot];
            }
            String[] text;
            try {
                Component c = Mc.text(s);
                text = c == null ? null : new String[]{c.getString(), legacy(c)};
            } catch (RuntimeException e) {
                text = null;
            }
            synchronized (KEYS) {
                KEYS[slot] = s;
                VALUES[slot] = text;
            }
            return text;
        }

        /** The text as old-style formatted text: each styled run prefixed with its colour and format codes. */
        private static String legacy(Component c) {
            StringBuilder b = new StringBuilder();
            c.visit((style, text) -> {
                if (text.isEmpty()) return Optional.empty();
                TextColor color = style.getColor();
                ChatFormatting named = color == null ? null : ChatFormatting.getByName(color.serialize());
                if (named != null) b.append(named);
                if (style.isObfuscated()) b.append(ChatFormatting.OBFUSCATED);
                if (style.isBold()) b.append(ChatFormatting.BOLD);
                if (style.isStrikethrough()) b.append(ChatFormatting.STRIKETHROUGH);
                if (style.isUnderlined()) b.append(ChatFormatting.UNDERLINE);
                if (style.isItalic()) b.append(ChatFormatting.ITALIC);
                b.append(text);
                return Optional.empty();
            }, Style.EMPTY);
            return b.toString();
        }
    }
}
