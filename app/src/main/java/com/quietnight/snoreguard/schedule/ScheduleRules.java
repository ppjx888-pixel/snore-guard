package com.quietnight.snoreguard.schedule;

import java.util.Calendar;
import java.util.Locale;

/** 不依赖 Android 组件的定时区间计算，便于单独验证跨午夜场景。 */
public final class ScheduleRules {

    private ScheduleRules() {
    }

    public static boolean isActive(long now, int startMinute, int endMinute) {
        if (startMinute == endMinute) {
            return false;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        int minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
        if (startMinute < endMinute) {
            return minute >= startMinute && minute < endMinute;
        }
        return minute >= startMinute || minute < endMinute;
    }

    public static long nextTransition(long now, int startMinute, int endMinute) {
        if (startMinute == endMinute) {
            return now + 24L * 60 * 60 * 1000;
        }

        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(now);
        long best = Long.MAX_VALUE;
        for (int dayOffset = 0; dayOffset <= 2; dayOffset++) {
            best = Math.min(best, timeOnDay(base, dayOffset, startMinute, now));
            best = Math.min(best, timeOnDay(base, dayOffset, endMinute, now));
        }
        return best;
    }

    public static long nextDailyOccurrence(long now, int minute) {
        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(now);
        long today = timeOnDay(base, 0, minute, now);
        return today != Long.MAX_VALUE ? today : timeOnDay(base, 1, minute, now);
    }

    public static String formatMinute(int minute) {
        int normalized = ((minute % 1440) + 1440) % 1440;
        return String.format(Locale.US, "%02d:%02d", normalized / 60, normalized % 60);
    }

    private static long timeOnDay(Calendar base, int dayOffset, int minute, long now) {
        Calendar candidate = (Calendar) base.clone();
        candidate.add(Calendar.DAY_OF_YEAR, dayOffset);
        candidate.set(Calendar.HOUR_OF_DAY, minute / 60);
        candidate.set(Calendar.MINUTE, minute % 60);
        candidate.set(Calendar.SECOND, 0);
        candidate.set(Calendar.MILLISECOND, 0);
        long millis = candidate.getTimeInMillis();
        return millis > now ? millis : Long.MAX_VALUE;
    }
}
