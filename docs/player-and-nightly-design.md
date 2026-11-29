# Nightly and player improvements

The Household confirmed the product agreement, verification seams and ticket breakdown. Published specification: https://github.com/MasonNight/celastrina/issues/77. Seven agent-ready sub-issues carry native blocking relationships.

## Agreed requirements

- Rename the existing Celastrina Dev identity to Celastrina Nightly and preserve its installation and data where update compatibility permits.
- Publish automatic nightly releases as well as the main app's releases.
- Run Nightly from `main` at 03:00 UTC, with a manual trigger. Publish only when changes exist and required checks pass.
- Publish dated GitHub prereleases with the date and commit identifying each Nightly build; keep the main app's stable releases separate.
- The Install Runbook offers the main app (default), Nightly, or both. Preserve the choice during updates. Publishing Nightly does not update TVs automatically; the Household asks its agent to update.
- Keep the main app's branding. Give Nightly a starry night launcher icon and TV banner, with a visible Nightly label. Internal app backgrounds stay as they are.
- Use one fixed player layout optimized for TV remote navigation. Cinejoy is a reference; use prototype B (Center stage), selected by the Household.
- Remove layout customization, including the initial-install questionnaire, agent-configurable placement and TV customization screens.
- Keep the latest 30 published Nightly builds; stable releases are unaffected.
- Before replacing a debug installation with an incompatible signing certificate, preserve configuration and verify recovery. Keep the existing app usable until then and ask before an uninstall that could erase data.
- Viewers retain normal playback choices on the TV, including subtitles, audio tracks and playback settings. Control placement is fixed.

- Seek buttons use a fixed 10-second interval.
- Initial control focus is central Play/Pause. Left/Right move among transport controls, Down enters the bottom row, and Up from any bottom-row action always focuses Play/Pause. When controls are hidden, Left/Right seek by 10 seconds and OK toggles playback.
- Auto-hide controls after five seconds without input while playing. Keep controls visible while paused or navigating a menu. Back closes a menu first, then hides controls, then leaves playback.
- The Episodes menu opens an Episode at its saved position. Automatic episode advancement is outside this change.
- Manual Choose Stream preserves playback position and paused/playing state. Cancelling leaves current playback alone. The replacement Stream continues to use existing Failover behaviour.
- Settings contains audio track, playback speed and quality selection. Quality offers Auto and available resolutions within the current Stream. Subtitles has its own menu, including appearance options. Choosing a different Stream remains separate.
- Remember preferred audio/subtitle languages, subtitle appearance and playback speed across sessions, separately per installed app per TV. Fall back gracefully when a preferred track is unavailable.
- Cast, Picture in picture, Download, Fullscreen and on-screen Volume are outside this build.

## Implementation work to resolve in the spec

No open product questions remain from the interview. Signing, monotonic Nightly versioning, safe migration, concrete settings values, focus transitions and test coverage must be made explicit in the implementation spec, within the requirements above. The prototype demonstrates layout and selected focus behaviours only; it does not yet implement the complete agreed player behaviour.

## Existing constraints

- The development app uses package `dev.celastrina.debug`; the main app uses `dev.celastrina`.
- Current player controls come from Media3 PlayerView.
- There is no custom layout or Player preferences model. Celastrina loads sidecar subtitles, but has no explicit subtitle-selection/styling interface or quality selector. Audio selection and speed currently depend on stock Media3 controls.
- Choose Stream is available before playback and after Give up, but not during healthy playback. Episode selection exists on the Series screen, with no in-player episode list, Next episode action or automatic advance.
- Remote handling currently comes from PlayerView; Compose Back exits playback. Menu intentionally does nothing during playback.
- Preserve ADR 0003's Failover stopping policy, playback-position preservation and seek-aware Stall handling while redesigning controls.
- ADR 0002 establishes the agent configuration channel through an ADB ContentProvider.
- The existing publication workflow publishes main-app releases from version tags; the Install Runbook currently treats debug builds as development-only.
- Debug builds currently use default debug signing and default to versionCode 1/versionName 0.0.0. Published nightlies need consistent signing and increasing version codes. Existing locally signed debug installations may require a migration plan to preserve data.

## Cinejoy research so far

Static inspection of Cinejoy's public player settings module, including its decoded string table, confirms a Player Controls page with a Your player preview, Reset and Available Actions. Buttons can be dragged between positions and removed through a menu.

Layout identifiers include `topRight`, `seekStart`, `seekEnd`, `barLeft`, `barRight` and `tray`. Action identifiers include `play`, `back`, `fwd`/`forward`, `volumeUp`, `pip`, `cloud`, `subtitle`, `settings`, `fullscreen`, `cast` and `episodes`. These identifiers do not establish complete behaviour or default placement, and are not yet an agreed Celastrina feature list.

Source: https://cinejoy.pk/_app/immutable/nodes/25.D8B8CDdf.js (public asset inspected during the design interview; asset URL may change).

### Verified reference defaults

Further static analysis of the shared player/preferences module verified the action catalog and default-layout generator, which iterates that catalog in order.

| Position | Default actions, in order |
| --- | --- |
| Top right | Cast |
| Before scrubber | Empty |
| After scrubber | Empty |
| Bottom left | Play/Pause, Rewind, Forward, Volume, Time elapsed |
| Bottom right | Episodes, Picture in picture, Servers, Subtitles, Settings, Fullscreen |
| Hidden/available | Download, Next episode |

- Rewind and Forward use a configured interval: 10 seconds by default; choices are 5, 10, 15 and 30 seconds.
- Volume provides mute and a slider on hover. Time elapsed shows position and duration; clicking switches to finish time.
- Episodes lists Series episodes. Servers switches the playback stream. `cloud` is the Servers icon, not a separate action; `back` and `fwd` are seek icons, while action IDs are `rewind` and `forward`.
- Subtitles provides track selection and styling. Settings contains quality, playback speed and audio.
- Picture in picture opens a floating video window (catalog notes it is hidden in Firefox); Cast appears when a nearby playback device is available; Fullscreen fills the screen.
- Download offers current Title/Episode download links. Next episode applies when another Episode exists. Both are hidden by default.
- Actions can move between five positions or into the hidden list. Reset clears the saved layout to restore defaults. Normalization removes unknown and duplicate actions and places missing actions at their default positions or in the hidden list.

These are Cinejoy reference facts, not an agreed Celastrina feature list.

Source: https://cinejoy.pk/_app/immutable/chunks/CcPlVf8i.js (public shared player/preferences module, decoded through static analysis; asset URL may change).

## Reference

- https://cinejoy.pk/settings
- https://cinejoy.pk/settings/player

## TV research and prototypes

- Android TV: center for play/pause, left/right for interval seeking, hold for scrubbing, up/down to reveal information without pausing. https://developer.android.com/training/tv/playback/controls
- Apple TV: timeline seeking and separate playback options for subtitles and audio. https://support.apple.com/en-gb/guide/tv/atvb7944597f/tvos
- Fire TV: D-pad focus and selection plus dedicated media keys. https://developer.amazon.com/docs/fire-tv/remote-input

Throwaway prototype: `docs/prototypes/tv-player-prototype.html`. Original Celastrina directions: Compact bar, Center stage, Side menu. These are not screenshots of existing products. Remote navigation and menus are simulated, with no actual playback or stream switching. The Household selected B (Center stage). Its Play/Pause control is icon-only with an accessible Play or Pause label. Up from any bottom-row control always focuses the central Play/Pause button first.

### Selected player direction

- B (Center stage) is the chosen fixed layout: central Rewind, Play/Pause and Forward; timeline above the bottom row; bottom-row Episodes (when applicable), Choose Stream, Subtitles and Settings.
- Central Play/Pause shows only the icon, retaining an accessible label.
- Up from every bottom-row action always focuses central Play/Pause, irrespective of horizontal position.
