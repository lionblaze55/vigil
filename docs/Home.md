# Vigil wiki

Vigil is a free, open-source Android app for watching, listening to and talking through your own
IP cameras over your home network. It works with any camera that streams RTSP. Amcrest and
Dahua cameras get the full feature set, including talk. ONVIF pan, tilt and zoom is experimental.

The wiki has two parts: one for using Vigil, and one for changing it.

## User guide

Start with **Getting started**. The rest is there when you need it.

- [Getting started](Getting-started.md): install, find your camera's address, add it.
- [Live view](Live-view.md): the controls, zoom, fit and shape, full screen and picture-in-picture.
- [Listening and talk](Listening-and-talk.md): sound only with the screen off, and two-way talk.
- [Motion recording](Motion-recording.md): how the loop works, and keeping or sharing clips.
- [Settings](Settings.md): what every setting does.
- [Amcrest IP4M-1041B](Amcrest-IP4M-1041B.md): the most complete example, with the camera settings worth checking.
- [Other cameras](Other-cameras.md): ONVIF and RTSP cameras from any brand, and their stream addresses.
- [Updates and your data](Updates-and-data.md): updating, what's stored where, moving to a new phone.
- [Troubleshooting](Troubleshooting.md): no picture, no sound, listening stops, talk fails.

## Developer guide

Everything you need to fix, change or extend Vigil on your own, or to make your own version of it.
It assumes some Kotlin and no knowledge of cameras. Read the first three in order.

- [Start here](Developer-guide.md): set up, make a first change, and the few rules worth knowing.
- [Code map](Architecture.md): what every file is for.
- [How it works](How-it-works.md): what happens when you open a camera, listen, talk or record.
- [Making changes](Making-changes.md): step by step, from a new setting to a new camera brand.
- [Talking to cameras](Talking-to-cameras.md): the protocols and every camera command Vigil uses.
- [Finding problems](Finding-problems.md): reading the log, black pictures, silence, broken builds.
- [Building and testing](Building-and-testing.md): the build, and what each test covers.
- [Releasing](Releasing.md): versions, signing, the updater and this website.
- [Upkeep](Upkeep.md): what to update once a year, and what each library is for.
- [Your own version](Your-own-version.md): a fork with its own name, key and updates.
- [Glossary](Glossary.md): RTSP, SPS, backchannel and the other jargon, in plain words.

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
