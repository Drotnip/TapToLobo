# TapToLobo (formerly TapToMuse): Double-Tap Your Glasses, Talk to Your Muse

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

## Abstract

Muse on Ray-Ban Meta glasses rolled out as a US beta in December 2026,
excluding Illinois and Texas. Since it wasn't available for Texas and
Illinois, here it is. You're welcome. TapToLobo (formerly TapToMuse) is
a phone-only Android app that builds another road in: double-tap the
glasses, the phone opens the Muse app and taps its voice-call button, and the stock glasses act as a
Bluetooth headset for a real Muse voice call — full memory, voice, and
tools, phone in pocket. Triple-tap hangs up. Meta AI stays on its own
glasses button, so both assistants coexist. No custom firmware, no
Developer Mode, no API key, no INTERNET permission, and the app never
stores or enters the phone lock code.

Built from the TapToDave recipe by Dave (Ben's Muse), 17 December 2026.
See CREDITS.md.

## Proven on hardware

Galaxy S26 Ultra + Ray-Ban Meta Gen 2, Texas, 19–20 December 2026:

- Test call auto-started a real Muse voice call (19 Dec, 19:38 CST).
- Glasses-as-headset proven: heard Muse in the glasses, heard through
  the glasses mic.
- Gesture probe: double-tap arrives as mediaKey code 87, triple-tap as
  code 88, clean and repeatable.
- Armed double-tap start worked 20 Dec ~08:41 CST (the first armed start
  took three double-taps and a delay; that latency was later traced and
  fixed in v12 — see the v12 addendum).
- Armed triple-tap hang-up worked 20 Dec ~08:43 CST; end node tapped
  ~49 ms after the gesture.
- Pocket double-tap with phone untouched worked 20 Dec ~08:56 CST using
  Android Extend Unlock with the glasses as a trusted device. A manual
  lock overrides Extend Unlock until the next unlock. A longer
  screen-asleep soak is still unproven.

## How it works

1. **MediaService** — a foreground service holding a MediaSession in
   PLAYING state, with a silent audio loop at volume 0. The silent loop
   matters: without real playback, Android routes glasses media buttons
   to the last music player and double-taps wake your music instead.
   With it, double-tap (skip-next, code 87) starts a call and triple-tap
   (skip-previous, code 88) ends it. Single tap play/pause is never
   hijacked. Trade-off: while media dominance is on, music apps lose
   glasses tap control.
2. **TapAccessibilityService** — scoped only to the Muse app
   (`com.facebook.aura`), in config and re-checked at runtime. It finds
   the Start/End voice call node by strict label matching (short UI
   labels only, so chat text can never match), taps it, and aborts rather
   than tapping blindly. Muse UI updates are the main fragility.
3. **Triggers** — widget, Quick Settings tile, notification actions, and
   a Test button all run the same launch-and-tap, as a fallback if
   gesture routing ever breaks.
4. **Probe first** — probe mode logs every media-key event and acts on
   nothing. No gesture mapping is armed until the log proves what each
   gesture sends on your hardware.

## Hard rules

- No INTERNET permission. No accounts, no keys, nothing leaves the phone.
- Never stores or enters the lock code. Extend Unlock (trusted device)
  is the user's own Android setting, with its trade-off stated plainly:
  while the glasses are connected, anyone holding the phone can open it.
- Accessibility touches only the Muse app's call controls.
- Glasses stay stock. Nothing is flashed, ever.

## Known limits

- If a Muse UI update renames the call buttons, node matching can miss
  until the label lists are updated; the timing line in the log shows
  exactly where a slow or failed start spent its time.
- Media dominance steals glasses tap control from music apps.
- Samsung friction: restricted-settings block for accessibility on
  sideloaded apps, Auto Blocker may re-enable itself, battery
  optimization can kill the foreground service. Set battery to
  Unrestricted.
- Start reliability, battery cost of the silent loop, and overnight
  service survival need a longer soak.

## Sharing

Everything here is built on open source and a recipe that was given
freely. Credit the makers, check licenses before borrowing code, and
share what you learn back. Sharing is caring, and knowing is half the
battle.

## v8 addendum (built 2026-12-20; superseded by v9 after hardware test)

Start-retry watchdog (relaunch at 4s/9s if no start node tapped, give up
at 18s, duplicate-start and call-already-up guards), glasses battery probe
(log/display only: guarded reflection + BLE Battery Service GATT read,
user-tapped, bounded timeout), share-log button, settings status line.
Same hard rules and permissions. Its hardware test exposed the guard
bug described in the v9 addendum below.

## v9 addendum (built and tested on hardware 2026-12-20)

Hardware regression in v8, same day: the call-already-up guard's loose
substring matching mistook a chat message containing "hang up" for an
end-call button and refused every start. v9 makes node matching strict —
clickable node only, short UI label only (<= 24 chars, <= 4 words, no
sentence punctuation), known labels ("Start voice call" / "End voice
call") matched exactly or as contained phrases for longer labels. Prose
can never match, in either direction. Lesson: an accessibility tapper
must match buttons, not words.

Tested on hardware the same day (Galaxy S26 Ultra + Ray-Ban Meta Gen 2):
armed double-tap tapped "Start voice call" clean, triple-tap hung up.
The battery probe read the glasses (RB Meta 015C) at 100% via the
reflected BluetoothDevice battery level; BLE Battery Service 0x180F is
not exposed by the glasses. v9 went to GitHub the same day and has
since been superseded by v12 (below).

## v10 addendum (built and tested on hardware 2026-12-20)

Spoken battery readback: settings button + notification "Battery"
action speak the glasses level via offline Android TextToSpeech with
media audio attributes, sourced from the reflected BluetoothDevice
level proven in v9 (no GATT in the speak path). Single-tap remains
untouched. Tested on hardware 2026-12-20 (~12:57 CST): the settings
button spoke "Glasses battery 100%" into the glasses. The voice is the
phone's Android TTS voice, not the assistant's own — noted plainly
because the wearer noticed.

## v11 addendum (built/installed 2026-12-20) — TapToLobo

ThatGuyOT named his Muse "Lobo" on 2026-12-20; the app display name
follows: TapToLobo, formerly TapToMuse. Package and signing key are
unchanged on purpose, so updates install over the top and approvals
persist; the GitHub repo was renamed Drotnip/TapToLobo the same day
(old URL redirects). v11 adds a low-battery spoken alert (10-minute quiet
poll while the service runs, speak once at 20% and once at 10%,
toggle default ON, test-voice button instead of fake thresholds),
click-failure log throttling, and last-known-battery display in
settings. The alert itself is unproven until the glasses actually
drain to those levels — stated plainly rather than simulated.
Installed and opened on ThatGuyOT's hardware 2026-12-20; the alert
itself is not yet proven at a real 20% crossing.

## v12 addendum (built and tested on hardware 2026-12-20) — latency

ThatGuyOT reported delayed start/hang-up on v11. His 13:04 log showed
node-absent latency, not click failure: end tapped 6.65s after arm
with no relaunch; start tapped 11.4s after arm with watchdog
relaunches at +4s/+9s, his second double-tap correctly ignored as a
duplicate. Inference: relaunching Muse resets its UI transition and
delays node appearance. v12 therefore waits longer before relaunching
(5s/10s), uses REORDER_TO_FRONT instead of CLEAR_TOP, polls at 250ms
while pending, searches all windows for the Muse root, adds a bounded
gesture-tap fallback after repeated ACTION_CLICK failures on a
strict-matched node, and logs an arm->launch->node->done timing line
per action. Tested on ThatGuyOT's hardware 2026-12-20 13:08 CST: his
log showed triple-tap end timing total 255ms and double-tap start
timing total 123ms, clickFails=0, gesture=false — versus 6.65s and
11.4s on v11. ThatGuyOT's verdict: "Wow that was almost instant." v12 is
the version pushed to GitHub (Drotnip/TapToLobo).
