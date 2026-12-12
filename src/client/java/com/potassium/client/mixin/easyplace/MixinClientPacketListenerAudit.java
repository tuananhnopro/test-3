package com.potassium.client.mixin.easyplace;

import com.potassium.client.feature.easyplace.placement.PlacementAudit;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockChangedAckPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Chỉ dùng cho chế độ "Debug placement": ghi lại phản hồi của server sau mỗi lần đặt block. */
@Environment(EnvType.CLIENT)
@Mixin(ClientPacketListener.class)
public abstract class MixinClientPacketListenerAudit {
    // TAIL: chỉ chạy trên luồng game (gói trên luồng mạng bị chuyển luồng ngay ở đầu hàm)
    @Inject(method = "handleBlockUpdate", at = @At("TAIL"), require = 0)
    private void potassium$auditBlockUpdate(ClientboundBlockUpdatePacket packet, CallbackInfo ci) {
        PlacementAudit.onBlockUpdate(packet.getPos(), packet.getBlockState());
    }

    @Inject(method = "handleBlockChangedAck", at = @At("TAIL"), require = 0)
    private void potassium$auditAck(ClientboundBlockChangedAckPacket packet, CallbackInfo ci) {
        PlacementAudit.onAck();
    }
}
