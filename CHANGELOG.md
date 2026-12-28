# Changelog

## Unreleased
- Fixed: after a few dropouts, motion recording waited a full minute before every new try, even if it
  had worked fine in between.
- Fixed: recording works with cameras that choose their own channel numbers.
- The wiki now has a user guide, with every setting explained, and a developer guide for changing Vigil
  or making your own version of it.

## 0.1.7
- Fixed: listening could stop for good during the night. If the camera or Wi-Fi dropped out for
  about 8 seconds, Vigil took the stream for finished and never reconnected. Now it keeps trying
  until the sound is back or you stop it.
- Vigil keeps the phone awake enough to reconnect with the screen off, and its notification says when
  it's reconnecting.
- It also starts the stream over if connecting hangs, or if it seems to play but no sound comes out.
- The log says when the sound was lost, and why Android closed Vigil if it did.

## 0.1.6
- New: Settings › Share log. It puts what Vigil did lately in a text file you can attach to a bug
  report. Logins are left out, and nothing is sent until you choose where.
- Fixed: a camera's saved password could be erased if Android failed to decrypt it for a moment.
- Fixed: after rotating the phone, dragging a zoomed picture could stop short of its edge or go
  past it.
- ONVIF pan, tilt and zoom is now labelled experimental, because it hasn't been tried on a real
  camera yet.
- Behind the scenes: the live screen's code is split into small tested parts, each setting is
  declared in one place, and there's a developer guide in the wiki.

## 0.1.5
- Talk now uses the camera's RTSP speaker channel, and only falls back to the old HTTP way if the
  camera doesn't have one. Some cameras accept audio over HTTP without an error and never play it.
- New speaker test in Camera settings: plays three beeps through the camera and says how they were
  sent. Next to it, Talk through lets you pick the method yourself.
- Talk says "Connecting…" until your voice is really going out, and now reports it when the camera
  refuses or drops the audio, or when Android is blocking the microphone.
- Your last word isn't cut off any more, and holding the button keeps working if your finger slides
  off it.
- If you had muted the camera yourself, it stays muted after you talk.

## 0.1.4
- Open-source licences screen (Settings › About), with the full Apache 2.0 text for the
  libraries Vigil uses.
- Vigil is now described as an app for any RTSP camera, with ONVIF and Amcrest/Dahua extras,
  in the app, the website, the README and the wiki. Adding a camera starts on the general RTSP
  kind.
- A note that Vigil isn't affiliated with any camera maker, in the app, on the site and in the
  README.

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
