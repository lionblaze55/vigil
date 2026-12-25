# Other cameras

Vigil works with any camera that streams RTSP. Two kinds:

- **ONVIF camera:** most brands (Reolink, Hikvision, TP-Link Tapo/VIGI, Annke, Hanwha and so on).
  You get the stream plus pan, tilt and lens zoom through ONVIF, if the camera has a motor.
  This is experimental (see [ONVIF](#onvif)).
- **Other RTSP camera:** anything else. You get watching, listening and motion recording (with
  motion detected on the phone).

Two-way talk isn't standardised across brands, so it's only available for Amcrest / Dahua.

## Stream addresses

You paste the camera's RTSP address. Leave the login out of it; Vigil adds the username and
password from the form. Some common ones (check your camera's manual, they vary by model):

| Brand | Main stream | Sub stream |
|---|---|---|
| Amcrest / Dahua / Lorex | `rtsp://IP:554/cam/realmonitor?channel=1&subtype=0` | `...&subtype=1` |
| Hikvision / Annke | `rtsp://IP:554/Streaming/Channels/101` | `.../102` |
| Reolink | `rtsp://IP:554/h264Preview_01_main` | `rtsp://IP:554/h264Preview_01_sub` |
| TP-Link Tapo | `rtsp://IP:554/stream1` | `rtsp://IP:554/stream2` |
| Wyze (RTSP firmware) | `rtsp://IP/live` | |

The sub stream is optional. If you add it, the live view can switch to it and recording can use
it for much smaller clips.

## ONVIF

ONVIF support is experimental. It's written from the ONVIF specification, but nobody has reported
trying it on a real camera yet, so pan, tilt and zoom may not work on yours. Watching, listening
and recording don't depend on it. If you try it, please
[say how it went](https://github.com/lionblaze55/vigil/issues), with your camera's model.

The ONVIF port is usually 80, but some brands use 8000, 8080 or 2020 (Tapo). ONVIF logins are
time-sensitive: if the camera's clock is far off, it refuses the login. Setting the camera's time
(or turning on NTP) fixes that. Some cameras need ONVIF switched on, or an ONVIF user created, in
their own app first.

## Video formats

Live view plays whatever the phone can decode: H.264 everywhere, H.265 on most phones from the
last several years. Recording works with H.264 and H.265. MJPEG streams can be watched but not
recorded.
