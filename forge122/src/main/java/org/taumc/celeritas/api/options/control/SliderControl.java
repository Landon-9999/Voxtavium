package org.taumc.celeritas.api.options.control;

import org.apache.commons.lang3.Validate;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.util.Dim2i;

public class SliderControl implements Control<Integer> {
    private final Option<Integer> option;
    private final int min;
    private final int max;
    private final int interval;
    private final ControlValueFormatter mode;

    public SliderControl(Option<Integer> option, int min, int max, int interval, ControlValueFormatter mode) {
        Validate.isTrue(max > min, "The maximum value must be greater than the minimum value");
        Validate.isTrue(interval > 0, "The slider interval must be greater than zero");
        Validate.isTrue((max - min) % interval == 0, "The maximum value must be divisable by the interval");
        Validate.notNull(mode, "The slider mode must not be null");
        this.option = option;
        this.min = min;
        this.max = max;
        this.interval = interval;
        this.mode = mode;
    }

    public ControlElement<Integer> createElement(Dim2i dim) {
        return new Button(this.option, dim, this.min, this.max, this.interval, this.mode);
    }

    public Option<Integer> getOption() {
        return this.option;
    }

    public int getMaxWidth() {
        return 130;
    }

    static int sliderWidth(int rowWidth, int valueLabelWidth) {
        return Math.max(2, Math.min(90, rowWidth - valueLabelWidth - 18));
    }

    private static class Button extends ControlElement<Integer> {
        private static final int THUMB_WIDTH = 2;
        private static final int TRACK_HEIGHT = 1;
        private int sliderWidth;
        private final ControlValueFormatter formatter;
        private final int min;
        private final int max;
        private final int range;
        private final int interval;
        private double thumbPosition;
        private boolean sliderHeld;
        private int valueLabelWidth;

        public Button(Option<Integer> option, Dim2i dim, int min, int max, int interval, ControlValueFormatter formatter) {
            super(option, dim);
            this.min = min;
            this.max = max;
            this.range = max - min;
            this.interval = interval;
            this.thumbPosition = this.getThumbPositionForValue(option.getValue());
            this.formatter = formatter;
            this.sliderWidth = SliderControl.sliderWidth(dim.width(),
                    this.font.getStringWidth(formatter.format(option.getValue()).getFormattedText()));
            this.sliderHeld = false;
        }

        public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
            boolean active = this.option.isAvailable() && (this.dim.containsCursor(mouseX, mouseY) || this.isFocused());
            int value = this.option.getValue();
            if (active) {
                this.thumbPosition = this.getThumbPositionForValue(value);
                value = this.getIntValue();
            }
            String label = this.formatter.format(value).getFormattedText();
            this.valueLabelWidth = this.font.getStringWidth(label);
            if (!this.sliderHeld) {
                this.sliderWidth = SliderControl.sliderWidth(this.dim.width(), this.valueLabelWidth);
            }
            int availableLabelWidth = Math.max(0,
                    this.dim.width() - (active ? this.sliderWidth + 18 : 12));
            if (this.valueLabelWidth > availableLabelWidth) {
                label = this.font.trimStringToWidth(label, availableLabelWidth);
                this.valueLabelWidth = this.font.getStringWidth(label);
            }
            super.render(drawContext, mouseX, mouseY, delta);
            if (!active) {
                this.renderStandaloneValue(drawContext, label);
            } else {
                this.renderSlider(drawContext, label);
            }

        }

        private void renderStandaloneValue(GuiGraphics drawContext, String label) {
            this.drawString(drawContext, label, this.dim.getLimitX() - this.valueLabelWidth - 6,
                    this.dim.getCenterY() - 4, -1);
        }

        /* Voxtavium additions: LGPL-3.0-only. */
        @Override
        protected int getControlWidth() {
            return this.option.isAvailable() && (this.hovered || this.isFocused())
                    ? this.sliderWidth + this.valueLabelWidth + 12
                    : this.valueLabelWidth + 6;
        }

        private void renderSlider(GuiGraphics drawContext, String label) {
            int sliderX = this.dim.getLimitX() - this.sliderWidth - 6;
            int sliderY = this.dim.getCenterY() - 5;
            int sliderWidth = this.sliderWidth;
            int sliderHeight = 10;
            double thumbOffset = Math.clamp((double)(this.getIntValue() - this.min) / (double)this.range * (double)sliderWidth, 0.0F, sliderWidth);
            int thumbX = (int)((double)sliderX + thumbOffset - (double)2.0F);
            int trackY = (int)((double)((float)sliderY + (float)sliderHeight / 2.0F) - (double)0.5F);
            this.drawRect(drawContext, thumbX, sliderY, thumbX + 4, sliderY + sliderHeight, -1);
            this.drawRect(drawContext, sliderX, trackY, sliderX + sliderWidth, trackY + 1, -1);
            this.drawString(drawContext, label, sliderX - this.valueLabelWidth - 6, sliderY + sliderHeight / 2 - 4, -1);
        }

        public int getIntValue() {
            return this.min + this.interval * (int)Math.round(this.getSnappedThumbPosition() / (double)this.interval);
        }

        public double getSnappedThumbPosition() {
            return this.thumbPosition / ((double)1.0F / (double)this.range);
        }

        public double getThumbPositionForValue(int value) {
            return (double)(value - this.min) * ((double)1.0F / (double)this.range);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            this.sliderHeld = false;
            if (this.option.isAvailable() && button == 0 && this.dim.containsCursor(mouseX, mouseY)) {
                int sliderX = this.dim.getLimitX() - this.sliderWidth - 6;
                int sliderY = this.dim.getCenterY() - 5;
                if (mouseX >= sliderX && mouseX < sliderX + this.sliderWidth
                        && mouseY >= sliderY && mouseY < sliderY + 10) {
                    this.setValueFromMouse(mouseX);
                    this.sliderHeld = true;
                }
                return true;
            } else {
                return false;
            }
        }

        private void setValueFromMouse(double d) {
            this.setValue((d - (this.dim.getLimitX() - this.sliderWidth - 6)) / (this.sliderWidth - 1));
        }

        public void setValue(double d) {
            this.thumbPosition = Math.clamp(d, 0.0F, 1.0F);
            int value = this.getIntValue();
            if (!this.option.getValue().equals(value)) {
                this.option.setValue(value);
            }

        }

        @Override
        public boolean keyPressed(int keyCode) {
            if (!this.isFocused()) {
                return false;
            } else if (keyCode == 203) {
                this.option.setValue(Math.clamp(this.option.getValue() - this.interval, this.min, this.max));
                return true;
            } else if (keyCode == 205) {
                this.option.setValue(Math.clamp(this.option.getValue() + this.interval, this.min, this.max));
                return true;
            } else {
                return false;
            }
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
            if (this.option.isAvailable() && button == 0 && this.sliderHeld) {
                this.setValueFromMouse(mouseX);
                return true;
            }

            return false;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            if (button == 0 && this.sliderHeld) {
                this.sliderHeld = false;
                return true;
            }

            return false;
        }
    }
}
