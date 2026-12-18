package com.potassium.client.module;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.combat.AnchorMacroModule;
import com.potassium.client.module.misc.AhSniperModule;
import com.potassium.client.module.misc.AutoSpruceFarmModule;
import com.potassium.client.module.combat.AutoTotemModule;
import com.potassium.client.module.combat.CrystalMacroModule;
import com.potassium.client.module.misc.EasyPlaceModule;
import com.potassium.client.module.settings.InterfaceModule;
import com.potassium.client.module.misc.SpeedMineModule;
import com.potassium.client.module.misc.TridentUtilModule;

import net.minecraft.client.Minecraft;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * NƠI ĐĂNG KÝ MODULE.
 * Muốn module xuất hiện trong GUI: thêm register(new TenModule()) trong registerDefaults().
 * Không đặt logic tính năng ở file này.
 */
public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();
    private static InterfaceModule interfaceModule;

    private ModuleManager() {}

    public static void registerDefaults() {
        if (!MODULES.isEmpty()) return;

        // ===== SETTINGS =====
        interfaceModule = new InterfaceModule();
        register(interfaceModule);

        // ===== COMBAT =====
        register(new AutoTotemModule());
        register(new AnchorMacroModule());
        register(new CrystalMacroModule());

        // ===== MISC =====
        register(new EasyPlaceModule());
        register(new AutoSpruceFarmModule());
        register(new TridentUtilModule());
        register(new AhSniperModule());
        register(new SpeedMineModule());

        // THÊM MODULE MỚI TẠI ĐÂY, ví dụ:
        // register(new AutoSpruceFarmModule());   // WORLD
    }

    public static void register(Module module) {
        MODULES.add(module);
    }

    /** Có thể null nếu registerDefaults() chưa được gọi. */
    public static InterfaceModule getInterface() { return interfaceModule; }

    public static List<Module> getModules() { return Collections.unmodifiableList(MODULES); }

    public static List<Module> getModules(ModuleCategory category) {
        return MODULES.stream().filter(m -> m.getCategory() == category).toList();
    }

    static void disableOthersInGroup(Module except) {
        String group = except.getExclusiveGroup();
        if (group == null) return;
        for (Module m : new ArrayList<>(MODULES)) {
            if (m != except && m.isEnabled() && group.equals(m.getExclusiveGroup())) {
                m.setEnabled(false);
            }
        }
    }

    /** Gọi ở đầu mỗi client tick: cho các module cần chạy trước khi game xử lý chuột/phím. */
    public static void preTick(Minecraft client) {
        for (Module m : new ArrayList<>(MODULES)) {
            m.preTick(client);
        }
    }

    /** Gọi mỗi client tick: xử lý phím tắt module và tick các module đang bật. */
    public static void tick(Minecraft client) {
        long handle = client.getWindow().handle();
        boolean canUseKeys = client.screen == null;

        for (Module m : new ArrayList<>(MODULES)) {
            int key = m.getBind().get();
            if (key > 0) {
                boolean down = GLFW.glfwGetKey(handle, key) == GLFW.GLFW_PRESS;
                if (down && !m.bindHeld && canUseKeys && m.isToggleable()) {
                    m.toggle();
                }
                m.bindHeld = down;
            } else {
                m.bindHeld = false;
            }
            m.tick(client);
        }
    }

    /** Coi mọi phím đang giữ là "đã xử lý" (sau khi gán phím trong GUI) để không bật nhầm module. */
    public static void swallowHeld() {
        for (Module m : MODULES) m.bindHeld = true;
    }
}
