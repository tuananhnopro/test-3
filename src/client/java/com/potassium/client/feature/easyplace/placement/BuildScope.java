package com.potassium.client.feature.easyplace.placement;

import java.util.function.Predicate;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.core.BlockPos;

@Environment(EnvType.CLIENT)
public record BuildScope(int maxY, double lowWeight, Predicate<BlockPos> skip) {
    public boolean allows(BlockPos pos) {
        return pos.getY() <= this.maxY && !this.skip.test(pos);
    }
}
