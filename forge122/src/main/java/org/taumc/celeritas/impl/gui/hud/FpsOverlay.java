package org.taumc.celeritas.impl.gui.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.world.World;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.gui.SodiumGameOptions.FpsOverlayMode;

public final class FpsOverlay {
    private static final FpsFrameStatistics STATISTICS = new FpsFrameStatistics();
    private static String text;
    private static World sampledWorld;
    private static int refreshInterval;
    private static FpsOverlayMode cachedMode;
    private static int textWidth;

    private FpsOverlay() {
    }

    public static void onFrame(Minecraft client) {
        var settings = CeleritasVintage.options().overlay;
        if (settings.fpsMode == FpsOverlayMode.OFF || client.world == null || client.isGamePaused()) {
            if (sampledWorld != null) {
                sampledWorld = null;
                STATISTICS.reset();
                cachedMode = null;
            }
            return;
        }

        if (sampledWorld != client.world || refreshInterval != settings.refreshInterval) {
            STATISTICS.reset();
            sampledWorld = client.world;
            refreshInterval = settings.refreshInterval;
            cachedMode = null;
        }
        if (STATISTICS.recordFrame(System.nanoTime(), refreshInterval)) {
            cachedMode = null;
        }
    }

    public static void render(Minecraft client, ScaledResolution resolution) {
        var settings = CeleritasVintage.options().overlay;
        if (settings.fpsMode == FpsOverlayMode.OFF || client.world == null || sampledWorld != client.world
                || client.gameSettings.hideGUI || client.gameSettings.showDebugInfo || client.isGamePaused()) {
            return;
        }

        FontRenderer font = client.fontRenderer;
        if (cachedMode != settings.fpsMode) {
            String fps = STATISTICS.hasSample() ? Integer.toString(STATISTICS.framesPerSecond()) : "--";
            text = settings.fpsMode == FpsOverlayMode.DETAILED
                    ? I18n.format("celeritas.overlay.fps_detailed", fps,
                            STATISTICS.hasSample() ? milliseconds(STATISTICS.averageFrameTime()) : "--",
                            STATISTICS.hasSample() ? milliseconds(STATISTICS.minimumFrameTime()) : "--",
                            STATISTICS.hasSample() ? milliseconds(STATISTICS.maximumFrameTime()) : "--")
                    : I18n.format("celeritas.overlay.fps", fps);
            textWidth = font.getStringWidth(text);
            cachedMode = settings.fpsMode;
        }

        int width = textWidth;
        int height = font.FONT_HEIGHT;
        float scale = settings.scale / 100.0f;
        int x = settings.fpsPosition.x(resolution.getScaledWidth(), (int) Math.ceil(width * scale));
        int y = settings.fpsPosition.y(resolution.getScaledHeight(), (int) Math.ceil(height * scale));

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, 0);
            GlStateManager.scale(scale, scale, 1.0f);
            if (settings.background) {
                Gui.drawRect(0, 0, width, height, 0x90000000);
            }
            font.drawString(text, 0, 0, 0xFFFFFF);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        }
    }

    private static String milliseconds(long nanos) {
        long tenths = (nanos + 50_000L) / 100_000L;
        return tenths / 10 + "." + tenths % 10;
    }
}
