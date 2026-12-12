package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** Chọn màu từ bảng màu có sẵn. Giá trị ARGB (alpha luôn FF). */
public class ColorSetting extends Setting<Integer> {
    public static final int[] PALETTE = {
            0xFFFFFFFF, 0xFF4DA3FF, 0xFF3DDCFF, 0xFF4ADE80,
            0xFFFACC15, 0xFFFB923C, 0xFFF87171, 0xFFC084FC
    };

    public ColorSetting(String name, String description, int def) {
        super(name, description, def | 0xFF000000);
    }

    @Override
    protected Integer sanitize(Integer v) { return v == null ? value : (v | 0xFF000000); }

    @Override public JsonElement serialize() { return new JsonPrimitive(value); }
    @Override public void deserialize(JsonElement e) { set(e.getAsInt()); }
}
