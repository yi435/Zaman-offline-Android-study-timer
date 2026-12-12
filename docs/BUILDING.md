# Build and install Zaman

The public `v1.1.1` tag uses application ID `io.github.yi435.zaman`, version `1.1.1`, code `7`. You can clone the repository without a GitHub account.

## Build from source

1. Install an OpenJDK 25 JDK and point `JAVA_HOME` at it. The Gradle daemon requests version 25 even though the app targets Java 17.
2. Set `ANDROID_HOME` to an Android SDK installation. Install Platform 35, Build Tools 36.0.0, and Platform Tools. With Android SDK Command-Line Tools installed, run the following.

   ```sh
   sdkmanager "platforms;android-35" "build-tools;36.0.0" "platform-tools"
   ```

3. Clone the repository, check out the stable tag, and run the Gradle wrapper.

   ```sh
   git clone https://github.com/yi435/Zaman-offline-Android-study-timer.git
   cd Zaman-offline-Android-study-timer
   git switch --detach v1.1.1
   ./gradlew clean testDebugUnitTest assembleDebug assembleRelease
   ```

Use the release tag you intend to reproduce. The full 1.0.0 commit is recorded in the [release audit](release/RELEASE_AUDIT.md).

The first build downloads Gradle and dependencies. The repository contains the wrapper, settings and Room schema. An Android Studio installation, a copied `local.properties` file and production signing credentials are unnecessary. For a cold build Gradle needs access to its distribution and plugin repositories, Google Maven and Maven Central.

## Install a development build

Enable USB debugging, connect the phone, and accept its debugging prompt. With Android Platform Tools on your path, run the commands below.

```sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The Android plugin normally signs debug builds with the workstation’s debug certificate. Android accepts an in-place update when the package name and signing certificate match and the version code permits the update. Save any drafts you want to keep before backing up. The old tester can stay installed while you export from it and restore into the new app ID. For builds with the same ID and different keys, save and verify a backup before uninstalling, then install the other build and restore.

## Inspect the release build

`app/build/outputs/apk/release/app-release-unsigned.apk` is the unsigned release output for build verification. Install the developer-signed APK from the [GitHub release](https://github.com/yi435/Zaman-offline-Android-study-timer/releases/tag/v1.1.1) for normal use. Private tester builds use a debug certificate. [Signing choices and F-Droid build instructions](release/FDROID_COMPATIBILITY.md)
