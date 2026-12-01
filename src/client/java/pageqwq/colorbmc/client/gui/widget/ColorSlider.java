package pageqwq.colorbmc.client.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import pageqwq.colorbmc.client.gui.ScreenUtils;
import pageqwq.colorbmc.client.gui.screen.ColorSelectScreen;
import pageqwq.colorbmc.util.Color;

import java.util.Locale;
import java.util.function.Function;

public class ColorSlider extends AbstractSliderButton {
    private final SliderType type;

    private final double minValue;
    private final double maxValue;

    private final Component displayText;
    private final ColorSelectScreen parentScreen;

    public ColorSlider(
        int x,
        int y,
        int width,
        int height,
        Component displayText,
        double minValue,
        double maxValue,
        double currentValue,
        SliderType type,
        ColorSelectScreen parentScreen
    ) {
        super(x, y, width, height, displayText, (currentValue - minValue) / (maxValue - minValue));
        this.type = type;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.value = (currentValue - this.minValue) / (this.maxValue - this.minValue);
        this.displayText = displayText;
        this.parentScreen = parentScreen;
        setMessage(
            Component.empty()
                .append(displayText)
                .append(Integer.toString((int) Math.round(this.value * (maxValue - minValue) + minValue)))
        );
    }

    @Override
    protected void updateMessage() {
        setMessage(Component.empty().append(this.displayText).append(Integer.toString(getValueInt())));
    }

    @Override
    protected void applyValue() {
        if (parentScreen != null && parentScreen.hexBox != null && parentScreen.redSlider != null
            && parentScreen.greenSlider != null && parentScreen.blueSlider != null) {
            parentScreen.hexBox.setValue(
                "#" + Integer
                    .toHexString(
                        new Color(
                            parentScreen.redSlider.getValueInt(), parentScreen.greenSlider.getValueInt(),
                            parentScreen.blueSlider.getValueInt()
                        ).getRGB()
                    )
                    .substring(2)
                    .toUpperCase(Locale.ENGLISH)
            );
        }
    }

    public int getValueInt() {
        return (int) Math.round(this.value * (maxValue - minValue) + minValue);
    }

    public double getValue() {
        return this.value * (maxValue - minValue) + minValue;
    }

    public void setValueInt(int value) {
        this.value = (value - this.minValue) / (this.maxValue - this.minValue);
        this.updateMessage();
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTicks) {
        if (this.visible) {
            Minecraft minecraft = Minecraft.getInstance();
            guiGraphics.fill(this.getX(), this.getY(), this.getX() + this.width, this.getY() + this.height, 0xFF000000);
            if (parentScreen != null) {
                switch (type) {
                    case RED:
                        renderRedBackground(guiGraphics, parentScreen);
                        break;
                    case GREEN:
                        renderGreenBackground(guiGraphics, parentScreen);
                        break;
                    case BLUE:
                        renderBlueBackground(guiGraphics, parentScreen);
                        break;
                    case HUE:
                        renderHueBackground(guiGraphics, parentScreen);
                        break;
                    case SATURATION:
                        renderSaturationBackground(guiGraphics, parentScreen);
                        break;
                    case BRIGHTNESS:
                        renderBrightnessBackground(guiGraphics, parentScreen);
                        break;
                }
            }

            Identifier handleSprite = this.isHovered() && this.active
                ? Identifier.withDefaultNamespace("widget/slider_handle_highlighted")
                : Identifier.withDefaultNamespace("widget/slider_handle");
            guiGraphics.blitSprite(
                RenderPipelines.GUI_TEXTURED, handleSprite, (int) (this.getX() + (this.value * (this.width - 8))), this.getY(), 8,
                this.getHeight()
            );

            // 在滑块正上方居中显示名称与当前数值（白色、无阴影、无背景底，不遮挡滑块本身）
            Component labelWithValue = this.displayText.copy().append(Component.literal(String.valueOf(getValueInt())));
            int labelY = this.getY() - 11;
            int labelWidth = minecraft.font.width(labelWithValue);
            int labelX = this.getX() + (this.width - labelWidth) / 2;
            guiGraphics.text(minecraft.font, labelWithValue, labelX, labelY, 0xFFFFFFFF, false);
        }
    }

    private void renderRedBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.greenSlider == null || screen.blueSlider == null) {
            return;
        }
        int leftColor = new Color(0x00, screen.greenSlider.getValueInt(), screen.blueSlider.getValueInt()).getRGB();
        int rightColor = new Color(0xFF, screen.greenSlider.getValueInt(), screen.blueSlider.getValueInt()).getRGB();
        ScreenUtils.fillHorizontalGradient(
            graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1,
            leftColor, rightColor
        );
    }

    private void renderGreenBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.redSlider == null || screen.blueSlider == null) {
            return;
        }
        int leftColor = new Color(screen.redSlider.getValueInt(), 0x00, screen.blueSlider.getValueInt()).getRGB();
        int rightColor = new Color(screen.redSlider.getValueInt(), 0xFF, screen.blueSlider.getValueInt()).getRGB();
        ScreenUtils.fillHorizontalGradient(
            graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1,
            leftColor, rightColor
        );
    }

    private void renderBlueBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.redSlider == null || screen.greenSlider == null) {
            return;
        }
        int leftColor = new Color(screen.redSlider.getValueInt(), screen.greenSlider.getValueInt(), 0x00).getRGB();
        int rightColor = new Color(screen.redSlider.getValueInt(), screen.greenSlider.getValueInt(), 0xFF).getRGB();
        ScreenUtils.fillHorizontalGradient(
            graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1,
            leftColor, rightColor
        );
    }

    private void renderHueBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.saturationSlider == null || screen.brightnessSlider == null) {
            return;
        }
        Function<Integer, Integer> lerp =
            (pct) -> (int) Math.floor(Mth.lerp(pct / 100f, this.getX() + 1, this.getX() + this.width - 1));
        Function<Integer, Integer> color = (pct) -> Color.HSBtoRGB(
            (pct / 100f), (float) (screen.saturationSlider.getValueInt() / ColorSelectScreen.MAX_VALUE_SB),
            (float) (screen.brightnessSlider.getValueInt() / ColorSelectScreen.MAX_VALUE_SB)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(0), this.getY() + 1, lerp.apply(17), this.getY() + this.height - 1, color.apply(0),
            color.apply(17)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(17), this.getY() + 1, lerp.apply(34), this.getY() + this.height - 1,
            color.apply(17), color.apply(34)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(34), this.getY() + 1, lerp.apply(50), this.getY() + this.height - 1,
            color.apply(34), color.apply(50)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(50), this.getY() + 1, lerp.apply(66), this.getY() + this.height - 1,
            color.apply(50), color.apply(66)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(66), this.getY() + 1, lerp.apply(82), this.getY() + this.height - 1,
            color.apply(66), color.apply(82)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, lerp.apply(82), this.getY() + 1, lerp.apply(100), this.getY() + this.height - 1,
            color.apply(82), color.apply(100)
        );
    }

    private void renderSaturationBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.hueSlider == null || screen.brightnessSlider == null) {
            return;
        }
        int leftColor = Color.HSBtoRGB(
            (float) (screen.hueSlider.getValue() / ColorSelectScreen.MAX_VALUE_HUE), 0.0f,
            (float) (screen.brightnessSlider.getValue() / ColorSelectScreen.MAX_VALUE_SB)
        );
        int rightColor = Color.HSBtoRGB(
            (float) (screen.hueSlider.getValue() / ColorSelectScreen.MAX_VALUE_HUE), 1.0f,
            (float) (screen.brightnessSlider.getValue() / ColorSelectScreen.MAX_VALUE_SB)
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1,
            leftColor, rightColor
        );
    }

    private void renderBrightnessBackground(GuiGraphicsExtractor graphics, ColorSelectScreen screen) {
        if (screen.hueSlider == null || screen.saturationSlider == null) {
            return;
        }
        int leftColor = Color.HSBtoRGB(
            (float) (screen.hueSlider.getValue() / ColorSelectScreen.MAX_VALUE_HUE),
            (float) (screen.saturationSlider.getValue() / ColorSelectScreen.MAX_VALUE_SB), 0.0f
        );
        int rightColor = Color.HSBtoRGB(
            (float) (screen.hueSlider.getValue() / ColorSelectScreen.MAX_VALUE_HUE),
            (float) (screen.saturationSlider.getValue() / ColorSelectScreen.MAX_VALUE_SB), 1.0f
        );
        ScreenUtils.fillHorizontalGradient(
            graphics, this.getX() + 1, this.getY() + 1, this.getX() + this.width - 1, this.getY() + this.height - 1,
            leftColor, rightColor
        );
    }
}
