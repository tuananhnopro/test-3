package com.potassium.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Thanh trượt số. step = 1 cho số nguyên, 0.5 / 0.1 cho số thực. */
public class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final int decimals;

    public NumberSetting(String name, String description,
                         double def, double min, double max, double step) {
        super(name, description, def);
        this.min = min;
        this.max = max;
        this.step = step <= 0 ? 1 : step;
        this.decimals = countDecimals(this.step);
        this.value = sanitize(def);
    }

    private static int countDecimals(double s) {
        int d = 0;
        while (d < 6 && Math.abs(s * Math.pow(10, d) - Math.round(s * Math.pow(10, d))) > 1e-9) d++;
        return d;
    }

    @Override
    protected Double sanitize(Double v) {
        if (v == null || v.isNaN()) return value;
        double c = Math.max(min, Math.min(max, v));
        double snapped = min + Math.round((c - min) / step) * step;
        snapped = Math.max(min, Math.min(max, snapped));
        return BigDecimal.valueOf(snapped).setScale(decimals, RoundingMode.HALF_UP).doubleValue();
    }

    public double getMin() { return min; }
    public double getMax() { return max; }
    public int getInt() { return (int) Math.round(value); }
    public float getFloat() { return value.floatValue(); }
    public double getRatio() { return max == min ? 0 : (value - min) / (max - min); }

    public String format() {
        return decimals == 0
                ? String.valueOf(Math.round(value))
                : String.format(Locale.ROOT, "%." + decimals + "f", value);
    }

    @Override public JsonElement serialize() { return new JsonPrimitive(value); }
    @Override public void deserialize(JsonElement e) { set(e.getAsDouble()); }
}
