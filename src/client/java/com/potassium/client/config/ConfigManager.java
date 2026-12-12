package com.potassium.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.potassium.client.module.Module;
import com.potassium.client.module.ModuleManager;
import com.potassium.client.setting.Setting;

import net.fabricmc.loader.api.FabricLoader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Lưu/đọc setting + phím tắt của mọi module vào config/potassium.json.
 * KHÔNG lưu trạng thái bật/tắt (tránh module tự chạy khi vừa vào game).
 */
public final class ConfigManager {
    public static final Logger LOGGER = LoggerFactory.getLogger("Potassium");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static boolean dirty;
    private static int ticksSinceDirty;

    private ConfigManager() {}

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("potassium.json");
    }

    public static void markDirty() { dirty = true; }

    /** Gọi mỗi tick: tự lưu sau ~5 giây kể từ lần chỉnh gần nhất. */
    public static void tick() {
        if (dirty && ++ticksSinceDirty >= 100) save();
    }

    public static void load() {
        Path p = path();
        if (!Files.exists(p)) return;

        try (Reader reader = Files.newBufferedReader(p)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (!root.has("modules")) return;
            JsonObject mods = root.getAsJsonObject("modules");

            for (Module m : ModuleManager.getModules()) {
                JsonElement entry = mods.get(m.getName());
                if (entry == null || !entry.isJsonObject()) continue;
                JsonObject o = entry.getAsJsonObject();

                if (o.has("key")) tryLoad(m.getBind(), o.get("key"));
                if (o.has("settings") && o.get("settings").isJsonObject()) {
                    JsonObject s = o.getAsJsonObject("settings");
                    for (Setting<?> st : m.getSettings()) {
                        if (s.has(st.getName())) tryLoad(st, s.get(st.getName()));
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Không đọc được potassium.json, dùng giá trị mặc định.", e);
        }
        dirty = false;
    }

    private static void tryLoad(Setting<?> setting, JsonElement value) {
        try {
            setting.deserialize(value);
        } catch (Exception e) {
            LOGGER.warn("Giá trị lỗi cho setting {}, bỏ qua.", setting.getName());
        }
    }

    public static void save() {
        dirty = false;
        ticksSinceDirty = 0;

        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject mods = new JsonObject();

        for (Module m : ModuleManager.getModules()) {
            JsonObject o = new JsonObject();
            o.add("key", m.getBind().serialize());
            JsonObject s = new JsonObject();
            for (Setting<?> st : m.getSettings()) s.add(st.getName(), st.serialize());
            o.add("settings", s);
            mods.add(m.getName(), o);
        }
        root.add("modules", mods);

        Path p = path();
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling("potassium.json.tmp");
            Files.writeString(tmp, GSON.toJson(root));
            try {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.warn("Không lưu được potassium.json", e);
        }
    }
}
