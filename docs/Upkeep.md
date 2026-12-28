# Upkeep

Vigil keeps working if you leave it alone for a while. Phones and cameras change slowly, and there's no
server to look after. Once a year, though, take an afternoon for this page. Small steps are easier than
one big one.

## Once a year

Update one group at a time. After each, run the tests and the
[phone check](Building-and-testing.md#testing-with-a-real-camera), and commit. If something breaks, you
know which group did it.

1. **Android Studio, the Android Gradle plugin, Gradle and Kotlin.** Android Studio's upgrade
   assistant does most of it. The versions are in `build.gradle.kts` and
   `gradle/wrapper/gradle-wrapper.properties`. The Kotlin and Compose plugin versions must be the same.
2. **`compileSdk` and `targetSdk`** in `app/build.gradle.kts`. Read the "behavior changes" page for the new
   Android version first. What usually changes is background services and notifications, and both
   listening and recording depend on them.
3. **Compose** (one version, the BOM) and the other `androidx` libraries.
4. **Media3.** Test this one hardest: live view, screen off for ten minutes, coming back, listening
   overnight. `LiveService` and `StreamKeeper` work around things in Media3 1.5.1, so read
   [Code that looks odd but is right](Finding-problems.md#code-that-looks-odd-but-is-right) and run
   `LiveServiceTest`.
5. **Robolectric**, for the tests that need a simulated phone. Its Android image has its own version in
   `app/build.gradle.kts`, with a comment on how to find the right one. The two files in
   `app/src/screens/java/android/` can go once the tests use Android 16 or newer.
6. **ktlint**, the style check. A new version can bring new rules; `styleFix` applies most of them. Do it
   in its own commit.
7. **The GitHub Actions versions** in `.github/workflows/`.

Android Studio highlights outdated versions in the Gradle files. Skip alphas and betas.

Also once a year:

- Check that the backup of the signing key still opens ([Signing](Releasing.md#signing)).
- Read this wiki as if you were new. Fix what's no longer true.

## The libraries

| Library | What it's for | If it had to go |
|---|---|---|
| Media3 (ExoPlayer, RTSP, Session, UI) | Playing the live stream and clips, and staying alive in the background | The hardest to replace. Everything around it is in `live/LiveService.kt`, `live/StreamKeeper.kt`, `ui/LivePlayer.kt` and `ui/ClipPlayer.kt` |
| Jetpack Compose, Material 3 and its icons | All the screens | Part of Android, and not going anywhere |
| AndroidX Core, Activity and Lifecycle | Talking to Android the same way on every version | The same |
| Kotlin Coroutines | Work in the background | The same |

For tests only: JUnit, Robolectric (a simulated phone), and org.json (Android's own is empty in tests).

Recording, talk and the camera controls use no library at all.

## What Vigil depends on outside the code

| What | What happens if it's gone |
|---|---|
| The signing key | No update can be installed over existing copies. Everyone has to uninstall and start over |
| The GitHub repository | The updater asks it for new versions, and it hosts the website. If it moves, change `REPO` in `update/AppUpdater.kt` and release that version **before** closing the old one |
| Google's and Maven Central's servers | Needed to build, not to run |
| The Ko-fi page | A link in Settings and on the website |

There's no account, server, API key or subscription.

## Answering bug reports

1. Ask for the camera's model, the phone, and the log, if they aren't there.
2. Find the matching section in [Finding problems](Finding-problems.md).
3. If you can, write a test that fails because of the bug. Then fix it.
4. If it can bite others too, add a line to [Troubleshooting](Troubleshooting.md) for users, or to
   Finding problems for the next developer.
