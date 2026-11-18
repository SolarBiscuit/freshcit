package com.solarbiscuit.freshcit;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
        ResourceLocation id = ResourceLocation.tryParse(s);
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

    /** nbt.path.to.tag=value with optional pattern:/ipattern:/regex:/iregex: prefixes. */
    static Cond nbt(String path, String value) {
        if (path == null || path.isEmpty()) throw new IllegalArgumentException("missing nbt path");
        String[] parts = path.split("\\.");
        for (String p : parts)
            if (p.isEmpty()) throw new IllegalArgumentException("empty nbt path segment");
        Nbt n = new Nbt(parts, value);
        return c -> n.walk(c.stack.getTag(), 0);
    }

    final class Nbt {
        private final String[] path;
        private final String raw;
        private final int mode; // 0 exact, 1 pattern, 2 ipattern, 3 regex
        private final String glob;
        private final Pattern regex;
        private final Number number;
        private final CompoundTag compound;
        private final boolean codes; // the rule itself contains section-sign colour/format codes

        Nbt(String[] path, String value) {
            this.path = path;
            String glob = null;
            Pattern regex = null;
            int mode = 0;
            if (value.startsWith("pattern:")) {
                mode = 1;
                glob = value.substring(8);
            } else if (value.startsWith("ipattern:")) {
                mode = 2;
                glob = value.substring(9).toLowerCase(Locale.ROOT);
            } else if (value.startsWith("regex:")) {
                mode = 3;
                regex = Pattern.compile(value.substring(6));
            } else if (value.startsWith("iregex:")) {
                mode = 3;
                regex = Pattern.compile(value.substring(7), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            }
            this.raw = value;
            this.mode = mode;
            this.glob = glob;
            this.regex = regex;
            this.number = mode == 0 ? parseNumber(value) : null;
            CompoundTag compound = null;
            if (mode == 0 && value.startsWith("{")) {
                try {
                    compound = TagParser.parseTag(value);
                } catch (Exception ignored) {
                }
            }
            this.compound = compound;
            this.codes = value.indexOf('§') >= 0;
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
            if (tag instanceof StringTag st) {
                String s = st.getAsString();
                if (matchesString(s)) return true;
                String[] text = JsonText.parse(s); // {plain, with section-sign codes}, or null when not JSON text
                if (text != null && matchesString(text[0])) return true;
                if (codes) return text != null && matchesString(text[1]); // rule written with colour codes
                // Rule without codes, text with codes embedded (e.g. {"text":"§6Excalibur"}): compare without them.
                String plain = text != null ? text[0] : s;
                return plain.indexOf('§') >= 0 && matchesString(ChatFormatting.stripFormatting(plain));
            }
            if (tag instanceof NumericTag nt) {
                if (mode != 0) return matchesString(String.valueOf(nt.getAsNumber()));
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
            return number != null && number.doubleValue() == v || mode != 0 && matchesString(Integer.toString(v));
        }

        private boolean matchesString(String s) {
            return switch (mode) {
                case 0 -> raw.equals(s);
                case 1 -> glob(glob, s, false);
                case 2 -> glob(glob, s, true);
                default -> regex.matcher(s).matches();
            };
        }

        /** MCPatcher glob: * any run, ? any char, \ escapes. */
        static boolean glob(String g, String s, boolean ignoreCase) {
            return glob(g, 0, s, 0, ignoreCase);
        }

        private static boolean glob(String g, int gi, String s, int si, boolean ic) {
            for (; gi < g.length(); gi++, si++) {
                char p = g.charAt(gi);
                if (p == '*') {
                    for (int k = si; k <= s.length(); k++)
                        if (glob(g, gi + 1, s, k, ic)) return true;
                    return false;
                }
                if (si >= s.length()) return false;
                if (p == '?') continue;
                if (p == '\\' && gi + 1 < g.length()) p = g.charAt(++gi);
                char v = s.charAt(si);
                if (p != v && !(ic && p == Character.toLowerCase(v))) return false;
            }
            return si == s.length();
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
                Component c = Component.Serializer.fromJson(s);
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

        static void clear() {
            synchronized (KEYS) {
                java.util.Arrays.fill(KEYS, null);
                java.util.Arrays.fill(VALUES, null);
            }
        }
    }

    static List<String> list(String value) {
        List<String> out = new ArrayList<>();
        for (String s : split(value)) out.add(s);
        return out;
    }
}
