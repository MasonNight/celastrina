# Episode selection (#84)

Implementation uses the approved spec's instrumented screen/remote seam. Added
ScreenSmokeTest assertions before implementation for Episodes entry, Up focus,
current Episode indication, cancellation and restored opener focus; then extended
the flow for unavailable Episode routing/Back and Movie action absence.
No instrumented red/green execution was possible on this host.

The menu performs cancellable Catalogue loads without creating a Lookup.
Committing another Episode uses ContinueWatching.of/resumeAtMillis and a fresh
normal PlayRequest. Existing PlaybackSession teardown flushes the previous final
position, releases playback, and cancels child work. PlayerScreen owns Lookup
cancellation on replacement. A per-menu commit latch and screen-identity guard
reject duplicate/stale choices. Catalogue results check coroutine activity before
publishing. Choosing Current or cancelling leaves playback alone.
Normal playback lifecycle reapplies preferences. No automatic advance is added.

Integration ancestry: began at 1152e7b; merged subsequent integration updates.
Merged integration tip 2289db80b398de35bd25ff00c4064d3c2dff9c7a after
implementation commit 0173f7a.

Verification:
- git diff --check: passed.
- JAVA_HOME=$HOME/.local/opt/jdk17 ANDROID_HOME=$HOME/.local/opt/android-sdk python3 scripts/host-check.py:
  first run failed checkGlossaryNames after 4m26s; build-logic check completed.
  This run read pre-integration-update source. Renamed local variables and added
  narrow external API exceptions; integration also fixed its player vocabulary.
- Same command retry: stopped on root's operational instruction to consolidate
  full integration checks because concurrent worktrees contend shared caches.
  Retry exited 143 after its wrapper received SIGTERM; only daemon startup
  was emitted. No app compilation or passing check claim.
- Device discovery: devices=[]; Android platform unavailable:
  "Android Emulator is missing from /home/mason/.local/opt. Install it in Android Studio's SDK Manager."
  No device input via adb or ssh was attempted.

Limitations: app/test compilation and instrumented assertions remain unverified.
Observed saved-position resume, unwatched start, prior progress flush, late results
and rapid selections still require the integration/device gate. Added smoke
coverage covers menu entry/focus/cancel, unavailable choice and Movie absence;
it does not yet assert actual position or rapid replacement playback.
