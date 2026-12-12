package com.potassium.client.module.misc;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.NumberSetting;

/**
 * Trident Util (tách từ Anubis): dùng trident riptide ngoài nước và giảm thời gian nạp.
 * Module thụ động: không có logic tick, chỉ bật/tắt hiệu lực của mixin MixinTridentItem.
 */
public class TridentUtilModule extends Module {
    private static TridentUtilModule instance;

    public final BoolSetting noWater = add(new BoolSetting(
            "No water", "Dùng trident riptide ngoài nước/mưa", true));
    public final NumberSetting chargeScale = add(new NumberSetting(
            "Charge scale", "Thời gian nạp tối thiểu: 0 = gần như tức thì, 1 = như vanilla (10 tick)",
            0.0, 0.0, 1.0, 0.05));

    public TridentUtilModule() {
        super("Trident Util", "Dùng trident ngoài nước và giảm thời gian nạp", ModuleCategory.MISC);
        instance = this;
    }

    /** Mixin gọi: có cho phép riptide ngoài nước không. */
    public static boolean allowOutOfWater() {
        TridentUtilModule m = instance;
        return m != null && m.isEnabled() && m.noWater.get();
    }

    /** Mixin gọi: số tick nạp tối thiểu (vanilla = 10). */
    public static int minChargeTicks(int vanilla) {
        TridentUtilModule m = instance;
        if (m == null || !m.isEnabled()) return vanilla;
        return Math.max(1, Math.round(vanilla * m.chargeScale.getFloat()));
    }
}
