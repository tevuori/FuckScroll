# FuckScroll

Android-only personal-use app to make opening distracting apps more deliberate. This is an early prototype inspired by the public feature description of Threshold; it does not reuse Threshold code or branding.

## Current prototype

- Stores the selected launcher apps and a shared daily usage limit locally.
- Uses Android Usage Stats for today's aggregate use.
- Lets the user manually enable the Usage access and Accessibility service permissions in Android Settings.
- When a selected app is opened after the limit, shows a local Check In overlay with a 10-minute Pass or a return-to-home/Hold action.
- Does not read the target app's screen text, upload usage data, or call an AI service. The Gatekeeper conversation is not implemented yet.

The accessibility blocker is voluntary friction, not a tamper-proof system lock. The user can disable its service or change permissions. Keep essential apps out of the selected list.

## Build

Open the project in Android Studio with JDK 21 or run with `JAVA_HOME` pointing at a JDK 21 installation:

```sh
./gradlew testDebugUnitTest assembleDebug
```

Install `app/build/outputs/apk/debug/app-debug.apk`, open FuckScroll, choose apps and a daily limit, then enable **Usage access** and **FuckScroll blocker** in Android Settings. Return to the app and confirm both cards show as enabled.

## Download from GitHub

The **Android CI** workflow runs on pushes to `main`, pull requests, and version tags. Each run uploads a debug APK artifact, available for 30 days from the workflow run under **Actions → Android CI → Artifacts**.

To publish a durable APK download on the repository's **Releases** page, push a version tag, for example:

```sh
git tag v0.1.0
git push origin v0.1.0
```

The workflow runs the tests and lint first, then attaches `app-debug.apk` to the matching GitHub Release. This is a debug-signed APK intended for personal sideloading, not a Play Store production build.

## Privacy and permissions

Usage access and Accessibility are sensitive. Before their Settings actions, the app explains that it reads the selected package names, aggregate daily use and foreground-package window events to enforce local limits. Usage data and the selected package list are kept in app-private SharedPreferences. The service does not inspect window text or take screenshots. It must be explicitly enabled by the user. This prototype is intended for private sideloading; re-check current Google Play policies before any public distribution.
