package pageqwq.colorbmc.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public class ScreenUtils {
    public static void fillGradient(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int colorFrom, int colorTo) {
        graphics.fillGradient(x1, y1, x2, y2, colorFrom, colorTo);
    }

    // 水平渐变：从左到右由 colorFrom 过渡到 colorTo，用于滑块底色条。
    // 注意：net.minecraft 的 GuiGraphics.fillGradient 是【垂直】渐变（上→下），
    // 若直接用它画滑块底色，会被画成一竖一竖的色条，因此这里手动按列填充实现水平渐变。
    public static void fillHorizontalGradient(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int colorFrom, int colorTo) {
        int width = x2 - x1;
        if (width <= 0) {
            graphics.fill(x1, y1, x2, y2, colorFrom);
            return;
        }
        for (int i = 0; i < width; i++) {
            float t = (float) i / (width - 1);
            graphics.fill(x1 + i, y1, x1 + i + 1, y2, lerpColor(colorFrom, colorTo, t));
        }
    }

    private static int lerpColor(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF;
        int ag = (a >> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >> 16) & 0xFF;
        int bg = (b >> 8) & 0xFF;
        int bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        int alpha = Math.max((a >> 24) & 0xFF, (b >> 24) & 0xFF);
        return (alpha << 24) | (r << 16) | (g << 8) | bl;
    }
}
