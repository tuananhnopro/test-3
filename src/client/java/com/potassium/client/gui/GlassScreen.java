package com.potassium.client.gui;

import com.potassium.client.PotassiumClient;
import com.potassium.client.config.ConfigManager;
import com.potassium.client.input.KeyNames;
import com.potassium.client.module.Module;
import com.potassium.client.module.ModuleManager;
import com.potassium.client.module.settings.InterfaceModule;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ButtonSetting;
import com.potassium.client.setting.ColorSetting;
import com.potassium.client.setting.EnumSetting;
import com.potassium.client.setting.KeybindSetting;
import com.potassium.client.setting.NumberSetting;
import com.potassium.client.setting.Setting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;

/**
 * GUI V3: danh sách module có cuộn, panel setting mở rộng, thanh trượt, enum, màu, phím tắt.
 * Chỉ xử lý hiển thị và input; không đặt logic tính năng tại đây.
 *
 * Chuột/phím được đọc trực tiếp bằng GLFW (không override mouseClicked/keyPressed)
 * nên không phụ thuộc vào chữ ký hàm input thay đổi giữa các phiên bản Minecraft.
 * Mỗi frame vẽ xong sẽ ghi lại các vùng bấm (Region) để frame sau xử lý click,
 * nhờ đó vị trí vẽ và vị trí bấm luôn khớp nhau.
 */
public class GlassScreen extends Screen {
    private static final int SIDEBAR_WIDTH = 110;
    private static final int CARD_HEIGHT = 38;
    private static final int CARD_GAP = 8;
    private static final int ROW_HEIGHT = 20;
    private static final int SLIDER_ROW_HEIGHT = 28;
    private static final int PANEL_PAD = 5;

    private int windowX, windowY, windowWidth, windowHeight;
    private ModuleCategory selectedCategory;

    // ---- animation ----
    private final Map<ModuleCategory, Float> categoryAnimations = new EnumMap<>(ModuleCategory.class);
    private final Map<Module, Float> hoverAnimations = new HashMap<>();
    private final Map<Module, Float> toggleAnimations = new HashMap<>();
    private final Map<Module, Float> expandAnimations = new HashMap<>();
    private final Map<Setting<?>, Float> switchAnimations = new HashMap<>();
    private final Set<Module> expanded = new HashSet<>();
    private long lastNanos;

    // ---- scroll ----
    private float scroll;
    private float scrollTarget;

    // ---- input ----
    private static final class Region {
        final int x, y, w, h;
        final boolean clipped;
        IntConsumer left;      // nhận toạ độ X chuột
        Runnable right;
        boolean draggable;

        Region(int x, int y, int w, int h, boolean clipped) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.clipped = clipped;
        }

        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Region> regions = new ArrayList<>();
    private Region dragRegion;
    private boolean prevLeft, prevRight;
    private KeybindSetting listening;
    private final boolean[] prevKeys = new boolean[GLFW.GLFW_KEY_LAST + 1];

    public GlassScreen() {
        super(Component.literal("Potassium Glass GUI"));
        selectedCategory = ModuleCategory.COMBAT;
        for (ModuleCategory c : ModuleCategory.values()) {
            if (!ModuleManager.getModules(c).isEmpty()) { selectedCategory = c; break; }
        }
    }

    public boolean isListening() { return listening != null; }

    // ======================================================== lifecycle

    @Override
    protected void init() {
        windowWidth = Math.min(520, this.width - 30);
        windowHeight = Math.min(340, this.height - 30);
        windowX = (this.width - windowWidth) / 2;
        windowY = (this.height - windowHeight) / 2;
        lastNanos = System.nanoTime();

        long handle = handle();
        prevLeft = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        prevRight = GLFW.glfwGetMouseButton(handle, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
    }

    @Override
    public void removed() {
        listening = null;
        ConfigManager.save();
        super.removed();
    }

    @Override
    public boolean shouldCloseOnEsc() { return listening == null; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double horizontalAmount, double verticalAmount) {
        scrollTarget -= (float) verticalAmount * 26f;
        return true;
    }

    private static long handle() { return Minecraft.getInstance().getWindow().handle(); }

    // ======================================================== input

    private void handleInput(int mouseX, int mouseY) {
        long h = handle();
        boolean left = GLFW.glfwGetMouseButton(h, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetMouseButton(h, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
        boolean leftClick = left && !prevLeft;
        boolean rightClick = right && !prevRight;
        prevLeft = left;
        prevRight = right;

        if (listening != null) {
            if (leftClick || rightClick) {
                listening = null;                 // bấm chuột = huỷ gán phím
            } else {
                pollKeys(h);
            }
            if (!left) dragRegion = null;
            return;
        }

        if (leftClick) {
            Region r = hit(mouseX, mouseY, true);
            if (r != null) {
                r.left.accept(mouseX);
                if (r.draggable) dragRegion = r;
            }
        } else if (rightClick) {
            Region r = hit(mouseX, mouseY, false);
            if (r != null) r.right.run();
        }

        if (!left) {
            dragRegion = null;
        } else if (dragRegion != null) {
            dragRegion.left.accept(mouseX);
        }
    }

    private Region hit(int mx, int my, boolean wantLeft) {
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region r = regions.get(i);
            if (wantLeft ? r.left == null : r.right == null) continue;
            if (!r.contains(mx, my)) continue;
            if (r.clipped && (my < viewTop() || my >= viewBottom())) continue;
            return r;
        }
        return null;
    }

    private void startListening(KeybindSetting setting) {
        listening = setting;
        long h = handle();
        for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
            prevKeys[k] = GLFW.glfwGetKey(h, k) == GLFW.GLFW_PRESS;
        }
    }

    /** Khi đang chờ gán phím: phím nào vừa được nhấn sẽ thành phím mới. */
    private void pollKeys(long h) {
        for (int k = GLFW.GLFW_KEY_SPACE; k <= GLFW.GLFW_KEY_LAST; k++) {
            boolean down = GLFW.glfwGetKey(h, k) == GLFW.GLFW_PRESS;
            boolean pressedNow = down && !prevKeys[k];
            prevKeys[k] = down;
            if (!pressedNow) continue;

            if (k == GLFW.GLFW_KEY_ESCAPE) {
                listening = null;
            } else if (k == GLFW.GLFW_KEY_BACKSPACE || k == GLFW.GLFW_KEY_DELETE) {
                listening.set(-1);
                listening = null;
            } else {
                listening.set(k);
                listening = null;
            }
            PotassiumClient.swallowHeld();
            return;
        }
    }

    private void addRegion(int x, int y, int w, int h, boolean clipped,
                           IntConsumer left, Runnable right, boolean draggable) {
        Region r = new Region(x, y, w, h, clipped);
        r.left = left;
        r.right = right;
        r.draggable = draggable;
        regions.add(r);
    }

    // ======================================================== layout helpers

    private int contentX() { return windowX + SIDEBAR_WIDTH + 20; }
    private int contentWidth() { return windowX + windowWidth - contentX() - 15; }
    private int viewTop() { return windowY + 57; }
    private int viewBottom() { return windowY + windowHeight - 10; }

    private static int rowHeight(Setting<?> s) {
        return s instanceof NumberSetting ? SLIDER_ROW_HEIGHT : ROW_HEIGHT;
    }

    private static int panelHeight(Module m) {
        int h = PANEL_PAD * 2;
        if (m.isToggleable()) h += ROW_HEIGHT;               // hàng phím tắt
        for (Setting<?> s : m.getSettings()) if (s.isVisible()) h += rowHeight(s);
        return h;
    }

    private float blockHeight(Module m) {
        float ea = expandAnimations.getOrDefault(m, 0f);
        return CARD_HEIGHT + ea * (2 + panelHeight(m)) + CARD_GAP;
    }

    private <K> float animate(Map<K, Float> map, K key, float target, float rate, float dt) {
        float cur = map.getOrDefault(key, target);
        float next = InterfaceModule.animationsOn()
                ? cur + (target - cur) * (1f - (float) Math.exp(-rate * dt))
                : target;
        if (Math.abs(target - next) < 0.005f) next = target;
        map.put(key, next);
        return next;
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean inView(int my) { return my >= viewTop() && my < viewBottom(); }

    // ======================================================== render

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float deltaTicks) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;

        handleInput(mouseX, mouseY);   // dùng vùng bấm của frame trước
        regions.clear();

        super.render(context, mouseX, mouseY, deltaTicks);
        context.fill(0, 0, width, height, GlassColors.OVERLAY);

        GlassRenderer.roundedRect(context, windowX, windowY,
                windowWidth, windowHeight, 12, GlassColors.window());
        GlassRenderer.roundedRect(context, windowX + 1, windowY + 1,
                windowWidth - 2, 1, 0, GlassColors.BORDER_ACTIVE);

        renderSidebar(context, mouseX, mouseY, dt);
        renderMainPanel(context, mouseX, mouseY, dt);
    }

    private void renderSidebar(GuiGraphics context, int mouseX, int mouseY, float dt) {
        int x = windowX + 7;
        int y = windowY + 7;

        GlassRenderer.roundedRect(context, x, y, SIDEBAR_WIDTH,
                windowHeight - 14, 10, GlassColors.SIDEBAR);

        int textX = x + 12;
        int textY = y + 14;
        context.drawString(font, "POTASSIUM", textX, textY, GlassColors.TEXT, false);
        context.drawString(font, "GLASS INTERFACE", textX, textY + 13,
                GlassColors.TEXT_MUTED, false);

        int itemY = y + 47;
        for (ModuleCategory category : ModuleCategory.values()) {
            int itemX = x + 6;
            int itemWidth = SIDEBAR_WIDTH - 12;
            int itemHeight = 23;

            boolean selected = selectedCategory == category;
            boolean hovered = isInside(mouseX, mouseY, itemX, itemY, itemWidth, itemHeight);

            float target = selected ? 1.0f : (hovered ? 0.45f : 0.0f);
            float progress = animate(categoryAnimations, category, target, 16f, dt);

            int color = selected
                    ? GlassColors.mix(GlassColors.SIDEBAR_ACTIVE, GlassColors.ACTIVE, progress)
                    : GlassColors.withAlpha(GlassColors.ACTIVE, (int) (progress * 150));

            if (progress > 0.01f) {
                GlassRenderer.roundedRect(context, itemX, itemY, itemWidth, itemHeight, 6, color);
            }

            context.drawString(font, category.getDisplayName(),
                    itemX + 8, itemY + 7,
                    selected ? GlassColors.TEXT : GlassColors.TEXT_SECONDARY, false);

            final ModuleCategory picked = category;
            addRegion(itemX, itemY, itemWidth, itemHeight, false,
                    mx -> selectCategory(picked), null, false);
            itemY += 30;
        }
    }

    private void selectCategory(ModuleCategory category) {
        if (selectedCategory == category) return;
        selectedCategory = category;
        scroll = 0;
        scrollTarget = 0;
    }

    private void renderMainPanel(GuiGraphics context, int mouseX, int mouseY, float dt) {
        int x = contentX();
        int top = viewTop();
        int bottom = viewBottom();
        int cw = contentWidth();

        context.drawString(font, selectedCategory.getDisplayName(),
                x, windowY + 20, GlassColors.TEXT, false);
        context.drawString(font, "Click a module to edit its settings",
                x, windowY + 33, GlassColors.TEXT_SECONDARY, false);

        List<Module> modules = ModuleManager.getModules(selectedCategory);
        if (modules.isEmpty()) {
            context.drawString(font, "No modules in this category.",
                    x, top + 5, GlassColors.TEXT_MUTED, false);
            return;
        }

        // 1) cập nhật animation mở rộng, rồi tính tổng chiều cao
        float total = 0f;
        for (Module m : modules) {
            animate(expandAnimations, m, expanded.contains(m) ? 1f : 0f, 14f, dt);
            total += blockHeight(m);
        }
        float viewH = bottom - top;
        float maxScroll = Math.max(0f, total - CARD_GAP - viewH);
        scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));
        scroll += (scrollTarget - scroll)
                * (InterfaceModule.animationsOn() ? 1f - (float) Math.exp(-18f * dt) : 1f);
        if (Math.abs(scrollTarget - scroll) < 0.3f) scroll = scrollTarget;
        scroll = Math.max(0f, Math.min(maxScroll, scroll));

        // 2) vẽ danh sách (cắt trong khung nhìn)
        context.enableScissor(x - 4, top, x + cw + 4, bottom);
        float y = top - scroll;
        for (Module m : modules) {
            float block = blockHeight(m);
            int cardY = Math.round(y);
            if (cardY + block >= top && cardY <= bottom) {
                renderModuleBlock(context, m, x, cardY, cw, mouseX, mouseY, dt);
            }
            y += block;
        }
        context.disableScissor();

        // 3) thanh cuộn
        if (maxScroll > 0f) {
            int trackX = windowX + windowWidth - 9;
            float thumbH = Math.max(16f, viewH * viewH / total);
            float thumbY = top + (scroll / maxScroll) * (viewH - thumbH);
            GlassRenderer.roundedRect(context, trackX, top, 2, (int) viewH, 1,
                    GlassColors.withAlpha(GlassColors.ACTIVE, 40));
            GlassRenderer.roundedRect(context, trackX, Math.round(thumbY), 2, Math.round(thumbH), 1,
                    GlassColors.withAlpha(GlassColors.accent(), 170));
        }
    }

    private void renderModuleBlock(GuiGraphics context, Module m, int x, int cardY, int cw,
                                   int mouseX, int mouseY, float dt) {
        renderModuleCard(context, m, x, cardY, cw, mouseX, mouseY, dt);

        float ea = expandAnimations.getOrDefault(m, 0f);
        if (ea > 0.01f) {
            renderSettingsPanel(context, m, x, cardY + CARD_HEIGHT + 2, cw, ea, mouseX, mouseY, dt);
        }
    }

    private void toggleExpand(Module m) {
        if (!expanded.remove(m)) expanded.add(m);
    }

    private void renderModuleCard(GuiGraphics context, Module m, int x, int y, int cw,
                                  int mouseX, int mouseY, float dt) {
        boolean hovered = isInside(mouseX, mouseY, x, y, cw, CARD_HEIGHT) && inView(mouseY);
        float hover = animate(hoverAnimations, m, hovered ? 1f : 0f, 18f, dt);

        GlassRenderer.roundedRect(context, x, y, cw, CARD_HEIGHT, 8,
                GlassColors.mix(GlassColors.CARD, GlassColors.CARD_HOVER, hover));

        context.drawString(font, m.getName(), x + 9, y + 7, GlassColors.TEXT, false);

        int bindKey = m.getBind().get();
        if (m.isToggleable() && bindKey > 0) {
            int nameW = font.width(m.getName());
            context.drawString(font, "[" + KeyNames.name(bindKey) + "]",
                    x + 9 + nameW + 6, y + 7, GlassColors.TEXT_MUTED, false);
        }

        String desc = font.plainSubstrByWidth(m.getDescription(), Math.max(20, cw - 9 - 70));
        context.drawString(font, desc, x + 9, y + 20, GlassColors.TEXT_SECONDARY, false);

        int rightEdge = x + cw - 9;
        int toggleX = x + cw - 31;

        if (m.isToggleable()) {
            int toggleY = y + 12;
            float t = animate(toggleAnimations, m, m.isEnabled() ? 1f : 0f, 14f, dt);

            GlassRenderer.roundedRect(context, toggleX, toggleY, 22, 13, 7,
                    GlassColors.mix(GlassColors.TOGGLE_OFF, GlassColors.accent(), t));
            GlassRenderer.roundedRect(context, toggleX + 2 + Math.round(10 * t), toggleY + 2,
                    9, 9, 5, GlassColors.mix(0xFFFFFFFF, 0xFF222222, t));
            rightEdge = toggleX - 8;
        }

        if (m.hasSettings()) {
            String mark = expanded.contains(m) ? "-" : "+";
            int mw = font.width(mark);
            context.drawString(font, mark, rightEdge - mw, y + 15,
                    GlassColors.TEXT_SECONDARY, false);
            addRegion(x, y, cw, CARD_HEIGHT, true,
                    mx -> toggleExpand(m), () -> toggleExpand(m), false);
        }
        if (m.isToggleable()) {
            // đăng ký sau để nằm trên vùng mở rộng
            addRegion(toggleX - 6, y, 36, CARD_HEIGHT, true, mx -> m.toggle(), null, false);
        }
    }

    // ---------------------------------------------------------- settings panel

    private void renderSettingsPanel(GuiGraphics context, Module m, int x, int panelY, int cw,
                                     float ea, int mouseX, int mouseY, float dt) {
        int fullH = panelHeight(m);
        int visH = Math.round(fullH * ea);
        if (visH < 2) return;

        GlassRenderer.roundedRect(context, x + 4, panelY, cw - 8, visH, 8, GlassColors.PANEL);

        int clipTop = Math.max(panelY, viewTop());
        int clipBottom = Math.min(panelY + visH, viewBottom());
        if (clipBottom <= clipTop) return;

        boolean interactive = ea > 0.95f;
        int rx = x + 14;
        int rw = cw - 28;
        int ry = panelY + PANEL_PAD;

        context.enableScissor(x + 4, clipTop, x + cw - 4, clipBottom);

        if (m.isToggleable()) {
            renderBindRow(context, m.getBind(), rx, ry, rw, mouseX, mouseY, interactive);
            ry += ROW_HEIGHT;
        }
        for (Setting<?> s : m.getSettings()) {
            if (!s.isVisible()) continue;
            renderSettingRow(context, s, rx, ry, rw, mouseX, mouseY, dt, interactive);
            ry += rowHeight(s);
        }

        context.disableScissor();
    }

    private void rowHover(GuiGraphics context, int rx, int ry, int rw, int h,
                          int mouseX, int mouseY, boolean interactive) {
        if (interactive && isInside(mouseX, mouseY, rx - 4, ry, rw + 8, h) && inView(mouseY)) {
            GlassRenderer.roundedRect(context, rx - 4, ry, rw + 8, h, 4, GlassColors.HOVER);
        }
    }

    private void renderBindRow(GuiGraphics context, KeybindSetting bind, int rx, int ry, int rw,
                               int mouseX, int mouseY, boolean interactive) {
        rowHover(context, rx, ry, rw, ROW_HEIGHT, mouseX, mouseY, interactive);
        context.drawString(font, bind.getName(), rx, ry + 6, GlassColors.TEXT_SECONDARY, false);

        boolean waiting = listening == bind;
        String text = waiting ? "Press a key..." : "[" + KeyNames.name(bind.get()) + "]";
        int bw = font.width(text) + 10;
        int bx = rx + rw - bw;
        GlassRenderer.roundedRect(context, bx, ry + 3, bw, 14, 5,
                waiting ? GlassColors.withAlpha(GlassColors.accent(), 90) : GlassColors.CARD_HOVER);
        context.drawString(font, text, bx + 5, ry + 6,
                waiting ? GlassColors.accent() : GlassColors.TEXT, false);

        if (interactive) {
            addRegion(rx - 4, ry, rw + 8, ROW_HEIGHT, true,
                    mx -> startListening(bind), () -> bind.set(-1), false);
        }
    }

    private void renderSettingRow(GuiGraphics context, Setting<?> s, int rx, int ry, int rw,
                                  int mouseX, int mouseY, float dt, boolean interactive) {
        int h = rowHeight(s);
        rowHover(context, rx, ry, rw, h, mouseX, mouseY, interactive);
        context.drawString(font, s.getName(), rx, ry + 6, GlassColors.TEXT_SECONDARY, false);

        if (s instanceof BoolSetting b) {
            float t = animate(switchAnimations, b, b.get() ? 1f : 0f, 16f, dt);
            int sx = rx + rw - 18;
            GlassRenderer.roundedRect(context, sx, ry + 5, 18, 10, 5,
                    GlassColors.mix(GlassColors.TOGGLE_OFF, GlassColors.accent(), t));
            GlassRenderer.roundedRect(context, sx + 2 + Math.round(8 * t), ry + 7, 6, 6, 3,
                    GlassColors.mix(0xFFFFFFFF, 0xFF222222, t));
            if (interactive) {
                addRegion(rx - 4, ry, rw + 8, h, true, mx -> b.toggle(), null, false);
            }
        } else if (s instanceof NumberSetting n) {
            String val = n.format();
            context.drawString(font, val, rx + rw - font.width(val), ry + 6,
                    GlassColors.accent(), false);

            int trackY = ry + h - 10;
            GlassRenderer.roundedRect(context, rx, trackY, rw, 3, 1, GlassColors.TRACK);
            int fill = (int) Math.round(rw * n.getRatio());
            if (fill > 0) {
                GlassRenderer.roundedRect(context, rx, trackY, fill, 3, 1, GlassColors.accent());
            }
            GlassRenderer.roundedRect(context, rx + fill - 2, trackY - 2, 4, 7, 2, 0xFFFFFFFF);

            if (interactive) {
                final int sliderX = rx;
                final int sliderW = rw;
                addRegion(rx - 2, ry, rw + 4, h, true, mx -> {
                    double t = Math.max(0.0, Math.min(1.0, (mx - sliderX) / (double) sliderW));
                    n.set(n.getMin() + t * (n.getMax() - n.getMin()));
                }, null, true);
            }
        } else if (s instanceof EnumSetting<?> e) {
            renderEnumValue(context, e, rx, ry, rw, h, interactive);
        } else if (s instanceof ButtonSetting btn) {
            String text = btn.label();
            int bw = font.width(text) + 12;
            int bx = rx + rw - bw;
            GlassRenderer.roundedRect(context, bx, ry + 3, bw, 14, 5, GlassColors.CARD_HOVER);
            context.drawString(font, text, bx + 6, ry + 6, GlassColors.accent(), false);
            if (interactive) {
                addRegion(rx - 4, ry, rw + 8, h, true, mx -> btn.press(), btn::pressRight, false);
            }
        } else if (s instanceof ColorSetting c) {
            int count = ColorSetting.PALETTE.length;
            int startX = rx + rw - count * 12 + 3;
            for (int i = 0; i < count; i++) {
                int color = ColorSetting.PALETTE[i];
                int sx = startX + i * 12;
                int sy = ry + 5;
                if (c.get() == color) {
                    GlassRenderer.roundedRect(context, sx - 1, sy - 1, 11, 11, 3, 0xFFFFFFFF);
                }
                GlassRenderer.roundedRect(context, sx, sy, 9, 9, 2, color);
                if (interactive) {
                    addRegion(sx - 1, sy - 1, 11, 11, true, mx -> c.set(color), null, false);
                }
            }
        }
    }

    private <E extends Enum<E>> void renderEnumValue(GuiGraphics context, EnumSetting<E> e,
                                                      int rx, int ry, int rw, int h,
                                                      boolean interactive) {
        String text = e.label();
        int bw = font.width(text) + 12;
        int bx = rx + rw - bw;
        GlassRenderer.roundedRect(context, bx, ry + 3, bw, 14, 5, GlassColors.CARD_HOVER);
        context.drawString(font, text, bx + 6, ry + 6, GlassColors.accent(), false);
        if (interactive) {
            addRegion(rx - 4, ry, rw + 8, h, true, mx -> e.next(), e::previous, false);
        }
    }
}
