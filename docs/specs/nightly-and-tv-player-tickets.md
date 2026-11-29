# Proposed implementation tickets

Approved and published under https://github.com/MasonNight/celastrina/issues/77. Native GitHub sub-issue and blocking relationships verified.

## 1. Give Nightly a distinct TV identity

**Blocked by:** None

Keep main and development package identities; rename Celastrina Dev to Celastrina Nightly and retain isolated check identities.

## 2. Publish signed, updatable automatic Nightly releases

**Blocked by:** 1

Run from main at 03:00 UTC and manually; publish a changed commit only after required checks pass.

## 3. Install and update the selected main or Nightly app safely

**Blocked by:** 2

Offer main by default, Nightly, or both in the Install Runbook; preserve selection during update/removal and route tooling to the correct package.

## 4. Build the fixed Center stage TV transport controls

**Blocked by:** None

Use approved B layout with central Rewind, icon-only accessible Play/Pause, Forward, timeline and bottom action area. Menus are added by the dependent slices; do not ship dead controls.

## 5. Select and remember audio, subtitles, speed and quality

**Blocked by:** 4

Expose Settings for audio, speed and Auto/available in-Stream quality; provide a separate Subtitles menu with Off, track selection and appearance.

## 6. Choose another Stream during playback without losing progress

**Blocked by:** 4

Provide in-player Choose Stream using the existing Source grouping and known Stream details.

## 7. Choose an Episode from the player and resume its progress

**Blocked by:** 4

Show Episodes for Series and hide it for Movies; list the current Series Episodes and identify the current Episode.

## Published tickets

- [Give Nightly a distinct TV identity](https://github.com/MasonNight/celastrina/issues/78)
- [Publish signed, updatable automatic Nightly releases](https://github.com/MasonNight/celastrina/issues/79)
- [Install and update the selected main or Nightly app safely](https://github.com/MasonNight/celastrina/issues/80)
- [Build the fixed Center stage TV transport controls](https://github.com/MasonNight/celastrina/issues/81)
- [Select and remember audio, subtitles, speed and quality](https://github.com/MasonNight/celastrina/issues/82)
- [Choose another Stream during playback without losing progress](https://github.com/MasonNight/celastrina/issues/83)
- [Choose an Episode from the player and resume its progress](https://github.com/MasonNight/celastrina/issues/84)
