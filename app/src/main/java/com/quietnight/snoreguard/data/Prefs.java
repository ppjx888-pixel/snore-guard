package com.quietnight.snoreguard.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * 全部设置项集中在这里，Service 与 Activity 共用。
 */
public class Prefs {

    public static final int SENS_LOW = 0;
    public static final int SENS_MED = 1;
    public static final int SENS_HIGH = 2;

    public static final int MODE_SNORE = 0;
    public static final int MODE_NOISE = 1;
    public static final int MODE_BOTH = 2;

    public static final int VIB_GENTLE = 0;
    public static final int VIB_STANDARD = 1;
    public static final int VIB_STRONG = 2;

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("snore_settings", Context.MODE_PRIVATE);
    }

    // ---------- 灵敏度 ----------
    public int sensitivity() {
        return sp.getInt("sens", SENS_MED);
    }

    public void setSensitivity(int v) {
        sp.edit().putInt("sens", v).apply();
    }

    /** 判定门限：超过环境底噪多少 dB 才算异常。灵敏度越高门限越低。 */
    public float excessThreshold() {
        switch (sensitivity()) {
            case SENS_LOW:
                return 18f;
            case SENS_HIGH:
                return 8f;
            default:
                return 12f;
        }
    }

    // ---------- 检测模式 ----------
    public int mode() {
        return sp.getInt("mode", MODE_BOTH);
    }

    public void setMode(int v) {
        sp.edit().putInt("mode", v).apply();
    }

    // ---------- 噪音阈值 ----------
    public int noiseThreshold() {
        return sp.getInt("noise_db", 14);
    }

    public void setNoiseThreshold(int db) {
        sp.edit().putInt("noise_db", db).apply();
    }

    public int snoreConfirmMs() {
        return clampConfirmMs(sp.getInt("snore_confirm_ms", 800));
    }

    public void setSnoreConfirmMs(int ms) {
        sp.edit().putInt("snore_confirm_ms", clampConfirmMs(ms)).apply();
    }

    public int noiseConfirmMs() {
        return clampConfirmMs(sp.getInt("noise_confirm_ms", 300));
    }

    public void setNoiseConfirmMs(int ms) {
        sp.edit().putInt("noise_confirm_ms", clampConfirmMs(ms)).apply();
    }

    private int clampConfirmMs(int ms) {
        int normalized = Math.max(300, Math.min(2000, ms));
        return (normalized / 100) * 100;
    }

    // ---------- 提醒方式 ----------
    public boolean vibrate() {
        return sp.getBoolean("vibrate", true);
    }

    public void setVibrate(boolean v) {
        sp.edit().putBoolean("vibrate", v).apply();
    }

    public boolean tone() {
        return sp.getBoolean("tone", false);
    }

    public void setTone(boolean v) {
        sp.edit().putBoolean("tone", v).apply();
    }

    public boolean wearable() {
        return sp.getBoolean("wearable", true);
    }

    public void setWearable(boolean v) {
        sp.edit().putBoolean("wearable", v).apply();
    }

    public boolean wearableSilent() {
        return sp.getBoolean("wearable_silent", true);
    }

    public void setWearableSilent(boolean v) {
        sp.edit().putBoolean("wearable_silent", v).apply();
    }

    public boolean wearableLongBuzz() {
        return sp.getBoolean("wearable_long_buzz", true);
    }

    public void setWearableLongBuzz(boolean enabled) {
        sp.edit().putBoolean("wearable_long_buzz", enabled).apply();
    }

    public int vibrationMode() {
        return sp.getInt("vibration_mode", VIB_STANDARD);
    }

    public void setVibrationMode(int mode) {
        sp.edit().putInt("vibration_mode", mode).apply();
    }

    // ---------- 事件录音 ----------
    public boolean keepClips() {
        return sp.getBoolean("keep_clips", false);
    }

    public void setKeepClips(boolean keep) {
        sp.edit().putBoolean("keep_clips", keep).apply();
    }

    public int clipSeconds() {
        int value = sp.getInt("clip_seconds", 10);
        return value == 5 || value == 10 || value == 20 ? value : 10;
    }

    public void setClipSeconds(int seconds) {
        int normalized = seconds == 5 || seconds == 10 || seconds == 20 ? seconds : 10;
        sp.edit().putInt("clip_seconds", normalized).apply();
    }

    // ---------- 定时守护 ----------
    public boolean scheduleAutoStartEnabled() {
        return sp.getBoolean("schedule_auto_start",
                sp.getBoolean("schedule_enabled", false));
    }

    public void setScheduleAutoStartEnabled(boolean enabled) {
        sp.edit().putBoolean("schedule_auto_start", enabled).apply();
    }

    public boolean scheduleAutoStopEnabled() {
        return sp.getBoolean("schedule_auto_stop",
                sp.getBoolean("schedule_enabled", false));
    }

    public void setScheduleAutoStopEnabled(boolean enabled) {
        sp.edit().putBoolean("schedule_auto_stop", enabled).apply();
    }

    public int scheduleStartMinute() {
        return sp.getInt("schedule_start_minute", 23 * 60);
    }

    public void setScheduleStartMinute(int minute) {
        sp.edit().putInt("schedule_start_minute", minute).apply();
    }

    public int scheduleEndMinute() {
        return sp.getInt("schedule_end_minute", 7 * 60);
    }

    public void setScheduleEndMinute(int minute) {
        sp.edit().putInt("schedule_end_minute", minute).apply();
    }

    /** 0 表示不按本次运行时长自动结束。 */
    public int timerStopMinutes() {
        return sp.getInt("timer_stop_minutes", 0);
    }

    public void setTimerStopMinutes(int minutes) {
        sp.edit().putInt("timer_stop_minutes", Math.max(0, minutes)).apply();
    }

    public long timerDeadlineElapsed() {
        return sp.getLong("timer_deadline_elapsed", 0L);
    }

    public void setTimerDeadlineElapsed(long deadline) {
        sp.edit().putLong("timer_deadline_elapsed", Math.max(0L, deadline)).apply();
    }

    public String scheduleLastError() {
        return sp.getString("schedule_last_error", "");
    }

    public void setScheduleLastError(String error) {
        sp.edit().putString("schedule_last_error", error == null ? "" : error).apply();
    }

    // ---------- 冷却 ----------
    public int cooldownSec() {
        return sp.getInt("cooldown", 10);
    }

    public void setCooldownSec(int v) {
        sp.edit().putInt("cooldown", v).apply();
    }

    // ---------- 自适应基线（学习到的环境底噪，dBFS） ----------
    public float baselineDb() {
        return sp.getFloat("baseline", -80f);
    }

    public void setBaselineDb(float db) {
        sp.edit().putFloat("baseline", db).apply();
    }

    public void resetBaseline() {
        sp.edit().remove("baseline").apply();
    }
}
