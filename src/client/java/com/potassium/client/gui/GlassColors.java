package com.potassium.client.gui;

import com.potassium.client.module.settings.InterfaceModule;

/**
 * NƠI CHỈNH MÀU GUI.
 * Màu dạng ARGB: 0xAARRGGBB. AA là độ trong suốt, FF là hoàn toàn đục.
 * Màu nhấn và độ đục cửa sổ chỉnh ngay trong menu (Settings > Interface).
 */
public final class GlassColors {
    private GlassColors() {}

    public static final int OVERLAY = 0x99000000;
    private static final int WINDOW_RGB = 0x16171B;
    public static final int SIDEBAR = 0xB8202126;
    public static final int SIDEBAR_ACTIVE = 0xFF34363D;
    public static final int CARD = 0x662F3036;
    public static final int CARD_HOVER = 0x9950525A;
    public static final int PANEL = 0x55181920;

    public static final int BORDER = 0x35FFFFFF;
    public static final int BORDER_ACTIVE = 0x80FFFFFF;

    public static final int TEXT = 0xFFFFFFFF;
    public static final int TEXT_SECONDARY = 0xFFAAAAAA;
    public static final int TEXT_MUTED = 0xFF777777;

    public static final int HOVER = 0x28FFFFFF;
    public static final int ACTIVE = 0x55FFFFFF;
    public static final int TOGGLE_OFF = 0xFF555555;
    public static final int TRACK = 0x40FFFFFF;

    /** Màu nền cửa sổ theo độ đục người dùng chọn. */
    public static int window() { return withAlpha(WINDOW_RGB, InterfaceModule.windowAlpha()); }

    /** Màu nhấn người dùng chọn. */
    public static int accent() { return InterfaceModule.accentColor(); }

    /** Trộn hai màu ARGB theo tỉ lệ 0..1. */
    public static int mix(int from, int to, float amount) {
        float t = Math.max(0.0f, Math.min(1.0f, amount));
        int a = lerp((from >>> 24) & 255, (to >>> 24) & 255, t);
        int r = lerp((from >>> 16) & 255, (to >>> 16) & 255, t);
        int g = lerp((from >>> 8) & 255, (to >>> 8) & 255, t);
        int b = lerp(from & 255, to & 255, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** Thay đổi alpha nhưng giữ nguyên RGB. */
    public static int withAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private static int lerp(int a, int b, float t) { return Math.round(a + (b - a) * t); }
}
