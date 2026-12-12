package com.potassium.client.feature.easyplace.placement;

import fi.dy.masa.litematica.world.WorldSchematic;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.potassium.client.feature.easyplace.inventory.InventoryManager;
import com.potassium.client.feature.easyplace.inventory.InventoryPickResult;
import com.potassium.client.feature.easyplace.inventory.InventoryPickSourceMode;
import com.potassium.client.feature.easyplace.schematic.SchematicManager;
import com.potassium.client.feature.easyplace.util.PlacementUtil;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Đặt nước / dung nham theo schematic bằng xô:
 *  - ô schematic là nước nguồn hoặc dung nham nguồn -> đổ vào ô đó (bật/tắt riêng từng loại);
 *  - block có waterlogged=true trong schematic (lá, rễ ngập nước...) đã được đặt nhưng chưa ngập -> đổ nước vào chính block đó.
 * Mỗi tick đặt tối đa 1 lần; xoay bằng packet như PlacementManager (camera đứng yên).
 */
@Environment(EnvType.CLIENT)
public final class WaterPlacer {
    private static final int RADIUS = 5;
    private static final int MAX_TRIES = 12;
    private static final double TANGENT_OFFSET = 0.3;
    private static final double[][] BLOCK_OFFSETS = {
        {0, 0, 0}, {0, 0.4, 0}, {0, -0.4, 0}, {0.4, 0, 0}, {-0.4, 0, 0}, {0, 0, 0.4}, {0, 0, -0.4}
    };

    private record Candidate(BlockPos pos, double distSq, boolean waterlog, Item bucket, Fluid fluid) {
    }

    private record Aim(float yaw, float pitch) {
    }

    private final Minecraft mc;
    private final Map<Long, Long> restUntil = new HashMap<>();
    private final Map<Long, Long> lastTry = new HashMap<>();
    private final Map<Long, Integer> repeats = new HashMap<>();
    private final Map<Item, Long> noBucketUntil = new HashMap<>();

    public WaterPlacer(Minecraft mc) {
        this.mc = mc;
    }

    public void reset() {
        this.restUntil.clear();
        this.lastTry.clear();
        this.repeats.clear();
        this.noBucketUntil.clear();
    }

    /** @return true nếu đã gửi góc xoay giả lên server (để người gọi trả góc thật lại). */
    public boolean tryPlace(
        WorldSchematic world,
        LocalPlayer player,
        InventoryManager inventory,
        InventoryPickSourceMode source,
        long tick,
        boolean placeSources,
        boolean placeLava,
        boolean waterlog
    ) {
        if (this.mc.level == null || this.mc.gameMode == null || (!placeSources && !placeLava && !waterlog)) {
            return false;
        }

        this.restUntil.entrySet().removeIf(entry -> entry.getValue() <= tick);
        if (tick % 200L == 0L) {
            this.lastTry.values().removeIf(t -> tick - t > 200L);
            this.repeats.keySet().retainAll(this.lastTry.keySet());
        }

        Vec3 eye = PlacementUtil.getEyePos(player);
        double reach = player.blockInteractionRange();
        double maxDistSq = (reach + 1.0) * (reach + 1.0);
        BlockPos center = player.blockPosition();
        MutableBlockPos mutable = new MutableBlockPos();
        List<Candidate> candidates = new ArrayList<>();

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    mutable.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (this.restUntil.containsKey(mutable.asLong())) {
                        continue;
                    }

                    double distSq = mutable.getCenter().distanceToSqr(eye);
                    if (distSq > maxDistSq || !SchematicManager.inRenderLayer(mutable)) {
                        continue;
                    }

                    BlockState expected = world.getBlockState(mutable);
                    if (expected.isAir()) {
                        continue;
                    }

                    FluidState want = expected.getFluidState();
                    if (!want.isSource()) {
                        continue;
                    }

                    boolean wantWater = want.is(FluidTags.WATER);
                    boolean wantLava = want.is(FluidTags.LAVA);
                    if (!wantWater && !wantLava) {
                        continue;
                    }

                    BlockState actual = this.mc.level.getBlockState(mutable);
                    FluidState have = actual.getFluidState();
                    if (have.isSource() && have.is(wantWater ? FluidTags.WATER : FluidTags.LAVA)) {
                        continue; // đã có đúng loại nguồn (hoặc block đã ngập nước)
                    }

                    if (expected.getBlock() instanceof LiquidBlock) {
                        // ô nước/dung nham nguồn trong schematic
                        boolean replaceable = actual.isAir() || actual.canBeReplaced() || actual.getBlock() instanceof LiquidBlock;
                        if (wantWater && placeSources && replaceable && !have.is(FluidTags.LAVA)) {
                            candidates.add(new Candidate(mutable.immutable(), distSq, false, Items.WATER_BUCKET, Fluids.WATER));
                        } else if (wantLava && placeLava && replaceable && !have.is(FluidTags.WATER)) {
                            candidates.add(new Candidate(mutable.immutable(), distSq, false, Items.LAVA_BUCKET, Fluids.LAVA));
                        }
                    } else if (wantWater
                        && waterlog
                        && expected.hasProperty(BlockStateProperties.WATERLOGGED)
                        && expected.getValue(BlockStateProperties.WATERLOGGED)
                        && actual.getBlock() == expected.getBlock()
                        && actual.hasProperty(BlockStateProperties.WATERLOGGED)) {
                        // block đã đặt đúng nhưng chưa ngập nước (lá, rễ cây...)
                        candidates.add(new Candidate(mutable.immutable(), distSq, true, Items.WATER_BUCKET, Fluids.WATER));
                    }
                }
            }
        }

        if (candidates.isEmpty()) {
            return false;
        }

        candidates.sort(Comparator.comparingDouble(Candidate::distSq));
        int tries = 0;
        for (Candidate candidate : candidates) {
            if (tries++ >= MAX_TRIES) {
                break;
            }

            Long noBucket = this.noBucketUntil.get(candidate.bucket());
            if (noBucket != null && tick < noBucket) {
                continue;
            }

            InventoryPickResult pick = inventory.prepare(source, candidate.bucket(), tick, false);
            if (pick.status() == InventoryPickResult.Status.WAITING) {
                return false;
            }

            int slot = this.findBucketSlot(player, candidate.bucket());
            if (pick.status() == InventoryPickResult.Status.MISSING || slot < 0) {
                this.noBucketUntil.put(candidate.bucket(), tick + 40L); // thiếu xô: nghỉ 2 giây rồi thử lại
                continue;
            }

            Aim aim = candidate.waterlog()
                ? this.aimAtBlock(player, eye, reach, candidate.pos())
                : this.aimAtNeighbor(player, eye, reach, candidate.pos(), candidate.fluid());
            if (aim == null) {
                this.restUntil.put(candidate.pos().asLong(), tick + 10L);
                continue;
            }

            if (!RotationGate.ready(player, aim.yaw(), aim.pitch())) {
                return false;
            }

            this.use(player, slot, aim, candidate.pos(), tick);
            return true;
        }

        return false;
    }

    private int findBucketSlot(LocalPlayer player, Item bucket) {
        for (int slot = 0; slot < 9; slot++) {
            if (player.getInventory().getItem(slot).getItem() == bucket) {
                return slot;
            }
        }

        return -1;
    }

    /** Ngập nước block có sẵn: nhìn thẳng vào chính block đó rồi đổ nước. */
    private Aim aimAtBlock(LocalPlayer player, Vec3 eye, double reach, BlockPos pos) {
        Vec3 center = pos.getCenter();
        for (double[] offset : BLOCK_OFFSETS) {
            Vec3 point = center.add(offset[0], offset[1], offset[2]);
            float[] rot = PlacementUtil.calcRotation(eye, point);
            BlockHitResult hit = PlacementUtil.rayTraceTowards(player, rot[0], rot[1], reach);
            if (hit != null && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
                return new Aim(rot[0], rot[1]);
            }
        }

        return null;
    }

    /** Đặt nước nguồn vào ô trống: nhìn vào mặt của block bên cạnh hướng về ô đó. */
    private Aim aimAtNeighbor(LocalPlayer player, Vec3 eye, double reach, BlockPos pos, Fluid fluid) {
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = pos.relative(dir);
            BlockState state = this.mc.level.getBlockState(neighbor);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.getShape(this.mc.level, neighbor).isEmpty()) {
                continue;
            }

            // block chứa được chất lỏng (bậc thang, slab... với nước) sẽ bị ngập luôn thay vì đổ vào ô mong muốn
            if (state.getBlock() instanceof LiquidBlockContainer container
                && container.canPlaceLiquid(player, this.mc.level, neighbor, state, fluid)) {
                continue;
            }

            Direction face = dir.getOpposite();
            Vec3 base = PlacementUtil.faceCenterCursor(neighbor, face);
            List<Vec3> points = new ArrayList<>();
            points.add(base);
            for (Direction tangent : Direction.values()) {
                if (tangent.getAxis() != face.getAxis()) {
                    points.add(base.add(tangent.getStepX() * TANGENT_OFFSET, tangent.getStepY() * TANGENT_OFFSET, tangent.getStepZ() * TANGENT_OFFSET));
                }
            }

            for (Vec3 point : points) {
                float[] rot = PlacementUtil.calcRotation(eye, point);
                BlockHitResult hit = PlacementUtil.rayTraceTowards(player, rot[0], rot[1], reach);
                if (hit != null
                    && hit.getType() == HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(neighbor)
                    && hit.getDirection() == face) {
                    return new Aim(rot[0], rot[1]);
                }
            }
        }

        return null;
    }

    private void use(LocalPlayer player, int slot, Aim aim, BlockPos pos, long tick) {
        if (player.getInventory().getSelectedSlot() != slot) {
            player.getInventory().setSelectedSlot(slot);
        }

        float ownYaw = player.getYRot();
        float ownPitch = player.getXRot();
        InteractionResult result;
        try {
            player.setYRot(aim.yaw());
            player.setXRot(aim.pitch());
            RotationGate.sendManual(player, aim.yaw(), aim.pitch());
            result = this.mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        } finally {
            player.setYRot(ownYaw);
            player.setXRot(ownPitch);
        }

        if (result.consumesAction()) {
            player.swing(InteractionHand.MAIN_HAND);
        }

        this.markTried(pos.asLong(), tick);
    }

    /** Cùng 1 ô bị thử lại liên tục (server từ chối) thì nghỉ lâu dần. */
    private void markTried(long key, long tick) {
        Long previous = this.lastTry.put(key, tick);
        if (previous != null && tick - previous <= 60L) {
            int n = this.repeats.merge(key, 1, Integer::sum);
            this.restUntil.put(key, tick + Math.min(200L, 8L << Math.min(5, n)));
        } else {
            this.repeats.remove(key);
            this.restUntil.put(key, tick + 6L);
        }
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
