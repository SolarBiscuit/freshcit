package com.solarbiscuit.freshcit;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class CondTest {
    /** Text components need the game's registries on 1.21. Forge's version of this only works inside the loader. */
    @BeforeAll
    static void bootstrap() {
        //? if >=1.21 {
        /*net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        *///?}
    }

    private static void rule(boolean expected, String path, String value, String snbt) throws Exception {
        CompoundTag tag = snbt == null ? null : TagParser.parseTag(snbt);
        assertEquals(expected, new Cond.Nbt(path.split("\\."), value).test(tag), path + "=" + value + " on " + snbt);
    }

    @Test
    void ranges() {
        int[] r = Cond.ranges("3 5-7 10- -1", null);
        for (int v : new int[]{3, 5, 7, 10, 999, 0, 1}) assertEquals(true, Cond.inRanges(r, v), "" + v);
        for (int v : new int[]{2, 4, 8, 9}) assertEquals(false, Cond.inRanges(r, v), "" + v);
        boolean[] percent = new boolean[2];
        assertArrayEquals(new int[]{50, 100, 3, 3}, Cond.ranges("50-100% 3", percent));
        assertArrayEquals(new boolean[]{true, false}, percent);
        assertThrows(IllegalArgumentException.class, () -> Cond.ranges("7-5", null));
        assertThrows(IllegalArgumentException.class, () -> Cond.ranges("", null));
    }

    @Test
    void exactValues() throws Exception {
        rule(true, "A", "5", "{A:5b}");
        rule(true, "A", "5", "{A:5}");
        rule(false, "A", "5", "{A:6}");
        rule(true, "A", "0.5", "{A:0.5f}");
        rule(true, "A", "#ff", "{A:255}");
        rule(true, "A", "x", "{A:\"x\"}");
        rule(false, "A", "x", "{}");
        rule(false, "A", "x", null);
        rule(true, "A", "{B:1}", "{A:{B:1,C:2}}");
    }

    @Test
    void paths() throws Exception {
        rule(true, "A.1.B", "2", "{A:[{B:1},{B:2}]}");
        rule(true, "A.*.B", "2", "{A:[{B:1},{B:2}]}");
        rule(false, "A.*.B", "3", "{A:[{B:1},{B:2}]}");
        rule(true, "A.count", "2", "{A:[{B:1},{B:2}]}");
        rule(true, "*.B", "1", "{X:{B:1}}");
    }

    @Test
    void prefixes() throws Exception {
        rule(true, "A", "pattern:a?c*", "{A:\"abcdef\"}");
        rule(false, "A", "pattern:A*", "{A:\"abc\"}");
        rule(true, "A", "ipattern:A*", "{A:\"abc\"}");
        rule(true, "A", "regex:a+b", "{A:\"aab\"}");
        rule(true, "A", "iregex:A+B", "{A:\"aab\"}");
        rule(true, "A", "range:(-9)-(-5) 3-4", "{A:-7}");
        rule(false, "A", "range:(-9)-(-5) 3-4", "{A:2}");
        rule(true, "A", "range:1.5-", "{A:2.5d}");
        rule(true, "A", "exists:true", "{A:1}");
        rule(false, "A", "exists:true", "{B:1}");
        rule(true, "A", "exists:false", "{B:1}");
        rule(true, "A", "exists:false", null);
        rule(true, "A", "!x", "{A:\"y\"}");
        rule(true, "A", "!x", null);
        rule(false, "A", "!pattern:y*", "{A:\"yes\"}");
        rule(true, "A", "raw:1b", "{A:1b}");
        rule(true, "A", "raw:pattern:{B:*}", "{A:{B:3}}");
        assertThrows(IllegalArgumentException.class, () -> new Cond.Nbt(new String[]{"A"}, "exists:maybe"));
    }

    @Test
    void textComponents() throws Exception {
        String name = "{A:'{\"text\":\"Excalibur\",\"color\":\"gold\"}'}";
        rule(true, "A", "Excalibur", name);
        rule(true, "A", "ipattern:*CALI*", name);
        rule(true, "A", "§6Excalibur", name);
        rule(false, "A", "§cExcalibur", name);
        rule(true, "A", "Ruby", "{A:'{\"text\":\"§cRuby\"}'}");
        rule(true, "A", "Ruby", "{A:'\"Ruby\"'}"); // how 1.21 writes a plain name
        rule(false, "A", "Ruby", "{A:'{\"text\":'}");
    }

    @Test
    void globEscapesAndSpeed() {
        assertEquals(true, new Cond.Glob("a\\*b", false).matches("a*b"));
        assertEquals(false, new Cond.Glob("a\\*b", false).matches("axb"));
        assertEquals(true, new Cond.Glob("*", false).matches(""));
        assertEquals(false, new Cond.Glob("?", false).matches(""));
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> new Cond.Glob("*a*a*a*a*a*a*a*a*b", false).matches("a".repeat(2000)));
    }

    @Test
    void badPaths() {
        assertThrows(IllegalArgumentException.class, () -> Cond.nbt(null, "x"));
        assertThrows(IllegalArgumentException.class, () -> Cond.nbt("a..b", "x"));
    }
}
