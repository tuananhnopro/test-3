package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/** Chọn 1 trong nhiều giá trị của enum. Click trái = tiếp, click phải = lùi. */
public class EnumSetting<E extends Enum<E>> extends Setting<E> {
    private final E[] values;

    public EnumSetting(String name, String description, E def) {
        super(name, description, def);
        this.values = def.getDeclaringClass().getEnumConstants();
    }

    @Override
    protected E sanitize(E v) { return v == null ? value : v; }

    public void next() { set(values[(value.ordinal() + 1) % values.length]); }
    public void previous() { set(values[(value.ordinal() + values.length - 1) % values.length]); }

    public String label() { return value.toString(); }

    @Override public JsonElement serialize() { return new JsonPrimitive(value.name()); }

    @Override
    public void deserialize(JsonElement e) {
        String wanted = e.getAsString();
        for (E v : values) {
            if (v.name().equals(wanted)) { set(v); return; }
        }
    }
}
