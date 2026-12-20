package org.taptomuse;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

/**
 * v8 glasses battery PROBE — log/display only, nothing spoken aloud yet.
 *
 * Two routes, both guarded so failure is a log line, never a crash:
 *  1. BluetoothDevice.getBatteryLevel() via reflection (hidden API; may be
 *     blocked or return -1 depending on device/Android version).
 *  2. BLE Battery Service (0x180F / characteristic 0x2A19) over GATT,
 *     tried only for bonded devices whose name looks like the glasses,
 *     only when the user taps the probe button. Connects, reads if the
 *     service exists, then disconnects and closes. Bounded by a timeout.
 *
 * Uses only BLUETOOTH_CONNECT (already declared). No scanning, so no
 * location / BLUETOOTH_SCAN permission is needed or requested.
 */
final class BatteryProbe {

    interface Callback {
        void onResult(String summary);
    }

    private static final UUID BATTERY_SERVICE =
            UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_LEVEL =
            UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final long GATT_TIMEOUT_MS = 12_000;

    private BatteryProbe() {}

    static void probe(Context c, Callback cb) {
        Context app = c.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        if (app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            String msg = "battery probe: BLUETOOTH_CONNECT not granted; "
                    + "allow it in Settings -> Apps -> TapToLobo -> Permissions";
            Store.log(app, msg);
            main.post(() -> cb.onResult(msg));
            return;
        }
        BluetoothManager bm = app.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null) {
            String msg = "battery probe: no Bluetooth adapter";
            Store.log(app, msg);
            main.post(() -> cb.onResult(msg));
            return;
        }
        Set<BluetoothDevice> bonded;
        try {
            bonded = adapter.getBondedDevices();
        } catch (SecurityException e) {
            String msg = "battery probe: bonded-device read blocked: " + e.getMessage();
            Store.log(app, msg);
            main.post(() -> cb.onResult(msg));
            return;
        }
        if (bonded == null || bonded.isEmpty()) {
            String msg = "battery probe: no bonded Bluetooth devices";
            Store.log(app, msg);
            main.post(() -> cb.onResult(msg));
            return;
        }

        BluetoothDevice glasses = null;
        StringBuilder summary = new StringBuilder();
        for (BluetoothDevice d : bonded) {
            String name;
            try {
                name = d.getName();
            } catch (SecurityException e) {
                name = null;
            }
            if (name == null) name = "(unnamed)";
            int level = reflectedBatteryLevel(app, d, name);
            Store.log(app, "battery probe: bonded '" + name + "' type=" + safeType(d)
                    + " reflectedBattery=" + (level >= 0 ? level + "%" : "unavailable"));
            if (looksLikeGlasses(name)) {
                glasses = d;
                Store.recordBattery(app, level);
                summary.append(name).append(": ")
                        .append(level >= 0 ? level + "%" : "level not exposed");
            }
        }
        if (glasses == null) {
            String msg = "battery probe: no bonded device name looks like the glasses "
                    + "(checked " + bonded.size() + " bonded); see log for names";
            Store.log(app, msg);
            main.post(() -> cb.onResult(msg));
            return;
        }
        final String base = summary.toString();
        Store.log(app, "battery probe: trying BLE Battery Service on '" + safeName(glasses) + "'");
        gattBattery(app, glasses, main, result -> {
            String msg = base + " | BLE battery service: " + result;
            Store.log(app, "battery probe result: " + msg);
            cb.onResult(msg);
        });
    }

    /**
     * Fast reflected level for the glasses-named bonded device, no GATT.
     * Proven on hardware 2026-12-20 (RB Meta 015C read 100%); BLE Battery
     * Service 0x180F is not exposed by the glasses. -1 when unavailable.
     */
    static int quickLevel(Context c) {
        return quickLevel(c, true);
    }

    /** verbose=false for periodic polling: log changes only, no spam. */
    static int quickLevel(Context c, boolean verbose) {
        Context app = c.getApplicationContext();
        try {
            if (app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                if (verbose) Store.log(app, "battery quick: BLUETOOTH_CONNECT not granted");
                return -1;
            }
            BluetoothManager bm = app.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
            if (adapter == null) return -1;
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded == null) return -1;
            for (BluetoothDevice d : bonded) {
                String name = safeName(d);
                if (looksLikeGlasses(name)) {
                    int level = reflectedBatteryLevel(app, d, name);
                    if (verbose) Store.log(app, "battery quick: '" + name + "' -> "
                            + (level >= 0 ? level + "%" : "unavailable"));
                    Store.recordBattery(app, level);
                    return level;
                }
            }
            if (verbose) Store.log(app, "battery quick: no glasses-named bonded device");
            return -1;
        } catch (Exception e) {
            Store.log(app, "battery quick failed: " + e.getMessage());
            return -1;
        }
    }

    private static boolean looksLikeGlasses(String name) {
        String n = name.toLowerCase();
        return n.contains("rb meta") || n.contains("ray-ban") || n.contains("rayban")
                || n.contains("meta") || n.contains("glasses") || n.contains("oakley");
    }

    private static String safeName(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null ? "(unnamed)" : n;
        } catch (SecurityException e) {
            return "(name blocked)";
        }
    }

    private static int safeType(BluetoothDevice d) {
        try {
            return d.getType();
        } catch (Exception e) {
            return -1;
        }
    }

    /** Hidden-API battery level; -1 when unavailable/blocked. Never throws. */
    private static int reflectedBatteryLevel(Context app, BluetoothDevice d, String name) {
        try {
            Method m = d.getClass().getMethod("getBatteryLevel");
            Object r = m.invoke(d);
            if (r instanceof Integer) return (Integer) r;
            Store.log(app, "battery probe: getBatteryLevel for '" + name
                    + "' returned non-integer: " + r);
            return -1;
        } catch (Exception e) {
            Store.log(app, "battery probe: getBatteryLevel unavailable for '" + name
                    + "' (" + e.getClass().getSimpleName() + ")");
            return -1;
        }
    }

    private static void gattBattery(Context app, BluetoothDevice device, Handler main,
                                    Callback cb) {
        final boolean[] done = {false};
        final BluetoothGatt[] gattRef = new BluetoothGatt[1];
        BluetoothGattCallback callback = new BluetoothGattCallback() {
            private void complete(String result) {
                if (done[0]) return;
                done[0] = true;
                try {
                    if (gattRef[0] != null) {
                        gattRef[0].disconnect();
                        gattRef[0].close();
                    }
                } catch (Exception ignored) { }
                main.post(() -> cb.onResult(result));
            }

            @Override
            public void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
                Store.log(app, "battery probe GATT: state=" + newState + " status=" + status);
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    try {
                        if (!gatt.discoverServices()) {
                            complete("service discovery would not start");
                        }
                    } catch (SecurityException e) {
                        complete("discovery blocked: " + e.getMessage());
                    }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    complete("disconnected before battery read");
                }
            }

            @Override
            public void onServicesDiscovered(BluetoothGatt gatt, int status) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    complete("service discovery failed, status=" + status);
                    return;
                }
                BluetoothGattService svc = gatt.getService(BATTERY_SERVICE);
                if (svc == null) {
                    StringBuilder names = new StringBuilder();
                    for (BluetoothGattService s : gatt.getServices()) {
                        if (names.length() > 0) names.append(", ");
                        names.append(s.getUuid().toString().substring(4, 8));
                    }
                    Store.log(app, "battery probe GATT: no Battery Service; services="
                            + names);
                    complete("not exposed (no 0x180F service)");
                    return;
                }
                BluetoothGattCharacteristic ch = svc.getCharacteristic(BATTERY_LEVEL);
                if (ch == null) {
                    complete("battery service present, level characteristic missing");
                    return;
                }
                try {
                    if (!gatt.readCharacteristic(ch)) {
                        complete("battery read would not start");
                    }
                } catch (SecurityException e) {
                    complete("battery read blocked: " + e.getMessage());
                }
            }

            @Override
            public void onCharacteristicRead(BluetoothGatt gatt,
                                             BluetoothGattCharacteristic ch, int status) {
                if (status == BluetoothGatt.GATT_SUCCESS && ch.getValue() != null
                        && ch.getValue().length > 0) {
                    complete((ch.getValue()[0] & 0xFF) + "%");
                } else {
                    complete("battery read failed, status=" + status);
                }
            }
        };
        try {
            gattRef[0] = device.connectGatt(app, false, callback,
                    BluetoothDevice.TRANSPORT_LE);
            if (gattRef[0] == null) {
                main.post(() -> cb.onResult("GATT connect returned null"));
                return;
            }
        } catch (SecurityException e) {
            main.post(() -> cb.onResult("GATT connect blocked: " + e.getMessage()));
            return;
        }
        main.postDelayed(() -> {
            if (!done[0]) {
                done[0] = true;
                try {
                    if (gattRef[0] != null) {
                        gattRef[0].disconnect();
                        gattRef[0].close();
                    }
                } catch (Exception ignored) { }
                Store.log(app, "battery probe GATT: timed out after "
                        + GATT_TIMEOUT_MS + "ms");
                cb.onResult("timed out (glasses may not answer BLE GATT while in use)");
            }
        }, GATT_TIMEOUT_MS);
    }
}
