# How it works

What happens inside Vigil when you do something. Each story names the files in the order they come
into play, so you can follow along in the code.

## Two separate paths

A camera sends its picture and sound as a stream. Vigil can open that stream twice, for two
different jobs:

```
          ┌── watching and listening ──▶ LiveService (ExoPlayer) ──▶ screen and speaker
camera ───┤
          └── recording ──▶ RecorderService ──▶ .mp4 files
```

They don't know about each other, so recording carries on when you close the live view, and a
problem in one doesn't stop the other. Cameras are happy to serve several viewers at once.

Everything else (turning the camera, talking, night vision) goes to the camera as separate commands,
through its **driver**.

## Opening a camera

1. You tap a camera in `ui/HomeScreen.kt`. `MainActivity.kt` puts `Screen.Live` on its list of screens,
   which shows `ui/LiveScreen.kt`.
2. `PlayWhileOpen` in `ui/LivePlayback.kt` asks `ui/LivePlayer.kt` to play the camera.
3. `LivePlayer` gets the stream address from `CameraConfig.rtspUrl` in `data/Camera.kt` and passes it to
   `live/LiveService.kt`. That's a background service, so playing can go on without the screen.
4. ExoPlayer, the player inside the service, connects and decodes the stream.
5. The live screen has a `TextureView` for the picture. `LivePlayer.attach` hands it straight to ExoPlayer.
6. `LiveState` (in `live/LiveService.kt`) says how it's going: connecting, live, reconnecting. The
   screens watch it to show the right status.
7. `KeepPictureShowing` waits for the first frame. If the stream is live but nothing has been drawn for
   five seconds, it starts the stream over.

## Leaving the app

When you press Home or the screen goes off, `PlayWhileOpen` asks `PlaybackRules.onLeave` what to do.
The answer depends on the **When you leave the app** setting: stop, or switch the picture off and keep
the sound. Coming back asks `PlaybackRules.onReturn`.

Picture-in-picture is decided a moment earlier, in `MainActivity.onUserLeaveHint`.

## Listening all night

Android likes to put phones to sleep, and a sleeping phone hears nothing. Three things keep Vigil
going:

- **A foreground service.** `LiveService` shows a notification, and in return Android leaves it running
  and lets it use the network.
- **Two locks**, held by `live/StreamKeeper.kt`: one keeps the processor awake, one keeps Wi-Fi awake.
- **Starting over when the stream is lost.** `StreamKeeper` watches the player and restarts it after a
  failure, when the stream just ends, when connecting takes too long, and when no sound has come out
  for a while.

The delicate moment is right after losing the camera. Android and the player library both see "nothing
is playing" and want to take the service, the notification and the locks away, and then nothing is left
to reconnect. So `StreamKeeper` keeps the locks, and `LiveService.onUpdateNotification` puts up a
"Reconnecting" notification instead of letting it go.

## Pressing Talk

1. The button in `ui/LiveControls.kt` reports the press. The live screen asks for the microphone
   permission if needed (`ui/Permissions.kt`).
2. `ui/TalkControl.kt` mutes the camera's sound and starts a `TalkSession` (`live/Talk.kt`).
3. The session asks the driver for a **sink**: something that takes sound and gets it to the camera's
   speaker. `AmcrestDriver.openTalk` tries the RTSP speaker track first and the older HTTP way second.
   Both are in `camera/TalkSinks.kt`.
4. The session reads the microphone in pieces of 40 ms, makes them louder, and gives them to the sink,
   which encodes them and sends them.
5. Letting go stops the session, and `TalkControl` gives the camera its sound back.

## Turning the camera

1. You drag on the pad in `ui/PtzPad.kt`. It works out one of eight directions.
2. `CameraControls.ptz` queues the command. Commands run one after the other, so "stop" can never
   overtake "start", which would leave the camera turning.
3. The driver (`camera/AmcrestDriver.kt` or `camera/OnvifDriver.kt`) sends it as a web request.

## Recording motion

`record/RecorderService.kt` is a second foreground service. It runs one `CameraRecorder` for each camera
that has Record switched on, and that one keeps starting a `RecordingSession`:

```
RtspClient ──packets──▶ VideoDepacketizer ──frames──▶ MotionGate ──▶ ClipWriter ──▶ .mp4
                        SoundTrack                        ▲
                                                          │ motion on / off
                         the camera's alerts, or SoftMotion looking at the picture
```

1. **`RtspClient`** logs in, asks which tracks the camera has, and starts the stream. It gets many
   small packets.
2. **`VideoDepacketizer`** and **`SoundTrack`** glue the packets back into whole pictures and pieces
   of sound. Nothing is decoded: they stay compressed, exactly as the camera made them.
3. **`MotionGate`** decides what gets recorded. It always remembers the last few seconds, so a clip can
   start before the movement did.
4. **`ClipWriter`** puts the frames in an MP4 file.
5. **`ClipLibrary`** gives the file its name and deletes the oldest clips once the loop is full.

Motion comes from the camera itself when it can tell us, or from `SoftMotion`, which compares key
frames on the phone.

A clip has to begin with a **key frame**, a complete picture. The frames after it only say what
changed. Cameras send a key frame every second or two, which is why clips start and split at slightly
uneven times.

## Saving things

- `data/Settings.kt` declares every setting once. `data/Setting.kt` does the loading and saving.
- `data/CameraStore.kt` keeps the cameras as JSON, and `data/Secrets.kt` keeps their passwords, encrypted.
- Each store shows its contents as a `StateFlow`: a value you can watch. When a setting or a camera
  changes, every screen and service watching it finds out by itself. That's how switching Record on in
  the camera list starts the recorder.

## Threads

- Screens and the player live on the main thread. Nothing there may wait for the network.
- Camera commands run in the background, one at a time per camera (`ui/CameraControls.kt`).
- Each recording session reads from its camera on a background thread. The gate is used by several
  threads, so only inside `withGate`.
- Talk has its own thread, because sound has to go out every 40 ms.
