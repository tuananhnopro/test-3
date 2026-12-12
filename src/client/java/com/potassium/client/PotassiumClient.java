package com.potassium.client;

import com.potassium.client.feature.combat.ServerRotation;
import com.potassium.client.config.ConfigManager;
import com.potassium.client.gui.GlassScreen;
import com.potassium.client.module.ModuleManager;
import com.potassium.client.module.settings.InterfaceModule;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import org.lwjgl.glfw.GLFW;

/**
 * ĐIỂM VÀO DUY NHẤT.
 * Trong ClientModInitializer.onInitializeClient() hiện có, chỉ cần thêm:
 *     PotassiumClient.init();
 */
public final class PotassiumClient {
    private static boolean initialized;
    private static boolean openHeld;

    private PotassiumClient() {}

    public static void init() {
        if (initialized) return;
        initialized = true;

        ModuleManager.registerDefaults();
        ConfigManager.load();

        ClientTickEvents.START_CLIENT_TICK.register(PotassiumClient::preTick);
        ClientTickEvents.END_CLIENT_TICK.register(PotassiumClient::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ConfigManager.save());
    }

    private static void preTick(Minecraft client) {
        if (client.getWindow() == null) return;
        ServerRotation.startTick(); // phải chạy trước các module để chúng yêu cầu hướng nhìn của tick này
        ModuleManager.preTick(client);
    }

    private static void tick(Minecraft client) {
        if (client.getWindow() == null) return;

        ModuleManager.tick(client);
        handleOpenKey(client);
        ConfigManager.tick();
    }

    private static void handleOpenKey(Minecraft client) {
        int key = InterfaceModule.openKeyCode();
        if (key <= 0) return;

        boolean down = GLFW.glfwGetKey(client.getWindow().handle(), key) == GLFW.GLFW_PRESS;
        boolean pressedNow = down && !openHeld;
        openHeld = down;
        if (!pressedNow) return;

        Screen screen = client.screen;
        if (screen == null) {
            client.setScreen(new GlassScreen());
        } else if (screen instanceof GlassScreen glass && !glass.isListening()) {
            client.setScreen(null);
        }
    }

    /** GUI gọi sau khi gán phím để phím vừa gán không kích hoạt thêm hành động nào. */
    public static void swallowHeld() {
        openHeld = true;
        ModuleManager.swallowHeld();
    }
}
