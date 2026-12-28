# Making changes

Step by step, for the changes people make most. The code on this page is complete: you can paste it
in and it works. Icons and other names that show up red need an import; press Alt+Enter on them in
Android Studio (Option+Enter on a Mac).

After any change:

```
./gradlew styleFix testDebugUnitTest
python3 site/check_docs.py
```

## Add a setting

As an example, a setting for how long the buttons stay visible in landscape.

**1. Declare it** in `data/Settings.kt`, in `AppSettings` (or in `RecordSettings` if it's about recording):

```kotlin
/** Seconds before the controls on the live screen fade away in landscape. */
val fadeAfterSec = int("fadeAfterSec", 4)
```

There's `boolean`, `int`, `float`, `text`, and `choice` for a list of options. Loading and saving happen
by themselves.

**2. Show it** in `ui/SettingsScreen.kt`, in the card it belongs in. Here, `LiveViewCard`:

```kotlin
Divider()
SliderRow("Hide the buttons after", "In landscape", settings.fadeAfterSec, 2..15) { "$it s" }
```

`SwitchRow` is for on/off and `ChoiceRow` for a list of options.

**3. Use it.** Read it once with `.value`, or in a screen with `asState()`, which redraws when it
changes. In `ui/LiveScreen.kt`, in `rememberOverlay`, replace `delay(4_000)`:

```kotlin
val settings = (LocalContext.current.applicationContext as VigilApp).settings.app
val seconds by settings.fadeAfterSec.asState()
LaunchedEffect(fades, overlay.shown, overlay.touches) {
    if (fades && overlay.shown) {
        delay(seconds * 1_000L)
        overlay.shown = false
    }
}
```

**4. Describe it** in `docs/Settings.md`. The docs check fails until you do.

The text in quotes (`"fadeAfterSec"`) is what's saved on people's phones. Choose it once and never
change it.

## Add a button to the live screen

The round buttons along the top are in `LiveOverlay`, in `ui/LiveScreen.kt`. This one starts the
stream over:

```kotlin
GlassButton(Icons.Default.Refresh, "Start over") {
    player.reload()
    touched()
}
```

`touched()` keeps the controls from fading away while you're using them. The bar along the bottom is
right below it, and uses `StripButton`. It's full with five buttons, so something would have to go.

If the button does more than one line of work, put that in its own small function or file, the way
`RecordButton` and `ui/Snapshot.kt` do. `LiveScreen.kt` should only say what goes where.

## Add a camera command

Something new the camera can do goes through five small steps. The example is restarting an
Amcrest camera.

**1. Find the command and try it** from your computer first. For Amcrest and Dahua cameras, search for
"Dahua HTTP API" (a PDF), and see [Trying commands](Talking-to-cameras.md#trying-commands).

```
curl --digest -u admin:PASSWORD "http://192.168.1.50/cgi-bin/magicBox.cgi?action=reboot"
```

**2. Add it to the interface** in `camera/CameraDriver.kt`: one line in `Caps`, so the button only shows on
cameras that can do it, and a function that does nothing by default:

```kotlin
val restart: Boolean = false,
```

```kotlin
/** Restarts the camera. It's gone for about a minute. */
fun restart() {}
```

**3. Implement it** in `camera/AmcrestDriver.kt`. Add `restart = true` to its `Caps`, and:

```kotlin
override fun restart() {
    http.get("/cgi-bin/magicBox.cgi?action=reboot")
}
```

Also add the address to the list at the top of that file.

**4. Make it available to the screens** in `ui/CameraControls.kt`. This runs it in the background and shows
an error if it fails:

```kotlin
/** Restarts the camera, then runs [done]. */
fun restart(done: () -> Unit) = run {
    driver.restart()
    withMain(done)
}
```

**5. Add the button.** In `ui/CameraSheet.kt`, before the "Edit camera" row:

```kotlin
if (caps.restart) Row2("Restart the camera", "Takes about a minute", onClick = { controls.restart(onDismiss) })
```

## Add a camera brand

Any camera with an RTSP stream already works for watching, listening and recording. A driver adds its
controls.

**1. Write the driver**, a new file in `camera/`. Only `caps` and `probe` are required. Override the others
your camera can do, and set the matching `Caps` to true:

```kotlin
/** Controls for Acme cameras, over their HTTP API. */
class AcmeDriver(cam: CameraConfig) : CameraDriver {
    private val http = CameraHttp(cam.controlHost, cam.httpPort, cam.user, cam.password)

    override val caps = Caps(panTilt = true, snapshot = true)

    override fun probe() = ProbeResult(model = http.get("/api/model").trim(), caps = caps)

    override fun move(dir: PtzDir, speed: Int) {
        http.get("/api/move?x=${dir.x}&y=${dir.y}&speed=$speed")
    }

    override fun stop(dir: PtzDir) {
        http.get("/api/stop")
    }

    override fun snapshot(): ByteArray? = http.getBytes("/api/snapshot.jpg")
}
```

`CameraHttp` does the login. `camera/OnvifDriver.kt` is an example that doesn't use plain web addresses.

**2. Add the kind** to `CameraKind` in `data/Camera.kt`. The text shows on the Add camera screen:

```kotlin
ACME("Acme (experimental)", "Pan, tilt and snapshots"),
```

**3. Connect them** in `driverFor`, at the bottom of `camera/CameraDriver.kt`. It won't build until you do:

```kotlin
CameraKind.ACME -> AcmeDriver(cam)
```

**4. Work out the stream address**, if it's always the same for this brand, so people only have to type
the camera's IP address. That's `isComplete`, `rtspUrl`, `hasSubStream` and `controlHost` in `data/Camera.kt`,
and `AddressFields` in `ui/CameraEditScreen.kt`. Look at what they do for `AMCREST`. If you skip this,
people paste the address themselves, and everything works.

**5. Test it.** Save a few real replies from the camera and test that you read them correctly, the way
`ProtocolTest` does. Then try it on the camera. Leave "(experimental)" in the label until someone has.

**6. Describe it** in `docs/Other-cameras.md` and the table in `docs/Home.md`.

## Add something to each camera

For example, a note that shows on the camera's card. In `data/Camera.kt`:

1. Add the field to `CameraConfig`, with a default: `val note: String = "",`
2. Add `.put("note", note)` to `toJson`.
3. Add `note = o.optString("note"),` to `fromJson`. Cameras saved by older versions don't have it, so it has
   to work without.
4. If it doesn't matter to recording, reset it in `recorderKey`, so changing it doesn't restart a
   recording: `note = ""`.

Then add a `Field` for it in `ui/CameraEditScreen.kt`, and show it where you want it, like in `CameraCard`
in `ui/HomeScreen.kt`.

## Add a screen

1. In `MainActivity.kt`, add it to `Screen`: `data object Help : Screen`.
2. The `when` below now has an error, because it must cover every screen. Add the line:
   `Screen.Help -> HelpScreen(onBack = ::back)`.
3. Write `HelpScreen` in its own file in `ui/`. Copy the first few lines of `SettingsScreen` for the
   background and the back button.
4. Open it from somewhere with `go(Screen.Help)`. `HomeScreen` gets its buttons' actions from
   `MainActivity`, so add one there.

## Change how it looks

- **Colours and text sizes:** `ui/Theme.kt`. Nothing else defines a colour.
- **Cards, rows, pills and round buttons:** `ui/Components.kt`.
- **App icon:** `app/src/main/res/drawable/ic_launcher_foreground.xml` and `ic_launcher_background.xml`.
  In Android Studio, right-click `res`, then New › Image Asset. The small one in the status bar is
  `ic_notification.xml` and has to be plain white.
- **See every screen at once:** the [screenshot tests](Building-and-testing.md#screenshot-tests) draw them all.

## Change the text, or translate it

Vigil's text is in the Kotlin files, next to what it belongs to, in English. That keeps the code easy to
read as long as there's one language.

To add a second one, move the text to `app/src/main/res/values/strings.xml` first. Android Studio does that
one by one: Alt+Enter on a text, then "Extract string resource". Then add a `values-de` folder (or
another language) with the translations. The labels in `data/Settings.kt` and `data/Camera.kt` are part of
enums, so those need a `@StringRes` number instead of a `String`.

## Change how recording works

- **When a clip starts and stops:** `record/MotionGate.kt`. It has no Android code, so you can try ideas
  in `RecordingTest` in seconds.
- **What counts as motion on the phone:** `MotionGrid` in `record/SoftMotion.kt`.
- **A new source of motion**, like a sensor: add it to `MotionSource` in `data/Settings.kt`, decide in
  `RecordingSession.motionSource` when it's used, and start it in `RecordingSession.run`, where the
  camera's alerts are started. It only has to call `withGate { setMotion(true) }`.
- **Where clips go and what they're called:** `record/ClipLibrary.kt`. The start time and length are read back
  from the file name, so if you change the name, keep reading the old ones too, or everybody's clips
  disappear from the list.
- **Another video format:** `VideoDepacketizer` in `record/Depacketizers.kt` turns packets into frames. Add it
  there, in `VideoParams`, and in `RecordingSession.connect`.

## Change what happens when the stream drops

The waiting times and decisions are in `live/PlaybackRules.kt`, one small function each, with a test for
each in `PlaybackRulesTest`. `live/StreamKeeper.kt` carries them out. Run `LiveServiceTest` after touching
either; it lets a fake camera fail in the ways real ones do.

## Send talk in another format

Speakers that take G.711 or uncompressed sound work already. For another one, add its name to `CODECS`
in `camera/TalkSinks.kt` and encode it in `RtspTalkSink.encode`. The name is what the camera calls it; the log
says which ones it offers when none fits.

## Add a library

First check whether it saves more than it costs: each one has to be updated for years. Then:

1. Add it to `dependencies` in `app/build.gradle.kts`.
2. Add it to the list in `ui/Licenses.kt`. Most licences require that.
3. Build a release (`./gradlew assembleRelease`) and try it on a phone. The release build strips out code
   that looks unused, and libraries that look things up by name can break. Exceptions go in
   `app/proguard-rules.pro`.
4. Say what it's for in [Upkeep](Upkeep.md#the-libraries).

## Take something out

Delete its button first, build, then follow the "unused" warnings in Android Studio until none are left.
Leave its saved key alone; an unknown key on someone's phone does no harm.

As an example, app stores usually don't want an app to update itself. To take the updater out:

1. Delete `ui/UpdateDialog.kt`, and the `UpdatePrompt` line in `MainActivity.kt`.
2. In `ui/SettingsScreen.kt`, delete `UpdatesCard` and the two lines that show it.
3. In `update/AppUpdater.kt`, keep only `REPO` and `installedVersion`. The Settings screen and the log use
   them.
4. Delete `checkUpdates` from `data/Settings.kt` and from the list in `SettingsTest`, and the updater's tests
   from `UiLogicTest`.
5. Delete the `REQUEST_INSTALL_PACKAGES` permission from `app/src/main/AndroidManifest.xml`.
