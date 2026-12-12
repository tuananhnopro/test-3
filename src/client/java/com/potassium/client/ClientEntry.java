package com.potassium.client;

import net.fabricmc.api.ClientModInitializer;

/** Điểm vào của mod: chỉ gọi PotassiumClient.init(). */
public final class ClientEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PotassiumClient.init();
    }
}
