# Live view

Tap a camera to open it. The picture fills the screen and the controls float on top of it.
Tap the picture to hide them and see the whole view; tap again to bring them back.

![Live view](../site/assets/shots/live.webp)

## Top bar

- **Left:** back, the camera's name and its status: `LIVE`, `CONNECTING` or `RETRYING` for the
  stream; `ARMED` when motion recording is on, `REC` while a clip is being written,
  `REC OFFLINE` if the recorder can't reach the camera; `MOTION` while there's movement.
- **Right:** mute, fit and shape, camera settings (live quality, night vision, privacy mode,
  edit), and rotate to landscape.

## Control strip

The bar along the bottom, the same in portrait and landscape:

| Button | What it does |
|---|---|
| Snapshot | Saves the picture as it is on screen to Pictures/Vigil |
| Listen | Sound only. See [Listening and talk](Listening-and-talk.md) |
| Talk (raised, centre) | Talk through the camera's speaker |
| Record | Turns motion recording on or off for this camera |
| Move | Opens the pan/tilt panel (Zoom on cameras without a motor) |

## Move panel

Tap **Move** to open it above the strip, and again to close it. It holds:

- **Positions 1 to 4:** tap to go there, hold to save the current view as that number.
- **The pad:** drag, or press near its edge, and the camera turns that way in one of eight
  directions. Let go and it stops. Speed is in Settings › Live view › Pan/tilt speed.
- **Zoom + / −:** cameras with a zoom lens move the lens while you hold. Cameras without one
  (like the IP4M-1041B) zoom the picture digitally, 1.5× per tap up to 6×.

## Gestures

Pinch to zoom, drag to look around (when zoomed, or when Fill has cropped the picture),
double-tap to zoom to 2.5× or back. A pill at the top shows the zoom level.

Each camera remembers its zoom and where you moved the picture, so it opens the same way next
time, even after closing Vigil or restarting the phone. Double-tap to go back to the whole picture.

## Fit and shape

Each camera remembers its own setting. Change it from the rectangle button on the picture or in
the Camera sheet.

- **Shape** is the shape of the video window. **Full screen** (the default) uses the whole
  screen. **Camera's shape**, 16:9, 4:3, 1:1 and 3:4 put a window of that shape at the top, with
  the controls below it over a dark background. In landscape the window is always the whole screen.
- **Fit** is how the picture fills the window when the shapes differ:
  - **Fit** shows the whole picture with black bars,
  - **Fill (crop)** fills the window and trims the edges,
  - **Stretch** fills the window and squashes the picture to fit.

The default is **Full screen** with **Fill**, so the camera covers the screen even with the phone
upright; drag to see the cropped sides. For the whole picture at once, choose **Fit**, or Shape
**Camera's shape**. Stretch helps if a camera reports the wrong shape.

## Landscape

Rotate the phone or tap the rotate button. The picture fills the screen with the same top bar
and control strip, and the controls fade after four seconds. Back (or the exit button) returns to
portrait.

## Opening a camera when Vigil starts

Settings › Start-up › **Open on start** picks a camera to open straight away, and **Open it**
chooses watching or listening. You can also switch on **Open when Vigil starts** on a camera's
edit page.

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
