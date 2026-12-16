# Manga VR

A native manga and comic reader for Meta Quest 3 and 3S. It reads from your own
[Suwayomi-Server](https://github.com/Suwayomi/Suwayomi-Server): browse the library in a window, then read in an
immersive room, and switch between the two without losing your place.

This is a personal project for sideloading. It is not on the Meta Store, and not affiliated with Meta or Suwayomi.

## Features

- **Library, updates, history and browsing.** Search a source, use its own filters, and add or remove manga.
- **In sync with the Suwayomi web interface.** Reading progress, the sorting and filters of each category, the source
  languages and the saved searches live on the server, so every device shows the same.
- **One page, two pages or webtoon**, right to left or left to right, remembered for each manga.
- **Immersive room** with a page that takes the shape of its picture. Size, distance, tilt and zoom are adjustable,
  in a dark room or your own room (passthrough).
- **Finds the server by itself** on the local network, or takes an address you type.

## What you need

- A Meta Quest 3 or 3S with [developer mode](https://developers.meta.com/horizon/documentation/native/android/mobile-device-setup/)
  turned on.
- A running Suwayomi-Server that the headset can reach. Developed against v2.4.
- A server without a login, or with basic auth. The simple login and UI login modes are not supported yet.

## Install

1. Download the APK from the [latest release](https://github.com/yanchespenda/manga-vr/releases/latest).
2. Connect the headset over USB and allow debugging when it asks.
3. Install it with [adb](https://developer.android.com/tools/adb):

   ```bash
   adb install -r manga-vr-v0.1.0.apk
   ```

4. Open **Manga VR** on the headset, from the unknown sources in the app library, and pick your server.

Extensions and source languages are managed in the web interface of Suwayomi.

## Controls in the immersive room

| Action | How |
|---|---|
| Turn the page | Thumbstick left or right, click a side of the page, or drag it |
| Zoom | Hold the thumbstick up or down, or hold both grips and move your hands apart |
| Scroll a webtoon | Hold the thumbstick up or down |
| Show or hide the controls | Click the middle of the page |

## Build it yourself

You need JDK 21 and the Android SDK, with its path as `sdk.dir` in `local.properties`.

```bash
./gradlew check :app:quest:assembleRelease
```

The APK ends up in `app/quest/build/outputs/apk/release/`. Use the release build on a headset: Compose is much slower in
a debug build.

| Module | What is in it |
|---|---|
| `app/quest` | The app: activities and wiring |
| `ui` | Compose screens and theme |
| `core` | Models and logic, without Android UI or the Spatial SDK |
| `infra` | Suwayomi client, server discovery, cache and settings |
| `platform` | The immersive room, on top of the Meta Spatial SDK |

`AGENTS.md` has the working rules, and `PLAN.md` the roadmap (in Indonesian).

## Releases

GitHub Actions tests and builds the app, and publishes the APK:

| From | Signed with | Published as |
|---|---|---|
| A push to `main` | The debug key | The pre-release `dev`, replaced by every push |
| A tag such as `v0.2.0` | The release key | A release of its own |

To make a release:

1. Raise `versionCode` and `versionName` in `app/quest/build.gradle.kts`, and push that to `main`.
2. Tag it with the same version:

   ```bash
   git tag v0.2.0 && git push origin v0.2.0
   ```

Android only updates an app that is signed with the same key, so going from a development build to a release, or back,
means uninstalling the app first. That also removes its settings. Your library and progress are on the server.

The keys are repository secrets. In a fork, set them once with the [GitHub CLI](https://cli.github.com):

```bash
scripts/signing-secrets.sh owner/repository
```

## Credits

The layout is inspired by [Hotaru](https://github.com/Anthonyy232/Hotaru). Built with the
[Meta Spatial SDK](https://developers.meta.com/horizon/develop/spatial-sdk), Jetpack Compose, Apollo Kotlin, OkHttp and
Coil.
