# Changelog

## 0.1.3
- Fixed the picture staying black after switching apps or turning the screen off and on. Coming
  back from sound only now restarts the stream with video, because the RTSP player doesn't
  reliably resume a video track that was turned off mid-stream.
- Safety net: if the stream says LIVE but no picture has appeared after 5 seconds, Vigil
  restarts it by itself.

## 0.1.2
- Fixed the default camera opening to a black picture (with LIVE showing) at start-up. The
  picture now goes straight to the player instead of through the media session, so it can't be
  lost while the app is still starting.

## 0.1.1
- Each camera remembers its zoom and where you moved the picture, and opens the same way next
  time, even after a restart. Double-tap to go back to the whole picture.
- Fixed a black picture that could appear when Vigil opened straight into the default camera.
  The picture is now re-attached whenever the stream connects or you come back to the app.
- Changing a camera's fit, shape or live quality no longer restarts its motion recording.

## 0.1.0
- First version.
- Live view for Amcrest/Dahua cameras (made for the IP4M-1041B) and any RTSP camera: main or
  light stream, pinch and double-tap zoom, fit (fit, fill, stretch) and shape (auto, 16:9, 4:3,
  1:1, 3:4, 21:9) per camera, full screen with fading controls, and picture-in-picture.
- Listen mode: sound only, keeps playing with the screen off or in other apps, with a sound meter.
- Two-way talk through the camera's speaker, tap or hold to talk, with the camera muted while
  you speak.
- Pan and tilt with a joystick, four saved positions, lens zoom on cameras that have one.
- Night vision and privacy mode for Amcrest/Dahua cameras.
- Motion recording on a loop: keeps the last hour of motion (adjustable) and overwrites the
  oldest. Pre-roll, post-roll, clip length, quality, sound, storage cap and motion source
  (camera alerts, on-phone detection or always) are all adjustable. Clips can be kept, shared or
  saved to the gallery.
- ONVIF pan, tilt and zoom for other brands.
- Built-in updater from GitHub releases, the same as Aquilo's.
