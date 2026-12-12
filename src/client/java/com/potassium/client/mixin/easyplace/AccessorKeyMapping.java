package com.potassium.client.mixin.easyplace;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Đọc số click đang chờ của một phím (macro cần biết người chơi vừa bấm chuột phải). */
@Environment(EnvType.CLIENT)
@Mixin(KeyMapping.class)
public interface AccessorKeyMapping {
    @Accessor("clickCount")
    int potassium$clickCount();
}
