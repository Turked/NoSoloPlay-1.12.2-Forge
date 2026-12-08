package com.MechGaming.NoSoloPlay.client;

import java.io.File;
import net.minecraft.util.math.MathHelper;
import net.minecraftforge.common.config.Configuration;

final class HudPreferences {
    private static final String CATEGORY = "hud";
    private final Configuration config;
    float x, y, scale;
    boolean visible, grid;

    HudPreferences(File file) {
        config = new Configuration(file);
        x = readFloat("x", 1, 0, 1);
        y = readFloat("y", 0, 0, 1);
        scale = readFloat("scale", 1, 0.75F, 2.5F);
        visible = config.get(CATEGORY, "visible", true).getBoolean();
        grid = config.get(CATEGORY, "grid", false).getBoolean();
    }

    private float readFloat(String key, float defaultValue, float low, float high) {
        float value = (float) config.get(CATEGORY, key, (double) defaultValue).getDouble(defaultValue);
        return Float.isFinite(value) ? MathHelper.clamp(value, low, high) : defaultValue;
    }

    void reset() {
        x = 1;
        y = 0;
        scale = 1;
        visible = true;
        grid = false;
        save();
    }

    void save() {
        config.get(CATEGORY, "x", 1.0).set((double) x);
        config.get(CATEGORY, "y", 0.0).set((double) y);
        config.get(CATEGORY, "scale", 1.0).set((double) scale);
        config.get(CATEGORY, "visible", true).set(visible);
        config.get(CATEGORY, "grid", false).set(grid);
        config.save();
    }
}
