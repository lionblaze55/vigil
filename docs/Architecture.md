# Code map

Vigil is one Android app module, written in Kotlin with Jetpack Compose. The only big library is Media3
(ExoPlayer), which plays the live stream.

This page says where things are. [How it works](How-it-works.md) follows what happens when you use the
app, and [Making changes](Making-changes.md) has the steps for common changes.

## Where to look

| You want to change... | Look in |
|---|---|
| A colour or text size | `ui/Theme.kt` |
| Something on the live screen | `ui/LiveScreen.kt`, then the file for that part |
| A setting | `data/Settings.kt` and `ui/SettingsScreen.kt` |
| What happens when you leave the app, or the stream drops | `live/PlaybackRules.kt` |
| What a camera can do, or a new brand | `camera/` |
| When a clip starts and stops | `record/MotionGate.kt` |
| How many clips are kept, and where | `record/ClipLibrary.kt` |
| The app's name, icon and permissions | `app/src/main/res/`, `app/src/main/AndroidManifest.xml` |
| Library versions, and Vigil's own version number | `app/build.gradle.kts` |

## The app

Indented files belong to the one above them.

```
app/src/main/java/io/github/lionblaze55/vigil/
├── VigilApp.kt             the app itself: owns the stores, makes the notification channels
├── MainActivity.kt         the only activity: the list of screens, start-up, picture-in-picture
├── data/                   what's saved on the phone
│   ├── Camera.kt             one camera: its address, login, stream addresses, fit and shape
│   ├── CameraStore.kt        the list of cameras
│   ├── Settings.kt           every setting, each declared once
│   ├── Setting.kt            how a setting loads, saves and tells the screens
│   ├── Secrets.kt            passwords, encrypted with the Android Keystore
│   └── ViewStore.kt          each camera's zoom and position
├── camera/                 controlling cameras, all behind one interface
│   ├── CameraDriver.kt       the interface, and Caps: what a camera can do
│   ├── AmcrestDriver.kt      Amcrest and Dahua: every control
│   ├── OnvifDriver.kt        ONVIF: pan, tilt, zoom, snapshots (experimental)
│   └── TalkSinks.kt          the two ways to an Amcrest camera's speaker
├── net/                    web requests to cameras
│   ├── CameraHttp.kt         requests, long-lived streams, and the talk upload
│   └── DigestAuth.kt         the login cameras use, for HTTP and RTSP
├── live/                   watching, listening and talking
│   ├── LiveService.kt        the player, in a background service; also LiveState
│   ├── StreamKeeper.kt       restarts a lost stream, and keeps the phone awake meanwhile
│   ├── PlaybackRules.kt      what to do on leaving, returning and reconnecting
│   ├── Talk.kt               microphone to camera speaker, and the speaker test
│   └── G711.kt               the sound format cameras' speakers take
├── record/                 motion recording
│   ├── RecorderService.kt    the background service: one recorder per camera
│   ├── CameraRecorder.kt     keeps one camera recording, session after session
│   ├── RecordingSession.kt   one connection, from login until it breaks
│   ├── RecStatus.kt          what each recorder is doing, for the screens
│   ├── RtspClient.kt         the conversation with the camera
│   ├── Depacketizers.kt      network packets back into whole frames
│   ├── SoundTrack.kt         the camera's sound, as AAC whatever it was
│   ├── SpsParser.kt          finds the picture size in the video
│   ├── MotionGate.kt         decides which frames go in a clip
│   ├── SoftMotion.kt         motion detection on the phone
│   ├── ClipWriter.kt         writes one MP4 file
│   └── ClipLibrary.kt        clip files: names, folders, and the loop
├── log/                    the log behind Settings › Share log
│   ├── AppLog.kt             what the rest of the app calls
│   ├── LogFile.kt            two files that replace each other when full
│   ├── Redact.kt             takes logins out
│   ├── LastExit.kt           why Android closed Vigil last time
│   └── ShareLog.kt           the report's first lines, and the share sheet
├── update/                 the built-in updater
│   └── AppUpdater.kt         asks GitHub, downloads, opens the installer
└── ui/                     the screens
    ├── HomeScreen.kt         the camera list
    ├── LiveScreen.kt         the live screen: puts the parts below together
    ├── LivePlayback.kt         starts the stream, keeps the picture showing
    ├── LivePlayer.kt           the screens' handle on LiveService
    ├── VideoStage.kt           the picture and its gestures
    ├── PictureZoom.kt          digital zoom and its limits
    ├── LiveControls.kt         the buttons on top of the picture
    ├── PtzPad.kt               the pan/tilt pad
    ├── ListeningView.kt        what you see in Listen mode
    ├── CameraSheet.kt          the camera's settings, from the sliders button
    ├── CameraControls.kt       sends commands to the camera, one at a time
    ├── TalkControl.kt          starting and stopping talk
    ├── FullScreen.kt           landscape and the system bars
    ├── Snapshot.kt             the Snapshot button
    ├── CameraEditScreen.kt   adding and editing a camera
    ├── ConnectionTest.kt       its Test connection button
    ├── ClipsScreen.kt        the list of clips
    ├── ClipPlayer.kt           plays one, with share, keep and delete
    ├── SettingsScreen.kt     the settings
    ├── SettingRows.kt          rows that read and save a setting by themselves
    ├── Licenses.kt             the open-source licences
    ├── UpdateDialog.kt       the update popup
    ├── Components.kt         cards, buttons, rows and pills every screen uses
    ├── Permissions.kt        asking for the microphone and notifications
    ├── Theme.kt              every colour and text size
    └── Preview.kt            still pictures instead of video, for the screenshot tests
```

## Around it

```
app/build.gradle.kts         libraries, version number, signing, the style check
app/proguard-rules.pro       what the release build may not strip out
app/src/main/AndroidManifest.xml   permissions (each with its reason) and services
app/src/main/res/            icons, the app's name, the licence text
app/src/debug/               the name of test builds
app/src/test/                tests that run on your computer in seconds
app/src/screens/             tests that need a simulated phone: screenshots, playback, recording
docs/                        this wiki
site/                        the website, and the script that builds it from docs/
tools/                       publishing a release
.github/workflows/           what GitHub does on each push
```

## How the parts talk to each other

- **Screens never talk to a camera directly.** They use `LivePlayer` for the stream, `CameraControls` for
  commands, and `RecorderService.sync` after switching recording on or off.
- **Services never call the screens.** They put what they're doing in `LiveState` and `RecorderState`, and
  the screens watch those.
- **Drivers don't know about screens or services.** They take a `CameraConfig` and talk to that camera.
- **The stores belong to `VigilApp`**, so there's exactly one of each.

## What's on the phone

| Where | What |
|---|---|
| `shared_prefs/settings.xml` | Settings, one line each |
| `shared_prefs/cameras.xml` | The cameras as JSON, without passwords |
| `shared_prefs/secrets.xml` | Passwords, encrypted |
| `shared_prefs/view.xml` | Each camera's zoom and position |
| `files/log/` | The log, two files of at most about 256 KB |
| `cache/updates/`, `cache/logs/` | Downloaded updates, and the log you shared last |
| `Android/data/.../files/Movies/Vigil/` | Clips, a folder per camera |

All but the last are in the app's private folder. On a debug build you can look inside; see
[Looking at saved data](Finding-problems.md#looking-at-saved-data).
