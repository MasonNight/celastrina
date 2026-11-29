# Optimized release artwork gate

Both PR emulator gates failed before booting a device, at verifyReleaseApk, on
source b595b45. The local minified release reproduced the same two failures
(release-red.log): missing ic_launcher and banner.

The APK contains both resources. Its actual aapt2 badging reports icon res/9w.png
and banner res/AU.png. The resource table still maps mipmap/ic_launcher and
drawable/banner to those optimized file paths. The old gate incorrectly required
resource basenames in those paths. Manifest and resource excerpts are retained here.

The correction follows application icon/banner resource IDs through the APK
resource table, checks the expected main or Nightly resource symbols, and requires
a referenced file in the APK. It accepts filename optimization without accepting
the wrong channel's artwork or missing files. Existing package/version/platform
checks remain in force.

Reproduction command (exit 1, 11m47s):

```sh
JAVA_HOME=/home/mason/.local/opt/jdk17 ANDROID_HOME=/home/mason/.local/opt/android-sdk JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 ./gradlew :app:assembleRelease :app:verifyReleaseApk --console=plain
```

Correction verification command (exit 0; build-logic tests and both real APK gates passed; see artwork-green.log):

```sh
JAVA_HOME=/home/mason/.local/opt/jdk17 ANDROID_HOME=/home/mason/.local/opt/android-sdk JAVA_TOOL_OPTIONS=-XX:TieredStopAtLevel=1 ./gradlew :build-logic:test :app:verifyReleaseApk :app:verifyDebugApk --console=plain
```

No emulator or physical TV test is claimed by these APK checks. CI must rerun the
API 25 and 34 release gates after the correction is pushed.
