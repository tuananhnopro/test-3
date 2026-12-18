package com.potassium.client.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;

/**
 * Danh sách id item (ví dụ "minecraft:elytra"). Không có hàng riêng trong menu:
 * module tự thêm nút để chỉnh, còn setting này lo việc lưu vào config.
 */
public class ItemListSetting extends Setting<List<String>> {
    public ItemListSetting(String name, String description) {
        super(name, description, List.of());
        showIf(() -> false);
    }

    @Override
    protected List<String> sanitize(List<String> v) {
        return v == null ? value : List.copyOf(v);
    }

    public boolean contains(String id) { return value.contains(id); }
    public boolean isEmpty() { return value.isEmpty(); }
    public int size() { return value.size(); }

    /** @return true nếu danh sách thay đổi. */
    public boolean add(String id) {
        if (value.contains(id)) return false;
        List<String> next = new ArrayList<>(value);
        next.add(id);
        set(next);
        return true;
    }

    /** @return true nếu danh sách thay đổi. */
    public boolean remove(String id) {
        if (!value.contains(id)) return false;
        List<String> next = new ArrayList<>(value);
        next.remove(id);
        set(next);
        return true;
    }

    public void clear() { set(List.of()); }

    @Override
    public JsonElement serialize() {
        JsonArray array = new JsonArray();
        for (String id : value) array.add(new JsonPrimitive(id));
        return array;
    }

    @Override
    public void deserialize(JsonElement e) {
        List<String> ids = new ArrayList<>();
        for (JsonElement item : e.getAsJsonArray()) ids.add(item.getAsString());
        set(ids);
    }
}
