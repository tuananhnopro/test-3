package com.potassium.client.input;

import org.lwjgl.glfw.GLFW;

import java.util.Locale;

/** Đổi mã phím GLFW thành tên ngắn để hiển thị. */
public final class KeyNames {
    private KeyNames() {}

    public static String name(int key) {
        if (key <= 0) return "None";
        if (key == GLFW.GLFW_KEY_RIGHT_SHIFT) return "R-Shift";
        if (key == GLFW.GLFW_KEY_LEFT_SHIFT) return "L-Shift";
        if (key == GLFW.GLFW_KEY_RIGHT_CONTROL) return "R-Ctrl";
        if (key == GLFW.GLFW_KEY_LEFT_CONTROL) return "L-Ctrl";
        if (key == GLFW.GLFW_KEY_RIGHT_ALT) return "R-Alt";
        if (key == GLFW.GLFW_KEY_LEFT_ALT) return "L-Alt";
        if (key == GLFW.GLFW_KEY_SPACE) return "Space";
        if (key == GLFW.GLFW_KEY_TAB) return "Tab";
        if (key == GLFW.GLFW_KEY_ENTER) return "Enter";
        if (key == GLFW.GLFW_KEY_CAPS_LOCK) return "Caps";
        if (key == GLFW.GLFW_KEY_UP) return "Up";
        if (key == GLFW.GLFW_KEY_DOWN) return "Down";
        if (key == GLFW.GLFW_KEY_LEFT) return "Left";
        if (key == GLFW.GLFW_KEY_RIGHT) return "Right";
        if (key == GLFW.GLFW_KEY_INSERT) return "Insert";
        if (key == GLFW.GLFW_KEY_HOME) return "Home";
        if (key == GLFW.GLFW_KEY_END) return "End";
        if (key == GLFW.GLFW_KEY_PAGE_UP) return "PgUp";
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) return "PgDn";
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) {
            return "F" + (key - GLFW.GLFW_KEY_F1 + 1);
        }
        String n = GLFW.glfwGetKeyName(key, 0);
        if (n != null && !n.isEmpty()) return n.toUpperCase(Locale.ROOT);
        return "Key " + key;
    }
}
