package com.quietnight.snoreguard.alert;

import android.content.Context;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;

import com.quietnight.snoreguard.data.Prefs;

/**
 * 提醒执行者：手机振动 + 可选提示音 + 手环通知。
 * 全部触发都做了限频，避免连续轰炸。
 */
public final class AlertPlayer {

    private static final String TAG = "AlertPlayer";
    private static final long ESCALATION_WINDOW_MS = 60_000L;

    private static long lastAlertElapsed;
    private static int recentAlerts;

    private AlertPlayer() {
    }

    public static void fire(Context ctx, int eventType, int strength, int vibrationMode,
                            boolean vibrate, boolean tone, boolean wearable,
                            boolean wearableSilent, boolean wearableLongBuzz, String reason) {
        int alertLevel = escalatingLevel(strength, vibrationMode);
        if (vibrate) {
            playVibration(ctx, alertLevel);
        }
        if (tone) {
            beep(ctx, strength);
        }
        if (wearable) {
            WearableBeacon.remind(ctx, eventType, strength, reason, wearableSilent,
                    wearableLongBuzz, alertLevel);
        }
    }

    public static synchronized void resetSession() {
        recentAlerts = 0;
        lastAlertElapsed = 0L;
    }

    // ---------------- 振动 ----------------

    public static void testVibration(Context ctx, int vibrationMode) {
        playVibration(ctx, Math.max(1, Math.min(3, vibrationMode + 1)));
    }

    private static void playVibration(Context ctx, int strength) {
        Vibrator v = vibrator(ctx);
        if (v == null || !v.hasVibrator()) {
            return;
        }

        long[] pattern;
        int[] amplitudes;
        switch (strength) {
            case 3:
                pattern = new long[]{0, 320, 210, 480, 210, 620, 210, 780, 210, 920};
                amplitudes = new int[]{0, 210, 0, 230, 0, 245, 0, 255, 0, 255};
                break;
            case 2:
                pattern = new long[]{0, 280, 230, 420, 230, 560, 230, 720};
                amplitudes = new int[]{0, 180, 0, 200, 0, 220, 0, 240};
                break;
            default:
                pattern = new long[]{0, 260, 240, 380, 240, 520};
                amplitudes = new int[]{0, 150, 0, 175, 0, 205};
                break;
        }

        try {
            if (v.hasAmplitudeControl()) {
                v.vibrate(VibrationEffect.createWaveform(pattern, amplitudes, -1));
            } else {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1));
            }
        } catch (Throwable t) {
            Log.w(TAG, "vibrate failed", t);
        }
    }

    private static synchronized int escalatingLevel(int eventStrength, int vibrationMode) {
        long now = SystemClock.elapsedRealtime();
        if (lastAlertElapsed == 0L || now - lastAlertElapsed > ESCALATION_WINDOW_MS) {
            recentAlerts = 0;
        }
        recentAlerts++;
        lastAlertElapsed = now;

        int level = vibrationMode == Prefs.VIB_STRONG ? 3
                : (vibrationMode == Prefs.VIB_GENTLE ? 1 : 2);

        // 标准模式会随短时间反复触发自动升到强；轻模式始终尊重用户的选择。
        if (vibrationMode == Prefs.VIB_STANDARD) {
            if (eventStrength >= 2) {
                level = 3;
            } else if (recentAlerts >= 2) {
                level = 3;
            }
        }
        return level;
    }

    public static long vibrationDurationMs(int vibrationMode) {
        if (vibrationMode == Prefs.VIB_GENTLE) {
            return 1_800L;
        }
        if (vibrationMode == Prefs.VIB_STRONG) {
            return 4_200L;
        }
        return 2_900L;
    }

    public static void cancelVibration(Context ctx) {
        Vibrator v = vibrator(ctx);
        if (v != null) {
            try {
                v.cancel();
            } catch (Throwable ignored) {
            }
        }
    }

    private static Vibrator vibrator(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                return vm != null ? vm.getDefaultVibrator() : null;
            }
            return (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- 提示音 ----------------

    /**
     * 用 STREAM_ALARM 播放短促提示音。播放期间采集线程会被静音，避免自激。
     */
    public static void beep(Context ctx, int strength) {
        int ms = strength >= 3 ? 1500 : (strength == 2 ? 1000 : 700);
        try {
            final ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 85);
            tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, ms);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    tg.release();
                } catch (Throwable ignored) {
                }
            }, ms + 300L);
        } catch (Throwable t) {
            Log.w(TAG, "beep failed", t);
        }
    }
}
