package org.taptomuse;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Local-only prefs + log. Nothing leaves the phone; the app has no INTERNET permission. */
final class Store {
    static final String PREFS = "taptomuse";
    static final String KEY_PROBE = "probe_mode";          // default ON: log only, never act
    static final String KEY_DOMINANCE = "media_dominance"; // default OFF: no hijack
    static final String KEY_PENDING = "pending_action";    // "", "start", "end"
    static final String KEY_PENDING_AT = "pending_at";

    private Store() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean probeMode(Context c) {
        return prefs(c).getBoolean(KEY_PROBE, true);
    }

    static boolean dominance(Context c) {
        return prefs(c).getBoolean(KEY_DOMINANCE, false);
    }

    static synchronized void log(Context c, String msg) {
        try {
            File f = new File(c.getFilesDir(), "taptomuse.log");
            if (f.length() > 256 * 1024) { // rotate simply
                File old = new File(c.getFilesDir(), "taptomuse.log.1");
                //noinspection ResultOfMethodCallIgnored
                old.delete();
                //noinspection ResultOfMethodCallIgnored
                f.renameTo(old);
            }
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
            try (FileWriter w = new FileWriter(f, true)) {
                w.write(ts + "  " + msg + "\n");
            }
        } catch (Exception ignored) {
            // Logging must never crash the call flow.
        }
    }

    static String readLog(Context c) {
        try {
            File f = new File(c.getFilesDir(), "taptomuse.log");
            if (!f.exists()) return "(log empty)";
            byte[] b = new byte[(int) Math.min(f.length(), 128 * 1024)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                if (f.length() > b.length) in.skip(f.length() - b.length);
                int n = in.read(b);
                return new String(b, 0, Math.max(n, 0), "UTF-8");
            }
        } catch (Exception e) {
            return "(could not read log: " + e.getMessage() + ")";
        }
    }

    static void clearLog(Context c) {
        //noinspection ResultOfMethodCallIgnored
        new File(c.getFilesDir(), "taptomuse.log").delete();
        //noinspection ResultOfMethodCallIgnored
        new File(c.getFilesDir(), "taptomuse.log.1").delete();
    }
}
