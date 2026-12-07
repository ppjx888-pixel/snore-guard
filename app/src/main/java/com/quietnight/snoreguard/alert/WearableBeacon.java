package com.quietnight.snoreguard.alert;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import com.quietnight.snoreguard.R;
import com.quietnight.snoreguard.util.Live;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 手环振动桥。
 *
 * 小米手环 / 华为手环 / Amazfit 都没有开放 BLE 控制接口（协议加密且被官方 App 独占连接），
 * 所以这里不直接连手环，而是发一条手机通知：只要用户在厂商 App 里把本应用加入
 * 「通知转发」白名单，厂商 App 就会把这条通知推到手表上并振动。
 *
 * 这是唯一稳定、且不会被官方 SDK 封杀的通用路径。
 */
public final class WearableBeacon {

    private static final String SILENT_CHANNEL_ID = "band_relay_silent_v2";
    private static final String ALERT_CHANNEL_ID = "band_relay_alert_v2";
    private static final AtomicInteger counter = new AtomicInteger(100);
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static Runnable pendingBurst;

    private WearableBeacon() {
    }

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        NotificationChannel silent = nm.getNotificationChannel(SILENT_CHANNEL_ID);
        if (silent == null) {
            silent = new NotificationChannel(SILENT_CHANNEL_ID, "手环提醒（静音）",
                    NotificationManager.IMPORTANCE_DEFAULT);
            silent.setDescription("手机不发声，通过通知转发让手环振动");
            silent.setShowBadge(false);
            silent.setSound(null, null);
            silent.enableVibration(false);
            nm.createNotificationChannel(silent);
        }

        NotificationChannel alert = nm.getNotificationChannel(ALERT_CHANNEL_ID);
        if (alert == null) {
            alert = new NotificationChannel(ALERT_CHANNEL_ID, "手环提醒（提示音）",
                    NotificationManager.IMPORTANCE_DEFAULT);
            alert.setDescription("通过通知转发让手环振动，同时播放手机通知提示音");
            alert.setShowBadge(false);
            alert.setSound(Settings.System.DEFAULT_NOTIFICATION_URI,
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
            // 手机振动由“手机振动”开关单独控制，避免同一事件振动两次。
            alert.enableVibration(false);
            nm.createNotificationChannel(alert);
        }

        // v1.0 的单一渠道无法区分静音与提示音，升级后移除，避免设置页出现两个同名入口。
        if (nm.getNotificationChannel("band_relay") != null) {
            nm.deleteNotificationChannel("band_relay");
        }
    }

    /**
     * 发一条会被手环转发的通知。
     *
     * @param silent true 时手机端完全静音，只有手环振动
     */
    public static void remind(Context ctx, int eventType, int strength, String reason,
                              boolean silent, boolean longBuzz, int level) {
        cancelBurst();
        Context appContext = ctx.getApplicationContext();
        long[] offsets;
        if (longBuzz) {
            offsets = level <= 1
                    ? new long[]{0L, 600L, 1_200L}
                    : (level == 2
                    ? new long[]{0L, 500L, 1_000L, 1_500L, 2_000L}
                    : new long[]{0L, 420L, 840L, 1_260L, 1_680L, 2_100L, 2_520L, 2_940L});
        } else {
            offsets = level <= 1
                    ? new long[]{0L, 2_600L}
                    : (level == 2 ? new long[]{0L, 1_800L, 3_600L}
                    : new long[]{0L, 1_500L, 3_000L, 4_800L});
        }
        Runnable burst = new Runnable() {
            private int index;

            @Override
            public void run() {
                sendOne(appContext, eventType, strength, reason, silent, index + 1, offsets.length);
                index++;
                if (index < offsets.length) {
                    HANDLER.postDelayed(this, offsets[index] - offsets[index - 1]);
                }
            }
        };
        pendingBurst = burst;
        HANDLER.post(burst);
    }

    public static void cancelBurst() {
        if (pendingBurst != null) {
            HANDLER.removeCallbacks(pendingBurst);
            pendingBurst = null;
        }
    }

    private static void sendOne(Context ctx, int eventType, int strength, String reason,
                                boolean silent, int sequence, int total) {
        ensureChannel(ctx);
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        String title;
        if (eventType == Live.EVENT_NOISE) {
            title = strength >= 3 ? "环境噪音较响，请留意" : "检测到环境噪音";
        } else {
            title = strength >= 3 ? "鼾声较响，请调整睡姿" : "检测到鼾声";
        }
        if (total > 1) {
            title += "（" + sequence + "/" + total + "）";
        }
        String text = reason == null || reason.isEmpty() ? "轻推一下就好～" : reason;
        String channelId = silent ? SILENT_CHANNEL_ID : ALERT_CHANNEL_ID;

        Notification.Builder b = new Notification.Builder(ctx, channelId)
                .setSmallIcon(R.drawable.ic_stat_snore)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_EVENT)
                .setPriority(Notification.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setOnlyAlertOnce(false)
                .setTimeoutAfter(10_000L)
                .setVisibility(Notification.VISIBILITY_PUBLIC);

        // 注意：这里刻意不加 contentIntent，避免误触打开界面
        int id = counter.getAndIncrement();
        if (id > 9000) {
            counter.set(100);
            id = counter.getAndIncrement();
        }
        try {
            nm.notify(id, b.build());
        } catch (SecurityException ignored) {
            // 没有通知权限
        }
    }

    /** 设置页里的"测试手环"按钮 */
    public static void test(Context ctx, boolean silent, boolean longBuzz, int vibrationMode) {
        remind(ctx, Live.EVENT_SNORE, 2,
                "如果你手腕上有振动，说明手环转发已生效 ✓",
                silent, longBuzz, Math.max(1, Math.min(3, vibrationMode + 1)));
    }
}
