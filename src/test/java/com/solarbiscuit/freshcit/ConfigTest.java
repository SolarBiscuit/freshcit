package com.solarbiscuit.freshcit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {
    private static final boolean[] ALL = {true, true, true, true, true, true};

    @Test
    void missingFileIsCreatedWithEverythingOn(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("config/freshcit-client.toml");
        assertArrayEquals(ALL, Config.read(file));
        assertTrue(Files.readString(file).contains("\nlogWarnings = true\n"));
        assertArrayEquals(ALL, Config.read(file));
    }

    /** What Forge's config system wrote for 1.0.x, with two switches off. */
    @Test
    void readsForgeConfigFiles() {
        assertArrayEquals(new boolean[]{true, true, false, true, true, false}, Config.parse(List.of(
                "#Changes apply on the next resource reload (F3+T).", "#Master switch for all CIT features.", "enabled = true",
                "#type=item: replacement item models and textures.", "items = true", "armor = false # mine", "elytra=true",
                "enchantments = true", "\tlogWarnings = FALSE")));
    }

    @Test
    void ignoresOtherLinesAndSections() {
        assertArrayEquals(ALL, Config.parse(List.of("garbage", "", "items", "[other]", "items = false")));
    }
}
