package com.potassium.client.mixin.easyplace;

import com.potassium.client.feature.combat.ServerRotation;
import io.netty.channel.ChannelFutureListener;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ghi nhớ hướng nhìn mà server thực sự nhận được (từ gói tin di chuyển gửi đi). */
@Environment(EnvType.CLIENT)
@Mixin(Connection.class)
public abstract class MixinConnectionRotation {
    @Shadow
    public abstract PacketFlow getReceiving();

    @Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V", at = @At("HEAD"))
    private void potassium$noteSentRotation(Packet<?> packet, ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        if (this.getReceiving() == PacketFlow.CLIENTBOUND) {
            ServerRotation.noteSent(packet);
        }
    }
}
