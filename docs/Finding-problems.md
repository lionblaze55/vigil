# Finding problems

Start with the log. It says what Vigil did, what it decided, and what went wrong.

## Reading the log

- **From someone else's phone:** ask them to open Vigil right after it happens and tap
  **Settings › Share log**.
- **From your own phone, live:** in Android Studio, open Logcat and type `tag:Vigil`. Or in a terminal:
  `adb logcat | grep Vigil/`.

A shared log starts with the version, the phone, the cameras, and every setting that isn't on its default.
Read those first. Then look for lines with `W`, which are the ones where something went wrong.

Each line has a tag that tells you which part it's from:

| Tag | Part |
|---|---|
| `App` | Starting up, picture-in-picture, why Android closed Vigil last time |
| `Live` | Watching and listening |
| `Talk` | Talk and the speaker test |
| `Camera` | Commands to the camera, and what it says it can do |
| `Recorder` | Motion recording |
| `Settings` | Settings that were changed |
| `Cameras`, `Secrets` | Loading the camera list and passwords |
| `Updater` | Update checks and downloads |
| `Crash` | The app crashed; the lines below say where |

Names in a crash are the real names from the code, so you can go straight to the file and line.

## Black picture

A healthy start looks like this:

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
| `no picture after 5 s` over and over | Starting over doesn't help either | Same as the line above |

If it was a wrong decision, add the case to `PlaybackRulesTest`, so it can't come back.

## Listening stops overnight

Look at the last lines before it went quiet:

| In the log | What it means | Where to look |
|---|---|---|
| `stream lost`, then `restarting the stream` over and over | The camera or Wi-Fi was away, and Vigil was trying | The error next to it |
| `still playing` every hour, then nothing, and `last closed` at the next start | The phone closed the whole app | The reason in that line; usually battery settings |
| `playing, but no sound for` | The stream stalled without an error, and was restarted | `live/StreamKeeper.kt` if it repeats |
| `pause (another app took over the sound)` | Android gave the speaker to another app | Nothing is broken; pressing play resumes |

`LiveServiceTest` runs the real player against a fake camera that fails in these ways. If you find a
new one, teach the fake camera to do it first, watch the test fail, then fix it.

## Talk is silent

1. Run **Test the camera's speaker** (sliders button on the live screen). It leaves the phone's microphone
   out of it.
2. If you hear beeps, the camera side works. Look at the microphone: `TalkSession` in `live/Talk.kt`.
3. If you don't, look at the `Talk` lines. `connected (RTSP, PCMA 8000 Hz)` means the camera took the
   connection. No error and no sound usually means it wants another format or the other way in:
   change **Talk through** and try again.

## No clips

Look at the `Recorder` lines. A healthy session says `connected, H264 + PCMA`, then `recording, motion from
CAMERA`, then `saved ...` after each clip.

- **`session failed` over and over:** it can't connect. The reason is on the same line.
- **`recording`, but nothing is ever saved:** no motion arrives. If it says `motion from CAMERA`, motion
  detection may be off on the camera itself. Set **Motion from** to **Detect on this phone** to check.
- **`can't open a clip`:** the phone couldn't create the file. Usually it's full.

## A camera command does nothing

Try the same command with `curl` ([Trying commands](Talking-to-cameras.md#trying-commands)). If the camera
ignores it there too, the command is wrong for that model. If it works there, look for `command failed` in the
log.

## Testing without a camera

[MediaMTX](https://github.com/bluenviron/mediamtx) and [ffmpeg](https://ffmpeg.org) turn any video file into
a camera. Start MediaMTX on your computer, then:

```
ffmpeg -re -stream_loop -1 -i some-video.mp4 -c copy -f rtsp rtsp://localhost:8554/test
```

In Vigil, add an **RTSP camera** with the address `rtsp://YOUR-COMPUTER:8554/test` (your computer's address on
the network) and an empty username. Stop ffmpeg to see what happens when a camera disappears.

Everything works except the controls and talk. For those there are fake cameras in the tests: `TalkTest`,
`ReplayCamera.kt` and `LiveServiceTest`.

## Looking at saved data

On a debug build:

```
adb shell run-as io.github.lionblaze55.vigil.debug ls shared_prefs files/log
adb shell run-as io.github.lionblaze55.vigil.debug cat shared_prefs/settings.xml
```

To start fresh, clear the app's storage in Android's settings.

## The build is red

| What it says | What to do |
|---|---|
| Lines ending in `(standard:...)` | Code style. Run `./gradlew styleFix`. What it can't fix, it lists |
| `site/check_docs.py` lists something | The wiki no longer matches the code. It says which page and what's wrong |
| `SettingsTest` fails | Your change would lose people's settings. Fix the code, not the test |
| `429` or `Too Many Requests` | The download server is busy. Run the job again later |
| Something about `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | You're installing a build signed with another key over the real app. Use the debug build, which sits next to it |
| It worked yesterday and you changed nothing | Try `./gradlew clean`, then File › Invalidate Caches in Android Studio |

To read a failed job on GitHub, open the **Actions** tab, click the run, then the step with the red cross.

## Finding which change broke it

Every change is its own commit, so git can find the one that did it:

```
git bisect start
git bisect bad                 # what you have now is broken
git bisect good v0.1.7         # the last version that worked
```

Git picks a commit halfway. Try it, say `git bisect good` or `git bisect bad`, and repeat. After a few
rounds it names the commit. `git bisect reset` brings you back.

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
