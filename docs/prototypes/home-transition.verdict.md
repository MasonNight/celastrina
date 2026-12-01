# Home transition prototype verdict

Chosen direction: D, "Wide first Row" (user selection, 2026-11-30).

Question: how should home soften the abrupt transition from the Hero to scrolling Rows?

The user preferred A and B over C, then selected D from the next round. D combines a compact fixed Hero, artwork extending behind the browsing area, wide Continue watching cards, and portrait cards for the remaining Rows. The scrolling area's upper edge is feathered. This records the selected design; the user did not give a separate explanation for the preference.

Open `home-transition.prototype.html?variant=D` in a browser, or double-click the HTML file and select D. A and B remain as references; E and F preserve the other second-round options. Images are embedded and state stays in memory.

Implement in `app/src/main/java/dev/celastrina/app/HomeScreen.kt` and the existing Household Row components. Preserve focused-Title Hero updates, Row ordering, focus restoration, Search access, and Continue watching resume behavior. Use episode or backdrop artwork for wide cards where available rather than the prototype's cropped posters. Verify that long logos, missing artwork, empty Household Rows and offline state remain readable. The transition should also work when Continue watching is absent.

Visual previews checked D, E and F at 728px. `python -B scripts/verify.py` selected documentation-only manual review; no native app or device verification has been performed. Native focus behavior, rendering performance and artwork choices remain implementation checks.

This branch is a throwaway primary source. Keep the variants and switcher out of the production implementation.
