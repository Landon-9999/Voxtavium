/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import net.irisshaders.iris.IrisCommon;
import net.minecraft.client.resources.I18n;
import org.taumc.celeritas.CeleritasVintage;
import net.minecraft.util.text.TextFormatting;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.WarningIcon;
import org.taumc.celeritas.impl.shaderpack.ShaderPackBlacklist;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class ShaderPackSelectionFrame extends AbstractFrame {
    private static final int PACK_ROW_HEIGHT = 18;
    private static final FlatButtonWidget.Style PACK_ROW_STYLE = FlatButtonWidget.Style.defaults();

    static {
        PACK_ROW_STYLE.bgDefault = 0;
        PACK_ROW_STYLE.bgDisabled = 0;
    }

    private record Pack(String name, String displayName, String tooltip, String blockedReason, String warningReason) { }
    private final ShaderOptionsMenu menu;
    private final List<Pack> packs = new ArrayList<>();
    private String hoveredTooltip;
    private int tooltipMouseY;
    private final Consumer<GuiGraphics> tooltipRenderer = this::renderPackTooltip;

    public ShaderPackSelectionFrame(Dim2i dim, ShaderOptionsMenu menu) {
        super(dim, false);
        this.menu = menu;
        this.scan();
        this.buildFrame();
    }

    private void scan() {
        this.packs.clear();
        Path directory = IrisCommon.getShaderpacksDirectory();
        boolean bypass = CeleritasVintage.options().advanced.allowIncompatibleShaderPacks;
        try {
            Files.createDirectories(directory);
            try (Stream<Path> files = Files.list(directory)) {
                files.filter(IrisCommon::isValidShaderpack)
                        .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                        .forEach(path -> {
                            String blockedReason = null;
                            String warningReason = null;
                            try {
                                String reason = ShaderPackBlacklist.getPackBlockReason(path)
                                        .map(I18n::format).orElse(null);
                                if (reason != null) {
                                    if (bypass) {
                                        warningReason = ShaderOptionsMenu.text("incompatible_override_warning", reason)
                                                .getUnformattedText();
                                    } else {
                                        blockedReason = reason;
                                    }
                                }
                            } catch (IOException e) {
                                if (!bypass) blockedReason = ShaderOptionsMenu.text("inspection_failed").getUnformattedText();
                                IRIS_LOGGER.warn("Could not check shader pack compatibility: {}", path, e);
                            }
                            String name = path.getFileName().toString();
                            String tooltip = ShaderOptionsMenu.text("filename", name).getUnformattedText();
                            if (warningReason != null) tooltip += "\n" + TextFormatting.GOLD + warningReason;
                            else if (blockedReason != null) tooltip += "\n" + TextFormatting.GOLD + blockedReason;
                            this.packs.add(new Pack(name, ShaderPackNames.displayName(name), tooltip,
                                    blockedReason, warningReason));
                        });
            }
        } catch (IOException | SecurityException e) {
            IRIS_LOGGER.error("Failed to scan shaderpacks directory!", e);
            this.menu.showStatus("scan_failed");
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        int toggleWidth = (this.dim.width() - 4) / 2;
        FlatButtonWidget toggle = new FlatButtonWidget(new Dim2i(this.dim.x(), this.dim.y(), toggleWidth, 18),
                ShaderOptionsMenu.text(this.menu.shadersEnabled() ? "enabled_selector" : "disabled_selector"),
                () -> this.menu.setShadersEnabled(!this.menu.shadersEnabled()));
        boolean canToggle = this.menu.shadersEnabled();
        for (Pack pack : this.packs) {
            if (Objects.equals(pack.name, this.menu.selectedPack()) && pack.blockedReason == null) {
                canToggle = true;
                break;
            }
        }
        toggle.setEnabled(canToggle);
        this.children.add(toggle);
        Dim2i nameDim = new Dim2i(this.dim.x() + toggleWidth + 4, this.dim.y(), this.dim.width() - toggleWidth - 4, 18);
        String selectedName = this.menu.selectedPack();
        String name = selectedName == null ? ShaderOptionsMenu.text("no_pack_selected").getUnformattedText()
                : ShaderPackNames.displayName(selectedName);
        String tooltip = selectedName == null ? null
                : ShaderOptionsMenu.text("filename", selectedName).getUnformattedText();
        String caption = this.font.trimStringToWidth(name, Math.max(0, nameDim.width() - 20));
        this.children.add(new AbstractWidget() {
            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                this.drawRect(graphics, nameDim.x(), nameDim.y(), nameDim.getLimitX(), nameDim.getLimitY(), 0x90000000);
                this.drawString(graphics, caption, nameDim.x() + 10, nameDim.getCenterY() - 4, 0xFFFFFFFF);
                if (tooltip != null && nameDim.containsCursor(mouseX, mouseY)) hoveredTooltip = tooltip;
            }
        });
        Dim2i viewport = new Dim2i(this.dim.x(), this.dim.y() + 22, this.dim.width(),
                Math.max(18, this.dim.height() - 22 - this.menu.footerSpace(this.dim.width())));
        int contentHeight = Math.max(viewport.height(), this.packs.size() * PACK_ROW_HEIGHT);
        var scrollOffset = this.menu.packScrollOffset();
        scrollOffset.set(Math.clamp(scrollOffset.get(), 0, contentHeight - viewport.height()));
        this.children.add(ScrollableFrame.createBuilder().setDimension(viewport)
                .setFrame(new PackListFrame(viewport.withHeight(contentHeight), viewport.height()))
                .setScrollBarGap(MenuHeaderLayout.PANE_GAP)
                .setVerticalScrollBarOffset(scrollOffset).build());
        super.buildFrame();
    }

    private FlatButtonWidget createPackButton(Dim2i dim, Pack pack) {
        boolean selected = Objects.equals(pack.name, this.menu.selectedPack());
        String shown = pack.blockedReason == null ? pack.displayName
                : ShaderOptionsMenu.text("blocked_pack", pack.displayName).getUnformattedText();
        boolean warned = pack.warningReason != null;
        String trimmed = this.font.trimStringToWidth(selected ? TextFormatting.BOLD + shown : shown,
                Math.max(0, dim.width() - 20 - (warned ? WarningIcon.SIZE + 4 : 0)));
        var caption = ComponentUtil.literal(selected ? trimmed.substring(Math.min(2, trimmed.length())) : trimmed);
        caption.getStyle().setBold(selected);
        if (warned) caption.getStyle().setColor(TextFormatting.GOLD);
        FlatButtonWidget button = new FlatButtonWidget(dim, caption, () -> this.menu.selectPack(pack.name)) {
            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                if (warned) {
                    WarningIcon.draw(graphics, x, this.dim.y() + (this.dim.height() - WarningIcon.SIZE) / 2);
                    x += WarningIcon.SIZE + 4;
                }
                super.drawLabel(graphics, x, y, color);
            }

            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                if (this.isMouseOver(mouseX, mouseY)) {
                    ShaderPackSelectionFrame.this.hoveredTooltip = pack.tooltip;
                }
            }
        };
        button.setEnabled(pack.blockedReason == null);
        button.setSelected(selected);
        button.setLeftAligned(true);
        return button;
    }

    private final class PackListFrame extends AbstractFrame {
        private final int viewportHeight;

        PackListFrame(Dim2i dim, int viewportHeight) {
            super(dim, false);
            this.viewportHeight = viewportHeight;
        }

        @Override
        public void buildFrame() {
            this.children.clear();
            this.drawable.clear();
            this.controlElements.clear();
            for (int row = 0; row < packs.size(); row++) {
                Pack pack = packs.get(row);
                FlatButtonWidget button = createPackButton(new Dim2i(this.dim.x(), this.dim.y() + row * PACK_ROW_HEIGHT,
                        this.dim.width(), PACK_ROW_HEIGHT), pack);
                button.setStyle(PACK_ROW_STYLE);
                this.children.add(button);
            }
            super.buildFrame();
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            this.drawRect(graphics, this.dim.x(), this.dim.y(), this.dim.getLimitX(), this.dim.getLimitY(), 0x90000000);
            int offset = menu.packScrollOffset().get();
            int end = Math.min(this.drawable.size(), (offset + this.viewportHeight + PACK_ROW_HEIGHT - 1) / PACK_ROW_HEIGHT);
            for (int row = offset / PACK_ROW_HEIGHT; row < end; row++) {
                this.drawable.get(row).render(graphics, mouseX, mouseY, delta);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || !this.dim.containsCursor(mouseX, mouseY)) return false;
            double contentY = mouseY + menu.packScrollOffset().get();
            int row = (int) ((contentY - this.dim.y()) / PACK_ROW_HEIGHT);
            if (row >= 0 && row < this.children.size()) {
                this.children.get(row).mouseClicked(mouseX, contentY, button);
            }
            return true;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        this.hoveredTooltip = null;
        super.render(graphics, mouseX, mouseY, delta);
        if (this.hoveredTooltip != null) {
            this.tooltipMouseY = mouseY;
            graphics.deferTooltip(this.tooltipRenderer);
        }
    }

    private void renderPackTooltip(GuiGraphics graphics) {
        var lines = this.font.listFormattedStringToWidth(this.hoveredTooltip, Math.max(1, this.dim.width() - 12));
        int top = Math.min(this.tooltipMouseY + 12, this.dim.getLimitY() - lines.size() * 12);
        this.drawRect(graphics, this.dim.x(), top, this.dim.getLimitX(), top + lines.size() * 12, 0xF0000000);
        this.drawBorder(graphics, this.dim.x(), top, this.dim.getLimitX(), top + lines.size() * 12, DefaultColors.ELEMENT_ACTIVATED);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(this.font, lines.get(i), this.dim.x() + 4, top + i * 12 + 2, 0xFFFFFF);
        }
    }



    public void refreshPacks() {
        this.menu.clearStatus();
        this.scan();
        this.buildFrame();
    }

    public void openFolder() {
        this.menu.clearStatus();
        try {
            Path directory = IrisCommon.getShaderpacksDirectory();
            Files.createDirectories(directory);
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                this.menu.showStatus("folder_unsupported");
                return;
            }
            Desktop.getDesktop().open(directory.toFile());
        } catch (IOException | UnsupportedOperationException | SecurityException e) {
            IRIS_LOGGER.error("Failed to open shaderpacks directory!", e);
            this.menu.showStatus("folder_failed");
        }
    }
}
