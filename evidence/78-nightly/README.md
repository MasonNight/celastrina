# Nightly TV identity (#78)

Nightly keeps `dev.celastrina.debug`, so a compatible same-signer update retains its
configuration. Main keeps `dev.celastrina`. Isolated checks retain
`dev.celastrina.debug.devicecheck` / `Celastrina Debug Test` and
`dev.celastrina.devicecheck` / `Celastrina Release Test`.

Nightly uses debug-only vector artwork: a moonlit butterfly, constellation and
white NIGHTLY lettering in both its square icon and 16:9 TV banner. Regenerate
with `python3 scripts/artwork/nightly.py`; no fonts or image libraries are needed.
Main resources and internal backgrounds are unchanged. The square icon matters
on Fire OS 7, which ignores the banner (see docs/research/fire-tv-tile-icon.md).

## Device verification still required

The local Device tool reported Android unavailable: "Android Emulator is missing
from /home/mason/.local/opt. Install it in Android Studio's SDK Manager."
No TV or emulator was available in that tool. No device installation, launcher
screenshot or configuration preservation result is claimed here.

On an available disposable TV device:

1. Install main and a pre-change debug APK signed by the same debug key. Record
   their package IDs and certificate digests. Configure a harmless setting in debug.
2. Update debug with the new APK using a compatible install (no uninstall).
   Verify the setting through the configuration provider and that main is intact.
3. Inspect the TV launcher: main retains its artwork; Nightly has stars and readable
   NIGHTLY text. Capture both launcher tiles and their labels. On Android TV inspect
   the banner; on physical Fire TV inspect the square-icon tile separately.
4. Record device model, OS, APK SHA-256, source commit, signer and screenshots.
   Do not uninstall a Household app or publish private configuration as evidence.

An incompatible signer cannot establish data preservation by an update; leave the
existing installation intact. Publication signing/migration tooling belongs to
sibling tickets under #77.
