# Amcrest IP4M-1041B

The IP4M-1041B (Amcrest ProHD 4MP indoor pan/tilt, black; the white one is the IP4M-1041W) is the
most complete example of what Vigil can do: everything works with it. Most other Amcrest and
Dahua cameras behave the same way.

| Feature | How Vigil does it |
|---|---|
| Live picture | RTSP, main stream (up to 2688 × 1520, H.264 or H.265) or the light sub stream |
| Sound | The camera's microphone, in the RTSP stream (AAC or G.711) |
| Two-way talk | Your voice over the RTSP speaker channel, or `audio.cgi` over HTTP as a fallback |
| Pan and tilt | `ptz.cgi`, eight directions, speed set in Settings |
| Zoom | The lens is fixed, so zoom is digital: pinch, double-tap or + / − |
| Saved positions | Presets 1 to 4 (`GotoPreset`, `SetPreset`) |
| Motion for recording | The camera's own motion detection, read from `eventManager.cgi` |
| Night vision | `VideoInOptions[0].DayNightColor`: Auto, Always on, Off |
| Privacy mode | `LeLensMask[0].Enable`: turns the lens away and stops the picture |
| Snapshots | From the live picture, saved to Pictures/Vigil |

## Camera settings worth checking

These are set in the camera's web page (`http://<camera address>`) or the Amcrest app:

- **Audio on:** Setup › Camera › Video, "Audio" enabled for the main and sub streams. Vigil's
  Test connection shows whether it's on and can switch it on for you.
- **Audio codec:** AAC sounds better and records directly. G.711A also works; Vigil converts it
  to AAC when recording.
- **Video codec:** H.265 makes smaller clips; H.264 plays on more phones. Both work.
- **Motion detection:** Setup › Event › Video Detection › Motion Detection must be on for the
  camera's motion alerts to reach Vigil. Its sensitivity and zones decide what counts as motion.
  The anti-dither time there is how long the camera waits before saying motion stopped.
- **Time:** set the camera's time and time zone so the date stamp in the picture is right.

## Zoom

This model has no zoom motor. The Amcrest box mentions digital zoom in their app; Vigil does the
same thing on the phone, so zooming doesn't change the camera's view or recordings. The + and −
buttons zoom the picture in steps of 1.5×, up to 6×. Pinch to zoom freely, drag to look around,
double-tap to jump to 2.5× or back.

## Other Amcrest and Dahua models

Most Amcrest, Dahua, Lorex and other Dahua-made cameras use the same API, so the same driver
works. Vigil asks the camera what its motor can do when you open the live view, so cameras with a
zoom lens get lens zoom, and fixed cameras don't show the pan/tilt pad. Doorbells and NVR
channels work for viewing; set the **Channel** field for NVRs.

Vigil isn't made by or affiliated with Amcrest or Dahua. Their names are only used to say which
cameras it works with.
