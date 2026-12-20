package org.taptomuse;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The tapper. Hard scope:
 *  - accessibility_config.xml limits events to package com.facebook.aura only,
 *    and this class re-checks the package at runtime.
 *  - It only ever clicks a node whose label matches the call / end-call
 *    candidate lists below (kept in one place for easy fixing after Muse UI updates).
 *  - It never reads other apps, never enters text, never touches the lock screen.
 */
public class TapAccessibilityService extends AccessibilityService {

    // Candidate labels, tolerant matching. Update here if Muse UI changes.
    private static final String[] START_LABELS = {
            "voice call", "start call", "call muse", "call", "phone",
            "talk to muse", "voice chat", "start voice"
    };
    private static final String[] END_LABELS = {
            "end call", "hang up", "end voice", "stop call", "leave call"
    };
    private static final long PENDING_TIMEOUT_MS = 20_000;
    private static final long RETRY_MS = 700;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean retryScheduled = false;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        if (!CallLauncher.MUSE_PACKAGE.equals(event.getPackageName().toString())) return;
        attempt();
    }

    @Override
    public void onInterrupt() { }

    @Override
    protected void onServiceConnected() {
        Store.log(this, "accessibility tapper connected (scoped to " + CallLauncher.MUSE_PACKAGE + ")");
    }

    private void attempt() {
        String pending = Store.prefs(this).getString(Store.KEY_PENDING, "");
        if (pending == null || pending.isEmpty()) return;
        long armedAt = Store.prefs(this).getLong(Store.KEY_PENDING_AT, 0);
        if (System.currentTimeMillis() - armedAt > PENDING_TIMEOUT_MS) {
            Store.log(this, "pending " + pending + " timed out; aborting (no blind tap)");
            clearPending();
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { scheduleRetry(); return; }
        if (root.getPackageName() == null
                || !CallLauncher.MUSE_PACKAGE.equals(root.getPackageName().toString())) {
            scheduleRetry();
            return;
        }
        String[] labels = "end".equals(pending) ? END_LABELS : START_LABELS;
        AccessibilityNodeInfo target = findByLabel(root, labels);
        if (target == null) {
            Store.log(this, "no " + pending + " node yet; retrying");
            scheduleRetry();
            return;
        }
        AccessibilityNodeInfo clickable = clickableAncestor(target);
        if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Store.log(this, "tapped " + pending + " node: " + describe(target));
            clearPending();
        } else {
            Store.log(this, "found " + pending + " node but click failed: " + describe(target));
            scheduleRetry();
        }
    }

    private void scheduleRetry() {
        if (retryScheduled) return;
        retryScheduled = true;
        handler.postDelayed(() -> { retryScheduled = false; attempt(); }, RETRY_MS);
    }

    private void clearPending() {
        Store.prefs(this).edit().putString(Store.KEY_PENDING, "").apply();
    }

    /** Breadth-first search for a node whose content-description or text matches a label. */
    private AccessibilityNodeInfo findByLabel(AccessibilityNodeInfo root, String[] labels) {
        Deque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        AccessibilityNodeInfo loose = null;
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo node = queue.poll();
            String desc = lower(node.getContentDescription());
            String text = lower(node.getText());
            for (String label : labels) {
                if (label.equals(desc) || label.equals(text)) return node;
                if (loose == null && (desc.contains(label) || text.contains(label))) loose = node;
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return loose;
    }

    private AccessibilityNodeInfo clickableAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        for (int depth = 0; cur != null && depth < 6; depth++) {
            if (cur.isClickable()) return cur;
            cur = cur.getParent();
        }
        return null;
    }

    private static String lower(CharSequence s) {
        return s == null ? "" : s.toString().trim().toLowerCase();
    }

    private static String describe(AccessibilityNodeInfo n) {
        return "desc='" + n.getContentDescription() + "' text='" + n.getText()
                + "' id='" + n.getViewIdResourceName() + "'";
    }
}
