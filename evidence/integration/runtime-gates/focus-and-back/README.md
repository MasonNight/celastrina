# Focus labels and remote Back

API25 on e012f56 ran all23 tests with6 assertion failures and no remaining
class/method linkage failures. Five assertions required focus and label on the
same accessibility node, although the captured trees showed a focused actionable
parent and the expected label beneath it. One Episode cancellation scenario kept
the menu after Back and showed focus cleared to the root.

A shared assertion now requires a focused clickable/long-clickable control whose
own node or descendant has the expected label. A merely focused non-actionable
root cannot satisfy it. Existing actions, opener restoration, menu focus and
playback state assertions remain enabled.

The transport consumes both Back key phases and invokes the Activity Back
Dispatcher on key-up. This bypasses default focus clearing while retaining the
registered callback hierarchy: submenu, menu, controls, then leaving playback.
It does not implement cancellation by pressing Back twice or weaken the Episode
menu's disappearance assertion.

Focused local command with JDK17/SDK and TieredStopAtLevel=1:
`./gradlew -PtestBuildType=release :app:compileReleaseAndroidTestKotlin :app:testReleaseUnitTest :app:lintVitalRelease --console=plain`
passed; five release unit tests have zero failures/errors. See compile.log.
These are compilation/unit/lint results; API25/API34 runtime behavior still needs
CI confirmation.
