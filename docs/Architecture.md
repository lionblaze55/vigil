# Architecture

Vigil is one Android module in Kotlin with Jetpack Compose. There's no dependency injection
framework and no navigation library: a small app read top to bottom. To change something, start
with the [Developer guide](Developer-guide.md). The only big dependency is
Media3 (ExoPlayer) for live playback.

```
app/src/main/java/io/github/lionblaze55/vigil/
├── VigilApp.kt          application: owns the stores, creates notification channels
├── MainActivity.kt      screens and a tiny back stack; picture-in-picture
├── data/                what's saved
│   ├── Camera.kt        CameraConfig, stream URLs, fit/shape
│   ├── Settings.kt      every setting, each declared once
│   ├── Setting.kt       how a setting loads, saves and tells the screens
│   ├── CameraStore.kt   the camera list
│   ├── Secrets.kt       passwords, encrypted with the Android Keystore
│   └── ViewStore.kt     each camera's zoom and position
├── log/                 the log behind Settings › Share log
│   ├── AppLog.kt        what the rest of the app calls
│   ├── LogFile.kt       two files that replace each other when full
│   ├── Redact.kt        takes logins out
│   └── ShareLog.kt      the report's header and the share sheet
├── net/                 HTTP to cameras
│   ├── DigestAuth.kt    HTTP Digest login (cameras use it for HTTP and RTSP)
│   └── CameraHttp.kt    GET, long-lived streams, and the HTTP talk upload
├── camera/              camera controls behind one interface
│   ├── CameraDriver.kt  the interface and its capability flags
│   ├── AmcrestDriver.kt Amcrest/Dahua CGI API: PTZ, events, talk, night, privacy
│   ├── TalkSinks.kt     the two ways to the speaker: RTSP backchannel and HTTP
│   └── OnvifDriver.kt   ONVIF SOAP: PTZ and snapshots
├── live/                watching and listening
│   ├── LiveService.kt   MediaSessionService with ExoPlayer (keeps audio going screen-off)
│   ├── StreamKeeper.kt  restarts a lost or stuck stream, and keeps the phone awake meanwhile
│   ├── PlaybackRules.kt what to do on leaving, returning, reconnecting (no Android code)
│   ├── Talk.kt          mic → camera speaker, and the speaker test
│   └── G711.kt          A-law / u-law
├── record/              motion recording
│   ├── RecorderService.kt  foreground service, one CameraRecorder per camera
│   ├── CameraRecorder.kt   one camera's session: connect, read, gate, write
│   ├── RtspClient.kt       minimal RTSP over TCP (DESCRIBE/SETUP/PLAY, interleaved RTP)
│   ├── Depacketizers.kt    RTP → H.264/H.265 frames and AAC frames
│   ├── SpsParser.kt        picture size from the SPS
│   ├── MotionGate.kt       pre-roll, post-roll and clip splitting (no Android code)
│   ├── SoftMotion.kt       on-phone motion detection from key frames
│   ├── ClipWriter.kt       MP4 writing with MediaMuxer; G.711 → AAC
│   └── ClipLibrary.kt      files, names and the loop budget
├── update/AppUpdater.kt    GitHub release check, download, install (shared with Aquilo)
└── ui/                     Compose screens and parts
    ├── LiveScreen.kt       the live screen: puts the parts below together
    ├── LivePlayback.kt     starts the stream, follows leaving and returning, keeps the picture showing
    ├── LivePlayer.kt       the screens' handle on LiveService
    ├── TalkControl.kt      starting and stopping talk, and muting the camera meanwhile
    ├── PictureZoom.kt      digital zoom and its limits
    ├── FullScreen.kt       landscape and the system bars
    ├── CameraControls.kt   sends commands to the camera, one at a time
    ├── VideoStage.kt, LiveControls.kt, ListeningView.kt, CameraSheet.kt   what the live screen draws
    └── ...                 the other screens and shared pieces, one file each
```

## Live view: two paths

Watching and listening go through **ExoPlayer** inside `LiveService`, a Media3
`MediaSessionService`. The screens talk to it through a `MediaController` (`ui/LivePlayer.kt`).
Running playback in a media session is what lets sound continue with the screen off or in another
app, with the standard media notification. Listen mode disables the video track. The video
surface is the one exception: the live screen hands its TextureView straight to the service's
ExoPlayer (`LiveState.player`, same process and thread), because the controller's cross-process
surface hand-off could be lost at start-up and leave a black picture.

Recording doesn't use ExoPlayer, because ExoPlayer can't save streams. `RtspClient` opens a
second RTSP connection and the frames go to disk untouched:

```
camera ──RTSP/TCP──▶ RtspClient ──RTP──▶ Depacketizers ──frames──▶ MotionGate ──▶ ClipWriter ──▶ .mp4
                                                         ▲
             camera events (AmcrestDriver) or SoftMotion ┘  motion on/off
```

Amcrest cameras happily serve several RTSP clients at once, so live view and recording don't get
in each other's way.

## Camera drivers

`CameraDriver` is a plain interface with a `Caps` object saying what the camera can do. The UI
shows only the buttons for capabilities that are true. Commands from the UI run through
`ui/CameraControls.kt` on a single background thread, so a "stop turning" can never overtake the
"start turning" before it.

[Adding a camera brand](Developer-guide.md#adding-a-camera-brand) lists the steps.

## Threads

- Compose on the main thread; StateFlows in the stores and in `LiveState`/`RecorderState` connect
  services and screens (same process).
- Each recorder runs its blocking socket read with `runInterruptible(Dispatchers.IO)`. Cancelling
  closes the socket, which ends the read.
- Talk runs on its own thread for steady 40 ms audio chunks.

## Storage

- `settings` and `cameras` SharedPreferences files (plain, readable with adb), and `secrets` for
  passwords, encrypted with AES-GCM using a key in the Android Keystore.
- Clips in the app's external files folder (see [Motion recording](Motion-recording.md)).
