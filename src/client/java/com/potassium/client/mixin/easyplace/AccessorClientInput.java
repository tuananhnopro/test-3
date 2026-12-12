package com.potassium.client.mixin.easyplace;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.player.ClientInput;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Environment(EnvType.CLIENT)
@Mixin(ClientInput.class)
public interface AccessorClientInput {
    @Accessor("moveVector")
    void potassium$setMoveVector(Vec2 value);
}
