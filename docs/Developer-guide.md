# Start here

For whoever changes Vigil next. You need to know some Kotlin and to have used Android Studio once.
You don't need to know anything about cameras: the [Glossary](Glossary.md) explains the words, and
[How it works](How-it-works.md) explains the rest.

## Set up

1. Install [Android Studio](https://developer.android.com/studio). It brings the Android SDK and Java.
2. Clone the repo and open its folder in Android Studio. The first sync downloads the libraries, which
   takes a few minutes.
3. In the terminal at the bottom, run the build and the tests. Both should pass before you change
   anything:

   ```
   ./gradlew assembleDebug testDebugUnitTest
   ```

   (On Windows, type `gradlew` instead of `./gradlew`.)
4. Plug in a phone with USB debugging on, and press Run. You get an app called **Vigil (debug)**. It has
   its own id, so it sits next to the real Vigil and can't touch its cameras or clips.

No camera at hand? [Testing without a camera](Finding-problems.md#testing-without-a-camera) shows how
to make one out of a video file.

## Read the code

About an hour gets you through the parts that matter:

1. `MainActivity.kt`: the screens, and how you get from one to the other.
2. `ui/LiveScreen.kt`: the comment at the top draws the screen, and the first function lists its parts.
3. `live/LiveService.kt`: the player behind it.
4. `record/RecordingSession.kt`: motion recording, from the camera to a file.

Every file starts with a comment saying what it's for and why it works the way it does. The
[code map](Architecture.md) lists them all.

## Make a first change

Try this one, to see the whole round trip:

1. In `ui/Theme.kt`, change `Accent` to another colour.
2. Press Run. The buttons change colour.
3. Run `./gradlew styleFix testDebugUnitTest`.
4. Undo it with `git checkout app/src/main/java/io/github/lionblaze55/vigil/ui/Theme.kt`.

[Making changes](Making-changes.md) has the real ones, step by step.

## Everyday routine

1. Make a branch: `git switch -c my-change`.
2. Change the code. If behaviour changes, change its page in `docs/` too.
3. Run `./gradlew styleFix testDebugUnitTest`, then `python3 site/check_docs.py`.
4. Try it on a phone. The [phone check](Building-and-testing.md#testing-with-a-real-camera) takes five
   minutes and catches what tests can't.
5. Add a line for users under `## Unreleased` at the top of `CHANGELOG.md`, commit, and push. Merge once the **Build** job is green.
6. When there's enough to ship, [make a release](Releasing.md).

## Rules worth knowing

There aren't many, but each one is there because breaking it hurt.

- **Never rename a saved key.** The text in quotes in `data/Settings.kt`, and the names in
  `CameraConfig.toJson`, are what's written on people's phones. Rename one and they lose that setting.
- **Never lose the signing key.** Without it, nobody can update their app again
  ([Signing](Releasing.md#signing)).
- **Don't call the camera on the main thread.** Drivers block until the camera answers. Go through
  `ui/CameraControls.kt`, or use `Dispatchers.IO`.
- **If you catch an error and carry on, log it** with `AppLog.w`. Otherwise nobody will ever know. Don't
  log passwords. Logins inside addresses are taken out for you.
- **Put decisions in plain functions**, away from Android, so they can be tested. `live/PlaybackRules.kt`
  and `record/MotionGate.kt` are examples.
- **Read [Code that looks odd but is right](Finding-problems.md#code-that-looks-odd-but-is-right)** before
  tidying up something strange.

## What Vigil does without

No dependency injection library, no navigation library, no separate modules, no "clean architecture"
layers. The app is small enough to follow from `MainActivity` down, and each of those is one more
thing to learn first and keep up to date. Please think twice before adding one.

## Learning more

- [Kotlin tour](https://kotlinlang.org/docs/kotlin-tour-welcome.html) and
  [Compose tutorial](https://developer.android.com/develop/ui/compose/tutorial), if either is new to you.
- [Coroutines guide](https://kotlinlang.org/docs/coroutines-guide.html), for `launch`, `Flow` and
  `Dispatchers`.
- [Media3](https://developer.android.com/media/media3), the library that plays the live stream.
