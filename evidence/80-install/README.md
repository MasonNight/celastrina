# Issue 80 verification

Prepared branch descends from integration 6c8811b528931bccf0ce5f0830c50d0521580c02.

- New fake release/TV tests: 4 passed (release-tests.txt).
- Existing Nightly policy tests: 6 passed (nightly-tests.txt).
- Earlier combined TV suite: 12 passed in 41.702 seconds (9 existing apps commands plus the first 3 release tests). The fourth routing test was then added and all 4 release tests rerun successfully.
- `bash -n scripts/tv.sh` and `git diff --check`: passed.
- No Gradle invocation: integration owner consolidates Android checks.

No device was available. No real APK install, update, coexistence or recovery was verified. Fake tests exercise two compatible install requests, installed-certificate inspection, refusal paths and explicit channel routing only. Signing credentials and the Nightly public certificate pin remain unprovisioned. No publication or live destructive operation was attempted. Complete configuration recovery has no supported export/restore protocol, so incompatible-key migration stops and leaves the installation usable.
