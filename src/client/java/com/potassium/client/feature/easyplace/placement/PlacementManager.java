package com.potassium.client.feature.easyplace.placement;

import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.HashMap;
import java.util.Map;
import com.potassium.client.feature.combat.Rotation;
import com.potassium.client.feature.combat.ServerRotation;
import com.potassium.client.feature.easyplace.inventory.InventoryManager;
import com.potassium.client.feature.easyplace.inventory.InventoryPickResult;
import com.potassium.client.feature.easyplace.schematic.SchematicManager;
import com.potassium.client.feature.easyplace.util.BlockStateUtil;
import com.potassium.client.feature.easyplace.util.PlacementUtil;
import com.potassium.client.feature.easyplace.util.StateRules;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Logic tìm mục tiêu / chọn item / tính góc lấy từ PlacementManager của Anubis.
 * Khác bản gốc: không Baritone, không chờ server ACK, không thông báo,
 * xoay bằng packet (camera của bạn đứng yên) và đặt nhiều block mỗi tick.
 */
@Environment(EnvType.CLIENT)
public final class PlacementManager {
    private static final double MAX_YAW_CHANGE = 180.0;

    private enum Step { NONE, SKIPPED, PLACED }

    private final Minecraft mc;
    private final SchematicManager schematicManager;
    private final InventoryManager inventoryManager;
    private final DependencyManager dependencyManager;
    private final WaterPlacer waterPlacer;
    private final RedstoneTuner redstoneTuner;
    private final PlacementAudit audit;
    private static PlacementManager active;
    /** Lệnh đặt đang xử lý (chế độ Sync): ngắm -> (đã khớp) -> đặt ở tick kế tiếp. */
    private Pending current;
    private double maxReach = 4.5;
    /** Lệnh đã ngắm xong, sẽ click ở đầu gói di chuyển của tick này (Pipeline). */
    private Pending firing;
    private long lastAimTick = -1000L;
    private PlacementConfig lastConfig;
    /** Giữ đầu ở điểm vừa đặt thêm một lúc; hết việc mới trả về camera thật. */
    private float holdYaw;
    private float holdPitch;
    private long holdUntil = -1L;
    private static final long AIM_TIMEOUT_TICKS = 16L;
    private static final long HOLD_TICKS = 20L;

    private record Pending(
        PlacementTarget found, BlockPos targetPos, BlockState expected, BlockHitResult hit, float yaw, float pitch,
        float aimYaw, float aimPitch, boolean tempSneak, boolean exec, long tick, long startTick, float heldYaw, float heldPitch) {
        /** Khối cần góc facing giả (khác góc ngắm vào điểm click). */
        boolean override() {
            return Math.abs(Mth.wrapDegrees(this.yaw - this.aimYaw)) > 0.01F || Math.abs(this.pitch - this.aimPitch) > 0.01F;
        }

        /** Đã ngắm khớp ở tick này: tick kế tiếp đặt. heldYaw/heldPitch = góc server đang giữ. */
        Pending aligned(long atTick, float heldYaw, float heldPitch) {
            return new Pending(this.found, this.targetPos, this.expected, this.hit, this.yaw, this.pitch,
                this.aimYaw, this.aimPitch, this.tempSneak, true, atTick, this.startTick, heldYaw, heldPitch);
        }
    }
    private final Map<Long, Long> blockedUntil = new HashMap<>();
    private final Map<Long, Long> lastPlaced = new HashMap<>();
    private final Map<Long, Integer> repeats = new HashMap<>();
    private long tick;
    private long lastPlacementTick = -1000L;
    private long placedCount;

    public PlacementManager(Minecraft mc) {
        this.mc = mc;
        this.schematicManager = new SchematicManager(mc);
        this.inventoryManager = new InventoryManager(mc);
        this.dependencyManager = new DependencyManager(mc);
        this.waterPlacer = new WaterPlacer(mc);
        this.redstoneTuner = new RedstoneTuner(mc);
        this.audit = new PlacementAudit(mc);
        active = this;
    }

    public long placedCount() {
        return this.placedCount;
    }

    public void reset() {
        this.blockedUntil.clear();
        this.lastPlaced.clear();
        this.repeats.clear();
        this.inventoryManager.reset();
        this.waterPlacer.reset();
        this.redstoneTuner.reset();
        this.audit.clear();
        this.current = null;
        this.holdUntil = -1L;
        RotationGate.clearSnap();
        this.schematicManager.clear();
        this.lastPlacementTick = -1000L;
    }

    /** Gọi 1 lần mỗi client tick (đầu tick). */
    public void tick(PlacementConfig config) {
        this.tick++;
        RotationGate.clearSnap();
        this.maxReach = config.maxReach();
        this.firing = null;
        FreezeTick.set(false);
        this.lastConfig = config;
        RotationGate.setMode(config.rotationMode());
        this.audit.setLogging(config.debugPlacement());
        this.audit.tick(this.tick);
        // Ô bị server từ chối (ghost): nghỉ lâu hơn để không dội lệnh đặt liên tục lên server.
        for (BlockPos failed : this.audit.drainFailures()) {
            this.block(failed, 40L);
        }
        LocalPlayer player = this.mc.player;
        if (player == null || this.mc.level == null || this.mc.gameMode == null) {
            this.schematicManager.clear();
            return;
        }

        this.blockedUntil.entrySet().removeIf(entry -> entry.getValue() <= this.tick);
        if (this.tick % 100L == 0L) {
            this.lastPlaced.values().removeIf(t -> this.tick - t > 100L);
            this.repeats.keySet().retainAll(this.lastPlaced.keySet());
        }

        boolean sync = RotationGate.isSync(player);
        if (!sync) {
            this.current = null;
            this.holdUntil = -1L;
        }

        if (sync && this.current != null) {
            Pending c = this.current;
            if (c.exec() && !c.override() && c.tick() + 1 == this.tick) {
                // Pipeline: click khối này ở đầu gói di chuyển của tick này (góc server đã đúng từ tick trước),
                // đồng thời chọn khối kế tiếp để gói đó mang luôn góc ngắm của nó.
                this.firing = c;
                this.current = null;
                this.block(c.targetPos(), 3L);
                this.holdYaw = c.heldYaw();
                this.holdPitch = c.heldPitch();
                this.holdUntil = this.tick + HOLD_TICKS;
                // Khối kế tiếp được chọn SAU khi click (xem beforeMovementPacket): lúc đó client đã dự đoán khối vừa đặt,
                // nên khối tựa vào nó được chọn ngay mà không chờ server.
                FreezeTick.set(true);
                RotationGate.requestFlick(c.heldYaw(), c.heldPitch());
                return;
            } else if (this.advanceCurrent(player)) {
                FreezeTick.set(this.current != null && this.current.exec());
                return;
            }
        }

        this.planStep(config, player);
        FreezeTick.set(sync && (this.firing != null || this.current != null && this.current.exec()));
        // Không có chỗ nào cần đặt ngay: vẫn giữ đầu ở điểm vừa đặt một lúc; hết hạn thì không yêu cầu nữa
        // và ServerRotation tự trả đầu về camera thật.
        if (sync && this.current == null && this.tick <= this.holdUntil) {
            RotationGate.requestFlick(this.holdYaw, this.holdPitch);
        }
    }

    private void planStep(PlacementConfig config, LocalPlayer player) {
        this.planStep(config, player, false);
    }

    private void planStep(PlacementConfig config, LocalPlayer player, boolean blocksOnly) {
        if (!RotationGate.canRotate(player)) {
            return;
        }

        long wait = config.tickDelay() + Math.min(20, this.audit.streak() * 2);
        // Sync cần 2 tick (ngắm rồi đặt) nên bắt đầu ngắm sớm 1 tick để khối đặt đúng nhịp.
        long since = this.tick - this.lastPlacementTick;
        if (RotationGate.isSync(player)) {
            if (this.tick - this.lastAimTick < wait + 1L) {
                return;
            }
        } else if (since <= wait) {
            return;
        }

        if (!this.schematicManager.hasActiveSchematic()) {
            return;
        }

        WorldSchematic world = this.schematicManager.getSchematicWorld();
        if (world == null) {
            return;
        }

        // Chỉ đặt tiếp khi các lệnh trước đã được server trả lời (mặc định lần lượt từng lệnh, như Anubis gốc).
        // Pipeline: không chờ server ack từng lệnh (ping 350ms = ~7 tick chờ mỗi block); chỉ chặn khi quá nhiều lệnh treo.
        int inFlightCap = RotationGate.isSync(player) ? Math.max(config.maxInFlight(), 24) : config.maxInFlight();
        int budget = Math.min(Math.max(1, config.placesPerTick()), Math.max(0, inFlightCap - this.audit.inFlight()));
        for (int i = 0; i < budget; i++) {
            Step step = this.placeOne(config, world, player);
            if (step == Step.NONE) {
                break;
            }

            if (step == Step.PLACED) {
                this.lastPlacementTick = this.tick;
            }
        }

        if (blocksOnly) {
            return;
        }

        // Nước/dung nham theo schematic (xô): đặt nguồn và làm ngập lá/rễ cây, tối đa 1 lần mỗi tick.
        if ((config.placeWater() || config.placeLava() || config.waterlogBlocks())
            && this.waterPlacer.tryPlace(
                world, player, this.inventoryManager, config.inventoryPickSource(), this.tick,
                config.placeWater(), config.placeLava(), config.waterlogBlocks())) {
            this.lastPlacementTick = this.tick;
        }

        // Chỉnh tick repeater / chế độ comparator theo schematic (click chuột phải), tối đa 1 lần mỗi tick.
        if ((config.tuneRepeaters() || config.tuneComparators())
            && this.redstoneTuner.tryTune(world, player, this.tick, config.tuneRepeaters(), config.tuneComparators())) {
            this.lastPlacementTick = this.tick;
        }
    }

    private Step placeOne(PlacementConfig config, WorldSchematic world, LocalPlayer player) {
        this.dependencyManager.setSmartFacing(config.smartFacing());
        this.dependencyManager.setMaxReach(config.maxReach());
        PlacementTarget found = this.dependencyManager
            .searchForPlaceables(
                world,
                config.hopperForceFacing(),
                config.fovFilter(),
                (float)config.fovDegrees(),
                MAX_YAW_CHANGE,
                0.0F,
                null,
                this.blockedUntil::containsKey
            );
        if (found == null) {
            return Step.NONE;
        }

        BlockPos targetPos = found.targetPos();
        BlockState expected = world.getBlockState(targetPos);
        Item required = BlockStateUtil.requiredItem(expected);
        if (required == null) {
            this.block(targetPos, 40L);
            return Step.SKIPPED;
        }

        InventoryPickResult pick = this.inventoryManager.prepare(config.inventoryPickSource(), required, this.tick, false);
        if (pick.status() == InventoryPickResult.Status.WAITING) {
            return Step.NONE;
        }

        if (pick.status() == InventoryPickResult.Status.MISSING) {
            this.block(targetPos, 20L);
            return Step.SKIPPED;
        }

        boolean needsSneak = Clicks.usesClick(this.mc.level, found.neighborPos(), false) || found.sneak();
        // Không bắt người chơi giữ Shift: tự ngồi đúng 1 nhịp quanh lệnh đặt rồi đứng lại.
        boolean tempSneak = needsSneak && !player.isShiftKeyDown();

        if (player.getBoundingBox().intersects(new AABB(targetPos))) {
            this.block(targetPos, 2L);
            return Step.SKIPPED;
        }

        if (player.getInventory().getSelectedSlot() != found.hotbarSlot()) {
            player.getInventory().setSelectedSlot(found.hotbarSlot());
        }

        float yaw = found.yaw();
        float pitch = found.pitch();
        float aimYaw = yaw;
        float aimPitch = pitch;
        double reach = Math.min(player.blockInteractionRange(), config.maxReach());
        BlockHitResult hit;
        if (found.lookOverride() && found.hitCursor() != null) {
            // Xoay giả để block ra đúng hướng; tia nhìn thật vẫn phải nhắm trúng điểm đặt (thử tâm rồi các điểm lệch trên mặt).
            Vec3 eyeNow = PlacementUtil.getEyePos(player);
            hit = null;
            for (Vec3 cursor : this.probes(found, found.hitCursor())) {
                float[] aimRot = PlacementUtil.calcRotation(eyeNow, cursor);
                BlockHitResult candidate = PlacementUtil.rayTraceTowards(player, aimRot[0], aimRot[1], reach);
                if (this.hitsTarget(candidate, found)) {
                    aimYaw = aimRot[0];
                    aimPitch = aimRot[1];
                    hit = candidate;
                    break;
                }
            }

            if (hit == null) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }
        } else {
            hit = PlacementUtil.rayTraceTowards(player, yaw, pitch, reach);
        }

        if (!found.lookOverride() && !this.hitsTarget(hit, found)) {
            Vec3 eye = PlacementUtil.getEyePos(player);
            if (!PlacementUtil.isFaceVisibleToEye(found.neighborPos(), found.clickedFace(), eye)) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }

            Vec3 baseCursor = found.hitCursor() != null
                ? found.hitCursor()
                : PlacementUtil.faceCenterCursor(found.neighborPos(), found.clickedFace());
            hit = null;
            for (Vec3 cursor : this.probes(found, baseCursor)) {
                float[] rot = PlacementUtil.calcRotation(eye, cursor);
                BlockHitResult candidate = PlacementUtil.rayTraceTowards(player, rot[0], rot[1], reach);
                if (this.hitsTarget(candidate, found)) {
                    yaw = rot[0];
                    pitch = rot[1];
                    aimYaw = yaw;
                    aimPitch = pitch;
                    hit = candidate;
                    break;
                }
            }

            if (hit == null) {
                this.block(targetPos, 5L);
                return Step.SKIPPED;
            }
        }

        if (RotationGate.isSync(player)) {
            // Sync 2 giai đoạn: tick này chỉ NGẮM (gói di chuyển mang góc nhìn đúng điểm click), tick sau mới đặt.
            RotationGate.requestFlick(aimYaw, aimPitch);
            this.lastAimTick = this.tick;
            this.current = new Pending(found, targetPos, expected, hit, yaw, pitch, aimYaw, aimPitch, tempSneak, false,
                this.tick, this.tick, aimYaw, aimPitch);
            return Step.NONE;
        }

        // Silent: hướng nhìn đi cùng gói di chuyển thường; chưa tới lượt thì đợi tick sau rồi đặt.
        if (!RotationGate.ready(player, yaw, pitch)) {
            return Step.NONE;
        }

        return this.execute(player, found, targetPos, expected, hit, yaw, pitch, tempSneak);
    }

    /** Gọi từ mixin ngay sau khi LocalPlayer gửi gói di chuyển của tick (chế độ Sync). */
    public static void afterMovementPacket() {
        PlacementManager manager = active;
        if (manager != null) {
            manager.runPending();
        }
    }

    /**
     * Đầu mỗi tick khi đang có lệnh đặt dở. Trả về true nếu lệnh vẫn còn (không chọn mục tiêu mới).
     * Đang ngắm: tiếp tục yêu cầu góc ngắm. Đã khớp: tick này là tick đặt.
     */
    private boolean advanceCurrent(LocalPlayer player) {
        Pending c = this.current;
        BlockState now = this.mc.level.getBlockState(c.targetPos());
        boolean free = now.isAir() || now.canBeReplaced() || StateRules.slabHalf(now, c.expected());
        if (!free || this.tick - c.startTick() > AIM_TIMEOUT_TICKS || c.exec() && c.tick() + 1 != this.tick) {
            if (free) {
                this.block(c.targetPos(), 3L);
            }

            this.current = null;
            return false;
        }

        // Luôn giữ đầu ở điểm ngắm (kể cả tick đặt), ServerRotation lo cho chuyển động khớp góc gửi.
        RotationGate.requestFlick(c.aimYaw(), c.aimPitch());
        if (c.exec() && c.override()) {
            RotationGate.snap(c.yaw(), c.pitch());
        }

        return true;
    }

    private void runPending() {
        Pending c = this.current;
        LocalPlayer player = this.mc.player;
        if (c == null || player == null || this.mc.level == null || this.mc.gameMode == null) {
            return;
        }

        RotationGate.clearSnap();
        if (!c.exec()) {
            // Đang ngắm: khi server đã giữ đúng góc ngắm (và nhân vật đứng yên) thì tick sau đặt.
            if (RotationGate.sentMatches(c.aimYaw(), c.aimPitch())) {
                Rotation held = ServerRotation.sent();
                this.current = c.aligned(this.tick, held.yaw(), held.pitch());
            }

            return;
        }

        if (c.tick() + 1 != this.tick) {
            return;
        }

        this.current = null;
        this.fire(c, player);
    }

    /** Pipeline: gọi ngay trước gói di chuyển của tick (mixin sendPosition HEAD). */
    public static void beforeMovementPacket() {
        PlacementManager manager = active;
        if (manager != null && manager.firing != null) {
            Pending c = manager.firing;
            manager.firing = null;
            LocalPlayer player = manager.mc.player;
            if (player != null && manager.mc.level != null && manager.mc.gameMode != null) {
                manager.fire(c, player);
                manager.planAfterFire(player);
            }
        }
    }

    /**
     * Pipeline: ngay sau khi click khối hiện tại, chọn khối kế tiếp (client đã dự đoán khối vừa đặt nên nó là điểm tựa hợp lệ)
     * và đặt đúng góc ngắm của nó vào gói di chuyển sắp gửi.
     */
    private void planAfterFire(LocalPlayer player) {
        PlacementConfig config = this.lastConfig;
        if (config == null || this.current != null || !RotationGate.isSync(player)) {
            return;
        }

        // Việc chọn khối dùng góc camera thật (bộ lọc FOV, thứ tự ưu tiên), không phải góc đang đổi tạm của tick.
        float[] camera = ServerRotation.camera(player);
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        player.setYRot(camera[0]);
        player.setXRot(camera[1]);
        try {
            this.planStep(config, player, true);
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }

        Pending next = this.current;
        if (next != null && !next.exec()) {
            RotationGate.snap(next.aimYaw(), next.aimPitch());
        }
    }

    private void fire(Pending c, LocalPlayer player) {
        BlockState now = this.mc.level.getBlockState(c.targetPos());
        if (!(now.isAir() || now.canBeReplaced() || StateRules.slabHalf(now, c.expected()))) {
            return;
        }

        if (!FreezeTick.isStill(player)) {
            return;
        }

        if (c.override() ? !RotationGate.sentExactly(c.yaw(), c.pitch()) : !RotationGate.sentMatches(c.aimYaw(), c.aimPitch())) {
            return;
        }

        // Người chơi đã di chuyển từ lúc ngắm: bắn lại tia từ mắt hiện tại theo đúng góc server đang giữ, và lấy điểm
        // click từ tia đó (Grim kiểm tra tia nhìn có trúng mặt block được click không).
        double reach = Math.min(player.blockInteractionRange(), this.maxReach);
        BlockHitResult fresh = PlacementUtil.rayTraceFrom(player, PlacementUtil.getEyePos(player), c.heldYaw(), c.heldPitch(), reach);
        if (!this.hitsTarget(fresh, c.found())) {
            return;
        }

        float useYaw = c.override() ? c.yaw() : c.heldYaw();
        float usePitch = c.override() ? c.pitch() : c.heldPitch();
        // Đối chiếu lần cuối bằng đúng góc sẽ dùng: sai hướng thì không đặt (tốt hơn đặt sai rồi phải phá).
        if (!this.dependencyManager.verify(
                c.expected(), c.targetPos(), fresh, useYaw, usePitch,
                c.found().hotbarSlot(), c.tempSneak() || player.isShiftKeyDown())) {
            this.block(c.targetPos(), 3L);
            return;
        }

        int ownSlot = player.getInventory().getSelectedSlot();
        if (ownSlot != c.found().hotbarSlot()) {
            player.getInventory().setSelectedSlot(c.found().hotbarSlot());
        }

        Step step = this.execute(player, c.found(), c.targetPos(), c.expected(), fresh, useYaw, usePitch, c.tempSneak());
        if (this.current != null && this.current.found().hotbarSlot() != player.getInventory().getSelectedSlot()) {
            // Khối kế tiếp (đã chọn trước trong cùng tick) cần ô khác: trả lại.
            player.getInventory().setSelectedSlot(this.current.found().hotbarSlot());
        }

        if (step == Step.PLACED) {
            this.lastPlacementTick = this.tick;
        }

        // Khối xoay giả: đặt xong quay về góc đang giữ ngay trong tick, góc facing chỉ tồn tại giữa 2 gói.
        if (c.override()) {
            RotationGate.sendNow(player, c.heldYaw(), c.heldPitch());
        }

        // Giữ đầu ở chỗ vừa đặt; tick sau nếu còn chỗ khác thì chuyển thẳng sang đó, hết việc mới trả về camera.
        this.holdYaw = c.heldYaw();
        this.holdPitch = c.heldPitch();
        this.holdUntil = this.tick + HOLD_TICKS;
    }

    private Step execute(
        LocalPlayer player, PlacementTarget found, BlockPos targetPos, BlockState expected, BlockHitResult hit, float yaw, float pitch, boolean tempSneak) {
        // Xoay âm thầm: đổi góc tạm thời, gửi packet góc cho server, đặt block, rồi trả lại góc cũ.
        // Camera của bạn không bao giờ bị kéo vì mọi thứ xảy ra trong cùng một tick, trước khi vẽ khung hình.
        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        InteractionResult result;
        Input realKeys = player.input.keyPresses;
        boolean wasShift = player.isShiftKeyDown();
        try {
            if (tempSneak) {
                Input sneakKeys = new Input(realKeys.forward(), realKeys.backward(), realKeys.left(),
                    realKeys.right(), realKeys.jump(), true, realKeys.sprint());
                player.input.keyPresses = sneakKeys;
                player.setShiftKeyDown(true);
                player.connection.send(new ServerboundPlayerInputPacket(sneakKeys));
            }

            player.setYRot(yaw);
            player.setXRot(pitch);
            result = this.mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
            if (tempSneak) {
                player.input.keyPresses = realKeys;
                player.setShiftKeyDown(wasShift);
                player.connection.send(new ServerboundPlayerInputPacket(realKeys));
            }
        }

        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
            this.placedCount++;
            this.markPlaced(targetPos);
            this.audit.record(expected, found, tempSneak, this.tick, hit);
            this.schematicManager.invalidate();
            this.inventoryManager.reset();
        } else {
            this.block(targetPos, 5L);
        }

        return Step.PLACED;
    }

    /** 5 điểm click trên mặt được click: điểm gốc rồi 4 điểm lệch theo 2 trục nằm trong mặt (khối góc khuất vẫn có điểm trúng). */
    private java.util.List<Vec3> probes(PlacementTarget found, Vec3 base) {
        Direction face = found.clickedFace();
        java.util.List<Vec3> list = new java.util.ArrayList<>(5);
        list.add(base);
        double o = 0.3;
        if (face.getAxis() != Direction.Axis.X) {
            list.add(base.add(o, 0.0, 0.0));
            list.add(base.add(-o, 0.0, 0.0));
        }

        if (face.getAxis() != Direction.Axis.Y) {
            list.add(base.add(0.0, o, 0.0));
            list.add(base.add(0.0, -o, 0.0));
        }

        if (face.getAxis() != Direction.Axis.Z) {
            list.add(base.add(0.0, 0.0, o));
            list.add(base.add(0.0, 0.0, -o));
        }

        return list;
    }

    private boolean hitsTarget(BlockHitResult hit, PlacementTarget found) {
        return hit != null
            && hit.getType() == HitResult.Type.BLOCK
            && hit.getBlockPos().equals(found.neighborPos())
            && hit.getDirection() == found.clickedFace();
    }

    /** Nếu cùng 1 ô bị đặt lại liên tục (server từ chối), tăng dần thời gian nghỉ. */
    private void markPlaced(BlockPos pos) {
        long key = pos.asLong();
        Long previous = this.lastPlaced.put(key, this.tick);
        if (previous != null && this.tick - previous <= 40L) {
            int n = this.repeats.merge(key, 1, Integer::sum);
            this.block(pos, Math.min(200L, 4L << Math.min(5, n)));
        } else {
            this.repeats.remove(key);
            this.block(pos, 2L);
        }
    }

    private void block(BlockPos pos, long ticks) {
        this.blockedUntil.put(pos.asLong(), this.tick + ticks);
    }
}
