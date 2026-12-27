package com.solarbiscuit.freshcit.dev;

import com.solarbiscuit.freshcit.CitManager;
import com.solarbiscuit.freshcit.FreshCIT;
import com.solarbiscuit.freshcit.compat.Mc;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Dev only: with -Dfreshcit.packcheck=true, switches on every pack zip in the resource pack folder, makes an item for each
 * item CIT with a name or enchantment rule, and writes what FreshCIT shows for it to packcheck.txt, so that targets can be
 * compared. The files are read here with plain Properties, on purpose not with FreshCIT's own reader.
 */
public final class PackCheck {
    private static final List<String> LINES = new ArrayList<>();
    private static final List<ItemStack> SHOWN = new ArrayList<>();
    private static final int PER_PAGE = 24 * 13;
    private static int tick, page, bad;

    public static void init() {
        FreshCIT.devTick = () -> step(Minecraft.getInstance());
    }

    private static void step(Minecraft mc) {
        if (mc.getOverlay() != null || tick == 0 && !(mc.screen instanceof TitleScreen)) return;
        tick++;
        if (tick == 1) {
            PackRepository packs = mc.getResourcePackRepository();
            packs.reload();
            Set<String> on = new LinkedHashSet<>(packs.getSelectedIds());
            on.removeIf(id -> id.startsWith("file/") && !id.endsWith(".zip"));
            packs.getAvailableIds().stream().filter(id -> id.endsWith(".zip")).sorted().forEach(on::add);
            packs.setSelected(on);
            FreshCIT.LOG.info("[selftest] packs: {}", packs.getSelectedIds());
            mc.reloadResourcePacks();
        } else if (tick == 20) {
            check(mc);
            mc.setScreen(new Page());
        } else if (tick > 20 && tick % 20 == 0) {
            Screenshot.grab(mc.gameDirectory, "packcheck-" + page + ".png", mc.getMainRenderTarget(), c -> {});
            if (++page * PER_PAGE < SHOWN.size()) return;
            FreshCIT.LOG.info("[selftest] finished with {} failure(s)", bad);
            mc.stop();
            FreshCIT.devTick = null;
        }
    }

    private static void check(Minecraft mc) {
        mc.getResourceManager().listResources("optifine/cit", id -> id.getPath().endsWith(".properties")).forEach((id, resource) -> {
            Properties p = new Properties();
            try (Reader in = resource.openAsReader()) {
                p.load(in);
            } catch (IOException e) {
                throw new IllegalStateException(id.toString(), e);
            }
            String name = p.getProperty("nbt.display.Name"), enchantments = p.getProperty("enchantments");
            if (name == null && enchantments == null || p.keySet().stream().anyMatch(k -> k.toString().startsWith("nbt.Stored"))) {
                LINES.add(id.getPath() + ": skipped");
                return;
            }
            String text = name == null ? null : name.replaceFirst("^i?pattern:", "").replace("*", "");
            boolean first = true;
            for (String item : p.getProperty("items", p.getProperty("matchItems", "")).trim().split("\\s+")) {
                item = item.replace("minecraft:", "");
                if (!BuiltInRegistries.ITEM.containsKey(Mc.id(item))) continue;
                String level = p.getProperty("enchantmentLevels", "1").replaceAll("\\D.*", "");
                String nbt = text != null ? Dev.nameTag(text)
                        : "{StoredEnchantments:[{id:\"minecraft:" + enchantments.trim().split("\\s+")[0].replace("minecraft:", "") + "\",lvl:" + level + "s}]}";
                ItemStack stack = Dev.stack(item, nbt);
                BakedModel m = CitManager.itemModel(stack, null, null, 0);
                if (m == null) bad++;
                LINES.add(id.getPath() + " " + item + ": " + (m == null ? "FAIL not replaced" : describe(m)));
                if (first) SHOWN.add(stack);
                first = false;
            }
        });
        LINES.sort(null);
        try {
            Files.write(mc.gameDirectory.toPath().resolve("packcheck.txt"), LINES);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        FreshCIT.LOG.info("[selftest] {} pack check: {} items, {} not replaced", bad == 0 ? "PASS" : "FAIL", LINES.size(), bad);
    }

    /** Number of faces and the textures on them. */
    private static String describe(BakedModel m) {
        Set<String> textures = new TreeSet<>();
        int faces = 0;
        List<Direction> sides = new ArrayList<>(List.of(Direction.values()));
        sides.add(null);
        for (Direction side : sides)
            for (BakedQuad q : m.getQuads(null, side, RandomSource.create(42L))) {
                faces++;
                textures.add(q.getSprite().contents().name().toString());
            }
        return faces + " faces " + textures;
    }

    private static final class Page extends Screen {
        Page() {
            super(Component.empty());
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            g.fill(0, 0, width, height, 0xFF606060);
            for (int i = page * PER_PAGE; i < Math.min(SHOWN.size(), (page + 1) * PER_PAGE); i++)
                g.renderItem(SHOWN.get(i), 4 + i % PER_PAGE % 24 * 17, 4 + i % PER_PAGE / 24 * 17);
        }
    }
}
