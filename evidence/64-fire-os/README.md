# Fire OS command verification — issue #64

Tested on the household AFTTI43 on 2026-11-28, using code at `6430579`.

- `scripts/tv.sh apps` opened Your Apps & Channels directly. `apps-grid.png` shows the initial viewport.
- The installed launcher’s overflow-button handler uses `amzn://apps/android?a_lib`. The TV’s package resolver maps it to `com.amazon.venezia/.deeplink.UriMatchActivity`, which opens `AppsGridLauncherActivity`.
- The similarly advertised `ALL_APPS` QuickSettings proxy does nothing below Android 14, as confirmed from the installed launcher APK. It was removed from the implementation.
- With the maintainer’s permission, Down-only presses prepared the lower-row viewport. No Select was sent. Preparation is separate from the shipped `apps` and `tile-shot` commands; those send no key events.
- `scripts/tv.sh tile-shot <out.png>` preserved that already-open viewport, captured both Celastrina tiles (`celastrina-tiles.png`), and returned to Home (`returned-home.png`). `dumpsys activity activities` confirmed `com.amazon.tv.launcher/.ui.HomeActivity_vNext` resumed afterward.
- The display was woken with permission. No app was installed, removed, launched, or configured; only the built-in launcher/Apps-library UI was opened.
- Both commands used the normal device lock and idle check, without `--force`.

Host verification: 17 Python tests, 3 platform-specific skips; shell syntax and whitespace checks pass. Six command-interface scenarios cover the verified route, preserving the viewport, PNG capture/Home return, busy-device refusal, missing activity errors, and Home-return errors. Full Linux and Windows Gradle checks passed at `f42d67c`; subsequent changes affect only the TV shell script, its Python tests, and documentation/evidence.
