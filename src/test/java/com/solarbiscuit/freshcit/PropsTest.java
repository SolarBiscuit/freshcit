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
    private static CitLoader.Props read(String text) throws IOException {
        return CitLoader.Props.read(Mc.id("minecraft", "optifine/cit/a/sword.properties"), "pack",
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void keysAreNormalised() throws IOException {
        CitLoader.Props p = read("matchItems=a\ncitresewn:cit_fallback=b\nstack_Size : 3\n");
        assertEquals("a", p.last("matchitems"));
        assertEquals("b", p.last("citfallback"));
    }

    @Test
    void colonSeparatesOnlyWithoutEquals() throws IOException {
        assertEquals("minecraft:stick", read("items=minecraft:stick").last("items"));
        assertEquals("minecraft:stick", read("items: minecraft:stick").last("items"));
    }

    @Test
    void metadataKeepsCaseAndEscapedColon() throws IOException {
        assertArrayEquals(new String[]{"display.Name", "x"}, read("nbt.display.Name=x").all("nbt").get(0));
        assertArrayEquals(new String[]{"minecraft:custom_data.Foo", "x"}, read("components.minecraft\\:custom_data.Foo=x").all("components").get(0));
        assertArrayEquals(new String[]{"~custom_data.Foo", "x"}, read("components.~custom_data.Foo=x").all("components").get(0));
    }

    @Test
    void commentsContinuationsEscapesAndByteOrderMark() throws IOException {
        CitLoader.Props p = read("\uFEFFitems=a \\\n   b\n# no\n! no\n\ntexture=caf\\u00e9\\tx\n");
        assertEquals("a b", p.last("items"));
        assertEquals("café\tx", p.last("texture"));
        assertNull(p.last("no"));
    }

    @Test
    void lastValueWinsAndFileNameIsKnown() throws IOException {
        CitLoader.Props p = read("weight=1\nweight=2\n");
        assertEquals("2", p.last("weight"));
        assertEquals("sword", p.fileName());
        assertThrows(IllegalArgumentException.class, () -> read("nonsense"));
    }
}
