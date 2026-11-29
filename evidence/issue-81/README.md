# Fixed Center stage controls (#81)

Integration base: `4546c887aa0100b7f3388ac13e7ba74e85b8a1f6` on `t3/nightly-player-setup`.

The transport overlays the existing PlaybackSession's current Media3 player. PlayerView keeps video,
subtitles and buffering presentation, with its stock controller and focus disabled. Seeks call Media3
`seekTo`, preserving Media3FailoverEvents' seek-aware Stall handling. PlaybackSession, request headers,
Address checks, Failover and progress persistence are unchanged.

`PlayerScreen.actions` supplies only working actions for the current player. Each `PlayerAction` supplies
an id, label and composable menu callback receiving `close`. Menus own initial focus; the transport removes
its buttons while a menu is open and restores the action by id on close/Back (or central Play if removed).
No actions are supplied by default. Dependent tickets wire their menus here.

The injected monotonic clock in PlayerTransport controls only transport idleness; it does not alter session
time or Failover. Remote instrumentation covers bottom focus, menu restoration, hidden keys and idle
visibility. ScreenSmokeTest uses the existing served fixture and actual player. PlayerTransportTest additionally
uses the existing MP4 fixture for seek bounds and pause preservation.

Device discovery returned no devices: Android Emulator missing from `/home/mason/.local/opt`.
No device UI interaction, emulator test pass, screenshot, or physical Fire TV verification is claimed.

Host script regression command: `python3 -B -m unittest discover -s scripts -p 'test_*.py'`.
Result: 21 tests, 3 skips, one error: `test_tv` tile-shot command timed out after 20 seconds.

TDD red: direct cached Kotlin 2.3.21 compiler reported `unresolved reference 'PlayerControls'`
for PlayerControlsTest before the timer boundary was implemented.

TDD green: compiled PlayerControls and PlayerControlsTest with cached Kotlin 2.3.21 and ran
JUnitCore: **OK (1 test)**. The direct compiler and JUnit were run with
`-XX:TieredStopAtLevel=1 -Xmx768m`; the normal JVM configuration spent excessive time in JIT.
See `timer-red.txt` and `timer-green.txt`.

Android validation remains incomplete. Attempted:

```sh
JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 ./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug --offline -Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs='-Xmx1g -XX:TieredStopAtLevel=1' --max-workers=1 --console=plain
```

The run was stopped after prolonged configuration/compilation without reaching the app checks;
`gradle-incomplete.txt` preserves its output. A focused cached-classpath UI compilation found a test
lambda result inference error and experimental Compose focus API usage; both were corrected. Its
subsequent run emitted no further diagnostics before it was stopped, but **did not complete**.
Production/instrumentation compilation and lint must therefore be rerun on the integration host;
no APK build, lint, or instrumentation pass is claimed. The focused timer test pass is the only
completed Kotlin/JUnit result for this slice. `git diff --check` passed.
