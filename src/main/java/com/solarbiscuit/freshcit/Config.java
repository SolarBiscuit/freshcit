package com.solarbiscuit.freshcit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The six on/off switches in config/freshcit-client.toml. Same file and keys as Forge's config system wrote for 1.0.x, read
 * directly so it works alike on every loader and before the loader reads configs. Read at each resource reload.
 */
final class Config {
    private Config() {}

    static final int ENABLED = 0, ITEMS = 1, ARMOR = 2, ELYTRA = 3, ENCHANTMENTS = 4, WARNINGS = 5;
    private static final String[][] SWITCHES = {
            {"enabled", "Master switch for all CIT features."},
            {"items", "type=item: replacement item models and textures."},
            {"armor", "type=armor: replacement worn armor textures."},
            {"elytra", "type=elytra: replacement worn elytra textures."},
            {"enchantments", "type=enchantment: custom enchantment glints."},
            {"logWarnings", "Log a line for every CIT a resource pack gets wrong."}};

    /** The switches in the order above. Missing or unreadable ones are on; a missing file is created. */
    static boolean[] read(Path file) {
        try {
            if (Files.exists(file)) return parse(Files.readAllLines(file));
            Files.createDirectories(file.getParent());
            Files.writeString(file, defaults());
        } catch (IOException | RuntimeException e) {
            FreshCIT.LOG.warn("Cannot read or create {}, using the defaults: {}", file, e.toString());
        }
        return parse(List.of());
    }

    static boolean[] parse(List<String> lines) {
        boolean[] on = new boolean[SWITCHES.length];
        java.util.Arrays.fill(on, true);
        for (String line : lines) {
            int comment = line.indexOf('#');
            if (comment >= 0) line = line.substring(0, comment);
            if (line.strip().startsWith("[")) break; // the switches are all above the first section
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String key = line.substring(0, eq).strip().replace("\"", "");
            for (int i = 0; i < on.length; i++)
                if (key.equals(SWITCHES[i][0])) on[i] = !line.substring(eq + 1).strip().equalsIgnoreCase("false");
        }
        return on;
    }

    static String defaults() {
        StringBuilder b = new StringBuilder("#Changes apply on the next resource reload (F3+T).\n");
        for (String[] s : SWITCHES) b.append("#").append(s[1]).append('\n').append(s[0]).append(" = true\n");
        return b.toString();
    }
}
