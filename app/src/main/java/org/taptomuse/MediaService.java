package org.taptomuse;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.KeyEvent;

/**
 * Foreground service holding a MediaSession — the gesture listener.
 *
 * Glasses temple taps arrive as media keys (double tap = skip-next,
 * triple tap = skip-previous on the documented Audio-line mapping; Gen 2
 * camera models to be probed). Samsung sometimes translates headset clicks
 * into transport callbacks, so both layers are handled.
 *
 * PROBE-FIRST: probe mode is ON by default and media dominance OFF.
 * In probe mode every event is logged locally and NOTHING is acted on.
 * Only with probe OFF + dominance ON does skip-next start a call and
 * skip-previous end one. Single tap (play/pause) is never hijacked.
 */
public class MediaService extends Service {

    static final String ACTION_REFRESH = "org.taptomuse.REFRESH";
    private static final String CHANNEL = "taptomuse";
    private static final int NOTIF_ID = 42;

    private MediaSession session;
    private AudioTrack silentTrack;
    private long lastActionAt = 0;

    // v11 low-battery spoken alert: poll while service runs.
    private static final long BATTERY_POLL_MS = 10 * 60 * 1000L;
    private final Handler batteryHandler = new Handler(Looper.getMainLooper());
    private boolean alerted20 = false;
    private boolean alerted10 = false;
    private int lastPolledLevel = -2;
    private final Runnable batteryPoll = new Runnable() {
        @Override public void run() {
            checkLowBattery();
            batteryHandler.postDelayed(this, BATTERY_POLL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        session = new MediaSession(this, "TapToLobo");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { handle("onPlay", KeyEvent.KEYCODE_MEDIA_PLAY); }
            @Override public void onPause() { handle("onPause", KeyEvent.KEYCODE_MEDIA_PAUSE); }
            @Override public void onSkipToNext() { handle("onSkipToNext", KeyEvent.KEYCODE_MEDIA_NEXT); }
            @Override public void onSkipToPrevious() { handle("onSkipToPrevious", KeyEvent.KEYCODE_MEDIA_PREVIOUS); }
            @Override public void onStop() { handle("onStop", KeyEvent.KEYCODE_MEDIA_STOP); }
            @Override
            public boolean onMediaButtonEvent(Intent intent) {
                KeyEvent ke = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (ke != null) {
                    Store.log(MediaService.this, "mediaKey code=" + ke.getKeyCode()
                            + " action=" + ke.getAction() + " repeat=" + ke.getRepeatCount());
                    if (ke.getAction() == KeyEvent.ACTION_DOWN && ke.getRepeatCount() == 0) {
                        handle("mediaKey", ke.getKeyCode());
                    }
                    return true;
                }
                return super.onMediaButtonEvent(intent);
            }
        });
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        applyDominance();
        startForeground(NOTIF_ID, buildNotification());
        Store.log(this, "MediaService started; probe=" + Store.probeMode(this)
                + " dominance=" + Store.dominance(this));
        batteryHandler.postDelayed(batteryPoll, BATTERY_POLL_MS);
    }

    /**
     * Speak once crossing 20%, once at 10%; re-arm when charged back
     * above the threshold or level becomes unavailable (disconnected).
     * Logs changes/alerts only — no per-poll spam.
     */
    private void checkLowBattery() {
        if (!Store.lowBatteryAlert(this)) return;
        int level = BatteryProbe.quickLevel(this, false);
        if (level != lastPolledLevel) {
            Store.log(this, "battery poll: glasses "
                    + (level >= 0 ? level + "%" : "unavailable")
                    + " (was " + (lastPolledLevel >= 0 ? lastPolledLevel + "%" : "unknown") + ")");
            lastPolledLevel = level;
        }
        if (level < 0) { alerted20 = false; alerted10 = false; return; }
        if (level > 20) alerted20 = false;
        if (level > 10) alerted10 = false;
        if (level <= 10 && !alerted10) {
            alerted10 = true; alerted20 = true;
            Store.log(this, "battery alert: speaking low warning at " + level + "%");
            BatterySpeaker.speakLow(this, level);
        } else if (level <= 20 && !alerted20) {
            alerted20 = true;
            Store.log(this, "battery alert: speaking low warning at " + level + "%");
            BatterySpeaker.speakLow(this, level);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            applyDominance();
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification());
            Store.log(this, "settings refreshed; probe=" + Store.probeMode(this)
                    + " dominance=" + Store.dominance(this));
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        batteryHandler.removeCallbacks(batteryPoll);
        if (session != null) { session.setActive(false); session.release(); }
        Store.log(this, "MediaService destroyed");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    /**
     * Dominance ON: session active + PLAYING state so Android routes media
     * buttons here (trade-off: music apps lose glasses tap control).
     * Dominance OFF: session paused/inactive — no hijack.
     */
    private void applyDominance() {
        // Probe mode must also hold an active PLAYING session, otherwise
        // Android routes media buttons to the last music app and the probe
        // logs nothing (learned on hardware 2026-12-19). Probe still acts
        // on nothing; it only listens.
        boolean dom = Store.dominance(this) || Store.probeMode(this);
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_STOP;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(dom ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        0, dom ? 1.0f : 0f)
                .build());
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "TapToLobo")
                .putString(MediaMetadata.METADATA_KEY_ARTIST,
                        Store.probeMode(this) ? "probe mode: logging gestures" : "double-tap = call Lobo")
                .build());
        session.setActive(dom);
        if (dom) {
            AudioManager am = getSystemService(AudioManager.class);
            if (am != null) {
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .build();
                int r = am.requestAudioFocus(req);
                Store.log(this, "audio focus request -> " + r);
                startSilentTrack();
            }
        }
    }

    // A session that claims PLAYING but makes no sound loses media-button
    // routing to the last real player (learned 2026-12-19: taps woke the
    // music app). A silent loop makes us the real, current player.
    private void startSilentTrack() {
        if (silentTrack != null) return;
        try {
            int rate = 8000;
            int min = AudioTrack.getMinBufferSize(rate,
                    android.media.AudioFormat.CHANNEL_OUT_MONO,
                    android.media.AudioFormat.ENCODING_PCM_16BIT);
            silentTrack = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new android.media.AudioFormat.Builder()
                            .setSampleRate(rate)
                            .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min, rate))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            silentTrack.setVolume(0f);
            silentTrack.play();
            byte[] silence = new byte[rate];
            new Thread(() -> {
                while (silentTrack != null
                        && silentTrack.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    silentTrack.write(silence, 0, silence.length);
                }
            }).start();
            Store.log(this, "silent track playing (media-button routing)");
        } catch (Exception e) {
            Store.log(this, "silent track failed: " + e.getMessage());
        }
    }

    private void handle(String via, int keyCode) {
        Store.log(this, "event via=" + via + " key=" + keyCode
                + " probe=" + Store.probeMode(this) + " dominance=" + Store.dominance(this));
        if (Store.probeMode(this) || !Store.dominance(this)) {
            return; // probe-first: evidence before behaviour
        }
        long now = System.currentTimeMillis();
        if (now - lastActionAt < 900) { // v12: was 1500ms; duplicate mediaKey+transport callbacks are near-instant
            Store.log(this, "debounced duplicate event");
            return;
        }
        if (keyCode == KeyEvent.KEYCODE_MEDIA_NEXT) {
            lastActionAt = now;
            CallLauncher.startCall(this, "glasses double-tap (" + via + ")");
        } else if (keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            lastActionAt = now;
            CallLauncher.endCall(this, "glasses triple-tap (" + via + ")");
        }
        // play/pause deliberately left alone: single tap stays play/pause.
    }

    private void createChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "TapToLobo", NotificationManager.IMPORTANCE_LOW));
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent startPi = PendingIntent.getBroadcast(this, 1,
                new Intent(this, ActionReceiver.class).setAction("org.taptomuse.START_CALL"),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent endPi = PendingIntent.getBroadcast(this, 2,
                new Intent(this, ActionReceiver.class).setAction("org.taptomuse.END_CALL"),
                PendingIntent.FLAG_IMMUTABLE);
        PendingIntent batteryPi = PendingIntent.getBroadcast(this, 3,
                new Intent(this, ActionReceiver.class).setAction("org.taptomuse.BATTERY"),
                PendingIntent.FLAG_IMMUTABLE);
        String state = Store.probeMode(this)
                ? "Probe mode: logging gestures, acting on nothing"
                : (Store.dominance(this) ? "Double-tap glasses to call Lobo" : "Media dominance off");
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle("TapToLobo")
                .setContentText(state)
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Call Lobo", startPi).build())
                .addAction(new Notification.Action.Builder(null, "End call", endPi).build())
                .addAction(new Notification.Action.Builder(null, "Battery", batteryPi).build())
                .build();
    }
}
