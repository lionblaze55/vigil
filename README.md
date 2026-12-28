# Vigil

Vigil is a free and open-source Android app for your own IP cameras. Watch, listen with the
screen off, talk through the camera, pan and tilt, and keep a loop of motion recordings, all
directly over your home network.

It works with any camera that streams RTSP. Amcrest and Dahua cameras get everything, including
pan and tilt, two-way talk and the camera's own motion alerts. ONVIF cameras can also pan, tilt and
zoom, but that part is experimental: it hasn't been tried on a real camera yet.

No cloud, no account, no ads, no trackers.

**[Website](https://lionblaze55.github.io/vigil/)** ·
**[Download the latest APK](https://github.com/lionblaze55/vigil/releases/latest)** ·
**[Wiki](https://lionblaze55.github.io/vigil/wiki/)** ·
[Changelog](CHANGELOG.md)

<p>
  <img src="site/assets/shots/live.webp" width="220" alt="Live view">
  <img src="site/assets/shots/listen.webp" width="220" alt="Listen mode">
  <img src="site/assets/shots/home.webp" width="220" alt="Camera list">
</p>

Needs Android 8.0 or newer.

## Features

- **Live view:** high or light stream, pinch and double-tap zoom, fit and shape options per
  camera, full screen with controls that fade, and picture-in-picture.
- **Listen:** sound only, keeps playing with the screen off or in another app, with a sound meter.
- **Talk:** tap or hold to talk through the camera's speaker. The camera mutes while you speak.
- **Pan and tilt:** a joystick, four saved positions, and lens zoom on cameras that have one.
- **Motion recording:** a loop of the last hour of motion (or however long you set), overwriting
  the oldest. Before- and after-motion time, clip length, quality, sound, storage cap and the
  motion source are all adjustable. Keep, share or save clips to the gallery.
- **Camera controls:** night vision and privacy mode on Amcrest and Dahua cameras.
- **Works with most cameras:** anything with RTSP can be watched, heard and recorded; Amcrest
  and Dahua cameras get the full set; ONVIF pan, tilt and zoom is experimental.
- **Updates:** checks GitHub for new versions and installs them in a tap. You can turn it off.

## Install

1. Download the APK from [releases](https://github.com/lionblaze55/vigil/releases/latest) on your
   phone and open it.
2. Tap **Add camera**, choose the kind (RTSP, ONVIF, or Amcrest / Dahua), enter the camera's
   address and login, and tap **Test connection**.

See [Getting started](docs/Getting-started.md) for finding the camera's address and setting up
other brands.

## Documentation

The [wiki](https://lionblaze55.github.io/vigil/wiki/) has two parts. It's also in this repository, in
[docs/](docs/).

- **User guide:** [getting started](docs/Getting-started.md), the live view, listening and talk, motion
  recording, every setting, and [troubleshooting](docs/Troubleshooting.md).
- **Developer guide:** [setting up and a first change](docs/Developer-guide.md), how the app works, step by
  step [changes](docs/Making-changes.md), the camera protocols, finding problems, and
  [making your own version](docs/Your-own-version.md).

## Building

```
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Details in [Building and testing](docs/Building-and-testing.md).

## Support

Vigil is free. If it's useful to you, you can support it on
[Ko-fi](https://ko-fi.com/lionblaze55). Bugs and ideas go in
[issues](https://github.com/lionblaze55/vigil/issues).

## License

Vigil is [GPL-3.0](LICENSE). It uses open-source libraries under the Apache 2.0 licence; the
list is in the app under Settings › About › Open-source licences.

Vigil isn't made by or affiliated with any camera maker. Brand names are only used to say which
cameras it works with.
