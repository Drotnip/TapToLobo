package org.taptomuse;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * Launches the Muse app and arms the accessibility tapper.
 * No deep link to start a Muse voice call exists (checked Dec 2026, per Dave),
 * so launch + scoped tap is the route. Never touches the lock screen or any PIN.
 *
 * v8 start reliability: the first armed start on hardware (2026-12-20) took
 * three double-taps because the start node was not ready when Muse launched.
 * Now a watchdog re-launches Muse if no start node has been tapped within a
 * few seconds, up to 3 launches total, logging each attempt. If the pending
 * action clears (node tapped) or is replaced (end armed), the watchdog stops.
 * Duplicate starts while one is already in flight are ignored, so a call
 * that is already connecting is never double-started.
 */
final class CallLauncher {
    static final String MUSE_PACKAGE = "com.facebook.aura";

    // v12: LONGER first attempt before relaunch (was 4s/9s). Hardware
    // log 2026-12-20 13:04: start node absent (no click-failed lines),
    // relaunches at +4s/+9s, node tapped only at +11.4s; the preceding
    // end (no watchdog/relaunch) tapped at +6.65s. Relaunching likely
    // resets Muse's UI transition and delays node appearance, so give
    // the first launch room to settle before relaunching.
    private static final long[] RETRY_AT_MS = {5_000, 10_000};
    private static final long GIVE_UP_AT_MS = 18_000;
    // Duplicate guard runs from the ORIGINAL arm time (KEY_ARM_AT), not
    // the watchdog-refreshed pending timestamp, so retries can't extend
    // the window and swallow a genuine second double-tap (v11: 15s,
    // refreshed — ThatGuyOT's second tap was likely ignored).
    private static final long DUPLICATE_WINDOW_MS = 10_000;

    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static int generation = 0;

    private CallLauncher() {}

    static void startCall(Context c, String source) {
        arm(c, "start", source);
    }

    static void endCall(Context c, String source) {
        arm(c, "end", source);
    }

    private static void arm(Context c, String action, String source) {
        Context app = c.getApplicationContext();
        if ("start".equals(action)) {
            String pending = Store.prefs(app).getString(Store.KEY_PENDING, "");
            long armedAt = Store.prefs(app).getLong(Store.KEY_ARM_AT, 0);
            long elapsed = System.currentTimeMillis() - armedAt;
            if ("start".equals(pending) && elapsed < DUPLICATE_WINDOW_MS) {
                Store.log(app, "start already in progress (" + elapsed
                        + "ms since arm); ignoring duplicate via " + source);
                return;
            }
        }
        final int gen = ++generation;
        long now = System.currentTimeMillis();
        Store.prefs(app).edit()
                .putString(Store.KEY_PENDING, action)
                .putLong(Store.KEY_PENDING_AT, now)
                .putLong(Store.KEY_ARM_AT, now)
                .putLong(Store.KEY_LAUNCH_AT, 0)
                .putLong(Store.KEY_NODE_AT, 0)
                .apply();
        Store.log(app, "arm " + action + " via " + source);
        if (!launch(app, action, 1)) return;
        if ("start".equals(action)) scheduleWatchdog(app, gen);
    }

    /** Returns false if Muse is not installed (pending cleared). */
    private static boolean launch(Context app, String action, int attempt) {
        PackageManager pm = app.getPackageManager();
        Intent launch = pm.getLaunchIntentForPackage(MUSE_PACKAGE);
        if (launch == null) {
            Store.log(app, "Muse app (" + MUSE_PACKAGE + ") not found");
            Toast.makeText(app, "Muse app not found", Toast.LENGTH_LONG).show();
            Store.prefs(app).edit().putString(Store.KEY_PENDING, "").apply();
            return false;
        }
        // v12: REORDER_TO_FRONT instead of CLEAR_TOP — bring Muse forward
        // without tearing down its activity stack / UI state mid-connect.
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try {
            Store.prefs(app).edit()
                    .putLong(Store.KEY_LAUNCH_AT, System.currentTimeMillis()).apply();
            app.startActivity(launch);
            Store.log(app, "launched Muse (attempt " + attempt + "/3), waiting for "
                    + action + " node");
        } catch (Exception e) {
            Store.log(app, "launch failed (attempt " + attempt + "/3): " + e.getMessage());
            Toast.makeText(app, "Could not open Muse", Toast.LENGTH_LONG).show();
        }
        return true;
    }

    private static void scheduleWatchdog(final Context app, final int gen) {
        for (int i = 0; i < RETRY_AT_MS.length; i++) {
            final int attempt = i + 2;
            handler.postDelayed(() -> {
                if (gen != generation) return; // superseded (e.g. end armed)
                String pending = Store.prefs(app).getString(Store.KEY_PENDING, "");
                if (!"start".equals(pending)) {
                    Store.log(app, "start watchdog: start node tapped or cancelled; "
                            + "no retry needed");
                    return;
                }
                Store.log(app, "start retry " + attempt + "/3: no start node tapped yet, "
                        + "relaunching Muse");
                // Refresh the pending timestamp so the tapper's timeout
                // runs from this attempt, not the first launch.
                Store.prefs(app).edit()
                        .putLong(Store.KEY_PENDING_AT, System.currentTimeMillis())
                        .apply();
                launch(app, "start", attempt);
            }, RETRY_AT_MS[i]);
        }
        handler.postDelayed(() -> {
            if (gen != generation) return;
            String pending = Store.prefs(app).getString(Store.KEY_PENDING, "");
            if ("start".equals(pending)) {
                Store.log(app, "start watchdog: 3 launches, no start node tapped; "
                        + "giving up (no blind tap). Double-tap to try again.");
                Store.prefs(app).edit().putString(Store.KEY_PENDING, "").apply();
            }
        }, GIVE_UP_AT_MS);
    }
}
