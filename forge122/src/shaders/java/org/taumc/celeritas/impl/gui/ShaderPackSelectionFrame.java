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
    private static final String SHADER_DOWNLOAD_URL = "https://www.curseforge.com/minecraft/search?class=shaders"
            + "&version=1.12.2,1.16.5";
    private static final FlatButtonWidget.Style PACK_ROW_STYLE = FlatButtonWidget.Style.defaults();

    static {
        PACK_ROW_STYLE.bgDefault = 0;
        PACK_ROW_STYLE.bgDisabled = 0;
    }

    private record Pack(String name, String displayName, String tooltip, String blockedReason, String warningReason,
                        boolean available) { }
    private final ShaderOptionsMenu menu;
    private final Consumer<String> openUrl;
    private final List<Pack> packs = new ArrayList<>();
    private boolean noPacks;
    private String hoveredTooltip;
    private int tooltipMouseY;
    private final Consumer<GuiGraphics> tooltipRenderer = this::renderPackTooltip;

    public ShaderPackSelectionFrame(Dim2i dim, ShaderOptionsMenu menu, Consumer<String> openUrl) {
        super(dim, false);
        this.menu = menu;
        this.openUrl = openUrl;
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
                            String reason = warningReason != null ? warningReason : blockedReason;
                            String tooltip = reason == null ? null : TextFormatting.GOLD + reason;
                            this.packs.add(new Pack(name, ShaderPackNames.displayName(name), tooltip,
                                    blockedReason, warningReason, true));
                        });
            }
        } catch (IOException | SecurityException e) {
            IRIS_LOGGER.error("Failed to scan shaderpacks directory!", e);
            this.menu.showStatus("scan_failed");
        }
        this.noPacks = this.packs.isEmpty();
        String selected = this.menu.selectedPack();
        if ((selected != null || this.menu.shadersEnabled())
                && this.packs.stream().noneMatch(pack -> Objects.equals(pack.name, selected))) {
            String name = selected == null ? ShaderOptionsMenu.text("select_pack").getUnformattedText()
                    : ShaderPackNames.displayName(selected);
            String reason = ShaderOptionsMenu.text(selected == null ? "select_pack" : "missing_pack").getUnformattedText();
            this.packs.add(0, new Pack(selected, name, TextFormatting.GOLD + reason, reason, null, false));
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        int footerSpace = this.menu.footerSpace(this.dim.width());
        int headerHeight = Math.min(ShaderOptionsMenu.STATE_HEADER_HEIGHT,
                Math.max(0, this.dim.height() - footerSpace - PACK_ROW_HEIGHT - 4));
        this.children.add(this.menu.createStateHeader(
                new Dim2i(this.dim.x(), this.dim.y(), this.dim.width(), headerHeight), null));
        int listTop = headerHeight > 0 ? headerHeight + 4 : 0;
        Dim2i viewport = new Dim2i(this.dim.x(), this.dim.y() + listTop, this.dim.width(),
                Math.max(PACK_ROW_HEIGHT, this.dim.height() - listTop - footerSpace));
        int contentHeight = Math.max(viewport.height(), (this.packs.size() + (this.noPacks ? 2 : 0)) * PACK_ROW_HEIGHT);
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
        String pending = this.menu.packPending(pack.name) ? ShaderOptionsMenu.text(
                dim.width() >= 240 ? "pending_apply" : "pending_badge").getUnformattedText() : "";
        pending = this.font.trimStringToWidth(pending, Math.max(0, (dim.width() - 20) / 2));
        String pendingCaption = pending;
        int pendingWidth = pending.isEmpty() ? 0 : this.font.getStringWidth(pending) + 10;
        String pendingTooltip = pending.isEmpty() ? null
                : TextFormatting.GOLD + ShaderOptionsMenu.text("pending_apply").getUnformattedText();
        String tooltip = pack.tooltip == null ? pendingTooltip
                : pendingTooltip == null ? pack.tooltip : pack.tooltip + "\n" + pendingTooltip;
        String trimmed = this.font.trimStringToWidth(selected ? TextFormatting.BOLD + shown : shown,
                Math.max(0, dim.width() - 20 - pendingWidth - (warned ? WarningIcon.SIZE + 4 : 0)));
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
                if (!pendingCaption.isEmpty()) {
                    this.drawString(graphics, pendingCaption, this.dim.getLimitX() - pendingWidth, y, 0xFFFFAA00);
                }
            }

            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                if (this.isMouseOver(mouseX, mouseY)) {
                    ShaderPackSelectionFrame.this.hoveredTooltip = tooltip;
                }
            }
        };
        button.setEnabled(pack.blockedReason == null);
        button.setLeftAligned(true);
        return button;
    }

    private FlatButtonWidget createIconButton(Dim2i dim, MenuIcons icon, String tooltip, Runnable action,
                                              boolean enabled, int iconColor) {
        FlatButtonWidget button = new FlatButtonWidget(dim, ComponentUtil.empty(), action) {
            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                if (this.dim.width() < MenuIcons.SIZE) return;
                icon.draw(graphics, this.dim.getCenterX() - MenuIcons.SIZE / 2,
                        this.dim.getCenterY() - MenuIcons.SIZE / 2, enabled ? iconColor : 0xFF777777);
            }

            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                if (this.isMouseOver(mouseX, mouseY)) ShaderPackSelectionFrame.this.hoveredTooltip = tooltip;
            }
        };
        button.setStyle(PACK_ROW_STYLE);
        button.setEnabled(enabled);
        return button;
    }

    private FlatButtonWidget createCheckboxButton(Dim2i dim, boolean checked, String tooltip, Runnable action,
                                                  boolean enabled, int checkboxColor) {
        FlatButtonWidget button = new FlatButtonWidget(dim, ComponentUtil.empty(), action) {
            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                if (this.dim.width() < CHECKBOX_SIZE) return;
                this.drawCheckbox(graphics, this.dim.getCenterX() - CHECKBOX_SIZE / 2,
                        this.dim.getCenterY() - CHECKBOX_SIZE / 2, checked, enabled ? checkboxColor : 0xFF777777);
            }

            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                if (this.isMouseOver(mouseX, mouseY)) ShaderPackSelectionFrame.this.hoveredTooltip = tooltip;
            }
        };
        button.setStyle(PACK_ROW_STYLE);
        button.setEnabled(enabled);
        return button;
    }

    private final class PackRowFrame extends AbstractFrame {
        private final boolean selected;
        private final boolean pending;

        PackRowFrame(Dim2i dim, Pack pack) {
            super(dim, false);
            this.selected = Objects.equals(pack.name, menu.selectedPack());
            this.pending = menu.packPending(pack.name);
            int actionWidth = Math.min(PACK_ROW_HEIGHT, Math.max(0, dim.width() / 2));
            int labelWidth = dim.width() - actionWidth * 2;
            FlatButtonWidget label = createPackButton(new Dim2i(dim.x(), dim.y(), labelWidth, PACK_ROW_HEIGHT), pack);
            label.setStyle(PACK_ROW_STYLE);
            this.children.add(label);
            boolean canConfigure = pack.available;
            String settingsTooltip = canConfigure
                    ? ShaderOptionsMenu.text("open_pack_settings", pack.displayName).getUnformattedText() : pack.tooltip;
            this.children.add(createIconButton(new Dim2i(dim.x() + labelWidth, dim.y(), actionWidth, PACK_ROW_HEIGHT),
                    MenuIcons.SETTINGS, settingsTooltip,
                    () -> menu.openPackSettings(pack.name), canConfigure,
                    menu.packSettingsPending(pack.name) ? 0xFFFFAA00 : 0xFFFFFFFF));
            boolean checked = this.selected && menu.shadersEnabled();
            String checkboxTooltip = pack.blockedReason != null && !checked ? pack.tooltip
                    : ShaderOptionsMenu.text(checked ? "disable_pack" : "enable_pack", pack.displayName).getUnformattedText();
            int checkboxColor = this.selected && menu.selectionPending() ? 0xFFFFAA00
                    : checked && pack.name != null && pack.name.equals(menu.loadedPackName())
                            ? DefaultColors.ELEMENT_ACTIVATED : 0xFFFFFFFF;
            this.children.add(createCheckboxButton(new Dim2i(dim.getLimitX() - actionWidth, dim.y(), actionWidth, PACK_ROW_HEIGHT),
                    checked, checkboxTooltip, () -> {
                        if (checked) menu.setShadersEnabled(false);
                        else menu.selectPack(pack.name);
                    }, checked || pack.blockedReason == null, checkboxColor));
            this.buildFrame();
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            if (this.selected || this.pending) {
                this.drawRect(graphics, this.dim.x(), this.dim.y(), this.dim.getLimitX(), this.dim.getLimitY(),
                        this.pending ? 0x90664C24 : 0x90404040);
            }
            super.render(graphics, mouseX, mouseY, delta);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || !this.dim.containsCursor(mouseX, mouseY)) return false;
            for (AbstractWidget child : this.children) {
                if (child.mouseClicked(mouseX, mouseY, button)) return true;
            }
            return true;
        }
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
                this.children.add(new PackRowFrame(new Dim2i(this.dim.x(), this.dim.y() + row * PACK_ROW_HEIGHT,
                        this.dim.width(), PACK_ROW_HEIGHT), packs.get(row)));
            }
            if (noPacks) {
                int y = this.dim.y() + packs.size() * PACK_ROW_HEIGHT;
                String message = this.font.trimStringToWidth(ShaderOptionsMenu.text("no_packs").getUnformattedText(),
                        Math.max(0, this.dim.width() - 12));
                this.children.add(new AbstractWidget() {
                    @Override
                    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                        this.drawString(graphics, message, dim.x() + 6,
                                y + (PACK_ROW_HEIGHT - this.font.FONT_HEIGHT) / 2, 0xFFAAAAAA);
                    }
                });
                String caption = this.font.trimStringToWidth(ShaderOptionsMenu.text("download_packs").getUnformattedText(),
                        Math.max(0, this.dim.width() - 12));
                this.children.add(new FlatButtonWidget(
                        new Dim2i(this.dim.x(), y + PACK_ROW_HEIGHT, this.dim.width(), PACK_ROW_HEIGHT),
                        ComponentUtil.literal(caption), () -> openUrl.accept(SHADER_DOWNLOAD_URL)));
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
            int row = (int) ((mouseY - this.dim.y()) / PACK_ROW_HEIGHT);
            if (row >= 0 && row < this.children.size()) {
                this.children.get(row).mouseClicked(mouseX, mouseY, button);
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
        var lines = split(this.hoveredTooltip, Math.max(1, this.dim.width() - 12));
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
