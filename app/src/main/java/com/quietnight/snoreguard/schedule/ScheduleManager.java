package com.quietnight.snoreguard.schedule;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;

import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.service.DetectService;

public final class ScheduleManager {

    public static final String ACTION_AUTO_START =
            "com.quietnight.snoreguard.action.AUTO_START";
    public static final String ACTION_AUTO_STOP =
            "com.quietnight.snoreguard.action.AUTO_STOP";
    public static final String ACTION_TIMER_STOP =
            "com.quietnight.snoreguard.action.TIMER_STOP";

    private static final int REQUEST_AUTO_START = 7301;
    private static final int REQUEST_AUTO_STOP = 7302;
    private static final int REQUEST_TIMER_STOP = 7303;

    private ScheduleManager() {
    }

    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    public static String formatTime(int minute) {
        return ScheduleRules.formatMinute(minute);
    }

    public static void onScheduleChanged(Context context) {
        new Prefs(context).setScheduleLastError("");
        reschedule(context);
    }

    public static void applyAlarm(Context context, String action) {
        if (ACTION_AUTO_START.equals(action)) {
            startGuard(context);
            scheduleAutoStart(context);
        } else if (ACTION_AUTO_STOP.equals(action)) {
            cancelTimerStop(context);
            stopGuard(context);
            scheduleAutoStop(context);
        } else if (ACTION_TIMER_STOP.equals(action)) {
            cancelTimerStop(context);
            stopGuard(context);
        }
    }

    public static void onSystemEvent(Context context) {
        reschedule(context);
    }

    public static void reschedule(Context context) {
        scheduleAutoStart(context);
        scheduleAutoStop(context);
    }

    public static void cancelAll(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        am.cancel(pendingIntent(context, ACTION_AUTO_START, REQUEST_AUTO_START));
        am.cancel(pendingIntent(context, ACTION_AUTO_STOP, REQUEST_AUTO_STOP));
        am.cancel(pendingIntent(context, ACTION_TIMER_STOP, REQUEST_TIMER_STOP));
    }

    public static void onGuardStarted(Context context, boolean resetTimer) {
        scheduleTimerStop(context, resetTimer);
    }

    public static void onGuardStopped(Context context) {
        cancelTimerStop(context);
        new Prefs(context).setTimerDeadlineElapsed(0L);
    }

    private static void scheduleAutoStart(Context context) {
        Prefs prefs = new Prefs(context);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pending = pendingIntent(context, ACTION_AUTO_START, REQUEST_AUTO_START);
        am.cancel(pending);
        if (!prefs.scheduleAutoStartEnabled()) {
            return;
        }
        long next = ScheduleRules.nextDailyOccurrence(System.currentTimeMillis(),
                prefs.scheduleStartMinute());
        scheduleAt(context, AlarmManager.RTC_WAKEUP, next, pending);
    }

    private static void scheduleAutoStop(Context context) {
        Prefs prefs = new Prefs(context);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pending = pendingIntent(context, ACTION_AUTO_STOP, REQUEST_AUTO_STOP);
        am.cancel(pending);
        if (!prefs.scheduleAutoStopEnabled()) {
            return;
        }
        long next = ScheduleRules.nextDailyOccurrence(System.currentTimeMillis(),
                prefs.scheduleEndMinute());
        scheduleAt(context, AlarmManager.RTC_WAKEUP, next, pending);
    }

    private static void scheduleTimerStop(Context context, boolean resetTimer) {
        Prefs prefs = new Prefs(context);
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pending = pendingIntent(context, ACTION_TIMER_STOP, REQUEST_TIMER_STOP);
        am.cancel(pending);
        int minutes = prefs.timerStopMinutes();
        if (minutes <= 0) {
            prefs.setTimerDeadlineElapsed(0L);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long triggerAt = prefs.timerDeadlineElapsed();
        if (resetTimer || triggerAt <= now) {
            triggerAt = now + minutes * 60_000L;
            prefs.setTimerDeadlineElapsed(triggerAt);
        }
        scheduleAt(context, AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pending);
    }

    private static void cancelTimerStop(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pendingIntent(context, ACTION_TIMER_STOP, REQUEST_TIMER_STOP));
        }
        new Prefs(context).setTimerDeadlineElapsed(0L);
    }

    private static void scheduleAt(Context context, int alarmType, long triggerAtMillis,
                                   PendingIntent pending) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(alarmType, triggerAtMillis, pending);
            } else {
                am.setAndAllowWhileIdle(alarmType, triggerAtMillis, pending);
            }
        } catch (Throwable t) {
            new Prefs(context).setScheduleLastError("设置自动启停失败：" + t.getMessage());
        }
    }

    private static PendingIntent pendingIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, ScheduleReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void startGuard(Context context) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            new Prefs(context).setScheduleLastError("定时启动失败：麦克风权限未开启");
            return;
        }
        try {
            context.startForegroundService(
                    new Intent(context, DetectService.class).setAction(DetectService.ACTION_START));
            new Prefs(context).setScheduleLastError("");
        } catch (Throwable t) {
            new Prefs(context).setScheduleLastError("定时启动失败：" + t.getMessage());
        }
    }

    private static void stopGuard(Context context) {
        try {
            context.stopService(new Intent(context, DetectService.class));
        } catch (Throwable ignored) {
        }
    }
}
