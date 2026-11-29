# Integration verification

The consolidated host check started on source `6c8811b528931bccf0ce5f0830c50d0521580c02`.
The subsequently integrated installation ticket (`ee45996`) and Windows test correction
(`67786d5`) change scripts/documentation only; the app, core, build-logic and Gradle
source trees are identical through those commits.

Command:

```sh
JAVA_HOME=/home/mason/.local/opt/jdk17 ANDROID_HOME=/home/mason/.local/opt/android-sdk JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 python3 -B scripts/host-check.py
```

Result: exit 0, BUILD SUCCESSFUL in 19m 7s; 98 tasks executed. JUnit XML reports
aggregate 342 tests, zero failures/errors/skips across 38 reports. This covers main
and test compilation, host tests, source checks, Android lint and debug/Nightly APK
verification. It does not execute Android instrumentation, sign a published Nightly,
or establish physical TV behavior. Review fixes must receive subsequent validation.

Script suite at `ee45996`: `python3 -B -m unittest discover -s scripts -p 'test_*.py'`
passed 31 tests with three skips in 64.221s. Four focused release/routing tests passed
after the narrow Windows POSIX-fixture correction at `67786d5`. Windows CI's earlier
failure used a POSIX fake executable; existing shell fixtures already skip that host.
Non-shell release validation remains enabled on Windows.

Two-axis review is pinned to `f8b828905a6ff634232b2fc213b9138f5d86e815...ee45996`.
Spec review found one missing publication test gate. Standards review found no
definite documented-rule violations and three heuristic maintainability findings.
Reports are retained here; they describe the source before corrective work.

Local Device tools report no Android Emulator installation. No instrumented test run,
TV readability/focus inspection, side-by-side coexistence or data-preserving update
on a device is claimed. Nightly signing secrets and the certificate pin remain
unprovisioned. No Nightly release or live retention operation has run.

## Post-review validation

Source `091b4d5bea02d025c387ef725eeb13c1b82180a2`, after all seven tickets and
review corrections: the same serialized host-check command passed in 2m 10s
(exit 0; 98 tasks, 29 executed and 69 up to date). The retained final log covers
compilation, 342 reported unit tests with zero failures/errors/skips, lint,
source checks and Nightly APK verification.

The complete Python script suite passed 32 tests with three skips in 17.261s:
`python3 -B -m unittest discover -s scripts -p 'test_*.py'`.

The spec's omitted instrumentation gate is corrected: release gates now execute
PlayerTransportTest and PlaybackPreferencesTest alongside existing playback and
screen fixtures. The three standards heuristics are addressed by typed menu
pages, typed subtitle preferences with saved-string compatibility, and shared
Episode identity/label helpers preserving Special labels. Windows POSIX fake
execution is skipped consistently with existing shell tests; other release
verification tests still run there.

CI/emulator results are assessed separately. These host results do not establish
instrumented behavior, signed Nightly publication, actual two-build device update,
or physical TV readability/focus. Signing inputs and pin still need provisioning.
