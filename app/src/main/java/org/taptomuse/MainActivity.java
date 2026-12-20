package org.taptomuse;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/**
 * Settings screen. Fashionable finish: black suit, silver, one red accent.
 * Probe mode ON and media dominance OFF by default — evidence before behaviour.
 */
public class MainActivity extends Activity {

    private static final int SILVER = Color.parseColor("#E8E8EC");
    private static final int MUTED = Color.parseColor("#9A9AA5");
    private static final int RED = Color.parseColor("#C8102E");
    private static final int PANEL = Color.parseColor("#15151A");

    private TextView logView;
    private TextView batteryView;
    private TextView statusView;
    private String lastLog = "";
    private final Handler logHandler = new Handler(Looper.getMainLooper());
    private final Runnable logTicker = new Runnable() {
        @Override public void run() {
            refreshLog();
            logHandler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        java.util.List<String> want = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (!want.isEmpty()) {
            requestPermissions(want.toArray(new String[0]), 7);
        }
        startService(new Intent(this, MediaService.class));

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 64, 48, 64);
        scroll.addView(root);

        root.addView(title("TAP TO LOBO"));
        root.addView(subtitle("v12 — double-tap the glasses, talk to Lobo — phone in pocket"));
        root.addView(note("Recipe: TapToDave by Dave, Ben's Muse — "
                + "he designed the road, we built and tested it. Thank you, Dave and Ben."));
        statusView = note("");
        root.addView(statusView);
        root.addView(rule());

        Switch probe = toggle(root, "Gesture probe mode (log only)",
                "ON: every media-key event is logged locally, nothing is acted on. "
                        + "Do each gesture 5x and read the log before enabling anything.");
        probe.setChecked(Store.probeMode(this));
        probe.setOnCheckedChangeListener((v, on) -> {
            Store.prefs(this).edit().putBoolean(Store.KEY_PROBE, on).apply();
            Store.log(this, "probe mode -> " + on);
            refreshService();
        });

        Switch dominance = toggle(root, "Media dominance (glasses tap control)",
                "OFF by default. ON: this app holds media-button priority so double/triple "
                        + "tap reach it — music apps lose glasses tap control meanwhile.");
        dominance.setChecked(Store.dominance(this));
        dominance.setOnCheckedChangeListener((v, on) -> {
            Store.prefs(this).edit().putBoolean(Store.KEY_DOMINANCE, on).apply();
            Store.log(this, "media dominance -> " + on);
            refreshService();
        });

        root.addView(rule());
        root.addView(button("Test call — open Muse and tap call", RED,
                v -> CallLauncher.startCall(this, "test button")));
        root.addView(button("End call", PANEL,
                v -> CallLauncher.endCall(this, "end button")));
        root.addView(button("Accessibility settings (enable the tapper)", PANEL,
                v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        root.addView(note("Sideload friction, once: if Accessibility is blocked, go to "
                + "Settings → Apps → TapToLobo → ⋮ → Allow restricted settings, then enable "
                + "\"TapToLobo call tapper\". It can only see and tap inside the Muse app."));

        root.addView(rule());
        root.addView(section("GLASSES BATTERY"));
        batteryView = note("Speak reads the level aloud in the glasses. Probe "
                + "logs full diagnostics.");
        root.addView(batteryView);
        root.addView(button("Probe glasses battery", PANEL, v -> {
            batteryView.setText("Probing… (up to ~12s if BLE is tried)");
            BatteryProbe.probe(this, summary -> {
                batteryView.setText(summary);
                refreshLog();
            });
        }));
        root.addView(button("Speak glasses battery", PANEL,
                v -> BatterySpeaker.speak(this)));
        Switch lowAlert = toggle(root, "Low-battery spoken alert",
                "ON by default. While the service runs, glasses battery is "
                        + "checked every 10 minutes; speaks once at 20% and once at 10%.");
        lowAlert.setChecked(Store.lowBatteryAlert(this));
        lowAlert.setOnCheckedChangeListener((v, on) -> {
            Store.prefs(this).edit().putBoolean(Store.KEY_LOW_ALERT, on).apply();
            Store.log(this, "low-battery alert -> " + on);
        });
        root.addView(button("Test low-battery alert voice", PANEL,
                v -> BatterySpeaker.speakTestAlert(this)));

        root.addView(rule());
        root.addView(section("LOCAL LOG (updates itself)"));
        logView = new TextView(this);
        logView.setTextColor(MUTED);
        logView.setTextSize(11);
        logView.setTypeface(Typeface.MONOSPACE);
        root.addView(logView);
        root.addView(button("Refresh log", PANEL, v -> refreshLog()));
        root.addView(button("Share log", PANEL, v -> shareLog()));
        root.addView(button("Clear log", PANEL, v -> { Store.clearLog(this); refreshLog(); }));

        root.addView(rule());
        root.addView(note("Hard rules: no internet permission, no accounts, no keys, "
                + "never stores or enters your lock code. Locked-phone starting uses "
                + "Android Extend Unlock with the glasses as a trusted device — anyone "
                + "holding the phone while the glasses are connected nearby can open it, "
                + "so weigh that trade-off. Recipe credit: Dave, Ben's Muse (TapToDave)."));

        setContentView(scroll);
        refreshLog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLog();
        logHandler.removeCallbacks(logTicker);
        logHandler.postDelayed(logTicker, 1000);
    }

    @Override
    protected void onPause() {
        logHandler.removeCallbacks(logTicker);
        super.onPause();
    }

    private void refreshService() {
        Intent i = new Intent(this, MediaService.class).setAction(MediaService.ACTION_REFRESH);
        startService(i);
    }

    private void shareLog() {
        String log = Store.readLog(this);
        // Cap the share payload; share sheets choke on very large text.
        if (log.length() > 60_000) log = log.substring(log.length() - 60_000);
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "TapToLobo v12 log")
                .putExtra(Intent.EXTRA_TEXT, log);
        startActivity(Intent.createChooser(send, "Share TapToLobo log"));
    }

    private void refreshLog() {
        if (statusView != null) {
            String pending = Store.prefs(this).getString(Store.KEY_PENDING, "");
            statusView.setText("probe=" + (Store.probeMode(this) ? "ON (log only)" : "OFF")
                    + " · dominance=" + (Store.dominance(this) ? "ON" : "OFF")
                    + (pending == null || pending.isEmpty()
                            ? " · idle" : " · pending: " + pending));
            int batt = Store.prefs(this).getInt(Store.KEY_BATT_LEVEL, -1);
            long battAt = Store.prefs(this).getLong(Store.KEY_BATT_AT, 0);
            if (batt >= 0 && battAt > 0 && batteryView != null) {
                String when = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                        .format(new java.util.Date(battAt));
                String shown = "Last known glasses battery: " + batt
                        + "% (checked " + when + "). Speak reads it aloud; "
                        + "probe logs full diagnostics.";
                // Don't clobber probe-in-progress / probe summary text.
                String cur = batteryView.getText().toString();
                if (!shown.equals(cur) && (cur.startsWith("Last known")
                        || cur.startsWith("Speak reads"))) {
                    batteryView.setText(shown);
                }
            }
        }
        if (logView == null) return;
        String now = Store.readLog(this);
        if (!now.equals(lastLog)) {
            lastLog = now;
            logView.setText(now);
        }
    }

    // --- small view helpers, house style ---

    private TextView title(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(SILVER);
        t.setTextSize(30);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.12f);
        return t;
    }

    private TextView subtitle(String s) {
        TextView t = note(s);
        t.setTextColor(RED);
        return t;
    }

    private TextView section(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(SILVER);
        t.setTextSize(14);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLetterSpacing(0.2f);
        t.setPadding(0, 24, 0, 8);
        return t;
    }

    private TextView note(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(MUTED);
        t.setTextSize(13);
        t.setPadding(0, 8, 0, 16);
        return t;
    }

    private android.view.View rule() {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(RED);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 3);
        lp.setMargins(0, 24, 0, 24);
        v.setLayoutParams(lp);
        return v;
    }

    private Switch toggle(LinearLayout root, String label, String help) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(SILVER);
        sw.setTextSize(16);
        sw.setPadding(0, 16, 0, 0);
        root.addView(sw);
        root.addView(note(help));
        return sw;
    }

    private Button button(String label, int bg, android.view.View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(SILVER);
        b.setBackgroundColor(bg);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 0, 8);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }
}
