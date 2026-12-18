package com.potassium.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

import java.util.function.Function;

/**
 * Màn hình nhập chữ đơn giản (dùng EditBox của Minecraft).
 * onSubmit nhận chuỗi người dùng nhập, trả về null nếu OK (màn hình đóng, quay về màn hình trước)
 * hoặc một thông báo lỗi (màn hình giữ nguyên để nhập lại).
 */
public class ItemInputScreen extends Screen {
    private final Screen parent;
    private final String heading;
    private final Function<String, String> onSubmit;

    private EditBox input;
    private String error;

    public ItemInputScreen(Screen parent, String heading, Function<String, String> onSubmit) {
        super(Component.literal(heading));
        this.parent = parent;
        this.heading = heading;
        this.onSubmit = onSubmit;
    }

    @Override
    protected void init() {
        int boxWidth = 220;
        int x = (width - boxWidth) / 2;
        int y = height / 2 - 10;

        String previous = input == null ? "" : input.getValue();
        input = new EditBox(font, x, y, boxWidth, 20, Component.literal(heading));
        input.setMaxLength(64);
        input.setValue(previous);
        addRenderableWidget(input);
        setInitialFocus(input);

        addRenderableWidget(Button.builder(Component.literal("OK"), b -> submit())
                .bounds(x, y + 28, 106, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Hủy"), b -> onClose())
                .bounds(x + 114, y + 28, 106, 20).build());
    }

    private void submit() {
        String result = onSubmit.apply(input.getValue());
        if (result == null) {
            onClose();
        } else {
            error = result;
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            submit();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float deltaTicks) {
        super.render(context, mouseX, mouseY, deltaTicks);

        int cx = width / 2;
        int y = height / 2 - 10;
        drawCentered(context, heading, cx, y - 26, 0xFFFFFFFF);
        drawCentered(context, "Gõ tên item, ví dụ: elytra hoặc totem_of_undying", cx, y - 12, 0xFFAAAAAA);
        if (error != null) drawCentered(context, error, cx, y + 56, 0xFFFF5555);
    }

    private void drawCentered(GuiGraphics context, String text, int cx, int y, int color) {
        context.drawString(font, text, cx - font.width(text) / 2, y, color, false);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
