# Complete test compiler/API boundary follow-up

API25 and API34 on ad5a7d8 both reached fixture composition and failed at the
compiler-generated ComposerKt.isTraceInProgress call. Earlier missing Media3,
lambda construction and setContent entry points no longer blocked this path.

The instrumentation-only R8 rules now keep the public Compose compiler runtime
ABI in specific classes/interfaces, including tracing/restart helpers, Composer,
its companion, ScopeUpdateScope and the lambda factories. They also keep the
fixture's Text overloads and no-argument FocusRequester.requestFocus. Production
release shrinking remains unchanged; no whole Compose/Media3 package is kept and
no test is removed.

The first full minified app/test build with the compiler ABI correction passed:
-PtestBuildType=release :app:assembleRelease :app:verifyReleaseApk
:app:assembleReleaseAndroidTest, 85 tasks (27 executed),33m12s. See build.log.

A diagnostic scan of method references in the produced app/test DEX files found
11 unresolved candidates. Three additional relevant test calls were identified:
the remembered composable-lambda factory, Text, and FocusRequester.requestFocus.
These are included in the final rules. Remaining candidates are framework
compatibility methods, optional tracing and debug-only artwork helpers; the scan
is not proof of runtime correctness. See linkage-candidates.txt.

A second full minified build with the final rules was still running in R8 when
this correction was committed. It is being retained as an independent local
check, while CI performs the decisive API25/API34 instrumentation run. No final
linkage/runtime pass is claimed yet. Waiting for the unusually slow local R8 run
must not delay testing this correction on the hosted emulators.

## Missing-class diagnostic correction

Both API25/API34 on6b7f181 reached the fixture theme and failed with a removed
MaterialThemeKt class. The original diagnostic skipped classes absent from the
app APK, so it could find missing methods but not entire removed classes. This
was a limitation of that diagnostic, not a successful runtime verification.

The expanded scan includes absent AndroidX/Coil classes. Besides MaterialThemeKt,
it identifies ButtonKt and FocusRequesterModifierKt used by the fixture menus.
All three named API containers are now kept only in instrumentation builds,
alongside the public future-adapter boundary used by AndroidX test infrastructure.
The scan of the earlier locally built APK is retained; it is not evidence of the
final rules passing. Debug artwork and framework/optional tracing candidates
are not part of the selected release playback paths.

The second local R8 build stalled with a Gradle socket deserialization error
(`Unexpected type tag71`). Its own wrapper and child daemon were stopped with
SIGTERM; linkage-build.log is incomplete, not a compiler or runtime success.
The named API corrections are being pushed for decisive hosted emulator testing.
No production shrinking or test coverage was disabled.
