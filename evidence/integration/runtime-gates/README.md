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

## Follow-up after 7bd47f8

API25 ran23 tests with7 failures:5 fixture setups reached the next pruned entry
point, ComponentActivityKt.setContent$default;2 smoke assertions lost labels
nested below genuinely focused buttons/cards after root inheritance was removed.
The Media3 linkage failures and masked player-construction errors no longer occur.

The follow-up keeps only setContent and its Kotlin default bridge in the existing
instrumentation-only rules. Smoke snapshots inherit labels from focused clickable
or long-clickable controls, but not from a focused non-actionable root. This keeps
button/card label coverage without reinstating the whole-screen false positive.

`./gradlew -PtestBuildType=release :app:compileReleaseAndroidTestKotlin :app:lintVitalRelease --console=plain`
passed in29s (15 tasks executed,22up to date), with JDK17/SDK and TieredStopAtLevel=1.
The retained followup/compile.log is compilation/lint evidence only; runtime CI is
still required to confirm the change.
