package org.taumc.celeritas.impl.gui.frame;

import java.util.concurrent.atomic.AtomicReference;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.api.options.control.ControlElement;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.frame.components.ScrollBarComponent;
import org.taumc.celeritas.impl.util.Dim2i;

public class ScrollableFrame extends AbstractFrame {
    private static final int SCROLL_BAR_WIDTH = 10;
    protected final Dim2i frameOrigin;
    protected final AbstractFrame frame;
    private boolean canScrollHorizontal;
    private boolean canScrollVertical;
    private Dim2i viewPortDimension = null;
    private ScrollBarComponent verticalScrollBar = null;
    private ScrollBarComponent horizontalScrollBar = null;
    private final int scrollBarGap;

    public ScrollableFrame(Dim2i dim, AbstractFrame frame, boolean renderOutline, AtomicReference<Integer> verticalScrollBarOffset, AtomicReference<Integer> horizontalScrollBarOffset, int scrollBarGap) {
        super(dim, renderOutline);
        this.frame = frame;
        this.scrollBarGap = scrollBarGap;
        this.frameOrigin = new Dim2i(frame.dim.x(), frame.dim.y(), 0, 0);
        this.setupFrame(verticalScrollBarOffset, horizontalScrollBarOffset);
        this.buildFrame();
    }

    public static Builder createBuilder() {
        return new Builder();
    }

    public AbstractFrame getContentFrame() {
        return this.frame;
    }

    public Dim2i getViewportDimension() {
        return this.viewPortDimension == null ? this.dim : this.viewPortDimension;
    }

    public int getVerticalScrollOffset() {
        return this.verticalScrollBar == null ? 0 : this.verticalScrollBar.getOffset();
    }

    public int getHorizontalScrollOffset() {
        return this.horizontalScrollBar == null ? 0 : this.horizontalScrollBar.getOffset();
    }

    public void setVerticalScrollOffset(int offset) {
        if (this.verticalScrollBar != null) this.verticalScrollBar.setOffset(offset);
    }

    private static Dim2i viewportDimensions(Dim2i dim, boolean horizontal, boolean vertical, int gap) {
        int reserved = SCROLL_BAR_WIDTH + gap;
        return new Dim2i(dim.x(), dim.y(), dim.width() - (vertical ? reserved : 0),
                dim.height() - (horizontal ? reserved : 0));
    }

    private static Dim2i scrollBarDimensions(Dim2i viewport, boolean horizontal, int gap) {
        return horizontal
                ? new Dim2i(viewport.x(), viewport.getLimitY() + gap, viewport.width(), SCROLL_BAR_WIDTH)
                : new Dim2i(viewport.getLimitX() + gap, viewport.y(), SCROLL_BAR_WIDTH, viewport.height());
    }

    public void setupFrame(AtomicReference<Integer> verticalScrollBarOffset, AtomicReference<Integer> horizontalScrollBarOffset) {
        int maxWidth = 0;
        int maxHeight = 0;
        if (!this.dim.canFitDimension(this.frame.dim)) {
            if (this.dim.getLimitX() < this.frame.dim.getLimitX()) {
                int value = this.frame.dim.x() - this.dim.x() + this.frame.dim.width();
                if (maxWidth < value) {
                    maxWidth = value;
                }
            }
            if (this.dim.getLimitY() < this.frame.dim.getLimitY()) {
                int value = this.frame.dim.y() - this.dim.y() + this.frame.dim.height();
                if (maxHeight < value) {
                    maxHeight = value;
                }
            }
        }

        if (maxWidth > 0) {
            this.canScrollHorizontal = true;
        }
        if (maxHeight > 0) {
            this.canScrollVertical = true;
        }

        if (this.canScrollHorizontal || this.canScrollVertical) {
            this.viewPortDimension = viewportDimensions(this.dim, this.canScrollHorizontal, this.canScrollVertical, this.scrollBarGap);
            int reserved = SCROLL_BAR_WIDTH + this.scrollBarGap;
            if (!this.canScrollVertical) {
                this.frame.dim = this.frame.dim.withHeight(this.frame.dim.height() - reserved); // FIXME don't mutate
            } else if (!this.canScrollHorizontal) {
                this.frame.dim = this.frame.dim.withWidth(this.frame.dim.width() - reserved); // FIXME don't mutate
            }
        }

        if (this.canScrollHorizontal) {
            this.horizontalScrollBar = new ScrollBarComponent(scrollBarDimensions(this.viewPortDimension, true, this.scrollBarGap), ScrollBarComponent.Mode.HORIZONTAL, this.frame.dim.width(), this.viewPortDimension.width(), horizontalScrollBarOffset::set);
            this.horizontalScrollBar.setOffset(horizontalScrollBarOffset.get());
        } else {
            horizontalScrollBarOffset.set(0);
        }
        if (this.canScrollVertical) {
            this.verticalScrollBar = new ScrollBarComponent(scrollBarDimensions(this.viewPortDimension, false, this.scrollBarGap), ScrollBarComponent.Mode.VERTICAL, this.frame.dim.height(), this.viewPortDimension.height(), verticalScrollBarOffset::set, this.viewPortDimension);
            this.verticalScrollBar.setOffset(verticalScrollBarOffset.get());
        } else {
            verticalScrollBarOffset.set(0);
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();

        if (this.canScrollHorizontal) {
            this.horizontalScrollBar.updateThumbPosition();
        }

        if (this.canScrollVertical) {
            this.verticalScrollBar.updateThumbPosition();
        }

        this.frame.buildFrame();
        this.children.add(this.frame);
        super.buildFrame();

        // fixme: Ridiculous hack to snap to focused element
        // for the meanwhile this works until a proper solution is implemented.
        // this shouldn't be hardcoded into scrollable frame
        this.frame.registerFocusListener(element -> {
            if (element instanceof ControlElement<?> controlElement && this.canScrollVertical) {
                Dim2i dim = controlElement.getDimensions();
                int inputOffset = this.verticalScrollBar.getOffset();
                int elementTop = dim.y() - inputOffset;
                int elementBottom = dim.getLimitY() - inputOffset;
                if (elementTop <= this.viewPortDimension.y()) {
                    inputOffset += elementTop - this.viewPortDimension.y();
                } else if (elementBottom >= this.viewPortDimension.getLimitY()) {
                    inputOffset += elementBottom - this.viewPortDimension.getLimitY();
                }
                this.verticalScrollBar.setOffset(inputOffset);
            }
        });
    }

    private double applyOffset(ScrollBarComponent component, double coord, boolean negate) {
        if(component == null) {
            return coord;
        } else {
            return coord + (component.getOffset() * (negate ? -1 : 1));
        }
    }

    @Override
    public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
        if (!this.canScrollHorizontal && !this.canScrollVertical) {
            super.render(drawContext, mouseX, mouseY, delta);
        } else {
            if (this.renderOutline) {
                this.drawBorder(drawContext, this.dim.x(), this.dim.y(), this.dim.getLimitX(), this.dim.getLimitY(), -5592406);
            }

            boolean mouseInViewport = this.viewPortDimension.containsCursor(mouseX, mouseY);
            drawContext.enableScissor(this.viewPortDimension.x(), this.viewPortDimension.y(), this.viewPortDimension.getLimitX(), this.viewPortDimension.getLimitY());
            GL11.glPushMatrix();
            GL11.glTranslatef((float)this.applyOffset(this.horizontalScrollBar, 0.0F, true), (float)this.applyOffset(this.verticalScrollBar, 0.0F, true), 0.0F);
            super.render(drawContext, mouseInViewport ? (int)this.applyOffset(this.horizontalScrollBar, mouseX, false) : -1, mouseInViewport ? (int)this.applyOffset(this.verticalScrollBar, mouseY, false) : -1, delta);
            GL11.glPopMatrix();
            drawContext.disableScissor();
        }

        if (this.canScrollHorizontal) {
            this.horizontalScrollBar.render(drawContext, mouseX, mouseY, delta);
        }

        if (this.canScrollVertical) {
            this.verticalScrollBar.render(drawContext, mouseX, mouseY, delta);
        }

    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return this.canScrollHorizontal && this.horizontalScrollBar.mouseClicked(mouseX, mouseY, button) || this.canScrollVertical && this.verticalScrollBar.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(this.applyOffset(this.horizontalScrollBar, mouseX, false), this.applyOffset(this.verticalScrollBar, mouseY, false), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return this.canScrollHorizontal && this.horizontalScrollBar.mouseDragged(mouseX, mouseY, button, deltaX, deltaY) || this.canScrollVertical && this.verticalScrollBar.mouseDragged(mouseX, mouseY, button, deltaX, deltaY) || super.mouseDragged(this.applyOffset(this.horizontalScrollBar, mouseX, false), this.applyOffset(this.verticalScrollBar, mouseY, false), button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return this.canScrollHorizontal && this.horizontalScrollBar.mouseReleased(mouseX, mouseY, button) || this.canScrollVertical && this.verticalScrollBar.mouseReleased(mouseX, mouseY, button) || super.mouseReleased(this.applyOffset(this.horizontalScrollBar, mouseX, false), this.applyOffset(this.verticalScrollBar, mouseY, false), button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
        return this.canScrollHorizontal && this.horizontalScrollBar.mouseScrolled(mouseX, mouseY, verticalAmount) || this.canScrollVertical && this.verticalScrollBar.mouseScrolled(mouseX, mouseY, verticalAmount) || super.mouseScrolled(this.applyOffset(this.horizontalScrollBar, mouseX, false), this.applyOffset(this.verticalScrollBar, mouseY, false), verticalAmount);
    }

    public static class Builder {
        private boolean renderOutline = false;
        private Dim2i dim = null;
        private AbstractFrame frame = null;
        private AtomicReference<Integer> verticalScrollBarOffset = new AtomicReference(0);
        private AtomicReference<Integer> horizontalScrollBarOffset = new AtomicReference(0);
        private int scrollBarGap = 1;

        public Builder setDimension(Dim2i dim) {
            this.dim = dim;
            return this;
        }

        public Builder shouldRenderOutline(boolean state) {
            this.renderOutline = state;
            return this;
        }

        public Builder setVerticalScrollBarOffset(AtomicReference<Integer> verticalScrollBarOffset) {
            this.verticalScrollBarOffset = verticalScrollBarOffset;
            return this;
        }

        public Builder setHorizontalScrollBarOffset(AtomicReference<Integer> horizontalScrollBarOffset) {
            this.horizontalScrollBarOffset = horizontalScrollBarOffset;
            return this;
        }

        public Builder setScrollBarGap(int gap) {
            this.scrollBarGap = gap;
            return this;
        }

        public Builder setFrame(AbstractFrame frame) {
            this.frame = frame;
            return this;
        }

        public ScrollableFrame build() {
            return new ScrollableFrame(this.dim, this.frame, this.renderOutline, this.verticalScrollBarOffset, this.horizontalScrollBarOffset, this.scrollBarGap);
        }
    }
}
