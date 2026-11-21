package com.atelierreset.poubelles;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reprogramme les rappels après un redémarrage, une mise à jour ou un changement d'heure. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Scheduler.restore(c);
    }
}
