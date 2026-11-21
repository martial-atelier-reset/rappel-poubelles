package com.atelierreset.poubelles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Scheduler.onAlarm(c,
                i.getIntExtra("mask", Scheduler.YELLOW),
                i.getBooleanExtra("repeat", false));
    }
}
