# Building and testing

## Build

You need JDK 17 or newer and the Android SDK (platform 35). Then:

```
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # signed if the VIGIL_KEYSTORE variables are set (see Releasing)
```

Or open the folder in Android Studio and press Run.

The debug build has its own id (`io.github.lionblaze55.vigil.debug`) and is called **Vigil (debug)**, so it
sits next to the real app. The release build is smaller, and it's the one people get, so try that one
too before a release.

## Unit tests

```
./gradlew testDebugUnitTest
```

They run on the JVM in a few seconds, with no device and no network:

| Test | Covers |
|---|---|
| `ProtocolTest` | Digest login (checked against RFC 2617's example), G.711, Amcrest event and config parsing, SDP, ONVIF XML |
| `RecordingTest` | The recorder's waits and choice of motion source, SPS picture sizes, H.264 FU-A and STAP-A, AAC packets, RTP clock wrap, the motion gate's pre/post-roll and splitting, the loop budget, the motion grid |
| `RtspIntegrationTest` | A fake camera (`ReplayCamera.kt`) asks for Digest login and plays real RTP captured from ffmpeg (H.264 + AAC and H.265 + G.711). Every frame must come back whole |
| `TalkTest` | Fake cameras with a speaker take the speaker test's beeps over RTSP (G.711 and L16) and HTTP, with Digest login. The decoded audio must match. Also refusals, and G.711 against ffmpeg |
| `PlaybackRulesTest` | What happens to the stream on leaving, coming back, reconnecting and a missing picture. Most past bugs were here |
| `SettingsTest` | Settings and cameras saved by version 0.1.5 still load, and a password is never wiped by a failed read |
| `TalkControlTest` | Muting and unmuting around talk, refusals, and an old session's error arriving late |
| `PictureZoomTest` | Zoom limits and keeping the picture inside its window |
| `LogTest` | Logins are taken out of the log, and it doesn't grow forever |
| `UiLogicTest` | Fit/fill/stretch sizes, joystick directions, the updater's version comparison and release notes |

`RtspIntegrationTest` also writes the rebuilt video to `app/build/rtsp-test/`; `ffprobe` on
those files should report 75 frames at 1280 × 720.

## Code style

```
./gradlew styleCheck    # lists problems; the Build job runs this too
./gradlew styleFix      # fixes most of them
```

[ktlint](https://pinterest.github.io/ktlint/) does the checking, with its few settings in
`.editorconfig`. Android Studio reads the same file.

## The docs check

```
python3 site/check_docs.py
```

It fails if this wiki no longer matches the code: a broken link, a file or function that doesn't exist
any more, a file missing from the [code map](Architecture.md), or a setting missing from
[Settings](Settings.md). The **Build** job runs it too.

## Tests with a simulated phone

These need [Robolectric](https://robolectric.org), which downloads a lot the first time, so they only run
with `-Pscreens`. They live in `app/src/screens/`.

| Test | Covers |
|---|---|
| `LiveServiceTest` | The real service and player against a fake camera. Sound must come back after the camera goes quiet, disappears, or restarts its clock. Takes two minutes |
| `CameraRecorderTest` | A whole recording: connect, write a clip, finish it when the camera hangs up |
| `ScreenshotTest` | Draws every screen (next section) |

```
./gradlew testDebugUnitTest -Pscreens --tests '*LiveServiceTest*'
```

The **Screenshots** job on GitHub runs them all on every push that changes the app.

## Screenshot tests

`app/src/screens/` renders each screen with Robolectric into `app/build/screens/*.png`, with
still pictures standing in for live video:

```
./gradlew testDebugUnitTest -Pscreens --tests '*ScreenshotTest*'
```

The **Screenshots** workflow runs them on every push and publishes the PNGs to the
`screenshots` branch. The website's images are WebP copies of those (see [Releasing](Releasing.md)).

Look at the pictures after changing a screen. They're also the quickest way to see all of them.

## Testing with a real camera

Things the tests can't cover: playback, talk and recording on a real phone. The phone check, after
changes and before a release:

1. Add the camera and run Test connection.
2. Open the live view, pan, zoom. Press Home and come back. Turn the screen off and on. The picture
   should return each time.
3. Switch to Listen and lock the phone for a few minutes.
4. Talk, and listen near the camera.
5. Turn on Record, walk past the camera, and check the clip in Clips plays with sound.
