package org.taptomuse;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Notification-action receiver: same launch-and-tap as every other trigger. */
public class ActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (intent == null) return;
        if ("org.taptomuse.BATTERY".equals(intent.getAction())) {
            BatterySpeaker.speak(c);
        } else if ("org.taptomuse.END_CALL".equals(intent.getAction())) {
            CallLauncher.endCall(c, "notification action");
        } else {
            CallLauncher.startCall(c, "notification action");
        }
    }
}

