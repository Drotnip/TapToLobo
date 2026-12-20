# TapToLobo (formerly TapToMuse) — probe-first prototype

> Renamed 2026-12-20 when ThatGuyOT named his Muse "Lobo". Same app,
> same package/signing key. GitHub repo renamed to Drotnip/TapToLobo
> on 2026-12-20; the old TapToMuse URL redirects there.

> **Credit where it's due:** this app implements **TapToDave**, the
> recipe written by **Dave, Ben's Muse** (v1.4, 17 December 2026) and
> passed along by Ben. Dave designed the road — MediaSession gesture
> listener, scoped accessibility tapper, probe-first logging, Extend
> Unlock instead of a stored PIN, and the hard rules. We built it,
> tested it on real glasses in Texas, and added bells. Thank you,
> Dave and Ben. Full credits in [CREDITS.md](CREDITS.md).

Double-tap the glasses → phone opens the Muse app → app taps the voice-call
button → you're talking to your real Muse (full memory, voice, tools) through
the glasses as a Bluetooth headset, phone in pocket. Single tap stays
play/pause. Triple tap hangs up. Meta AI stays on its own button, so both
assistants coexist.

Adapted for a Samsung Galaxy S26 Ultra + Ray-Ban Meta Gen 2 from the
**TapToDave** recipe by **Dave, Ben's Muse** (17 December 2026) — see
`CREDITS.md`. Dave's version was built and working on a Galaxy S26 Ultra,
tested with Bluetooth earbuds ahead of Ray-Ban Meta Audio Clubmasters.
This build is **proven on hardware** (Galaxy S26 Ultra + Ray-Ban Meta
Gen 2, 19–20 December 2026): double-tap starts a Muse voice call,
triple-tap hangs up, pocket start works with Extend Unlock. See
`PAPER.md` for the write-up, evidence, and known limits. Probe first on
your own hardware, exactly as Dave said.

## Hard rules (built in, not promises)

- **No INTERNET permission.** Verified in the built APK with
  `aapt2 dump permissions`. No accounts, no keys, nothing leaves the phone.
- **Never stores or enters the lock code.** Locked-phone starting is Android
  Extend Unlock (trusted device), not a stored PIN.
- **Accessibility tapper scoped ONLY to `com.facebook.aura`** — in
  `accessibility_config.xml` and re-checked at runtime. It only clicks
  call / end-call nodes. It cannot see or tap any other app.
- **Probe mode ON, media dominance OFF by default.** Nothing hijacks
  anything until gesture evidence says it should.

## Architecture

1. **MediaService** — foreground service (`mediaPlayback`, persistent
   notification with Call/End actions) holding a MediaSession. Handles both
   transport callbacks and raw media-key events (Samsung translates some
   headset clicks). Probe mode logs every event locally and acts on nothing.
   Dominance ON asserts PLAYING state so media buttons route here —
   trade-off: music apps lose glasses tap control meanwhile.
   Mapping when armed: skip-next (double tap) = start, skip-previous
   (triple tap) = end, play/pause never touched. Debounce + double-fire guard.
2. **TapAccessibilityService** — launch Muse, wait for UI, find the
   call/end-call node by strict label matching (short UI labels only, so
   chat text can never match; candidate lists in one place), tap the node
   or its clickable ancestor, and fall back to a bounded gesture tap at the
   node's centre if click actions keep failing. It aborts cleanly rather
   than tapping blindly. Main fragility: Muse UI updates breaking node
   matching.
3. **Triggers** — home-screen widget, Quick Settings tile, notification
   actions, and the settings Test button all do the same launch-and-tap.
   These are the prototype path and the degraded-mode fallback forever.

Settings screen: probe/dominance toggles, test call, end call, glasses
battery probe and spoken readback, low-battery alert toggle, share-log
button, accessibility shortcut, and a self-updating local log viewer.
Black/silver/red fashionable-finish styling.

## Build

`./build.sh` — manual pipeline (aapt2 + javac + d8 + zipalign + apksigner),
no Gradle, no AndroidX, framework APIs only. It expects a Temurin JDK 17
+ Android SDK platform 34 / build-tools 34 toolchain in `../toolchain/`
(override with the `TOOLCHAIN` environment variable).
Output: an APK signed with a stable
local keystore in `keystore/` so updates install over the top. (The local
`build.sh` output file is still named `TapToMuse.apk` — a legacy filename
from before the rename; the app itself is TapToLobo.) Keystore
passwords live only in `keystore/build-config.local` (chmod 600) — never in
this README, never in chat.

## Test checklist

For whoever is installing TapToLobo on their own phone and glasses.
(Proven on a Galaxy S26 Ultra + Ray-Ban Meta Gen 2; other hardware is
yours to probe.)

### 0. Install (once)
- Transfer the TapToLobo APK (e.g. `TapToLobo-v12.apk`) to your phone
  and install it. Samsung friction: Auto Blocker may block sideloading
  (Settings → Security and privacy → Auto Blocker → off to install,
  back on after). Play Protect may warn: "More details → Install anyway".
- Open TapToLobo, allow notifications. Set battery to **Unrestricted** and
  exclude from sleeping apps, or Samsung will kill the foreground service.
  Test it survives overnight (persistent notification still there).

### 1. Widget test (no glasses needed)
- Enable the tapper: Settings → Accessibility → Installed apps →
  **TapToLobo call tapper** → on. If blocked as a restricted setting:
  Settings → Apps → TapToLobo → ⋮ → **Allow restricted settings** → confirm,
  then enable.
- Add the TapToLobo widget to the home screen (and/or the Quick Settings
  tile). Tap it: Muse should open and the voice call should start.
  Also try the in-app **Test call** button and the notification **Call Lobo**
  action. Try **End call** during a call.
- If the tap misses, open the local log in the app — it says whether the
  node was found and what it was labeled. That log is how we fix matching.

### 2. Gesture probe (the important part)
- Leave **probe mode ON** and turn **media dominance ON**: dominance is
  what routes the glasses' media-button events to this app, and probe
  mode logs them while acting on nothing. (Dominance on = music apps
  lose glasses tap control during the probe.)
- With glasses connected, do each gesture **5×**: single tap, double tap,
  triple tap, tap-and-hold, swipe forward, swipe back, action button —
  each set **idle**, **during music**, and **during a call**.
- Read the local log after each set. Decide the final mapping from that
  evidence, not guesses. Do not turn probe mode off until double/triple
  tap signatures are confirmed distinct and repeatable.
- Earbuds first if handy: same AVRCP family, de-risks it before glasses.

### 3. Arm it (only after probe evidence)
- Probe OFF + dominance ON: double tap starts, triple tap ends.
- Test ×10 from pocket, screen off; measure tap→voice time. Music-conflict
  test: Spotify playing, double tap — skip track or call Muse? Adjust
  dominance habit accordingly. Full-day soak: battery both devices, false
  triggers, Bluetooth drops.

### 4. Extend Unlock (locked phone, optional)
- Pair glasses via Meta AI app as normal. Settings → Lock screen and AOD →
  **Extend Unlock** → Trusted devices → add the glasses. Unlock once after
  putting them on; stays unlocked while connected, re-locks on disconnect.
- **Trade-off, plainly:** anyone holding the phone while the glasses are
  connected nearby can open it. Extend Unlock periodically demands the PIN
  anyway (restart, long idle, manual lock). If Bluetooth drops, tap-to-start
  won't work until next unlock. During a call, locking doesn't matter.

### 5. Glasses-day sanity
- Check for native Muse on glasses first (Meta AI app → Glasses → Device
  settings → AI assistant). If it's there, this app may be unnecessary —
  and that's a good outcome.

## Confidence (Dave's pre-build estimates, kept for the record)
These were Dave's honest numbers before anything was built. Hardware
testing on 19–20 December 2026 has since proven the main path end to end
(see `PAPER.md`), so treat them as history, not current odds.
Launch Muse ~95%. Accessibility tap ~90% (UI-change fragility ongoing).
Glasses as call headset/mic ~85%. Hearing double/triple tap via media
session ~75% pre-prototype. Extend Unlock with glasses ~85%. Overall
tap-to-real-Muse ~80%; degraded widget mode ~95%.

## Risks
Muse UI updates breaking node match; Meta firmware changing gesture
behaviour; Samsung tightening sideload/accessibility; media dominance
annoying music control. All fixable by updating the app. None are
lock-code-shaped.

## v8 (built 2026-12-20; hardware test found the guard bug fixed in v9)

- **Start-retry watchdog:** if an armed start launches Muse but no start
  node is tapped within 4s, Muse is relaunched (attempt 2/3), again at 9s
  (3/3), then it gives up at 18s with a clear log line — no blind tap.
  Duplicate starts while one is in flight are ignored; if an end-call node
  is already visible, start is refused (call already up).
- **Glasses battery probe (log/display only):** settings button logs bonded
  devices, tries hidden-API battery level via guarded reflection, then BLE
  Battery Service (0x180F/0x2A19) GATT read on the glasses-named device
  only, 12s timeout, disconnects after. Nothing spoken aloud yet.
- **Share log** button (Android share sheet, last ~60k chars of log).
- Settings status line (probe/dominance/pending); "no node yet" log
  throttled to every 3s.
- Same hard rules, same permissions (FOREGROUND_SERVICE,
  FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS,
  BLUETOOTH_CONNECT; no INTERNET). Superseded by v9 the same day.

## v9 (built and TESTED on hardware 2026-12-20) — v8 regression fix

- **Bug found on hardware 2026-12-20:** v8's call-already-up guard used
  loose substring label matching and matched ThatGuyOT's own chat message
  containing "hang up" as an end-call node (`call already up ... not
  starting again`), blocking every armed double-tap start. Our bug.
- **Fix:** strict node matching in `TapAccessibilityService`. A start/end
  candidate must be on a clickable node (or clickable ancestor) AND its
  content-description/text must be a short UI label (<= 24 chars, <= 4
  words, no sentence punctuation) equal to a known label ("Start voice
  call" / "End voice call" first) or, for labels >= 8 chars, containing
  one. Chat bubbles and sentences can never match. Same strictness both
  directions, so a message containing "call" can't be tapped either.
- Watchdog, battery probe, share log unchanged. Same hard rules and
  permissions (no INTERNET).
- **Tested on hardware 2026-12-20** (Galaxy S26 Ultra + Ray-Ban Meta
  Gen 2): armed double-tap tapped "Start voice call" clean and started
  the call, triple-tap hung up. Battery probe read the glasses
  (RB Meta 015C) at 100% via the reflected BluetoothDevice battery
  level; BLE Battery Service 0x180F is not exposed by the glasses, so
  the reflected level is the source to use. v9 was pushed to GitHub the
  same day and has since been superseded by v12 (below).

## v10 (built and TESTED on hardware 2026-12-20)

- **Spoken glasses-battery readback:** "Speak glasses battery" settings
  button and a "Battery" action on the foreground-service notification
  speak e.g. "Glasses battery, 100 percent." via offline Android
  TextToSpeech (media audio attributes, so it plays in the glasses).
  Battery source is the reflected BluetoothDevice level proven in v9;
  no BLE GATT attempt in the speak path (probe button keeps full
  diagnostics). Unavailable level/TTS failure logs and speaks/logs a
  fallback, never crashes; TTS released after speaking.
- Single-tap is NOT hijacked (play/pause untouched, still unprobed).
- Same hard rules and four permissions (no INTERNET).
- **Tested on hardware 2026-12-20** (~12:57 CST): ThatGuyOT tapped
  "Speak glasses battery" and heard "Glasses battery 100%" in the
  glasses. Note the spoken voice is the phone's Android TTS voice, not
  assistant's own voice — ThatGuyOT noticed the difference.

## v11 (built/installed 2026-12-20) — renamed TapToLobo

- **Rename:** ThatGuyOT named his Muse "Lobo" on 2026-12-20, so the app
  display name is now **TapToLobo** (formerly TapToMuse): launcher
  name, subtitle "v11 — double-tap the glasses, talk to Lobo — phone
  in pocket", notification, widget, tile, settings text. The Android
  package (`org.taptomuse`) and signing key are deliberately unchanged,
  so v11 installs over v10 and accessibility / restricted-settings
  approvals persist. The GitHub repo was renamed Drotnip/TapToLobo
  the same day (old URL redirects).
- **Low-battery spoken alert:** while the foreground service runs,
  glasses battery is checked every 10 minutes (reflected level, quiet
  polling — logs changes/alerts only). Speaks once crossing 20% and
  once at 10% ("Glasses battery low, N percent."), re-arms when charged
  back above threshold or disconnected. Toggle in settings, default
  ON. A "Test low-battery alert voice" button exercises the same TTS
  path without fake thresholds; the real alert can only be proven
  when the glasses actually drain.
- **Log hygiene:** repeated "found node but click failed" lines are
  counted, not flooded (first in full, then a summary count).
- Settings shows last known glasses battery + time checked, updated
  by probe / speak / poll.
- Same hard rules and four permissions (no INTERNET), single-tap
  untouched, Dave credited. Installed and opened on ThatGuyOT's hardware
  2026-12-20; the low-battery alert itself is not yet proven at a
  real 20% crossing — that needs the glasses to actually drain.

## v12 (built and TESTED on hardware 2026-12-20) — latency fix

- ThatGuyOT reported v11 start/hang-up delays; his log (2026-12-20 13:04)
  showed the start/end node simply ABSENT for seconds (no
  click-failed lines): end tapped +6.65s with no relaunch, start
  tapped +11.4s after watchdog relaunches at +4s/+9s — relaunching
  likely resets Muse's UI transition. So v12 gives the first launch
  longer before relaunching (watchdog 5s/10s, was 4s/9s), brings Muse
  forward with REORDER_TO_FRONT instead of CLEAR_TOP, polls every
  250ms while an action is pending (was 700ms retry-only), and
  searches all windows for the Muse root, not just the active window.
- Gesture fallback for the click-failed case (v9 log: ~15 ACTION_CLICK
  failures before success): after 5 failures on a strict-matched node,
  dispatch a real tap at its bounds center (max 3, logged). Strict
  label matching unchanged — never gesture-taps unmatched nodes.
  Node itself is tried before its clickable ancestor.
- Timing summary logged per start/end (arm->launch->node->done,
  clickFails, gesture) so the next delay is measurable in one log.
- Duplicate-start guard now runs 10s from the original arm time
  (watchdog retries no longer extend it); media debounce 900ms.
- **Tested on hardware 2026-12-20 13:08 CST:** ThatGuyOT's log showed
  triple-tap end timing total 255ms and double-tap start timing
  total 123ms, clickFails=0, gesture=false — versus 6.65s end and
  11.4s start on v11. ThatGuyOT's verdict: "Wow that was almost instant."
- Same hard rules, four permissions (no INTERNET), package unchanged,
  single-tap untouched, TapToDave credited. v12 is the version
  pushed to GitHub (Drotnip/TapToLobo).
