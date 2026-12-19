# Live view

Tap a camera to open it. The picture takes the top of the screen, and the controls sit
underneath in two cards.

![Live view](../site/assets/shots/live.webp)

## On the picture

- **Top:** back, the camera's name and model, and status. `LIVE` means the stream is playing;
  `RETRYING` means the connection dropped and Vigil is reconnecting. `ARMED` means motion
  recording is on, `REC` that a clip is being written right now, and `MOTION` that motion is happening.
- **Bottom right:** mute, fit and shape (the rectangle), and full screen.
- **Gestures:** pinch to zoom (up to 6×), drag to look around while zoomed, double-tap to zoom to
  2.5× or back to the whole picture. A pill shows the zoom level.

## The dock

| Button | What it does |
|---|---|
| Snapshot | Saves the picture as it is on screen to Pictures/Vigil |
| Listen | Sound only. See [Listening and talk](Listening-and-talk.md) |
| Talk (centre) | Talk through the camera's speaker |
| Record | Turns motion recording on or off for this camera |
| Camera | Live picture quality, fit and shape, night vision, privacy mode, edit |

While recording is on, a line under the dock says what the recorder is doing.

## Pan & tilt

Drag the pad, or press near its edge, and the camera turns that way in one of eight directions.
Let go and it stops. The speed is in Settings › Live view › Pan/tilt speed.

Next to it are the zoom buttons and four saved positions. Tap a number to move there; hold it to
save the current view as that number. Cameras with a zoom lens get "Lens zoom · hold": hold + or −
to move the lens. Cameras without one (like the IP4M-1041B) zoom the picture digitally instead.

## Fit and shape

Each camera remembers its own setting. Change it from the rectangle button on the picture or in
the Camera sheet.

- **Shape** is the shape of the video window: **Auto** follows the camera's picture, or force
  16:9, 4:3, 1:1, 3:4 (tall) or 21:9. In full screen the window is the whole screen.
- **Fit** is how the picture fills the window when the shapes differ:
  - **Fit** shows the whole picture with black bars,
  - **Fill (crop)** fills the window and trims the edges,
  - **Stretch** fills the window and squashes the picture to fit.

Fill is handy in full screen on a long phone, where Fit leaves bars on both sides. Stretch helps
if a camera reports the wrong shape.

## Full screen

Tap the full-screen button or rotate the phone. The picture fills the screen with the dock on
the left and the pan/tilt pad on the right, so each thumb has a job. The controls fade after four
seconds; tap the picture to bring them back. Back (or the exit button) returns to portrait.

## Leaving the app

Settings › Live view › **When you leave the app**:

- **Stop:** the stream stops.
- **Keep listening (audio only):** the picture stops and the sound carries on with a media
  notification. It switches back to the picture when you return.
- **Keep watching in a small window:** picture-in-picture.

If you go back to the camera list while listening, the sound keeps playing and a bar at the
bottom shows which camera is on, with Stop.

## Settings that affect the live view

- **Delay vs smoothness:** the playback buffer. 500 ms is close to real time; raise it if the
  picture stutters on weak Wi-Fi.
- **Stream over TCP:** on by default and the most reliable. UDP can shave a little delay on a
  strong network.
- **Keep the screen on** while watching.
