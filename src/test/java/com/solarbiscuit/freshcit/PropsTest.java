package com.solarbiscuit.freshcit;

import com.solarbiscuit.freshcit.compat.Mc;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PropsTest {
    private static CitLoader.Props read(String text) {
        return CitLoader.Props.read(Mc.id("minecraft", "optifine/cit/a/sword.properties"), "pack", text);
    }

    @Test
    void keysAreNormalised() {
        CitLoader.Props p = read("matchItems=a\ncitresewn:cit_fallback=b\nstack_Size : 3\n");
        assertEquals("a", p.last("matchitems"));
        assertEquals("b", p.last("citfallback"));
    }

    @Test
    void colonSeparatesOnlyWithoutEquals() {
        assertEquals("minecraft:stick", read("items=minecraft:stick").last("items"));
        assertEquals("minecraft:stick", read("items: minecraft:stick").last("items"));
    }

    @Test
    void metadataKeepsCaseAndEscapedColon() {
        assertArrayEquals(new String[]{"display.Name", "x"}, read("nbt.display.Name=x").all("nbt").get(0));
        assertArrayEquals(new String[]{"minecraft:custom_data.Foo", "x"}, read("components.minecraft\\:custom_data.Foo=x").all("components").get(0));
        assertArrayEquals(new String[]{"~custom_data.Foo", "x"}, read("components.~custom_data.Foo=x").all("components").get(0));
    }

    @Test
    void commentsContinuationsEscapesAndByteOrderMark() {
        CitLoader.Props p = read("\uFEFFitems=a \\\n   b\n# no\n! no\n\ntexture=caf\\u00e9\\tx\n");
        assertEquals("a b", p.last("items"));
        assertEquals("café\tx", p.last("texture"));
        assertNull(p.last("no"));
    }

    @Test
    void everyKindOfLineEnd() {
        CitLoader.Props p = read("a=1\r\nb=2 \\\r\n  3\rc=4\n\nd=5\\");
        assertEquals("1", p.last("a"));
        assertEquals("2 3", p.last("b"));
        assertEquals("4", p.last("c"));
        assertEquals("5", p.last("d"));
    }

    @Test
    void filesAreReadWholeAndApart() throws IOException {
        CitLoader.TextReader reader = new CitLoader.TextReader();
        String big = "é".repeat(50_000); // larger than the buffer, with characters across its end
        for (String text : new String[]{big, "short", "", "x".repeat(1 << 14), "after"})
            assertEquals(text, reader.read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void lastValueWinsAndFileNameIsKnown() {
        CitLoader.Props p = read("weight=1\nweight=2\n");
        assertEquals("2", p.last("weight"));
        assertEquals("sword", p.fileName());
        assertThrows(IllegalArgumentException.class, () -> read("nonsense"));
    }
}
