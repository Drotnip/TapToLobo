package org.taptomuse;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;

/**
 * v10 spoken glasses-battery readback. Offline Android TextToSpeech,
 * media audio attributes so it plays through the glasses headset.
 * Failure is a log line, never a crash. TTS released after speaking.
 */
final class BatterySpeaker {

    private static TextToSpeech tts;

    private BatterySpeaker() {}

    static synchronized void speak(Context c) {
        Context app = c.getApplicationContext();
        int level = BatteryProbe.quickLevel(app);
        String text = level >= 0
                ? "Glasses battery, " + level + " percent."
                : "Glasses battery unavailable.";
        speakText(app, text);
    }

    /** Low-battery alert (v11), same proven TTS path as speak(). */
    static synchronized void speakLow(Context c, int level) {
        speakText(c.getApplicationContext(),
                "Glasses battery low, " + level + " percent.");
    }

    /** Test the alert voice without fake thresholds in production code. */
    static synchronized void speakTestAlert(Context c) {
        speakText(c.getApplicationContext(),
                "Glasses battery low. This is a test of the low battery alert.");
    }

    private static synchronized void speakText(Context app, String text) {
        Store.log(app, "battery speak: " + text);
        shutdown();
        try {
            tts = new TextToSpeech(app, status -> {
                synchronized (BatterySpeaker.class) {
                    if (status != TextToSpeech.SUCCESS || tts == null) {
                        Store.log(app, "battery speak: TTS init failed status=" + status);
                        shutdown();
                        return;
                    }
                    try {
                        tts.setLanguage(Locale.US);
                        tts.setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            @Override public void onStart(String id) { }
                            @Override public void onDone(String id) {
                                synchronized (BatterySpeaker.class) { shutdown(); }
                            }
                            @Override public void onError(String id) {
                                Store.log(app, "battery speak: TTS utterance error");
                                synchronized (BatterySpeaker.class) { shutdown(); }
                            }
                        });
                        Bundle params = new Bundle();
                        int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params,
                                "taptomuse-battery");
                        Store.log(app, "battery speak: speak() -> " + r);
                        if (r != TextToSpeech.SUCCESS) shutdown();
                    } catch (Exception e) {
                        Store.log(app, "battery speak: TTS failed: " + e.getMessage());
                        shutdown();
                    }
                }
            });
        } catch (Exception e) {
            Store.log(app, "battery speak: TTS create failed: " + e.getMessage());
            shutdown();
        }
    }

    private static void shutdown() {
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) { }
            try { tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
    }
}
