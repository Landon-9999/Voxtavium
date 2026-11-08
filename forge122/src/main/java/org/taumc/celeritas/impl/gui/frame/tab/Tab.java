package org.taumc.celeritas.impl.gui.frame.tab;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.gui.MenuHeaderLayout;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.OptionPageFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;
import org.taumc.celeritas.impl.util.PlatformUtil;

public record Tab<T extends AbstractFrame>(OptionIdentifier<Void> id, ITextComponent title, Supplier<Boolean> onSelectFunction,
        Supplier<Boolean> available, Supplier<Boolean> selectable, Supplier<ITextComponent> unavailableReason, Function<Dim2i, T> frameFunction,
        OptionPage page) {
    static ITextComponent idComponent(String namespace) {
        ITextComponent title = switch (namespace) {
            case "celeritas_shaders" -> ComponentUtil.translatable("celeritas.shaders.section");
            case "celeritas_addons" -> ComponentUtil.translatable("celeritas.options.pages.addons");
            default -> ComponentUtil.literal(PlatformUtil.getModName(namespace));
        };
        return title.setStyle((new Style()).setBold(true));
    }

    public static Tab.Builder<?> createBuilder() {
        return new Tab.Builder<>();
    }

    public Function<Dim2i, T> getFrameFunction() {
        return this.frameFunction;
    }

    public boolean isAvailable() { return this.available.get(); }

    public boolean isSelectable() { return this.isAvailable() && this.selectable.get(); }

    public static class Builder<T extends AbstractFrame> {
        private ITextComponent title;
        private OptionIdentifier<Void> id;
        private Function<Dim2i, T> frameFunction = (d) -> null;
        private Supplier<Boolean> onSelectFunction = () -> true;
        private Supplier<Boolean> available = () -> true;
        private Supplier<Boolean> selectable = () -> true;
        private Supplier<ITextComponent> unavailableReason = () -> null;
        private OptionPage page;

        public Builder<T> setTitle(ITextComponent title) {
            this.title = title;
            return this;
        }

        public Builder<T> setFrameFunction(Function<Dim2i, T> frameFunction) {
            this.frameFunction = frameFunction;
            return this;
        }

        public Builder<T> setOnSelectFunction(Supplier<Boolean> onSelectFunction) {
            this.onSelectFunction = onSelectFunction;
            return this;
        }

        public Builder<T> setAvailable(Supplier<Boolean> available) {
            this.available = available;
            return this;
        }
        public Builder<T> setSelectable(Supplier<Boolean> selectable) {
            this.selectable = selectable;
            return this;
        }
        public Builder<T> setUnavailableReason(Supplier<ITextComponent> reason) {
            this.unavailableReason = reason;
            return this;
        }


        public Builder<T> setId(OptionIdentifier<Void> id) {
            this.id = id;
            return this;
        }

        public Tab<T> build() {
            return new Tab<T>(this.id, this.title, this.onSelectFunction, this.available, this.selectable, this.unavailableReason,
                    this.frameFunction, this.page);
        }

        public Tab<ScrollableFrame> from(OptionPage page, Predicate<Option<?>> optionFilter, AtomicReference<Integer> verticalScrollBarOffset) {
            Function<Dim2i, ScrollableFrame> frameFunction = (dim2i) -> ScrollableFrame.createBuilder().setDimension(dim2i)
                    .setFrame(OptionPageFrame.createBuilder().setDimension(new Dim2i(dim2i.x(), dim2i.y(), dim2i.width(), dim2i.height())).setOptionPage(page).setOptionFilter(optionFilter).build())
                    .setScrollBarGap(MenuHeaderLayout.PANE_GAP).setVerticalScrollBarOffset(verticalScrollBarOffset).build();
            Builder<ScrollableFrame> builder = new Builder<>();
            builder.page = page;
            builder.onSelectFunction = this.onSelectFunction;
            builder.available = this.available;
            builder.selectable = this.selectable;
            builder.unavailableReason = this.unavailableReason;
            return builder.setTitle(page.getName()).setId(page.getId()).setFrameFunction(frameFunction).build();
        }
    }
}
