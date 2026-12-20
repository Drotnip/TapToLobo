# TapToMuse — probe-first prototype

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
2. **TapAccessibilityService** — launch Muse, wait for UI, find call/end-call
   node by tolerant label matching (candidate lists in one place), tap the
   clickable ancestor, retry with backoff, abort cleanly after 20s rather
   than tap blindly. Main fragility: Muse UI updates breaking node matching.
3. **Triggers** — home-screen widget, Quick Settings tile, notification
   actions, and the settings Test button all do the same launch-and-tap.
   These are the prototype path and the degraded-mode fallback forever.

Settings screen: probe/dominance toggles, test call, end call, accessibility
shortcut, local log viewer. Black/silver/red fashionable-finish styling.

## Build

`./build.sh` — manual pipeline (aapt2 + javac + d8 + zipalign + apksigner),
no Gradle, no AndroidX, framework APIs only. Toolchain (Temurin JDK 17 +
Android SDK platform 34 / build-tools 34) lives in `../toolchain/`.
Output: **`TapToMuse.apk`** (simple name on purpose), signed with a stable
local keystore in `keystore/` so updates install over the top. Keystore
passwords live only in `keystore/build-config.local` (chmod 600) — never in
this README, never in chat.

## Test checklist for David

### 0. Install (once)
- Transfer `TapToMuse.apk` to the S26 Ultra and install. Samsung friction:
  Auto Blocker may block sideloading (Settings → Security and privacy →
  Auto Blocker → off to install, back on after). Play Protect may warn:
  "More details → Install anyway".
- Open TapToMuse, allow notifications. Set battery to **Unrestricted** and
  exclude from sleeping apps, or Samsung will kill the foreground service.
  Test it survives overnight (persistent notification still there).

### 1. Widget test (no glasses needed)
- Enable the tapper: Settings → Accessibility → Installed apps →
  **TapToMuse call tapper** → on. If blocked as a restricted setting:
  Settings → Apps → TapToMuse → ⋮ → **Allow restricted settings** → confirm,
  then enable.
- Add the TapToMuse widget to the home screen (and/or the Quick Settings
  tile). Tap it: Muse should open and the voice call should start.
  Also try the in-app **Test call** button and the notification **Call Muse**
  action. Try **End call** during a call.
- If the tap misses, open the local log in the app — it says whether the
  node was found and what it was labeled. That log is how we fix matching.

### 2. Gesture probe (the important part)
- Leave **probe mode ON** and **media dominance OFF** to start. Turn
  dominance ON only so events route here; probe still acts on nothing.
  (Dominance on = music apps lose glasses tap control during the probe.)
- With glasses connected, do each gesture **5×**: single tap, double tap,
  triple tap, tap-and-hold, swipe forward, swipe back, action button —
  each set **idle**, **during music**, and **during a call**.
- Read the local log after each set. We decide the final mapping from that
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

## Confidence (Dave's honest numbers, carried over)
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
  loose substring label matching and matched David's own chat message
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
  the reflected level is the source to use. v9 is the version pushed to
  GitHub.
