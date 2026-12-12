package com.potassium.client.mixin.easyplace;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Truy cập độ trễ chuột phải của game để macro chiếm tick click. */
@Environment(EnvType.CLIENT)
@Mixin(Minecraft.class)
public interface AccessorMinecraft {
    @Accessor("rightClickDelay")
    int potassium$getRightClickDelay();

    @Accessor("rightClickDelay")
    void potassium$setRightClickDelay(int value);
}
