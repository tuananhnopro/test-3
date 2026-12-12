package com.potassium.client.gui;

import net.minecraft.client.gui.GuiGraphics;

/** Hàm vẽ dùng chung; không đặt logic module trong renderer. */
public final class GlassRenderer {
    private GlassRenderer() {}

    public static void roundedRect(GuiGraphics context, int x, int y,
                                   int width, int height, int radius, int color) {
        if (width <= 0 || height <= 0) return;

        int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
        if (r == 0) {
            context.fill(x, y, x + width, y + height, color);
            return;
        }

        for (int row = 0; row < height; row++) {
            double dy = 0;
            if (row < r) {
                dy = r - row - 0.5;
            } else if (row >= height - r) {
                dy = row - (height - r) + 0.5;
            }

            int inset = 0;
            if (dy > 0) {
                inset = r - (int) Math.floor(Math.sqrt(r * r - dy * dy));
            }

            context.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
        }
    }
}
