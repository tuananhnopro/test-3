package com.potassium.client.module.settings;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.module.ModuleManager;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ColorSetting;
import com.potassium.client.setting.KeybindSetting;
import com.potassium.client.setting.NumberSetting;

import org.lwjgl.glfw.GLFW;

/** Trang cài đặt giao diện (không có nút bật/tắt). */
public class InterfaceModule extends Module {
    public final KeybindSetting openKey = add(new KeybindSetting(
            "Open menu key", "Phím mở/đóng menu", GLFW.GLFW_KEY_RIGHT_SHIFT));
    public final ColorSetting accent = add(new ColorSetting(
            "Accent color", "Màu nhấn (nút bật, thanh trượt)", 0xFFFFFFFF));
    public final NumberSetting opacity = add(new NumberSetting(
            "Window opacity", "Độ đục của cửa sổ (%)", 90, 40, 100, 5));
    public final BoolSetting animations = add(new BoolSetting(
            "Animations", "Hiệu ứng chuyển động mượt", true));

    public InterfaceModule() {
        super("Interface", "Phím mở menu, màu nhấn, độ đục, hiệu ứng", ModuleCategory.SETTINGS);
        setToggleable(false);
    }

    // ----- Truy cập an toàn kể cả khi chưa đăng ký -----
    public static int accentColor() {
        InterfaceModule m = ModuleManager.getInterface();
        return m == null ? 0xFFFFFFFF : m.accent.get();
    }

    public static int windowAlpha() {
        InterfaceModule m = ModuleManager.getInterface();
        double pct = m == null ? 90 : m.opacity.get();
        return (int) Math.round(pct * 2.55);
    }

    public static boolean animationsOn() {
        InterfaceModule m = ModuleManager.getInterface();
        return m == null || m.animations.get();
    }

    public static int openKeyCode() {
        InterfaceModule m = ModuleManager.getInterface();
        return m == null ? GLFW.GLFW_KEY_RIGHT_SHIFT : m.openKey.get();
    }
}
