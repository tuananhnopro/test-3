package com.potassium.client.module.combat;

import com.potassium.client.feature.combat.OffhandRefill;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Auto Totem (từ Anubis): khi tay phụ trống, tự lấy Totem of Undying trong túi đồ và đặt vào tay phụ
 * với nhịp "như người" (Refill Delay 1 = tức thì, 10 = chậm nhất).
 */
public class AutoTotemModule extends Module {
    private static final int OFFHAND_BUTTON = 40;

    public final NumberSetting refillDelay = add(new NumberSetting(
            "Refill delay", "Tốc độ nạp lại totem: 1 = tức thì, càng cao càng chậm và giống người", 3, 1, 10, 1));
    public final BoolSetting useHotbar = add(new BoolSetting(
            "Use hotbar totems", "Cho phép lấy totem từ hotbar (mặc định chỉ lấy trong túi đồ)", false));

    private int previousSource = -1;
    private int tickCounter;
    private int observeAt = -1;

    private final OffhandRefill refill = new OffhandRefill(new OffhandRefill.Driver() {
        @Override
        public boolean needsTotem() {
            return player().getOffhandItem().isEmpty();
        }

        @Override
        public boolean canInteract() {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            return mc.gameMode.getPlayerMode() == GameType.SURVIVAL
                    && player.containerMenu == player.inventoryMenu
                    && player.inventoryMenu.getCarried().isEmpty();
        }

        @Override
        public int findSource() {
            return AutoTotemModule.this.findSource(player().getInventory());
        }

        @Override
        public boolean validSource(int index) {
            LocalPlayer player = player();
            if (!isSource(player.getInventory(), index, useHotbar.get())) return false;

            Slot slot = player.inventoryMenu.getSlot(menuSlot(index));
            return slot.container == player.getInventory()
                    && slot.getContainerSlot() == index
                    && slot.mayPickup(player);
        }

        @Override
        public void swap(int index) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            mc.gameMode.handleInventoryMouseClick(
                    player.inventoryMenu.containerId, menuSlot(index), OFFHAND_BUTTON, ClickType.SWAP, player);
            previousSource = index;
            // Đối chiếu kết quả sau vài tick (đủ thời gian để server trả lời theo ping).
            observeAt = tickCounter + 2 + latencyMillis() / 50;
        }

        @Override
        public int containerId() {
            return player().inventoryMenu.containerId;
        }

        @Override
        public int stateId() {
            return player().inventoryMenu.getStateId();
        }

        @Override
        public int latencyMillis() {
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(player().getUUID());
            return info == null ? 0 : info.getLatency();
        }
    }, ThreadLocalRandom.current());

    public AutoTotemModule() {
        super("Auto Totem", "Tự đặt totem vào tay phụ khi tay phụ trống", ModuleCategory.COMBAT);
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    @Override
    protected void onTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null || mc.gameMode == null
                || !player.isAlive() || player.isRemoved() || player.getHealth() <= 0.0F) {
            reset();
            return;
        }

        tickCounter++;
        long now = System.nanoTime();
        refill.step(now, refillDelay.getInt());

        // Khác Anubis (đọc gói tin từ server): ở đây đối chiếu trạng thái tay phụ sau một khoảng
        // chờ theo ping. Nếu server từ chối lệnh swap, tay phụ trống lại và OffhandRefill tự thử
        // lại (tối đa 3 lần rồi bỏ cuộc).
        if (observeAt >= 0 && tickCounter >= observeAt) {
            observeAt = -1;
            refill.observe(-1, -1, offhandState(player.getOffhandItem()), now);
        }
    }

    private void reset() {
        refill.reset();
        previousSource = -1;
        observeAt = -1;
    }

    private int findSource(Inventory inventory) {
        ThreadLocalRandom random = ThreadLocalRandom.current();

        if (useHotbar.get()) {
            List<Integer> hotbar = new ArrayList<>();
            for (int i = 0; i < 9; i++) {
                if (isSource(inventory, i, true)) hotbar.add(i);
            }
            if (!hotbar.isEmpty()) return hotbar.get(random.nextInt(hotbar.size()));
        }

        List<Integer> stored = new ArrayList<>();
        for (int i = 9; i < 36; i++) {
            if (isSource(inventory, i, false)) stored.add(i);
        }
        if (stored.isEmpty()) return -1;

        // Chọn ngẫu nhiên trong 3 ô totem gần ô vừa dùng lần trước (giống người hơn).
        int anchor = previousSource >= 9 && previousSource < 36 ? previousSource - 9 : random.nextInt(27);
        stored.sort(Comparator.comparingInt(index -> {
            int offset = index - 9;
            return Math.abs(offset % 9 - anchor % 9) + Math.abs(offset / 9 - anchor / 9);
        }));
        return stored.get(random.nextInt(Math.min(3, stored.size())));
    }

    private static boolean isSource(Inventory inventory, int index, boolean hotbar) {
        return index >= (hotbar ? 0 : 9) && index < 36 && inventory.getItem(index).is(Items.TOTEM_OF_UNDYING);
    }

    /** Chỉ số ô trong túi đồ (0-35) -> chỉ số ô trong inventoryMenu. */
    private static int menuSlot(int index) {
        return index < 9 ? index + 36 : index;
    }

    private static OffhandRefill.Offhand offhandState(ItemStack stack) {
        if (stack.isEmpty()) return OffhandRefill.Offhand.EMPTY;
        return stack.is(Items.TOTEM_OF_UNDYING) ? OffhandRefill.Offhand.TOTEM : OffhandRefill.Offhand.OTHER;
    }

    private static LocalPlayer player() {
        return Minecraft.getInstance().player;
    }
}
