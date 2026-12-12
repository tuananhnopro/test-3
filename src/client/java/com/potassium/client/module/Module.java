package com.potassium.client.module;

import com.potassium.client.config.ConfigManager;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.setting.KeybindSetting;
import com.potassium.client.setting.Setting;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lớp cha của mọi module.
 *
 * CÁCH DÙNG:
 *  - Tạo class trong module/<danh mục>/ (combat, misc, settings) và extends Module.
 *  - Khai báo setting bằng add(...) ở dạng field public final.
 *  - Logic bật  -> onEnable(), dọn dẹp -> onDisable(), logic mỗi tick -> onTick().
 *  - Nếu module điều khiển người chơi (xoay đầu, đổi hotbar, dùng item...) hãy gọi
 *    setExclusiveGroup("player-actions") để các module cùng nhóm tự tắt nhau, tránh xung đột.
 */
public abstract class Module {
    private final String name;
    private final String description;
    private final ModuleCategory category;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final KeybindSetting bind =
            new KeybindSetting("Keybind", "Phím tắt bật/tắt module", -1);

    private boolean enabled;
    private boolean toggleable = true;
    private String exclusiveGroup;

    /** Dùng nội bộ để phát hiện thời điểm vừa nhấn phím (ModuleManager). */
    boolean bindHeld;

    public Module(String name, String description, ModuleCategory category) {
        this.name = name;
        this.description = description;
        this.category = category;
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public ModuleCategory getCategory() { return category; }
    public boolean isEnabled() { return enabled; }
    public KeybindSetting getBind() { return bind; }
    public boolean isToggleable() { return toggleable; }
    public String getExclusiveGroup() { return exclusiveGroup; }

    public List<Setting<?>> getSettings() { return Collections.unmodifiableList(settings); }

    /** Có gì để hiện trong panel mở rộng không (phím tắt hoặc setting). */
    public boolean hasSettings() { return toggleable || !settings.isEmpty(); }

    /** Đăng ký một setting; gọi ở field initializer: public final BoolSetting x = add(new BoolSetting(...)). */
    protected <S extends Setting<?>> S add(S setting) {
        settings.add(setting);
        return setting;
    }

    /** Module không có nút bật/tắt (ví dụ trang cài đặt giao diện). */
    protected void setToggleable(boolean value) { this.toggleable = value; }

    /** Các module cùng nhóm không chạy cùng lúc: bật cái này sẽ tắt cái kia. */
    protected void setExclusiveGroup(String group) { this.exclusiveGroup = group; }

    /** Được gọi đúng một lần khi module chuyển từ OFF sang ON. */
    protected void onEnable() {}

    /** Được gọi đúng một lần khi module chuyển từ ON sang OFF. Phải hủy hết listener/trạng thái. */
    protected void onDisable() {}

    /**
     * Gọi ở ĐẦU mỗi client tick (trước khi game xử lý phím/chuột) khi module đang bật.
     * Dùng cho macro cần chặn click trước khi game tự xử lý.
     */
    protected void onPreTick(Minecraft client) {}

    /** Gọi mỗi client tick (cuối tick) khi module đang bật. */
    protected void onTick(Minecraft client) {}

    public final void setEnabled(boolean value) {
        if (!toggleable || this.enabled == value) return;

        if (value && exclusiveGroup != null) {
            ModuleManager.disableOthersInGroup(this);
        }

        this.enabled = value;
        if (value) onEnable(); else onDisable();
        ConfigManager.markDirty();
    }

    public final void toggle() { setEnabled(!enabled); }

    /** ModuleManager gọi ở đầu tick; bắt lỗi giống tick(). */
    final void preTick(Minecraft client) {
        if (!enabled) return;
        try {
            onPreTick(client);
        } catch (Throwable t) {
            ConfigManager.LOGGER.error("Module {} bị lỗi trong onPreTick, đã tự tắt.", name, t);
            setEnabled(false);
        }
    }

    /** ModuleManager gọi; bắt lỗi để một module hỏng không làm crash cả game. */
    final void tick(Minecraft client) {
        if (!enabled) return;
        try {
            onTick(client);
        } catch (Throwable t) {
            ConfigManager.LOGGER.error("Module {} bị lỗi trong onTick, đã tự tắt.", name, t);
            setEnabled(false);
        }
    }
}
