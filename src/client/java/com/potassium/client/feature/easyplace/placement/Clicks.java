package com.potassium.client.feature.easyplace.placement;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CartographyTableBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.SmithingTableBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.TrapDoorBlock;

@Environment(EnvType.CLIENT)
public final class Clicks {
    private Clicks() {
    }

    public static boolean usesClick(Level level, BlockPos pos, boolean builder) {
        if (level.getBlockEntity(pos) instanceof MenuProvider) {
            return true;
        }

        Block block = level.getBlockState(pos).getBlock();
        // Bàn chế tạo, đe, bàn rèn... không phải block entity nên phải nhận diện theo lớp block.
        // Khối click phải mở menu/đổi trạng thái -> cần ngồi 1 nhịp khi đặt block lên nó.
        if (block instanceof CraftingTableBlock
            || block instanceof AnvilBlock
            || block instanceof CartographyTableBlock
            || block instanceof LoomBlock
            || block instanceof StonecutterBlock
            || block instanceof GrindstoneBlock
            || block instanceof SmithingTableBlock
            || block instanceof EnchantingTableBlock) {
            return true;
        }

        if (!builder) {
            return false;
        }

        return level.getBlockEntity(pos) != null
            || block instanceof DoorBlock
            || block instanceof TrapDoorBlock
            || block instanceof FenceGateBlock
            || block instanceof ButtonBlock
            || block instanceof LeverBlock
            || block instanceof DiodeBlock
            || block instanceof NoteBlock
            || block instanceof BellBlock
            || block instanceof DaylightDetectorBlock;
    }
}
