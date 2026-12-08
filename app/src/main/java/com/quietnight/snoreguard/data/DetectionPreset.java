package com.quietnight.snoreguard.data;

public final class DetectionPreset {
    public final int sensitivity;
    public final int mode;
    public final int noiseThreshold;
    public final int cooldownSec;
    public final int vibrationMode;
    public final int snoreConfirmMs;
    public final int noiseConfirmMs;

    public DetectionPreset(int sensitivity, int mode, int noiseThreshold, int cooldownSec,
                           int vibrationMode, int snoreConfirmMs, int noiseConfirmMs) {
        this.sensitivity = sensitivity;
        this.mode = mode;
        this.noiseThreshold = noiseThreshold;
        this.cooldownSec = cooldownSec;
        this.vibrationMode = vibrationMode;
        this.snoreConfirmMs = snoreConfirmMs;
        this.noiseConfirmMs = noiseConfirmMs;
    }

    public static DetectionPreset capture(Prefs prefs) {
        return new DetectionPreset(prefs.sensitivity(), prefs.mode(), prefs.noiseThreshold(),
                prefs.cooldownSec(), prefs.vibrationMode(),
                prefs.snoreConfirmMs(), prefs.noiseConfirmMs());
    }

    public void apply(Prefs prefs) {
        prefs.setSensitivity(sensitivity);
        prefs.setMode(mode);
        prefs.setNoiseThreshold(noiseThreshold);
        prefs.setCooldownSec(cooldownSec);
        prefs.setVibrationMode(vibrationMode);
        prefs.setSnoreConfirmMs(snoreConfirmMs);
        prefs.setNoiseConfirmMs(noiseConfirmMs);
    }
}
