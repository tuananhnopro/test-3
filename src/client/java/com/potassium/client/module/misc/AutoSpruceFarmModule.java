package com.potassium.client.module.misc;

import com.potassium.client.feature.farm.SpruceFarmLogic;
import com.potassium.client.feature.farm.ZoneRenderer;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ButtonSetting;
import com.potassium.client.setting.KeybindSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

/**
 * Auto Spruce Farm (từ Auto Spruce Farmer 0.2.1): tự trồng, bón xương và chặt mega spruce 2x2.
 * Nút "Position" trong menu: click trái = đặt vị trí (nhìn vào giữa 4 block đất), click phải = xoá.
 */
public class AutoSpruceFarmModule extends Module {
    private final SpruceFarmLogic farm = new SpruceFarmLogic(this::failOff);
    private boolean setKeyHeld;

    public final ButtonSetting position = add(new ButtonSetting(
            "Position", "Click trái: đặt vị trí (nhìn vào giữa 4 block đất). Click phải: xoá",
            () -> farm.positionLabel(),
            () -> farm.setPosition(Minecraft.getInstance()),
            () -> farm.clearPosition(Minecraft.getInstance())));
    public final BoolSetting showZone = add(new BoolSetting(
            "Show zone", "Hiện khung khu trồng (xanh = ổn, đỏ = có vấn đề)", true));
    public final KeybindSetting setPositionKey = add(new KeybindSetting(
            "Set position key", "Phím đặt vị trí (giữ Shift khi bấm = xoá). Chạy khi module đang bật",
            GLFW.GLFW_KEY_G));
    public final NumberSetting delay = add(new NumberSetting(
            "Action delay", "Nghỉ giữa các lượt trồng/bón (tick). Càng cao càng chậm", 0, 0, 20, 1));
    public final NumberSetting plantsPerTick = add(new NumberSetting(
            "Plants per tick", "Số cây giống trồng mỗi tick", 4, 1, 4, 1));
    public final NumberSetting bonePerTick = add(new NumberSetting(
            "Bone meal per tick", "Số lần bón xương mỗi tick", 2, 1, 8, 1));
    public final NumberSetting chopWait = add(new NumberSetting(
            "Chop wait", "Chờ sau khi chặt xong (tick)", 3, 0, 10, 1));
    public final NumberSetting radius = add(new NumberSetting(
            "Radius", "Bán kính tự tìm chỗ trồng khi chưa đặt vị trí", 4, 1, 7, 1));

    public AutoSpruceFarmModule() {
        super("Auto Spruce Farm", "Tự trồng, bón xương và chặt mega spruce 2x2", ModuleCategory.MISC);
        setExclusiveGroup("player-actions");
        new ZoneRenderer(farm, () -> showZone.get()).register(); // khung hiển thị khu trồng
    }

    @Override
    protected void onEnable() {
        farm.reset();
        setKeyHeld = true; // tránh phím vừa bấm kích hoạt đặt vị trí
        notify("Auto Spruce Farm: BẬT");
    }

    @Override
    protected void onDisable() {
        farm.reset();
        notify("Auto Spruce Farm: TẮT");
    }

    @Override
    protected void onTick(Minecraft mc) {
        handleSetKey(mc);
        farm.configure(radius.getInt(), delay.getInt(), chopWait.getInt(),
                plantsPerTick.getInt(), bonePerTick.getInt());
        farm.tick(mc);
    }

    private void handleSetKey(Minecraft mc) {
        int key = setPositionKey.get();
        if (key <= 0 || mc.player == null || mc.screen != null) {
            return;
        }

        boolean down = GLFW.glfwGetKey(mc.getWindow().handle(), key) == GLFW.GLFW_PRESS;
        if (down && !setKeyHeld) {
            if (mc.player.isShiftKeyDown()) {
                farm.clearPosition(mc);
            } else {
                farm.setPosition(mc);
            }
        }
        setKeyHeld = down;
    }

    private void failOff() {
        setEnabled(false);
    }

    private static void notify(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), true);
        }
    }
}
