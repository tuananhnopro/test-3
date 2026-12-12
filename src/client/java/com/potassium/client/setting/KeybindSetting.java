package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** Phím tắt (mã GLFW). -1 = chưa gán. */
public class KeybindSetting extends Setting<Integer> {
    public KeybindSetting(String name, String description, int defKey) {
        super(name, description, defKey);
    }

    @Override
    protected Integer sanitize(Integer v) { return (v == null || v < 0) ? -1 : v; }

    @Override public JsonElement serialize() { return new JsonPrimitive(value); }
    @Override public void deserialize(JsonElement e) { set(e.getAsInt()); }
}
