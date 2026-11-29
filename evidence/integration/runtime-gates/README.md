# Minified instrumentation linkage and focus

After the artwork correction, both API25 and API34 gates ran23 tests and reported
8 matching failures on e446cf9. Missing Compose lambda-factory and Media3 APIs were
called from the separate instrumentation APK but pruned from the app by R8. Some
player-construction failures were masked by unguarded lateinit cleanup. The Episode
smoke scenario also exposed premature focus and inherited-root-focus false positives.

Correction source:2416962933c28dfd6fcfd2e14360800774e47ce8.

- Keep only the external entry points exercised by fixtures, under the existing
  release instrumentation build option. Production release shrinking is unchanged;
  the instrumented APK still uses R8 and resource shrinking. No entire Compose or
  Media3 package is kept and no regression is removed.
- Guard player cleanup so an initial setup exception is retained.
- Assert focus on individual accessibility nodes rather than inheriting focus from
  the Compose root. Episode cancellation must also remove the menu.
- Use existing frame-aware focus helpers for transport and loaded Episode controls.

The implementer completed compileReleaseAndroidTestKotlin, testReleaseUnitTest
(5 tests, zero failures), lintVitalRelease and whitespace checks with
-PtestBuildType=release. The minified APK build was stopped during extended R8
optimization; no local minified-linkage or runtime pass is claimed. CI must confirm
all previously failing cases on API25 and API34.
