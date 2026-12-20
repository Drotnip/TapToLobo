package org.taptomuse;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.widget.Toast;

/**
 * Launches the Muse app and arms the accessibility tapper.
 * No deep link to start a Muse voice call exists (checked Dec 2026, per Dave),
 * so launch + scoped tap is the route. Never touches the lock screen or any PIN.
 */
final class CallLauncher {
    static final String MUSE_PACKAGE = "com.facebook.aura";

    private CallLauncher() {}

    static void startCall(Context c, String source) {
        arm(c, "start", source);
    }

    static void endCall(Context c, String source) {
        arm(c, "end", source);
    }

    private static void arm(Context c, String action, String source) {
        Store.prefs(c).edit()
                .putString(Store.KEY_PENDING, action)
                .putLong(Store.KEY_PENDING_AT, System.currentTimeMillis())
                .apply();
        Store.log(c, "arm " + action + " via " + source);
        PackageManager pm = c.getPackageManager();
        Intent launch = pm.getLaunchIntentForPackage(MUSE_PACKAGE);
        if (launch == null) {
            Store.log(c, "Muse app (" + MUSE_PACKAGE + ") not found");
            Toast.makeText(c, "Muse app not found", Toast.LENGTH_LONG).show();
            Store.prefs(c).edit().putString(Store.KEY_PENDING, "").apply();
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            c.startActivity(launch);
            Store.log(c, "launched Muse, waiting for " + action + " node");
        } catch (Exception e) {
            Store.log(c, "launch failed: " + e.getMessage());
            Toast.makeText(c, "Could not open Muse", Toast.LENGTH_LONG).show();
        }
    }
}
