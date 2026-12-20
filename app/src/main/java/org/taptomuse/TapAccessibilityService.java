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

    // Candidate labels. STRICT matching (v9): real labels seen on hardware
    // are "Start voice call" / "End voice call" (content-descriptions).
    // v8's loose contains-matching false-matched David's own chat message
    // containing "hang up" as an end-call node (2026-12-20) and blocked
    // every start. So: a candidate must be a short UI label (never a
    // sentence / chat bubble) on a clickable node (or clickable ancestor).
    // Update here if Muse UI changes.
    private static final String[] START_LABELS = {
            "start voice call", "voice call", "start call", "call muse",
            "talk to muse", "voice chat", "start voice chat", "call"
    };
    private static final String[] END_LABELS = {
            "end voice call", "end call", "hang up", "hang up now",
            "end voice", "stop call", "leave call"
    };
    // A UI button label, not prose: cap length and word count hard.
    private static final int MAX_LABEL_CHARS = 24;
    private static final int MAX_LABEL_WORDS = 4;
    private static final long PENDING_TIMEOUT_MS = 20_000;
    private static final long RETRY_MS = 700;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean retryScheduled = false;
    private long lastNoNodeLogAt = 0;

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
        // Call-already-up guard (strict matching since v9): if a start is armed but an end-call node is already on
        // screen, a call is already up/connecting — never tap start again.
        // (Loose "call" matching could otherwise hit "End voice call".)
        if ("start".equals(pending)) {
            AccessibilityNodeInfo endNode = findByLabel(root, END_LABELS);
            if (endNode != null) {
                Store.log(this, "call already up (end node visible: " + describe(endNode)
                        + "); not starting again");
                clearPending();
                return;
            }
        }
        String[] labels = "end".equals(pending) ? END_LABELS : START_LABELS;
        AccessibilityNodeInfo target = findByLabel(root, labels);
        if (target == null) {
            long now = System.currentTimeMillis();
            if (now - lastNoNodeLogAt > 3_000) { // throttle: was every 700ms
                lastNoNodeLogAt = now;
                Store.log(this, "no " + pending + " node yet; retrying");
            }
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

    /**
     * Breadth-first search for a call/end-call BUTTON, strict (v9).
     * A node qualifies only if ALL hold:
     *  - it (or an ancestor within 6 levels) is clickable — chat bubbles
     *    and message text are not buttons;
     *  - the matched string (content-description preferred, else text)
     *    is a short UI label: <= MAX_LABEL_CHARS chars, <= MAX_LABEL_WORDS
     *    words, no sentence punctuation (. ? ! , ;) — never prose;
     *  - it equals a known label, or (for labels >= 8 chars, so bare
     *    "call"/"hang up" can't substring-match) contains one.
     * Best score wins: exact desc > exact text > contains desc > contains text.
     */
    private AccessibilityNodeInfo findByLabel(AccessibilityNodeInfo root, String[] labels) {
        Deque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        queue.add(root);
        AccessibilityNodeInfo best = null;
        int bestScore = -1;
        while (!queue.isEmpty()) {
            AccessibilityNodeInfo node = queue.poll();
            if (!node.isEditable() && clickableAncestor(node) != null) {
                int score = Math.max(
                        scoreMatch(lower(node.getContentDescription()), labels, true),
                        scoreMatch(lower(node.getText()), labels, false));
                if (score > bestScore) { bestScore = score; best = node; }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) queue.add(child);
            }
        }
        return bestScore >= 0 ? best : null;
    }

    /** -1 = no match; higher = stronger. Rejects anything sentence-like. */
    private static int scoreMatch(String s, String[] labels, boolean isDesc) {
        if (s.isEmpty() || s.length() > MAX_LABEL_CHARS) return -1;
        if (s.indexOf('.') >= 0 || s.indexOf('?') >= 0 || s.indexOf('!') >= 0
                || s.indexOf(',') >= 0 || s.indexOf(';') >= 0) return -1;
        if (s.split("\\s+").length > MAX_LABEL_WORDS) return -1;
        int best = -1;
        for (String label : labels) {
            if (label.equals(s)) {
                best = Math.max(best, isDesc ? 40 : 30);
            } else if (label.length() >= 8 && s.contains(label)) {
                best = Math.max(best, isDesc ? 20 : 10);
            }
        }
        return best;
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
        return s == null ? "" : s.toString().trim().toLowerCase().replaceAll("\\s+", " ");
    }

    private static String describe(AccessibilityNodeInfo n) {
        return "desc='" + n.getContentDescription() + "' text='" + n.getText()
                + "' id='" + n.getViewIdResourceName() + "'";
    }
}
