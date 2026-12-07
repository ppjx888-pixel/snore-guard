package com.quietnight.snoreguard.service;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.util.Log;


import com.quietnight.snoreguard.MainActivity;
import com.quietnight.snoreguard.R;
import com.quietnight.snoreguard.alert.AlertPlayer;
import com.quietnight.snoreguard.alert.WearableBeacon;
import com.quietnight.snoreguard.audio.AudioEngine;
import com.quietnight.snoreguard.audio.ClipStore;
import com.quietnight.snoreguard.audio.SnoreDetector;
import com.quietnight.snoreguard.data.Db;
import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.schedule.ScheduleManager;
import com.quietnight.snoreguard.util.Live;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.io.File;

/**
 * 前台服务：持锁 + 常驻通知，保证整夜采集不被系统回收。
 */
public class DetectService extends Service implements AudioEngine.Callback {

    private static final String TAG = "DetectService";
    public static final String ACTION_START = "com.quietnight.snoreguard.action.START";
    public static final String ACTION_STOP = "com.quietnight.snoreguard.action.STOP";

    private static final String CHANNEL = "detect";
    private static final int NOTIF_ID = 42;

    private Prefs prefs;
    private Db db;
    private AudioEngine engine;
    private PowerManager.WakeLock wakeLock;
    private ExecutorService io;
    private long lastAlertAt;
    private long sessionId;
    private int sessionEvents;
    private int sessionSnores;
    private int sessionNoises;
    private int sessionClips;
    private float sessionMaxDbfs = -100f;
    private boolean sessionFinished;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        db = new Db(this);
        io = Executors.newSingleThreadExecutor();
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            ScheduleManager.onGuardStopped(this);
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!startForegroundSafely()) {
            return START_NOT_STICKY;
        }
        acquireWakeLock();

        if (engine == null) {
            Live.resetSession();
            AlertPlayer.resetSession();
            sessionId = db.startSession(System.currentTimeMillis(), prefs.mode(), prefs.sensitivity());
            sessionEvents = 0;
            sessionSnores = 0;
            sessionNoises = 0;
            sessionClips = 0;
            sessionMaxDbfs = -100f;
            sessionFinished = false;
            engine = new AudioEngine(prefs, this);
            engine.start();
            Live.running = true;
            Live.lastMessage = "守护中";
            boolean freshStart = intent != null && ACTION_START.equals(intent.getAction());
            ScheduleManager.onGuardStarted(this, freshStart);
            Log.i(TAG, "detection started");
        }

        return START_STICKY;
    }

    private boolean startForegroundSafely() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_snore)
                .setContentTitle("夜间守护进行中")
                .setContentText("正在监听环境声音 · 已提醒 " + Live.alertCount + " 次")
                .setContentIntent(pi)
                .setOngoing(true)
                .setPriority(Notification.PRIORITY_LOW)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, n);
            }
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed", t);
            Live.error = "无法启动前台服务：" + t.getMessage();
            stopSelf();
            return false;
        }
    }

    @SuppressLint("WakelockTimeout")
    private void acquireWakeLock() {
        if (wakeLock != null) {
            return;
        }
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null) {
                return;
            }
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SnoreGuard::detect");
            wakeLock.setReferenceCounted(false);
            // 用户明确启动了整夜守护；锁由 onDestroy 负责释放。
            wakeLock.acquire();
        } catch (Throwable t) {
            Log.w(TAG, "wakelock failed", t);
        }
    }

    // ---------------- 采集回调 ----------------

    @Override
    public void onFrame(SnoreDetector.Frame f) {
        Live.dbfs = f.dbfs;
        Live.baseline = f.baselineDb;
        Live.lowRatio = f.lowRatio;
        Live.peakHz = f.peakHz;
        Live.candidate = f.snoreCandidate;

        if (!f.trigger) {
            return;
        }

        long now = System.currentTimeMillis();
        // 双保险：即使检测器冷却失效，也不允许 2 秒内重复提醒
        if (now - lastAlertAt < 2000) {
            return;
        }
        lastAlertAt = now;

        Live.alertCount++;
        Live.lastAlertTs = now;

        String reason;
        if (f.triggerType == 1) {
            reason = "鼾声持续 " + f.durationMs + "ms";
        } else {
            reason = "环境声音超过阈值 " + (int) f.excessDb + "dB";
        }
        Live.lastMessage = reason;

        String clipPath = null;
        if (prefs.keepClips()) {
            String typeName = f.triggerType == 1 ? "snore" : "noise";
            File clip = ClipStore.newClip(this, now, typeName);
            if (engine.startClip(clip, prefs.clipSeconds() * 1000)) {
                clipPath = clip.getAbsolutePath();
                sessionClips++;
            }
        }

        long muteMs = 0L;
        if (prefs.vibrate()) {
            muteMs = Math.max(muteMs, AlertPlayer.vibrationDurationMs(prefs.vibrationMode()));
        }
        if (prefs.wearable() && !prefs.wearableSilent()) {
            muteMs = Math.max(muteMs, 5_200L);
        } else if (prefs.tone()) {
            muteMs = Math.max(muteMs, 2500L);
        }
        if (muteMs > 0L) {
            engine.muteFor(muteMs);
        }

        AlertPlayer.fire(this, f.triggerType, f.strength, prefs.vibrationMode(),
                prefs.vibrate(), prefs.tone(), prefs.wearable(), prefs.wearableSilent(),
                prefs.wearableLongBuzz(), reason);

        final int type = f.triggerType == 1 ? Live.EVENT_SNORE : Live.EVENT_NOISE;
        final float dbfs = f.dbfs;
        final int dur = f.durationMs;
        final int strength = f.strength;
        final long currentSession = sessionId;
        final String currentClipPath = clipPath;
        sessionEvents++;
        if (type == Live.EVENT_SNORE) {
            sessionSnores++;
        } else {
            sessionNoises++;
        }
        sessionMaxDbfs = Math.max(sessionMaxDbfs, dbfs);
        final int currentEvents = sessionEvents;
        final int currentSnores = sessionSnores;
        final int currentNoises = sessionNoises;
        final int currentClips = sessionClips;
        final float currentMaxDbfs = sessionMaxDbfs;
        io.execute(() -> {
            try {
                db.insert(now, type, dbfs, dur, strength, currentSession, currentClipPath);
                db.updateSessionProgress(currentSession, currentEvents, currentSnores,
                        currentNoises, currentMaxDbfs, currentClips);
            } catch (Throwable t) {
                Log.w(TAG, "db insert failed", t);
            }
        });

        updateNotification();
    }

    @Override
    public void onError(String message) {
        Log.e(TAG, "audio error: " + message);
        Live.error = message;
        Live.running = false;
        stopSelf();
    }

    private void updateNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_snore)
                .setContentTitle("夜间守护进行中")
                .setContentText("正在监听环境声音 · 已提醒 " + Live.alertCount + " 次")
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_LOW)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, n);
        }
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) {
            return;
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "守护状态",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("常驻通知，用于保持整夜监听");
            ch.setShowBadge(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        WearableBeacon.ensureChannel(this);
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "service destroying");
        Live.running = false;
        ScheduleManager.onGuardStopped(this);
        stopForeground(STOP_FOREGROUND_REMOVE);
        if (engine != null) {
            engine.stop();
            engine = null;
        }
        closeSession();
        AlertPlayer.cancelVibration(this);
        WearableBeacon.cancelBurst();
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Throwable ignored) {
            }
        }
        wakeLock = null;
        if (io != null) {
            io.shutdown();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void closeSession() {
        if (sessionFinished || sessionId <= 0) {
            return;
        }
        sessionFinished = true;
        long id = sessionId;
        db.finishSession(id, System.currentTimeMillis(), sessionEvents, sessionSnores,
                sessionNoises, sessionMaxDbfs, sessionClips);
    }
}
