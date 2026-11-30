# Playback choices (#82)

Integration base: c5148b1 (includes #81). Menus extend the existing PlayerAction seam.

Settings offers supported current audio tracks, speeds **0.5, 0.75, 1 (default), 1.25,
1.5 and 2×**, and Auto/current supported video representations with known heights.
Quality overrides are session-local; Auto clears the video override. No Source Lookup
or layout configuration is added. Seeking remains ten seconds.

Subtitles offers Off and supported embedded/sidecar tracks, plus Small (4%), Normal
(default, 5.33%) and Large (7%) text sizes relative to the subtitle viewport. Embedded
text styles are disabled so the chosen readable size applies consistently. Other
subtitle styling uses PlayerView defaults. Tracks with no language are selectable
for the current Stream but cannot supply a remembered language.

The `playback-choices` private SharedPreferences file belongs to the installed Android
package/TV. Only explicit selections write preferences. Missing languages use Media3's
supported-track fallback, preserving the remembered preference; subtitle Off disables
text tracks. Each newly created player, including Failover replacements, reloads speed
and language choices. PlayerView reloads appearance after replacement and menu changes.
Subtitle configurations and the existing shared HTTP factory/headers are preserved.

Instrumentation covers store reopening, isolated preference stores, invalid values,
fixture readiness with missing preferred languages, sidecar discovery, Off after player
replacement, speed after replacement, and remote menu opening/Back restoration. Separate
stores exercise storage isolation; actual main/Nightly side-by-side installations are
not exercised by that test. Existing playback and transport regression tests remain.

Device discovery: no devices. Android Emulator is missing from `/home/mason/.local/opt`.
No instrumentation execution, TV readability/focus inspection or physical Fire TV pass
is claimed.

TDD speed validation: `python3 evidence/issue-82/test-choices.py` first failed because
NaN entered PlaybackChoices (`speed-red.txt`), then passed after validation was added
(`speed-green.txt`: **OK, 1 test**). This is a focused cached Kotlin/JUnit execution,
not a Gradle or Android test pass. Initial persistence test source preceded production
implementation; no instrumented red/green execution was possible on this host.

Final source integrates integration tip **2289db8** (including #81 and #83). The first
full host check, with JDK17 and the documented SDK, failed at `checkGlossaryNames` after
10m17s (`host-first.log`). New local names were corrected and narrow platform API
exceptions added. Integration's own identifier fixes were merged. The retry
`JAVA_TOOL_OPTIONS='-XX:TieredStopAtLevel=1 -Dorg.gradle.project.kotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-XX:TieredStopAtLevel=1' python3 -B scripts/host-check.py`
was stopped gracefully through its own wrapper after about three minutes amid concurrent
host checks; only cached build-logic tasks had completed (`host-retry-incomplete.log`, exit 143).
The earlier run used `-Dkotlin.compiler.execution.strategy=in-process` rather than the
correct Gradle project-property spelling above.

`python3 evidence/issue-82/compile-menus.py` attempted focused compilation of preferences,
menus, transport and their instrumentation against cached Android dependencies. It was
stopped after roughly seven minutes without compiler diagnostics (exit 143;
`compile-complete.txt`). An empty diagnostic log is **not** a compilation pass. Early
diagnostic attempts had incomplete classpaths/source lists; those diagnostic harness
issues were corrected, but the complete attempt did not finish.

No Android main/instrumentation compilation, APK build, lint or instrumented test pass
is claimed. The integration host must complete those gates, including inherited #81
controls. No further full Gradle run was started after the parent requested consolidated
verification. `git diff --check` passed. The focused speed JUnit pass is the completed
behavioral verification for this slice; persistence, sidecar selection, installation
isolation and remote tests are implemented but unexecuted here. Embedded multi-language
fixture playback and subtitle-header network assertions remain verification limitations.
