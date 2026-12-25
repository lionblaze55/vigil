# Getting started

## Install

1. Download the latest APK from the [download page](https://lionblaze55.github.io/vigil/download.html)
   or [GitHub releases](https://github.com/lionblaze55/vigil/releases) on your phone.
2. Open it. Android asks once whether your browser may install apps. Allow it.
3. Open Vigil.

Vigil needs Android 8.0 or newer. It doesn't need Google Play Services.

## Find your camera's address

Vigil connects straight to the camera, so your phone has to be on the same network (or reach it
through a VPN). You need the camera's IP address:

- **Router:** your router's admin page lists connected devices. Look for the camera's brand or
  serial number.
- **The camera maker's app** usually shows it under the device's settings or network info.
- **ONVIF Device Manager** (free, for Windows) finds ONVIF cameras on the network.

If the camera is plugged in with a network cable, use that **wired** address. It's steadier than
Wi-Fi. It's a good idea to give the camera a fixed address (a DHCP reservation in your router),
so it doesn't change after a power cut.

## Add the camera

1. Tap **Add camera**.
2. Choose the kind:
   - **RTSP camera** for anything with an RTSP stream. You paste its stream address
     ([Other cameras](Other-cameras.md) lists the usual ones by brand).
   - **ONVIF camera** for most brands, if you want to try pan, tilt and zoom too (experimental).
   - **Amcrest / Dahua** for those cameras and other Dahua-made models. Only the IP address is
     needed, and you get every feature.
3. Enter a name, the address, the username (often `admin`) and the camera's password. For
   Amcrest / Dahua the ports default to 80 (HTTP) and 554 (RTSP).
4. Tap **Test connection**. Vigil logs in and shows the model, firmware, the video codec and
   whether the camera's sound is on. If the sound is off, tap **Turn the camera's sound on**.
5. Tap **Save**.

The password is encrypted on your phone with a key that never leaves it. Vigil only talks to the
camera on your network and never uploads anything.

## Next

- Tap the camera to open the [live view](Live-view.md). To have it open by itself when Vigil starts,
  switch on **Open when Vigil starts** on its edit page.
- Tap **Listen** on its card to hear the room with the screen off ([Listening and talk](Listening-and-talk.md)).
- Tap **Record motion** to start the [motion loop](Motion-recording.md).
