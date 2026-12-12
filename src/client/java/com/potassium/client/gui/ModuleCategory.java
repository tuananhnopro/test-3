package com.potassium.client.gui;

/**
 * Thêm danh mục mới tại đây nếu cần.
 * Tên trong ngoặc là tên hiển thị ở sidebar.
 */
public enum ModuleCategory {
    COMBAT("Combat"),
    MOVEMENT("Movement"),
    RENDER("Render"),
    WORLD("World"),
    MISC("Misc"),
    SETTINGS("Settings");

    private final String displayName;

    ModuleCategory(String displayName) { this.displayName = displayName; }

    public String getDisplayName() { return displayName; }
}
