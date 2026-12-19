# Vigil wiki

Vigil is a free, open-source Android app for watching, listening to and talking through your own
IP cameras over your home network. It was built for the **Amcrest IP4M-1041B** and supports the
full feature set of Amcrest and Dahua cameras. It also works with any camera that streams RTSP.

## Using Vigil

- [Getting started](Getting-started.md): install, find your camera's address, add it.
- [Amcrest IP4M-1041B](Amcrest-IP4M-1041B.md): what works on this model and the camera settings worth checking.
- [Other cameras](Other-cameras.md): ONVIF and plain RTSP cameras, and their stream addresses.
- [Live view](Live-view.md): the controls, zoom, fit and shape, full screen and picture-in-picture.
- [Listening and talk](Listening-and-talk.md): sound only with the screen off, and two-way talk.
- [Motion recording](Motion-recording.md): how the loop works and what every setting does.
- [Troubleshooting](Troubleshooting.md): no picture, no sound, recording stops, talk fails.

## Working on Vigil

- [Architecture](Architecture.md): how the code is laid out and how a frame gets from the camera to a clip.
- [Building and testing](Building-and-testing.md): building the APK, the tests and the screenshot tests.
- [Releasing](Releasing.md): versions, signing, the built-in updater and this website.

## At a glance

| | Amcrest / Dahua | ONVIF | Other RTSP |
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
