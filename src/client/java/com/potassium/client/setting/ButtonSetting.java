package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;

import java.util.function.Supplier;

/** Nút bấm trong panel module. Click trái = onClick, click phải = onRightClick (có thể null). Không lưu config. */
public class ButtonSetting extends Setting<Boolean> {
    private final Supplier<String> label;
    private final Runnable onClick;
    private final Runnable onRightClick;

    public ButtonSetting(String name, String description, Supplier<String> label,
                         Runnable onClick, Runnable onRightClick) {
        super(name, description, false);
        this.label = label;
        this.onClick = onClick;
        this.onRightClick = onRightClick;
    }

    public String label() { return label.get(); }
    public void press() { onClick.run(); }
    public void pressRight() { if (onRightClick != null) onRightClick.run(); }

    @Override public JsonElement serialize() { return JsonNull.INSTANCE; }
    @Override public void deserialize(JsonElement element) { }
}
