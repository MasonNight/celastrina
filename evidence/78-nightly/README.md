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

## Available verification

Implementation commit: `ff279f7`; checked with integration merge `ca39845`
(which includes integration tip `c5148b1`).

- Red: `./gradlew :app:verifyDebugApk --console=plain` rejected the pre-change
  APK for its old label, icon and banner; see `apk-red.log`.
- Green: `./gradlew :app:check :core:check :build-logic:check :app:processReleaseResources --console=plain`
  passed in 6m 26s; see `host-check.log`. This includes lint and `verifyDebugApk`.
  JUnit reports: 310 core, 22 build-logic, four debug app and four release app
  tests, all passing. Initial artwork lint findings were fixed by bounding vector
  dimensions, reducing path precision and retaining the main launcher assets.
- Standard packaged resources: debug identifies `dev.celastrina.debug` as
  Celastrina Nightly with nightly_icon.xml / nightly_banner.xml; release identifies
  `dev.celastrina` as Celastrina with ic_launcher.png / banner.png.
  `nightly-apk-identity.txt` records badging from the finished debug APK.
- `./gradlew -PisolatedDeviceCheck=true :app:processDebugResources :app:processReleaseResources --console=plain`
  passed; see `isolated-resources.log`. `aapt2 dump badging` assertions verified
  both package IDs, labels, icon and banner references in the linked-resource
  APKs; see `isolated-resource-identities.txt`. No isolated install is claimed.
- Root `./gradlew check :app:processReleaseResources --console=plain` fails
  `checkGlossaryNames` on player identifiers brought in by integration #81;
  see `root-check.log`. No #78 source is reported by that failure.
- `python3 -B -m unittest discover -s scripts -p 'test_*.py'`: 21 tests,
  17 passed, three skipped, one existing fake-ADB tile-shot timeout.
  `python3 -B -m unittest discover -s scripts -p test_tv_apps.py`: seven passed,
  two timeout errors on retry. See `python-tests.log` and `tv-tests-retry.log`.
  No launcher script source changed in #78.

The full minified release APK gate, emulator gates, coexistence, compatible-update
configuration readback and physical TV launcher screenshots remain unverified.
The successful host/resource checks do not replace that device evidence.
