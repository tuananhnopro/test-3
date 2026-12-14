package com.potassium.client.module.misc;

import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.EnumSetting;
import com.potassium.client.setting.NumberSetting;

import com.potassium.client.feature.easyplace.inventory.InventoryPickSourceMode;
import com.potassium.client.feature.easyplace.placement.PlacementConfig;
import com.potassium.client.feature.easyplace.placement.PlacementManager;
import com.potassium.client.feature.easyplace.placement.RotationMode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Easy Place (tách từ Anubis): tự đặt block còn thiếu của schematic Litematica.
 * Xoay bằng packet nên camera của bạn đứng yên; đặt nhiều block mỗi tick; không Baritone.
 * Thông báo duy nhất: dòng trên màn hình khi bật/tắt.
 */
public class EasyPlaceModule extends Module {
    public final NumberSetting blocksPerSecond = add(new NumberSetting(
            "Blocks/second", "Số block đặt mỗi giây (20 = không nghỉ, 1 block/tick khi bật Pipeline; không bật Pipeline thì mỗi block cần 2 tick nên tối đa 10)", 20, 2, 20, 1));
    public final EnumSetting<InventoryPickSourceMode> source = add(new EnumSetting<>(
            "Source", "Lấy block từ đâu (click trái = tiếp, click phải = lùi)", InventoryPickSourceMode.HOTBAR_ONLY));
    public final BoolSetting hopperFacing = add(new BoolSetting(
            "Hopper force facing", "Ép hướng phễu đúng theo schematic", true));
    public final BoolSetting fovFilter = add(new BoolSetting(
            "FOV filter", "Chỉ đặt block nằm trong tầm nhìn", false));
    public final NumberSetting fovDegrees = add(new NumberSetting(
            "FOV degrees", "Góc tầm nhìn cho FOV filter", 60, 10, 180, 1));

    public final BoolSetting smartFacing = add(new BoolSetting(
            "Smart facing", "Xoay giả khi đặt observer, piston, dispenser, repeater... để ra đúng hướng schematic dù đứng ở đâu", true));
    public final BoolSetting tuneRepeaters = add(new BoolSetting(
            "Tune repeaters", "Tự bấm repeater cho đúng số tick (delay) theo schematic", true));
    public final BoolSetting tuneComparators = add(new BoolSetting(
            "Tune comparators", "Tự bấm comparator cho đúng chế độ compare/subtract (bật nút đỏ) theo schematic", true));
    public final BoolSetting debugPlacement = add(new BoolSetting(
            "Debug placement", "Ghi vào log/chat kết quả mỗi lần đặt (đúng, sai hướng, ghost) để tìm lỗi", false));
    public final EnumSetting<RotationMode> rotationMode = add(new EnumSetting<>(
            "Rotation mode", "Sync = camera đứng yên, tick 1 ngắm đúng điểm click, tick 2 đặt (khối xoay hướng thì đảo góc facing đúng lúc đặt rồi quay về ngắm); Silent = như Sync nhưng đặt ở tick sau; Camera = xoay camera thật như Anubis gốc; Manual = cách cũ", RotationMode.SYNC));
    public final NumberSetting maxInFlight = add(new NumberSetting(
            "Max in flight", "Số lệnh đặt được chờ server xác nhận cùng lúc (1 = lần lượt như Anubis gốc, ít bị từ chối nhất)", 1, 1, 8, 1));
    public final BoolSetting aimAfterPlace = add(new BoolSetting(
            "Aim after place", "Sync: với khối xoay hướng, sau khi đặt gửi thêm 1 gói quay đầu về điểm ngắm trong cùng tick. Tắt nếu server coi gói thừa là bất thường", true));
    public final BoolSetting onlyWhenStill = add(new BoolSetting(
            "Only when still", "Sync: chỉ đặt ở tick nhân vật gần như đứng yên (log cho thấy ghost tập trung ở các tick đang di chuyển). Đứng yên một nhịp rồi đặt, không bỏ ô", true));
    public final BoolSetting pipeline = add(new BoolSetting(
            "Pipeline", "Sync: click khối hiện tại ở đầu tick bằng góc server đang giữ, gói di chuyển cùng tick đã mang góc ngắm khối kế tiếp => tới 1 khối/tick với khối thường (khối cần đảo facing vẫn 2 tick). Cần Blocks/second > 10 mới thấy nhanh hơn", true));
    public final BoolSetting freezeMovement = add(new BoolSetting(
            "Freeze movement", "Sync: tắt phím di chuyển/nhảy trong lúc đang ngắm và đặt (ghost thường xảy ra khi đang di chuyển)", true));
    public final BoolSetting freezePlaceTickOnly = add(new BoolSetting(
            "Freeze place tick only", "Chỉ tắt phím di chuyển đúng 1 tick đặt (tick ngắm vẫn đi bình thường), đi mượt hơn. Khi bật, Only when still được nới lỏng vì phím đã tắt ở tick đặt", true));
    public final NumberSetting reach = add(new NumberSetting(
            "Reach", "Tầm với tối đa khi đặt (block). Thấp hơn mức vanilla 4.5 một chút để server ít từ chối ca sát tầm", 4.0, 3.0, 4.5, 0.1));
    public final BoolSetting placeWater = add(new BoolSetting(
            "Place water", "Đặt nước nguồn theo schematic bằng xô nước (cần xô nước trong hotbar)", true));
    public final BoolSetting placeLava = add(new BoolSetting(
            "Place lava", "Đặt dung nham nguồn theo schematic bằng xô dung nham (cần xô dung nham trong hotbar)", true));
    public final BoolSetting waterlogBlocks = add(new BoolSetting(
            "Waterlog blocks", "Làm ngập nước lá, rễ cây... theo schematic (cần xô nước trong hotbar)", true));

    private PlacementManager manager;

    public EasyPlaceModule() {
        super("Easy Place", "Tự đặt block theo schematic Litematica, nhanh, không xoay camera", ModuleCategory.MISC);
        setExclusiveGroup("player-actions");
        fovDegrees.showIf(() -> fovFilter.get());
    }

    @Override
    protected void onEnable() {
        FabricLoader loader = FabricLoader.getInstance();
        if (!loader.isModLoaded("litematica") || !loader.isModLoaded("malilib")) {
            notify("Easy Place: cần cài Litematica + malilib");
            setEnabled(false);
            return;
        }

        if (manager == null) {
            manager = new PlacementManager(Minecraft.getInstance());
        }
        manager.reset();
        notify("Easy Place: ĐANG CHẠY");
    }

    @Override
    protected void onDisable() {
        if (manager != null) {
            manager.reset();
        }
        notify("Easy Place: TẮT");
    }

    @Override
    protected void onPreTick(Minecraft client) {
        // Chạy ở đầu tick: hướng nhìn yêu cầu bây giờ sẽ đi cùng gói di chuyển của chính tick này.
        if (manager == null) return;
        manager.tick(new PlacementConfig(
                hopperFacing.get(),
                fovFilter.get(),
                fovDegrees.get(),
                source.get(),
                Math.max(pipeline.get() ? 1 : 2, Math.round(20.0F / blocksPerSecond.getInt())) - 1,
                1,
                placeWater.get(),
                placeLava.get(),
                waterlogBlocks.get(),
                smartFacing.get(),
                tuneRepeaters.get(),
                tuneComparators.get(),
                debugPlacement.get(),
                rotationMode.get(),
                maxInFlight.getInt(),
                reach.get(),
                aimAfterPlace.get(),
                onlyWhenStill.get(),
                pipeline.get(),
                freezeMovement.get(),
                freezePlaceTickOnly.get()));
    }

    private static void notify(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), true);
        }
    }
}
