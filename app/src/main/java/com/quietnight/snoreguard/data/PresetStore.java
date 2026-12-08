package com.quietnight.snoreguard.data;

import android.content.Context;
import android.content.SharedPreferences;

public final class PresetStore {

    public static final int LOW_FALSE_POSITIVE = 0;
    public static final int BALANCED = 1;
    public static final int SENSITIVE = 2;
    public static final int CUSTOM_COUNT = 3;

    private final Prefs prefs;
    private final SharedPreferences custom;

    public PresetStore(Context context) {
        prefs = new Prefs(context);
        custom = context.getApplicationContext()
                .getSharedPreferences("detection_presets", Context.MODE_PRIVATE);
    }

    public DetectionPreset builtIn(int id) {
        if (id == LOW_FALSE_POSITIVE) {
            return new DetectionPreset(Prefs.SENS_LOW, Prefs.MODE_BOTH, 18, 20,
                    Prefs.VIB_STANDARD, 1600, 600);
        }
        if (id == SENSITIVE) {
            return new DetectionPreset(Prefs.SENS_HIGH, Prefs.MODE_BOTH, 10, 8,
                    Prefs.VIB_STANDARD, 500, 300);
        }
        return new DetectionPreset(Prefs.SENS_MED, Prefs.MODE_BOTH, 14, 12,
                Prefs.VIB_STANDARD, 800, 300);
    }

    public String builtInName(int id) {
        if (id == LOW_FALSE_POSITIVE) {
            return "防误触";
        }
        if (id == SENSITIVE) {
            return "高灵敏";
        }
        return "标准";
    }

    public void saveCustom(int slot) {
        DetectionPreset preset = DetectionPreset.capture(prefs);
        custom.edit()
                .putBoolean(key(slot, "saved"), true)
                .putInt(key(slot, "sensitivity"), preset.sensitivity)
                .putInt(key(slot, "mode"), preset.mode)
                .putInt(key(slot, "noise_threshold"), preset.noiseThreshold)
                .putInt(key(slot, "cooldown"), preset.cooldownSec)
                .putInt(key(slot, "vibration"), preset.vibrationMode)
                .putInt(key(slot, "snore_confirm"), preset.snoreConfirmMs)
                .putInt(key(slot, "noise_confirm"), preset.noiseConfirmMs)
                .apply();
    }

    public DetectionPreset custom(int slot) {
        if (!hasCustom(slot)) {
            return null;
        }
        return new DetectionPreset(
                custom.getInt(key(slot, "sensitivity"), Prefs.SENS_MED),
                custom.getInt(key(slot, "mode"), Prefs.MODE_BOTH),
                custom.getInt(key(slot, "noise_threshold"), 14),
                custom.getInt(key(slot, "cooldown"), 12),
                custom.getInt(key(slot, "vibration"), Prefs.VIB_STANDARD),
                custom.getInt(key(slot, "snore_confirm"), 800),
                custom.getInt(key(slot, "noise_confirm"), 300));
    }

    public boolean hasCustom(int slot) {
        return custom.getBoolean(key(slot, "saved"), false);
    }

    public String customName(int slot) {
        return "预设 " + (char) ('A' + slot);
    }

    private String key(int slot, String name) {
        return "custom_" + slot + "_" + name;
    }
}
