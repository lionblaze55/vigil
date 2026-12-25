# Vigil wiki

Vigil is a free, open-source Android app for watching, listening to and talking through your own
IP cameras over your home network. It works with any camera that streams RTSP. Amcrest and
Dahua cameras get the full feature set, including talk. ONVIF pan, tilt and zoom is experimental.

## Using Vigil

- [Getting started](Getting-started.md): install, find your camera's address, add it.
- [Other cameras](Other-cameras.md): ONVIF and RTSP cameras from any brand, and their stream addresses.
- [Amcrest IP4M-1041B](Amcrest-IP4M-1041B.md): the most complete example, with the camera settings worth checking.
- [Live view](Live-view.md): the controls, zoom, fit and shape, full screen and picture-in-picture.
- [Listening and talk](Listening-and-talk.md): sound only with the screen off, and two-way talk.
- [Motion recording](Motion-recording.md): how the loop works and what every setting does.
- [Troubleshooting](Troubleshooting.md): no picture, no sound, recording stops, talk fails.

## Working on Vigil

- [Developer guide](Developer-guide.md): adding a setting or a camera brand, tracking down a black picture, yearly upkeep.
- [Architecture](Architecture.md): how the code is laid out and how a frame gets from the camera to a clip.
- [Building and testing](Building-and-testing.md): building the APK, the tests and the screenshot tests.
- [Releasing](Releasing.md): versions, signing, the built-in updater and this website.

## At a glance

| | Amcrest / Dahua | ONVIF (experimental) | RTSP |
|---|---|---|---|
| Watch and listen | Yes | Yes | Yes |
| Listen with the screen off | Yes | Yes | Yes |
| Motion recording | Camera's motion alerts, or on the phone | On the phone | On the phone |
| Two-way talk | Yes | No | No |
| Pan and tilt | Yes | Yes | No |
| Lens zoom | If the camera has one | Yes | No |
| Saved positions | 4 | No | No |
| Night vision, privacy mode | Yes | No | No |

Pinch-to-zoom on the picture works on every camera.

Vigil isn't made by or affiliated with any camera maker. Brand names are only used to say which
cameras it works with.
