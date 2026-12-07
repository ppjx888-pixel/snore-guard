package com.quietnight.snoreguard.schedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ScheduleReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ScheduleManager.ACTION_AUTO_START.equals(action)
                || ScheduleManager.ACTION_AUTO_STOP.equals(action)
                || ScheduleManager.ACTION_TIMER_STOP.equals(action)) {
            ScheduleManager.applyAlarm(context, action);
        } else {
            ScheduleManager.onSystemEvent(context);
        }
    }
}
