package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.potassium.client.config.ConfigManager;

import java.util.function.BooleanSupplier;

/**
 * Lớp cha của mọi tuỳ chỉnh (setting) trong menu.
 * Tên setting phải là DUY NHẤT trong cùng một module (dùng làm khoá lưu config).
 */
public abstract class Setting<T> {
    private final String name;
    private final String description;
    private final T defaultValue;
    protected T value;
    private BooleanSupplier visible = () -> true;

    protected Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public T get() { return value; }
    public T getDefault() { return defaultValue; }

    public void set(T newValue) {
        T clean = sanitize(newValue);
        if (clean != null && !clean.equals(value)) {
            value = clean;
            ConfigManager.markDirty();
        }
    }

    public void reset() { set(defaultValue); }

    /** Chuẩn hoá giá trị (giới hạn min/max, bỏ null...). */
    protected T sanitize(T v) { return v; }

    /** Chỉ hiện setting này khi điều kiện đúng. Ví dụ: delay.showIf(() -> autoMode.get()) */
    public Setting<T> showIf(BooleanSupplier condition) {
        this.visible = condition;
        return this;
    }

    public boolean isVisible() { return visible.getAsBoolean(); }

    public abstract JsonElement serialize();
    public abstract void deserialize(JsonElement element);
}
