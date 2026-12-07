package com.quietnight.snoreguard.schedule;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import com.quietnight.snoreguard.data.Prefs;
import com.quietnight.snoreguard.service.DetectService;

public final class ScheduleManager {

    public static final String ACTION_SCHEDULE_TICK =
            "com.quietnight.snoreguard.action.SCHEDULE_TICK";

    private static final int REQUEST_CODE = 7301;

    private ScheduleManager() {
    }

    public static boolean canScheduleExact(Context context) {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    public static boolean isActiveNow(Context context) {
        Prefs prefs = new Prefs(context);
        return prefs.scheduleEnabled()
                && ScheduleRules.isActive(System.currentTimeMillis(),
                prefs.scheduleStartMinute(), prefs.scheduleEndMinute());
    }

    public static String formatTime(int minute) {
        return ScheduleRules.formatMinute(minute);
    }

    public static void onScheduleChanged(Context context) {
        Prefs prefs = new Prefs(context);
        prefs.setScheduleLastError("");
        reschedule(context);
        if (prefs.scheduleEnabled() && isActiveNow(context)) {
            startGuard(context);
        }
    }

    public static void applyAlarm(Context context) {
        Prefs prefs = new Prefs(context);
        if (!prefs.scheduleEnabled()) {
            cancel(context);
            return;
        }
        if (isActiveNow(context)) {
            startGuard(context);
        } else {
            stopGuard(context);
        }
        reschedule(context);
    }

    public static void onSystemEvent(Context context) {
        Prefs prefs = new Prefs(context);
        if (!prefs.scheduleEnabled()) {
            cancel(context);
            return;
        }
        if (isActiveNow(context)) {
            scheduleAt(context, System.currentTimeMillis() + 5_000L);
        } else {
            reschedule(context);
        }
    }

    public static void reschedule(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pending = pendingIntent(context);
        am.cancel(pending);

        Prefs prefs = new Prefs(context);
        if (!prefs.scheduleEnabled()) {
            return;
        }
        long next = ScheduleRules.nextTransition(System.currentTimeMillis(),
                prefs.scheduleStartMinute(), prefs.scheduleEndMinute());
        scheduleAt(context, next);
    }

    public static void cancel(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am != null) {
            am.cancel(pendingIntent(context));
        }
    }

    private static void scheduleAt(Context context, long triggerAtMillis) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        PendingIntent pending = pendingIntent(context);
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
            }
        } catch (Throwable t) {
            new Prefs(context).setScheduleLastError("设置定时守护失败：" + t.getMessage());
        }
    }

    private static PendingIntent pendingIntent(Context context) {
        Intent intent = new Intent(context, ScheduleReceiver.class).setAction(ACTION_SCHEDULE_TICK);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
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
