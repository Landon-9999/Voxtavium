package org.taumc.celeritas.impl.gui;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.util.ResourceLocationUtil;

public enum MenuIcons {
    MONITOR,
    IMAGE,
    SPEED_FAST,
    SUN,
    PACKAGE,
    SLIDERS,
    LAYOUT,
    CHART,
    LIGHTBULB,
    GRID,
    EYE_OFF,
    CPU,
    FOLDER,
    SETTINGS,
    BUG,
    CODE,
    ZAP,
    INFO,
    BOOK,
    DISCORD,
    ZOOM,
    WINDOW,
    DOWNLOAD,
    GLOBE,
    CLOUD,
    STAR,
    STAR_FILLED,
    ARROW_UP,
    ARROW_DOWN,
    BLOCKS;

    public static final int SIZE = 12;
    private static final int COLUMNS = 8;
    private static final int ATLAS_WIDTH = COLUMNS * SIZE;
    private static final int ATLAS_HEIGHT = 4 * SIZE;
    private static final ResourceLocation ATLAS = ResourceLocationUtil.make("celeritas", "textures/gui/menu_icons.png");
    private final int u = this.ordinal() % COLUMNS * SIZE;
    private final int v = this.ordinal() / COLUMNS * SIZE;

    public static MenuIcons forPage(OptionIdentifier<?> id) {
        if (id.getModId().equals("zume")) return ZOOM;
        if (id.getModId().equals("fbp")) return BLOCKS;
        if (!id.getModId().equals("celeritas")) return PACKAGE;
        return switch (id.getPath()) {
            case "quick_access" -> STAR_FILLED;
            case "general" -> MONITOR;
            case "quality" -> IMAGE;
            case "performance" -> SPEED_FAST;
            case "experimental", "shader_globals" -> SLIDERS;
            case "shader_pack_selection" -> FOLDER;
            case "shader_pack_settings" -> SETTINGS;
            default -> PACKAGE;
        };
    }

    public static MenuIcons forGroup(OptionGroup group) {
        if (group.getId().getModId().equals("zume")) return ZOOM;
        if (!group.getId().getModId().equals("celeritas") && !group.getId().getModId().equals("minecraft")) return SLIDERS;
        return switch (group.getId().getPath()) {
            case "window" -> WINDOW;
            case "indicators" -> LAYOUT;
            case "graphics" -> GLOBE;
            case "details" -> CLOUD;
            case "lighting" -> LIGHTBULB;
            case "resource_pack_compatibility" -> PACKAGE;
            case "fps_overlay" -> CHART;
            case "chunk_updates" -> GRID;
            case "experimental_rendering" -> BUG;
            case "rendering_culling" -> EYE_OFF;
            case "rendering_optimizations" -> ZAP;
            case "cpu_saving" -> CPU;
            case "shader_optimizations", "mod_compatibility" -> CODE;
            case "zume_behavior", "zume_third_person" -> ZOOM;
            case "zume_camera" -> LAYOUT;
            case "zume_advanced" -> SLIDERS;
            default -> SLIDERS;
        };
    }

    public void draw(GuiGraphics graphics, int x, int y, int color) {
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color((color >> 16 & 255) / 255.0f, (color >> 8 & 255) / 255.0f,
                (color & 255) / 255.0f, (color >>> 24) / 255.0f);
        graphics.blit(ATLAS, x, y, this.u, this.v, SIZE, SIZE, ATLAS_WIDTH, ATLAS_HEIGHT);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        GlStateManager.disableBlend();
    }
}
