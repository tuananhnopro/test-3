package com.potassium.client.feature.farm;

import java.util.function.Predicate;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Logic Auto Spruce Farmer 0.2.0 (bản source Mojang của bạn): trồng + bón + chặt mega spruce 2x2,
 * có phá lá chắn khi cây mọc thấp. Các hằng số cũ nay là tham số chỉnh được (configure).
 */
public final class SpruceFarmLogic {
    private static final int CLEAR_HEIGHT = 7;
    private static final int BONE_MEAL_SLOT = 8;
    private static final int SAPLING_SLOT = 7;
    private static final int SWAP_WAIT = 2;

    private final Runnable onFail;

    // Tham số chỉnh được
    private int radius = 4;
    private int actionDelay = 0;
    private int chopWait = 3;
    private int plantsPerTick = 4;
    private int boneMealsPerTick = 2;

    private BlockPos target;
    private boolean locked;
    private boolean hintShown;
    private int timer;

    public SpruceFarmLogic(Runnable onFail) {
        this.onFail = onFail;
    }

    public void configure(int radius, int actionDelay, int chopWait, int plantsPerTick, int boneMealsPerTick) {
        this.radius = Math.max(1, radius);
        this.actionDelay = Math.max(0, actionDelay);
        this.chopWait = Math.max(0, chopWait);
        this.plantsPerTick = Math.max(1, plantsPerTick);
        this.boneMealsPerTick = Math.max(1, boneMealsPerTick);
    }

    public void reset() {
        if (!this.locked) {
            this.target = null;
        }
        this.timer = 0;
        this.hintShown = false;
    }

    public BlockPos getTarget() {
        return this.target;
    }

    /** Dùng cho hộp hiển thị: xanh nếu ổn, đỏ nếu có vấn đề. Cây đang mọc/đang chặt luôn tính là ổn. */
    public boolean isTargetValid(Minecraft mc) {
        if (this.target == null || mc.player == null || mc.level == null) {
            return false;
        }
        return this.findBaseLog(mc, this.target) != null || this.check(mc, this.target) == null;
    }

    public boolean hasLockedPosition() {
        return this.locked && this.target != null;
    }

    /** Chữ hiện trên nút trong menu. */
    public String positionLabel() {
        if (this.locked && this.target != null) {
            return this.target.getX() + " " + this.target.getY() + " " + this.target.getZ();
        }
        return "Set here";
    }

    public void setPosition(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }

        HitResult hr = mc.hitResult;
        if (hr instanceof BlockHitResult bhr
            && hr.getType() == HitResult.Type.BLOCK
            && bhr.getDirection() == Direction.UP) {
            Vec3 loc = bhr.getLocation();
            BlockPos corner = new BlockPos(
                (int)Math.round(loc.x) - 1,
                bhr.getBlockPos().getY() + 1,
                (int)Math.round(loc.z) - 1
            );
            String why = this.check(mc, corner);
            if (why != null) {
                this.msg(mc, "Không đặt được: " + why);
                return;
            }

            this.target = corner;
            this.locked = true;
            this.timer = 0;
            this.msg(mc, "Đã đặt vị trí: " + corner.getX() + " " + corner.getY() + " " + corner.getZ());
            return;
        }

        this.msg(mc, "Hãy nhìn vào mặt trên của block đất (giữa 4 block) rồi bấm lại");
    }

    public void clearPosition(Minecraft mc) {
        this.target = null;
        this.locked = false;
        this.timer = 0;
        this.msg(mc, "Đã xóa vị trí đã đặt");
    }

    public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            return;
        }
        if (mc.screen != null) {
            return;
        }
        if (this.timer > 0) {
            --this.timer;
            return;
        }

        if (this.target != null && this.findBaseLog(mc, this.target) != null) {
            this.chop(mc, this.target);
            return;
        }

        if (this.target == null) {
            // Chưa đặt vị trí: tự tìm chỗ trong bán kính (setting Radius) để module chạy ngay khi bật.
            this.target = this.findSpot(mc);
            if (this.target == null) {
                if (!this.hintShown) {
                    this.msg(mc, "Không thấy chỗ trồng trong bán kính: nhìn vào giữa 4 block đất rồi bấm Set here (hoặc phím G)");
                    this.hintShown = true;
                }
                this.timer = 20;
                return;
            }
        }
        this.hintShown = false;

        String why = this.check(mc, this.target);
        if (why != null) {
            if (this.locked) {
                this.msg(mc, "Vị trí đã đặt: " + why);
                this.timer = 40;
                return;
            }

            this.target = this.findSpot(mc);
            if (this.target == null) {
                this.timer = 40;
                return;
            }
        }

        if (this.firstEmpty(mc, this.target) != null) {
            this.plantAll(mc, this.target);
        } else if (this.countSaplings(mc, this.target) == 4) {
            this.boneMeal(mc, this.target);
        }
    }

    /**
     * Chặt cây ở gốc 2x2. Nếu lá (cây mọc thấp) chắn tầm nhìn tới mọi khúc gỗ gốc,
     * phá lá chắn trước rồi mới chặt.
     */
    private void chop(Minecraft mc, BlockPos corner) {
        LocalPlayer p = mc.player;
        int axe = this.findHotbar(p, s -> s.is(ItemTags.AXES));
        if (axe < 0) {
            this.fail(mc, "Không có rìu trong hotbar!");
            return;
        }
        p.getInventory().setSelectedSlot(axe);

        
        BlockPos chosen = null;
Direction chosenFace = Direction.UP;
Vec3 chosenAim = null;
double best = Double.MAX_VALUE;
Vec3 eye = p.getEyePosition();
for (int h = 0; h <= CLEAR_HEIGHT; ++h) {
    for (BlockPos base : this.square(corner)) {
        BlockPos pos = base.above(h);
        if (!mc.level.getBlockState(pos).is(Blocks.SPRUCE_LOG)) {
            continue;
        }
        double d = eye.distanceToSqr(Vec3.atCenterOf(pos));
        if (d > 20.25 || d >= best) {
            continue; // ngoài tầm với, hoặc có khúc gần hơn
        }
        BlockHitResult r = mc.level.clip(new ClipContext(
                eye, Vec3.atCenterOf(pos),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (r.getType() != HitResult.Type.BLOCK || !r.getBlockPos().equals(pos)) {
            continue; // đường nhìn không trúng đúng khúc này (lá hoặc gỗ khác chắn)
        }
        chosen = pos;
        chosenFace = r.getDirection();
        chosenAim = r.getLocation();
        best = d;
    }
}

if (chosen == null) {
    return; // chưa có khúc nào nhìn thấy được, chờ tick sau
}

        this.breakBlock(mc, chosen, chosenFace, chosenAim);
        // gọi mỗi tick tới khi block vỡ (rìu chặt cả cây nên chỉ cần phá 1 block gốc)
        if (!mc.level.getBlockState(chosen).is(Blocks.SPRUCE_LOG)) {
            this.timer = this.chopWait;
        }
    }

    private void breakBlock(Minecraft mc, BlockPos pos, Direction face, Vec3 aim) {
    this.lookAt(mc.player, aim);
    mc.gameMode.continueDestroyBlock(pos, face);
    mc.player.swing(InteractionHand.MAIN_HAND);
}

    /** Trả về block lá đang chắn giữa mắt và khúc gỗ, hoặc null nếu nhìn thấy được. */
    private BlockPos findLeafBlocker(Minecraft mc, BlockPos log) {
        LocalPlayer p = mc.player;
        BlockHitResult r = mc.level.clip(new ClipContext(
                p.getEyePosition(), Vec3.atCenterOf(log),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (r.getType() != HitResult.Type.BLOCK) {
            return null;
        }

        BlockPos hit = r.getBlockPos();
        if (hit.equals(log)) {
            return null;
        }
        return mc.level.getBlockState(hit).is(BlockTags.LEAVES) ? hit : null;
    }

    private void plantAll(Minecraft mc, BlockPos corner) {
        int placed = 0;
        for (BlockPos pos : this.square(corner)) {
            if (placed >= this.plantsPerTick) {
                break;
            }

            if (mc.level.getBlockState(pos).isAir()) {
                if (!this.prepare(mc, Items.SPRUCE_SAPLING, SAPLING_SLOT, "spruce sapling")) {
                    return;
                }

                BlockPos ground = pos.below();
                Vec3 hit = new Vec3(ground.getX() + 0.5, ground.getY() + 1.0, ground.getZ() + 0.5);
                this.use(mc, ground, Direction.UP, hit);
                ++placed;
            }
        }
    }

    private void boneMeal(Minecraft mc, BlockPos corner) {
        for (int i = 0; i < this.boneMealsPerTick; ++i) {
            if (!this.prepare(mc, Items.BONE_MEAL, BONE_MEAL_SLOT, "bone meal")) {
                return;
            }

            this.use(mc, corner, Direction.UP, Vec3.atCenterOf(corner));
        }
    }

    private void use(Minecraft mc, BlockPos clicked, Direction side, Vec3 hitPos) {
        this.lookAt(mc.player, hitPos);
        BlockHitResult hit = new BlockHitResult(hitPos, side, clicked, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        mc.player.swing(InteractionHand.MAIN_HAND);
        this.timer = this.actionDelay;
    }

    private boolean prepare(Minecraft mc, Item item, int hotbarSlot, String name) {
        LocalPlayer p = mc.player;
        int h = this.findHotbar(p, s -> s.is(item));
        if (h >= 0) {
            p.getInventory().setSelectedSlot(h);
            return true;
        }

        Inventory inv = p.getInventory();
        for (int i = 9; i < 36; ++i) {
            if (inv.getItem(i).is(item)) {
                mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, i, hotbarSlot, ClickType.SWAP, p);
                this.timer = SWAP_WAIT;
                return false;
            }
        }

        this.fail(mc, "Hết " + name + " trong túi đồ!");
        return false;
    }

    private int findHotbar(LocalPlayer p, Predicate<ItemStack> test) {
        for (int i = 0; i < 9; ++i) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && test.test(s)) {
                return i;
            }
        }
        return -1;
    }

    private BlockPos findSpot(Minecraft mc) {
        BlockPos p = mc.player.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        double maxDist = (double)this.radius * this.radius;

        for (int x = -this.radius; x <= this.radius; ++x) {
            for (int z = -this.radius; z <= this.radius; ++z) {
                for (int y = -2; y <= 2; ++y) {
                    BlockPos c = p.offset(x, y, z);
                    double d = c.distSqr(p);
                    if (!(d > maxDist) && !(d >= bestDist) && this.check(mc, c) == null) {
                        best = c;
                        bestDist = d;
                    }
                }
            }
        }
        return best;
    }

    private String check(Minecraft mc, BlockPos c) {
        Vec3 eye = mc.player.getEyePosition();
        for (BlockPos pos : this.square(c)) {
            if (eye.distanceToSqr(Vec3.atCenterOf(pos)) > 20.25) {
                return "ngoài tầm với, hãy đứng gần hơn";
            }

            if (!mc.level.getBlockState(pos.below()).is(BlockTags.DIRT)) {
                return "block bên dưới không phải đất/cỏ/podzol";
            }

            BlockState s = mc.level.getBlockState(pos);
            if (!s.isAir() && !s.is(Blocks.SPRUCE_SAPLING) && !s.is(Blocks.SPRUCE_LOG)) {
                return "có block chắn tại ô trồng";
            }

            if (mc.level.getRawBrightness(pos, 0) < 9) {
                return "thiếu ánh sáng (cần ≥ 9)";
            }

            for (int h = 1; h <= CLEAR_HEIGHT; ++h) {
                BlockState up = mc.level.getBlockState(pos.above(h));
                if (!up.isAir() && !up.is(BlockTags.LEAVES)) {
                    return "không đủ chỗ trống phía trên cho cây lớn";
                }
            }
        }
        return null;
    }

    private BlockPos[] square(BlockPos c) {
        return new BlockPos[] {c, c.east(), c.south(), c.south().east()};
    }

    private BlockPos firstEmpty(Minecraft mc, BlockPos c) {
        for (BlockPos pos : this.square(c)) {
            if (mc.level.getBlockState(pos).isAir()) {
                return pos;
            }
        }
        return null;
    }

    private int countSaplings(Minecraft mc, BlockPos c) {
        int n = 0;
        for (BlockPos pos : this.square(c)) {
            if (mc.level.getBlockState(pos).is(Blocks.SPRUCE_SAPLING)) {
                ++n;
            }
        }
        return n;
    }

    private BlockPos findBaseLog(Minecraft mc, BlockPos c) {
        for (BlockPos pos : this.square(c)) {
            if (mc.level.getBlockState(pos).is(Blocks.SPRUCE_LOG)) {
                return pos;
            }
        }
        return null;
    }

    private void lookAt(LocalPlayer p, Vec3 v) {
        Vec3 d = v.subtract(p.getEyePosition());
        double flat = Math.sqrt(d.x * d.x + d.z * d.z);
        p.setYRot((float)(Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0));
        p.setXRot((float)(-Math.toDegrees(Math.atan2(d.y, flat))));
    }

    private void msg(Minecraft mc, String text) {
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), true);
        }
    }

    private void fail(Minecraft mc, String text) {
        this.msg(mc, text);
        this.onFail.run();
    }
}
