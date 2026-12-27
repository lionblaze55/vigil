# Developer guide

For whoever looks after Vigil next. It assumes you know some Kotlin and have used Android Studio,
and nothing else. [Architecture](Architecture.md) has the map of the code; this page is about
changing it.

## First hour

1. Install Android Studio, clone the repo, open the folder and let it sync.
2. Run `./gradlew assembleDebug testDebugUnitTest`. Both should pass before you change anything.
3. Run the app on a phone and add a camera.
4. Read `ui/LiveScreen.kt` from the top. Its header comment draws the screen, and the function under
   it lists the parts.

Then, for each change: make it, run the tests, run `./gradlew styleFix`, add a line to
`CHANGELOG.md`, and push. The **Build** job checks the style and the tests again.

## Adding a setting

Two edits, plus the code that uses it.

1. In `data/Settings.kt`, add a line with a comment to `AppSettings` or `RecordSettings`:

   ```kotlin
   /** Show the time in a corner of the picture. */
   val showClock = boolean("showClock", false)
   ```

2. In `ui/SettingsScreen.kt`, add a row to the card it belongs in:

   ```kotlin
   Divider()
   SwitchRow("Show the time", "In the corner of the picture", settings.showClock)
   ```

Saving and loading happen by themselves. Read it with `settings.showClock.value`, or in a screen
with `val showClock by settings.showClock.asState()`.

The text in quotes (`"showClock"`) is what's saved on people's phones. Never rename one, even if
you rename the Kotlin property: the setting would jump back to its default for everyone.
`SettingsTest` checks this for the settings version 0.1.5 had.

## Adding a camera brand

Any camera that streams RTSP already works for watching, listening and recording. A driver adds
its controls.

1. Write a class that implements `CameraDriver` (`camera/CameraDriver.kt`). `probe()` and `caps` are
   the only parts you must write. `OnvifDriver.kt` is a small example, `AmcrestDriver.kt` a full one.
2. Set only the `Caps` the camera really has. Buttons for the rest stay hidden.
3. Add the brand to `CameraKind` in `data/Camera.kt`, and to `driverFor()` in `CameraDriver.kt`.
4. In `data/Camera.kt`, look at `isComplete`, `rtspUrl` and `controlHost`. If Vigil can work out the
   stream address from the IP address, that goes there.
5. In `ui/CameraEditScreen.kt`, show the fields the brand needs.
6. Test the parsing of its replies with real ones you captured, the way `ProtocolTest` does.
7. Try it on a real camera. If you can't, put "(experimental)" in its label, as ONVIF has.

## When someone reports a black picture

Ask for the log: **Settings › Share log**, right after it happens. A healthy start looks like this:

```
I Live: play Nursery (MAIN, picture, new stream)
I Live: picture attached (1080x2400, player ready)
I Live: connecting
I Live: live
I Live: first video frame drawn
```

Find the first line that's missing or different:

| In the log | What it means | Where to look |
|---|---|---|
| No `play` | The screen never asked for the stream | `PlayWhileOpen` in `ui/LivePlayback.kt` |
| `left the app` or `app in front` with the wrong action | A wrong decision on leaving or coming back | `live/PlaybackRules.kt` and its test |
| `stream failed (ERROR_CODE_...)` | The camera or network, not the picture | The error code; try the address in VLC |
| `live`, but no `picture attached` | The player has nowhere to draw | `KeepPictureShowing` in `ui/LivePlayback.kt`, `attach` in `ui/LivePlayer.kt` |
| `live` and `picture attached`, but no `first video frame drawn` | The phone gets video and can't show it | Ask them to try the light stream; often it's 4MP H.265 on an older phone |
| `no picture after 5 s` over and over | The restart doesn't help either | Same as the line above |

Once you know the cause, add it to `PlaybackRulesTest` if it was a wrong decision, so it can't
come back.

## When listening stops overnight

The log answers this too. Look at the last lines before it went quiet:

| In the log | What it means | Where to look |
|---|---|---|
| `stream lost`, then `restarting the stream` over and over | The camera or Wi-Fi was away, and Vigil was trying | The error next to it |
| `still playing` every hour, then nothing, and `last closed` at the next start | The phone closed the whole app | The reason in that line; usually battery settings |
| `playing, but no sound for` | The stream stalled without an error, and was restarted | `live/StreamKeeper.kt` if it repeats |
| `pause (another app took over the sound)` | Android gave the speaker to another app | Nothing is broken; pressing play resumes |

`LiveServiceTest` runs the real player against a fake camera that fails in these ways. If you find a
new one, teach the fake camera to do it first, watch the test fail, then fix it.

## Code that looks odd but is right

Please read the reason before tidying these up. Each one fixed a real problem.

- **The video surface skips the MediaController** (`LivePlayer.attach`). The normal way could lose
  it while the app was starting, which left a black picture (fixed in 0.1.2).
- **Coming back from sound only restarts the stream** (`LivePlayer.listen`). ExoPlayer's RTSP code
  doesn't reliably resume video that was switched off mid-stream (fixed in 0.1.3).
- **The stream restarts by itself after 5 seconds without a picture** (`KeepPictureShowing`). It's a
  safety net for causes nobody has found yet.
- **A finished stream counts as lost** (`StreamKeeper`). ExoPlayer says "ended", without an error, when
  a camera sends nothing for 8 seconds. Vigil used to leave it at that (fixed in 0.1.7).
- **Vigil holds its own wake and Wi-Fi locks** (`StreamKeeper`) and **shows its own notification while
  reconnecting** (`LiveService.onUpdateNotification`). ExoPlayer and Media3 let go of theirs as soon
  as a stream fails, and then the phone falls asleep before the next try.
- **Talk tries RTSP before HTTP** (`AmcrestDriver.openTalk`). Some cameras accept audio over HTTP
  without an error and never play it (fixed in 0.1.5).
- **Camera commands run one at a time** (`CameraControls`). If "stop" overtook "start", the camera
  would keep turning.
- **The recorder has its own RTSP client** (`record/RtspClient.kt`). ExoPlayer can play a stream but
  can't save it.
- **A password is only saved when it changed** (`CameraStore.write`). If Android can't decrypt one
  for a moment it loads as empty, and saving that would erase it.
- **The Move panel and the microphone question are kept in `LiveScreen`**, not in the overlay that
  shows them. The overlay forgets everything each time it fades away.

## Logging

Use `AppLog.i` for things that happened and `AppLog.w` for things that failed, not Android's `Log`.
If you catch an exception and carry on, log it, or nobody will ever know. Logins are removed from
addresses automatically (`log/Redact.kt`), but don't log a password yourself.

## Once a year

Nothing breaks if you leave this for a while, but small steps are easier than one big one. Update
one group at a time, and run the tests and the [phone check](Building-and-testing.md#testing-with-a-real-camera)
after each.

1. **Android Studio, the Android Gradle plugin, Gradle and Kotlin.** Android Studio's upgrade
   assistant does most of it. The Kotlin and Compose plugin versions must match each other.
2. **`compileSdk` and `targetSdk`.** Read the "behaviour changes" page for the new Android version
   first. Background services and notifications are what usually change, and both listening and
   recording depend on them.
3. **Compose** (one version, the BOM) and the other `androidx` libraries.
4. **Media3.** Test this one hardest on a real camera: live view, screen off, coming back, listening.
5. **Robolectric**, for the screenshot tests. Its Android image has its own version in
   `app/build.gradle.kts`, with a comment on how to find the right one.
6. **The GitHub Actions versions** in `.github/workflows/`.

Also check that the signing key's backup still opens. Without the key, no update can ever be
installed over the current app (see [Releasing](Releasing.md#signing)).

## What Vigil does without, on purpose

No dependency injection library, no navigation library, no separate modules, no "clean
architecture" layers. The app is small enough to follow from `MainActivity` down, and each of those
is one more thing to learn first and keep up to date. Please think twice before adding one.
