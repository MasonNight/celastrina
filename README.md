# Celastrina

Celastrina is an open-source streaming app for Android TV, Google TV and Fire TV. Browse movies and series with rich artwork, search for something to watch, and play it using your household's Sources—all with your TV remote.

The Catalogue shows what exists to watch; your Sources determine what you can play. Connect your Jellyfin or Emby server, add a Stremio-compatible add-on, or import third-party Extensions that provide Sources. A fresh installation starts with no Sources, and Celastrina ships no Extensions.

Save titles to your Watchlist, pick up from Continue watching, and let automatic Failover try another Stream when playback fails.

## Playback

Press Select to play or pause. With the controls visible, use Left and Right for the 10-second seek buttons and Down for Episodes, Choose Stream, Subtitles and Settings. Subtitles default to English, with unlabeled tracks as a fallback.

**Skip Intro** appears only during a marked intro on a seekable Stream. Press Up from the playback buttons and Select to skip. When the controls fade, Select activates the remaining prompt and Back dismisses it. The dedicated Play/Pause key still controls playback.

Jellyfin episodes use the server’s Intro media segment. Stremio-compatible add-ons can supply both `introStartMillis` and `introEndMillis` under `behaviorHints.celastrina` on each Stream. Both values are milliseconds from the start of the video.

## Installing

You'll need a compatible TV running Android 7.1 (API 25) or newer and a macOS, Linux or Windows computer. Android-based Fire TVs running Fire OS 6 or newer are included; Vega OS devices cannot run the app. Device coverage includes Fire OS 7 and Android TV emulator checks, rather than every physical TV model.

Follow the [installation guide](INSTALL.md#install-it-yourself) to download the APK, connect your TV and install it. The guide includes separate connection steps for Fire TV and Android/Google TV, plus updates and Source setup.

If you'd prefer an AI agent to handle installation, copy this prompt:

> Install Celastrina on my TV using https://github.com/MasonNight/celastrina/blob/main/INSTALL.md. Follow its agent runbook, help me enable debugging and connect my TV, and ask me for anything you cannot do yourself.

## Development

Clone the repository and set up **JDK 17**, **Python 3**, and the **Android SDK** with platform 35, build-tools 34.0.0 and platform-tools. Use the included Gradle wrapper. The [build-machine setup guide](docs/agents/build-machine.md) covers macOS, Linux and Windows, including environment variables and SDK installation.

From the checkout root, build a development APK:

```sh
./gradlew :app:assembleDebug
```

On Windows, use `./gradlew.bat :app:assembleDebug` in PowerShell. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

After [connecting your TV](INSTALL.md#connect-your-tv), install it using the serial listed by `adb devices`:

```sh
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

Open **Celastrina Nightly** from the TV's apps. It lives alongside the release app with separate data. A TMDB key isn't needed to build; to browse the Catalogue, set `TMDB_API_KEY` in your user-level Gradle properties before building, or set your own key in the app's Settings. Keep keys out of the checkout.

Run host checks before submitting changes:

```sh
python3 -B scripts/verify.py
```

On Windows, use `python -B scripts/verify.py`. See [on-device checks](docs/agents/emulator.md) for emulator and TV testing. Finish host checks before running device checks in the same checkout.

## License

Celastrina is free software under the [GNU General Public License v3.0](LICENSE). It bundles CloudStream's `library`,
which is GPL-3.0 too.
