# Celastrina Nightly and TV player

Published specification: https://github.com/MasonNight/celastrina/issues/77. Product agreement, verification seams and ticket breakdown approved by the Household.

## Problem Statement

The Household cannot easily distinguish the development app from the main app on a TV, and development builds have no automatic, reliably updatable publication channel. The player uses stock controls rather than a deliberately designed remote-operated interface. Cinejoy inspired the original request, but its mouse-oriented customization is unnecessary for the selected TV experience.

## Solution

Publish Celastrina Nightly as a separate, recognisable app and adopt one fixed TV player layout based on the approved Center stage prototype. Make common playback actions predictable on the remote, with remembered playback choices and safe Stream switching.

## User Stories

1. As a Household, I want main and Nightly apps installed together so that I can try development versions without replacing the main app.
2. As a Household, I want starry Nightly launcher artwork and a visible label so that I can identify it across the room.
3. As a Household, I want tested nightly builds published automatically so that development updates are readily available.
4. As an installing agent, I want dated versions and commits so that I can identify an installed build.
5. As a Household, I want Nightly updates to preserve data so that updating does not reset my setup.
6. As a Household, I want incompatible local debug installations handled without surprise data loss so that migration is deliberate.
7. As an installing agent, I want explicit main, Nightly or both selection so that I operate on the requested installation.
8. As a Household, I want updates only when requested so that nightly publication does not change my TV unexpectedly.
9. As a viewer, I want large central transport controls so that I can operate playback comfortably with a remote.
10. As a viewer, I want an icon-only Play/Pause button so that the central control stays uncluttered.
11. As a viewer, I want Up from every bottom action to focus Play/Pause so that I can return to it predictably.
12. As a viewer, I want ten-second seeking while controls are hidden so that I can quickly revisit a moment.
13. As a viewer, I want controls to hide while watching and remain visible while paused or navigating so that they respect my activity.
14. As a viewer, I want Back to dismiss menus and controls before exiting so that I do not leave playback accidentally.
15. As a viewer, I want in-player Episode selection with saved progress so that I can change Episodes without returning to Series details.
16. As a viewer, I want to change Streams while preserving position and pause state so that choosing another Stream does not restart the Movie or Episode.
17. As a viewer, I want cancelling a chooser to leave playback alone so that exploring choices is harmless.
18. As a viewer, I want audio, speed, quality and subtitle controls so that I can adjust playback while watching.
19. As a viewer, I want language, subtitle appearance and speed choices remembered so that I do not repeat setup each session.
20. As a viewer, I want unavailable preferred tracks to fall back gracefully so that preferences never prevent playback.
21. As a Household, I want the same fixed layout in both apps so that there is no layout questionnaire or customization to maintain.

## Implementation Decisions

### App identity and publication

- Keep the main package `dev.celastrina` and development package `dev.celastrina.debug`. Rename the latter Celastrina Nightly. Preserve data through compatible updates.
- Keep main branding. Give Nightly distinct starry launcher icons and TV banners with a visible Nightly label; internal backgrounds remain unchanged. Preserve isolated device-check identities.
- Schedule publication from main at 03:00 UTC and support manual triggering. Publish only a changed commit after required checks pass; do not automatically install updates on TVs. GitHub scheduling is best effort, not a guaranteed wall-clock delivery time.
- Publish dated GitHub prereleases with readable date/commit versions, an APK and checksum. Stable release discovery and semantic version validation must ignore Nightly prereleases/tags.
- Use persistent Nightly signing credentials, separate from ephemeral CI debug keys; enforce increasing Android version codes across successful publications and manual reruns. Keep stable versioning independent. Publishing fails clearly when required signing or Catalogue inputs are absent.
- Keep the latest 30 published Nightly builds. Retention must target Nightly releases exclusively and run only after successful publication. Serialise publishing to prevent duplicate versions and races.
- Extend Install Runbook and TV tooling to select main (default), Nightly or both, verify package/certificate/version, and preserve that selection during updates and removal. No implicit channel switching.
- An incompatible locally signed debug installation cannot be promised an in-place update. Preserve and verify recoverability of configuration before proposing replacement. Ask before an uninstall that could erase data; if recovery cannot be verified, stop migration and leave the existing installation usable. Do not expose secrets in logs or issue evidence.

### Fixed player and remote interaction

- Adopt prototype B (Center stage): central Rewind, Play/Pause, Forward; timeline; bottom Episodes (when applicable), Choose Stream, Subtitles, Settings. Play/Pause uses only its icon visually and retains a changing accessible label.
- Initial focus is central Play/Pause. Left/Right navigate the transport controls. Down enters the bottom action row; horizontal movement traverses available actions. Up from any bottom action always focuses central Play/Pause, independent of horizontal position.
- When controls are hidden, Left/Right seek by a fixed ten seconds, bounded by the playable timeline, and OK toggles playback. Up/Down reveal controls without pausing. Dedicated media keys continue to work.
- Controls hide after five seconds without input while playing. They stay visible while paused or a menu is open. Back closes a menu, then hides controls, then leaves playback. Maintain exactly one focus highlight, and restore sensible focus after closing a menu.
- The prototype is a visual/focus reference, not production code: it does not implement every agreed timeout, track or playback behavior. Implement production behavior with existing playback/session boundaries, introducing the smallest additional seam required for deterministic input/timer tests.

### Playback choices

- Episodes lists the current Series; choosing an Episode opens its saved position through existing Lookup and playback routing. Save progress of the previous Episode and cancel obsolete work. Hide the action for Movies. Do not add automatic advance or a separate Next episode control.
- In-player Choose Stream retains the existing grouped Source/Stream presentation. Cancellation leaves the ongoing session intact. Capture current position and paused/playing state when committing the choice, not just when opening the chooser; apply them to replacement playback.
- Preserve existing Address checks, decoder eligibility, headers, progress saving, Failover memory and notices. Preserve ADR 0003's Candidate/time stopping rule and seek-aware Stall handling. A manually chosen replacement must still participate in Failover.
- Settings offers audio tracks, playback speed and quality. Quality offers Auto and selectable resolutions within the current Stream; it does not perform a cross-Source Lookup. Only offer supported choices and handle unavailable tracks explicitly.
- Subtitles has a separate track and appearance menu, including Off. Support existing sidecar subtitles as well as available embedded tracks. Preserve subtitle request headers.
- Remember preferred audio/subtitle language (including subtitle Off), subtitle appearance and speed across sessions, independently per installed app on each TV. Apply preferences again after Stream replacement and across titles. Unavailable preferences do not prevent playback or overwrite the stored preference merely because a Stream lacks it. Quality is not a promised cross-session preference.
- Use a bounded, validated set of speed and subtitle appearance values appropriate for the existing platform. Concrete values and readable defaults are implementation details, to be documented in the relevant ticket implementation; do not introduce layout configuration.

## Testing Decisions

Approved verification seams:

- Prefer observable behavior at the instrumented player screen, driven with the existing remote helper and fixture Streams. Extend prior screen-smoke and Failover playback tests rather than testing UI composition details.
- Verify focus from every bottom action, icon accessible labels, unique menu highlight, timeout/paused/menu states and layered Back. Use a controllable clock at the smallest useful boundary if real-time tests would be flaky.
- Verify actual playback after seeks, manual Stream replacement, cancellation and Episode changes. Include pause-state and saved-position assertions, and preserve existing progressive/HLS/DASH, subtitle-header and Failover coverage. Exercise seek-induced buffering without a false Stall.
- Use preference persistence tests with a fresh playback instance/app restart and fixture tracks; cover missing languages, Off, appearance and speed, and isolation between installations.
- Extend the existing build-logic/version tests and APK verification gates for Nightly identity, signing, monotonic versions and unchanged stable validation. Validate workflow decision logic for no changes, failed checks, reruns and retention without deleting live releases during tests.
- Test two successive identically signed Nightly APK installs for data-preserving update, coexistence with the main app, checksum/signature checking and correct Runbook routing. Exercise incompatible-key migration refusal without uninstalling a Household app.
- Run existing host checks and emulator gates on supported platform levels. Inspect launcher artwork on a TV/TV launcher; report any physical Fire TV checks that could not run rather than implying emulator evidence covers them.

Good tests assert what the Household can observe, not private class shape, method calls or layout implementation choices. Each ticket delivers its own regression coverage and verification evidence.

## Out of Scope

- Agent-managed layout customization, first-install layout questionnaires or TV layout editors.
- Casting, picture in picture, downloading Titles, fullscreen toggles and on-screen Volume.
- Automatic Episode advancement or a dedicated Next episode action.
- Automatic TV updates, main/Nightly data synchronisation, or automatic certificate-mismatch uninstall.
- Changes to Catalogue, Source protocols, Extension trust or Failover policy.
- Reproducing Cinejoy branding, assets, mouse hover or drag-and-drop editing.

## Further Notes

The design interview and approved prototype are primary sources to preserve with the specification. Cinejoy public preferences code verified its defaults; Android TV playback guidance, Apple TV playback documentation and Fire TV remote documentation informed the TV adaptation. These are reference findings, not claims that any existing service uses this exact layout.

Research references:
- https://cinejoy.pk/settings/player
- https://cinejoy.pk/_app/immutable/chunks/CcPlVf8i.js
- https://developer.android.com/training/tv/playback/controls
- https://support.apple.com/en-gb/guide/tv/atvb7944597f/tvos
- https://developer.amazon.com/docs/fire-tv/remote-input

Publication should preserve an accessible prototype source/reference before starting implementation. The prototype itself must not ship in the production application.
