package com.potassium.client.module.misc;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ColorSetting;
import com.potassium.client.setting.EnumSetting;
import com.potassium.client.setting.NumberSetting;

/**
 * MODULE MẪU: minh hoạ mọi loại setting. Chưa có tính năng thật.
 * Copy file này để làm module mới rồi xoá DemoModule khỏi ModuleManager.
 */
public class DemoModule extends Module {
    public enum Mode { FAST, NORMAL, SAFE }

    public final EnumSetting<Mode> mode = add(new EnumSetting<>(
            "Mode", "Chế độ hoạt động (click trái = tiếp, click phải = lùi)", Mode.NORMAL));
    public final BoolSetting advanced = add(new BoolSetting(
            "Advanced", "Hiện thêm tuỳ chỉnh nâng cao", false));
    public final NumberSetting range = add(new NumberSetting(
            "Range", "Bán kính (block)", 4, 1, 8, 0.5));
    public final NumberSetting delay = add(new NumberSetting(
            "Delay", "Delay giữa các hành động (tick)", 2, 0, 20, 1));
    public final ColorSetting color = add(new ColorSetting(
            "Color", "Màu hiển thị", 0xFF4ADE80));

    public DemoModule() {
        super("Demo (template)", "Mẫu minh hoạ các loại setting", ModuleCategory.MISC);
        // Setting chỉ hiện khi "Advanced" bật:
        delay.showIf(() -> advanced.get());
        color.showIf(() -> advanced.get());
    }

    @Override
    protected void onEnable() {
        // TODO: logic bật. Đọc giá trị: range.get(), delay.getInt(), mode.get()...
    }

    @Override
    protected void onDisable() {
        // TODO: dọn dẹp, khôi phục trạng thái cũ.
    }
}
