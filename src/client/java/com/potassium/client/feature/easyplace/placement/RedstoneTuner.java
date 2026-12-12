package com.potassium.client.feature.easyplace.placement;

import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.HashMap;
import java.util.Map;
import com.potassium.client.feature.easyplace.schematic.SchematicManager;
import com.potassium.client.feature.easyplace.util.PlacementUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chỉnh repeater (số tick DELAY) và comparator (chế độ compare/subtract) cho khớp schematic
 * bằng cách chuột phải vào block đã đặt đúng hướng. Mỗi tick tối đa 1 lần click.
 * Cách làm: cứ mỗi lần chờ xong thì so lại trạng thái thật với schematic rồi click tiếp,
 * nên lag hay click lố cũng tự sửa dần (repeater quay vòng 1-2-3-4).
 */
@Environment(EnvType.CLIENT)
public final class RedstoneTuner {
    private static final int RADIUS = 5;
    private static final long BASE_REST_TICKS = 3L;

    private final Minecraft mc;
    private final Map<Long, Long> restUntil = new HashMap<>();

    public RedstoneTuner(Minecraft mc) {
        this.mc = mc;
    }

    public void reset() {
        this.restUntil.clear();
    }

    /** @return true nếu đã gửi góc xoay giả lên server (để người gọi trả góc thật lại). */
    public boolean tryTune(WorldSchematic world, LocalPlayer player, long tick, boolean repeaters, boolean comparators) {
        if (this.mc.level == null || this.mc.gameMode == null || (!repeaters && !comparators) || player.isShiftKeyDown()) {
            return false;
        }

        this.restUntil.entrySet().removeIf(entry -> entry.getValue() <= tick);
        Vec3 eye = PlacementUtil.getEyePos(player);
        double reach = player.blockInteractionRange();
        double reachSq = reach * reach;
        BlockPos center = player.blockPosition();
        MutableBlockPos mutable = new MutableBlockPos();
        BlockPos best = null;
        BlockHitResult bestHit = null;
        double bestDist = Double.MAX_VALUE;

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    mutable.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    double distSq = mutable.getCenter().distanceToSqr(eye);
                    if (distSq > reachSq || distSq >= bestDist || this.restUntil.containsKey(mutable.asLong())) {
                        continue;
                    }

                    if (!SchematicManager.inRenderLayer(mutable)) {
                        continue;
                    }

                    BlockState expected = world.getBlockState(mutable);
                    boolean isRepeater = repeaters && expected.getBlock() instanceof RepeaterBlock;
                    boolean isComparator = comparators && expected.getBlock() instanceof ComparatorBlock;
                    if (!isRepeater && !isComparator) {
                        continue;
                    }

                    BlockState actual = this.mc.level.getBlockState(mutable);
                    // chỉ chỉnh khi block đã đặt đúng loại và đúng hướng
                    if (actual.getBlock() != expected.getBlock()
                        || actual.getValue(BlockStateProperties.HORIZONTAL_FACING) != expected.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                        continue;
                    }

                    boolean differs = isRepeater
                        ? !actual.getValue(BlockStateProperties.DELAY).equals(expected.getValue(BlockStateProperties.DELAY))
                        : !actual.getValue(BlockStateProperties.MODE_COMPARATOR).equals(expected.getValue(BlockStateProperties.MODE_COMPARATOR));
                    if (!differs) {
                        continue;
                    }

                    BlockHitResult hit = this.aim(player, eye, reach, mutable, actual);
                    if (hit != null) {
                        best = mutable.immutable();
                        bestHit = hit;
                        bestDist = distSq;
                    } else {
                        this.restUntil.put(mutable.asLong(), tick + 10L);
                    }
                }
            }
        }

        if (best == null) {
            return false;
        }

        float[] look = PlacementUtil.calcRotation(eye, bestHit.getLocation());
        if (!RotationGate.ready(player, look[0], look[1])) {
            return false;
        }

        this.click(player, bestHit);
        this.restUntil.put(best.asLong(), tick + BASE_REST_TICKS + this.pingTicks(player));
        return true;
    }

    /** Nhắm vào mặt trên của block (repeater/comparator rất mỏng nên không nhắm vào tâm khối). */
    private BlockHitResult aim(LocalPlayer player, Vec3 eye, double reach, BlockPos pos, BlockState actual) {
        AABB box = actual.getShape(this.mc.level, pos).bounds();
        double topY = pos.getY() + box.maxY - 0.01;
        double cx = pos.getX() + (box.minX + box.maxX) / 2.0;
        double cz = pos.getZ() + (box.minZ + box.maxZ) / 2.0;
        double[][] offsets = {{0, 0}, {0.25, 0}, {-0.25, 0}, {0, 0.25}, {0, -0.25}};
        for (double[] offset : offsets) {
            Vec3 point = new Vec3(cx + offset[0], topY, cz + offset[1]);
            float[] rot = PlacementUtil.calcRotation(eye, point);
            BlockHitResult hit = PlacementUtil.rayTraceTowards(player, rot[0], rot[1], reach);
            if (hit != null && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
                return hit;
            }
        }

        return null;
    }

    private void click(LocalPlayer player, BlockHitResult hit) {
        Vec3 eye = PlacementUtil.getEyePos(player);
        float[] rot = PlacementUtil.calcRotation(eye, hit.getLocation());
        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        InteractionResult result;
        try {
            player.setYRot(rot[0]);
            player.setXRot(rot[1]);
            RotationGate.sendManual(player, rot[0], rot[1]);
            result = this.mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit);
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
        }

        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
        }
    }

    /** Chờ server báo trạng thái mới về trước khi click tiếp, nếu không sẽ click lố. */
    private long pingTicks(LocalPlayer player) {
        PlayerInfo info = player.connection.getPlayerInfo(player.getUUID());
        return info == null ? 0L : Math.min(10L, info.getLatency() / 50L);
    }

    private void sendRotation(LocalPlayer player, float yaw, float pitch) {
        player.connection
            .send(
                new ServerboundMovePlayerPacket.PosRot(
                    player.getX(), player.getY(), player.getZ(), yaw, pitch, player.onGround(), player.horizontalCollision
                )
            );
    }
}
