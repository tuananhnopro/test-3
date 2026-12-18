package com.potassium.client.module.misc;

import com.potassium.client.gui.ItemInputScreen;
import com.potassium.client.gui.ModuleCategory;
import com.potassium.client.module.Module;
import com.potassium.client.setting.BoolSetting;
import com.potassium.client.setting.ButtonSetting;
import com.potassium.client.setting.ItemListSetting;
import com.potassium.client.setting.NumberSetting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AH Sniper: mở /ah, tìm món có giá <= Max price, bấm mua rồi bấm kính xanh để xác nhận
 * (kính đỏ = hủy, không bao giờ bấm).
 * Khi chưa có món hợp thì bấm chuông ở ô 49 để làm mới (giữ nguyên menu), không gõ lại /ah.
 * Viết lại từ đầu bằng Mojang mappings. Định dạng lore giá khác nhau tuỳ server,
 * nếu không đọc được giá thì sửa PRICE_PATTERN.
 */
public class AhSniperModule extends Module {
    private enum State { IDLE, WAIT_AH_OPEN, SCANNING, WAIT_CONFIRM, CONFIRMING, REFRESHING, COOLDOWN }

    // Sau khi chuẩn hoá (bỏ dấu, small-caps -> chữ thường): "gia: 1.5k", "price: $500", "$1,200"
    private static final Pattern PRICE_PATTERN = Pattern.compile(
            "(?:(?:gia|price)\\s*:\\s*\\$?|\\$)\\s*(\\d+(?:[.,]\\d+)*)\\s*([kmb])?");
    private static final Pattern COLOR_CODE = Pattern.compile("§.");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ";
    private static final String LATIN = "abcdefghijklmnopqrstuvwyz";

    private static final int LISTING_SLOTS = 45;   // ô 0-44: hàng 1-5 là các món đang bán
    private static final int REFRESH_SLOT = 49;    // ô 49 (hàng 6, giữa): chuông làm mới

    public final NumberSetting maxPriceK = add(new NumberSetting(
            "Max price (K)", "Giá tối đa, đơn vị nghìn ($). Ví dụ 1500 = $1.5M", 100, 0, 1_000_000, 10));
    public final BoolSetting shulkerOnly = add(new BoolSetting(
            "Shulker only", "Mua thêm mọi loại shulker box (cộng với danh sách item)", false));

    /** Danh sách item cần mua. Để trống và tắt Shulker only = mua mọi món đủ rẻ. */
    private final ItemListSetting wanted = add(new ItemListSetting(
            "Wanted items", "Danh sách item cần mua"));
    public final ButtonSetting addItem = add(new ButtonSetting(
            "Add item", "Nhập tên item cần mua (ví dụ elytra, totem_of_undying)",
            () -> "Add (" + wanted.size() + ")", () -> openInput(true), null));
    public final ButtonSetting removeItem = add(new ButtonSetting(
            "Remove item", "Nhập tên item muốn xoá khỏi danh sách",
            () -> "Remove", () -> openInput(false), null));
    public final ButtonSetting showList = add(new ButtonSetting(
            "Show list", "In danh sách item cần mua ra chat",
            () -> "Show", this::printList, null));
    public final ButtonSetting clearList = add(new ButtonSetting(
            "Clear list", "Xoá toàn bộ danh sách (rỗng = mua mọi món đủ rẻ)",
            () -> "Clear", wanted::clear, null));
    public final NumberSetting delay = add(new NumberSetting(
            "Delay", "Delay giữa các hành động (tick)", 4, 1, 40, 1));
    public final NumberSetting rescan = add(new NumberSetting(
            "Rescan delay", "Chờ bao nhiêu tick sau khi bấm chuông làm mới rồi quét lại (20 tick = 1 giây)",
            20, 5, 400, 5));
    public final BoolSetting debug = add(new BoolSetting(
            "Debug", "In vài món và giá đọc được ra chat mỗi lần quét", false));
    public final NumberSetting timeout = add(new NumberSetting(
            "Timeout", "Chờ GUI tối đa bao nhiêu tick rồi thử lại", 60, 10, 200, 5));

    private State state = State.IDLE;
    private int ticks;
    private int scanNonEmpty;   // số ô có đồ trong lần quét gần nhất
    private int scanPriced;     // số ô đọc được giá trong lần quét gần nhất

    public AhSniperModule() {
        super("AH Sniper", "Tự mua đồ rẻ trong /ah", ModuleCategory.MISC);
        setExclusiveGroup("player-actions");
    }

    @Override
    protected void onEnable() { reset(); }

    @Override
    protected void onDisable() { reset(); }

    private void reset() {
        state = State.IDLE;
        ticks = 0;
    }

    private void next(State s) {
        state = s;
        ticks = 0;
    }

    @Override
    protected void onTick(Minecraft mc) {
        if (mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
            reset();
            return;
        }
        if (++ticks < delay.getInt()) return;

        AbstractContainerMenu menu = mc.screen instanceof AbstractContainerScreen<?> screen ? screen.getMenu() : null;

        switch (state) {
            case IDLE -> {
                if (menu != null) {
                    // Đã mở sẵn /ah thì quét luôn, không gõ lại lệnh
                    if (isAhMenu(mc) && !isConfirmScreen(menu)) next(State.SCANNING);
                    return;
                }
                if (mc.screen != null) return;   // đang mở màn hình khác (chat...), chờ
                mc.getConnection().sendCommand("ah");
                next(State.WAIT_AH_OPEN);
            }
            case COOLDOWN -> {
                if (ticks >= rescan.getInt()) reset();
            }
            case WAIT_AH_OPEN -> {
                if (menu != null && !isConfirmScreen(menu)) next(State.SCANNING);
                else if (ticks > timeout.getInt()) next(State.COOLDOWN);
            }
            case SCANNING -> {
                if (menu == null) { next(State.COOLDOWN); return; }
                // Hàng dưới cùng không bao giờ mất: thấy chuông nghĩa là menu đã tải xong
                if (!canRefresh(menu)) {
                    if (ticks > timeout.getInt()) next(State.COOLDOWN);
                    return;
                }
                int slot = findListing(menu);   // quét hàng 1-5 (ô 0-44), bỏ qua barrier
                if (slot >= 0) {
                    click(mc, menu, slot);
                    next(State.WAIT_CONFIRM);
                } else if (scanNonEmpty > 0 && scanPriced == 0) {
                    // Có đồ nhưng không đọc được giá nào: PRICE_PATTERN không khớp lore của server
                    say("Không đọc được giá từ lore, đã tắt module. Lore mẫu:");
                    dumpLore(menu);
                    setEnabled(false);
                } else {
                    click(mc, menu, REFRESH_SLOT);   // chưa có món đủ rẻ: bấm chuông, giữ nguyên menu
                    next(State.REFRESHING);
                }
            }
            case REFRESHING -> {
                if (menu == null) next(State.COOLDOWN);
                else if (ticks >= rescan.getInt()) next(State.SCANNING);
            }
            case WAIT_CONFIRM -> {
                if (menu != null && isConfirmScreen(menu)) {
                    int slot = findConfirm(menu);
                    if (slot >= 0) {
                        click(mc, menu, slot);
                        next(State.CONFIRMING);
                    }
                } else if (ticks > timeout.getInt()) next(State.COOLDOWN);
            }
            case CONFIRMING -> {
                if (menu != null && isAhMenu(mc) && !isConfirmScreen(menu)) next(State.SCANNING);
                else if (mc.screen == null || ticks > timeout.getInt()) next(State.COOLDOWN);
            }
        }
    }

    /** Tiêu đề menu của server có dạng "/ah (1/392)". */
    private static boolean isAhMenu(Minecraft mc) {
        return mc.screen != null && mc.screen.getTitle().getString().toLowerCase(Locale.ROOT).contains("/ah");
    }

    private static boolean canRefresh(AbstractContainerMenu menu) {
        return containerSize(menu) > REFRESH_SLOT && menu.slots.get(REFRESH_SLOT).getItem().is(Items.BELL);
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.PICKUP, mc.player);
    }

    /** Số ô thuộc container (không tính túi đồ người chơi). */
    private static int containerSize(AbstractContainerMenu menu) {
        int n = 0;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) break;
            n++;
        }
        return n;
    }

    private static String idOf(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private boolean isWanted(ItemStack stack) {
        if (wanted.isEmpty() && !shulkerOnly.get()) return true;
        if (wanted.contains(idOf(stack))) return true;
        return shulkerOnly.get() && stack.is(ItemTags.SHULKER_BOXES);
    }

    private void openInput(boolean add) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new ItemInputScreen(mc.screen,
                add ? "Thêm item cần mua" : "Xoá item khỏi danh sách",
                add ? this::tryAdd : this::tryRemove));
    }

    /** "elytra" / "Elytra" / "minecraft:elytra" -> "minecraft:elytra". */
    private static String normalize(String raw) {
        String name = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        return name.contains(":") ? name : "minecraft:" + name;
    }

    private static boolean itemExists(String id) {
        return BuiltInRegistries.ITEM.keySet().stream().anyMatch(key -> key.toString().equals(id));
    }

    /** @return null nếu OK, hoặc thông báo lỗi để hiện trên màn hình nhập. */
    private String tryAdd(String raw) {
        if (raw.isBlank()) return "Chưa nhập tên item";
        String id = normalize(raw);
        if (!itemExists(id)) return "Không có item: " + id;
        say(wanted.add(id) ? "Đã thêm " + id : id + " đã có trong danh sách");
        return null;
    }

    private String tryRemove(String raw) {
        if (raw.isBlank()) return "Chưa nhập tên item";
        String id = normalize(raw);
        if (!wanted.contains(id)) return "Không có trong danh sách: " + id;
        wanted.remove(id);
        say("Đã xoá " + id);
        return null;
    }

    private void printList() {
        if (wanted.isEmpty()) {
            say("Danh sách trống" + (shulkerOnly.get() ? " (đang mua shulker)" : " (mua mọi món đủ rẻ)"));
        } else {
            say("Cần mua: " + String.join(", ", wanted.get()));
        }
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[AH Sniper] " + text), false);
    }

    private int findListing(AbstractContainerMenu menu) {
        double limit = maxPriceK.get() * 1000.0;
        int size = Math.min(LISTING_SLOTS, containerSize(menu));
        scanNonEmpty = 0;
        scanPriced = 0;
        int found = -1;
        int shown = 0;
        for (int i = 0; i < size; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            if (stack.isEmpty() || stack.is(Items.BARRIER)) continue;
            scanNonEmpty++;
            double price = parsePrice(stack);
            if (price < 0) continue;
            scanPriced++;
            if (debug.get() && shown < 3) {
                say("Ô " + i + ": " + stack.getHoverName().getString() + " = " + (long) price);
                shown++;
            }
            if (found < 0 && isWanted(stack) && price <= limit) found = i;
        }
        return found;
    }

    /** In tên và lore của vài món đầu để bạn gửi lại cho mình chỉnh PRICE_PATTERN. */
    private static void dumpLore(AbstractContainerMenu menu) {
        int size = containerSize(menu);
        int shown = 0;
        for (int i = 0; i < size && shown < 3; i++) {
            ItemStack stack = menu.slots.get(i).getItem();
            ItemLore lore = stack.get(DataComponents.LORE);
            if (stack.isEmpty() || lore == null || lore.lines().isEmpty()) continue;
            say("Ô " + i + " - " + idOf(stack));
            for (Component line : lore.lines()) say("  | " + line.getString());
            shown++;
        }
        if (shown == 0) say("Các món trong menu không có lore.");
    }

    /** Trả về giá đọc từ lore, hoặc -1 nếu không có. */
    private static double parsePrice(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return -1;
        for (Component line : lore.lines()) {
            Matcher m = PRICE_PATTERN.matcher(normalizeText(line.getString()));
            if (!m.find()) continue;
            double value = parseNumber(m.group(1), m.group(2) != null);
            if (value < 0) continue;
            String suffix = m.group(2) == null ? "" : m.group(2);
            return switch (suffix) {
                case "k" -> value * 1_000;
                case "m" -> value * 1_000_000;
                case "b" -> value * 1_000_000_000;
                default -> value;
            };
        }
        return -1;
    }

    /** Bỏ mã màu và dấu tiếng Việt, đổi chữ small-caps (ɢɪᴀ) về chữ thường, hạ chữ hoa. */
    private static String normalizeText(String text) {
        String t = COLOR_CODE.matcher(text).replaceAll("");
        t = MARKS.matcher(Normalizer.normalize(t, Normalizer.Form.NFD)).replaceAll("");
        StringBuilder out = new StringBuilder(t.length());
        for (char c : t.toCharArray()) {
            if (c == 'đ' || c == 'Đ') c = 'd';
            int idx = SMALL_CAPS.indexOf(c);
            out.append(idx >= 0 ? LATIN.charAt(idx) : c);
        }
        return out.toString().toLowerCase(Locale.ROOT).trim();
    }

    /**
     * Đọc số có dấu '.' hoặc ','. Có hậu tố k/m/b thì dấu phân cách là phần thập phân ("1,5k" = 1.5k).
     * Không có hậu tố thì dấu là phân cách hàng nghìn ("1.250.000" hoặc "1,250").
     */
    private static double parseNumber(String raw, boolean hasSuffix) {
        try {
            if (hasSuffix) return Double.parseDouble(raw.replace(',', '.'));
            if (raw.matches("\\d{1,3}([.,]\\d{3})+")) return Double.parseDouble(raw.replaceAll("[.,]", ""));
            return Double.parseDouble(raw.replace(',', '.'));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean isGreen(ItemStack s) {
        return s.is(Items.LIME_STAINED_GLASS_PANE) || s.is(Items.GREEN_STAINED_GLASS_PANE)
                || s.is(Items.LIME_STAINED_GLASS) || s.is(Items.GREEN_STAINED_GLASS);
    }

    private static boolean isRed(ItemStack s) {
        return s.is(Items.RED_STAINED_GLASS_PANE) || s.is(Items.RED_STAINED_GLASS);
    }

    /** Màn hình xác nhận của server: có kính xanh (mua) và kính đỏ (hủy). */
    private static boolean isConfirmScreen(AbstractContainerMenu menu) {
        boolean green = false, red = false;
        int size = containerSize(menu);
        for (int i = 0; i < size; i++) {
            ItemStack s = menu.slots.get(i).getItem();
            if (isGreen(s)) green = true;
            else if (isRed(s)) red = true;
        }
        return green && red;
    }

    /** Chỉ bấm kính xanh (xác nhận), không bao giờ bấm kính đỏ (hủy). */
    private static int findConfirm(AbstractContainerMenu menu) {
        int size = containerSize(menu);
        for (int i = 0; i < size; i++) {
            if (isGreen(menu.slots.get(i).getItem())) return i;
        }
        return -1;
    }
}
