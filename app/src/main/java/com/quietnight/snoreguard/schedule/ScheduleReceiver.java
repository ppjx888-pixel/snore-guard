package com.quietnight.snoreguard.schedule;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class ScheduleReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ScheduleManager.ACTION_SCHEDULE_TICK.equals(action)) {
            ScheduleManager.applyAlarm(context);
        } else {
            ScheduleManager.onSystemEvent(context);
        }
    }
}
