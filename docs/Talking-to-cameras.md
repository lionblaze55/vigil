# Talking to cameras

What goes over the network between Vigil and a camera, and how to try it yourself. Words you don't
know are in the [Glossary](Glossary.md).

| What | How | In the code |
|---|---|---|
| Picture and sound | RTSP | ExoPlayer for watching, `record/RtspClient.kt` for recording |
| Talk | RTSP, or HTTP on older cameras | `camera/TalkSinks.kt` |
| Controls of Amcrest and Dahua cameras | HTTP, their own API | `camera/AmcrestDriver.kt` |
| Controls of other cameras | ONVIF, which is XML over HTTP | `camera/OnvifDriver.kt` |

## Trying commands

You can do almost everything Vigil does from a computer on the same network. If something doesn't work
in the app, this tells you whether it's the app or the camera.

**Look at the stream** in [VLC](https://www.videolan.org) (Media › Open Network Stream), or ask what's in
it with `ffprobe`, which comes with [ffmpeg](https://ffmpeg.org):

```
ffprobe -rtsp_transport tcp "rtsp://admin:PASSWORD@192.168.1.50:554/cam/realmonitor?channel=1&subtype=0"
```

If the password has characters like `@`, `:` or `/`, they need to be written as `%40`, `%3A` and `%2F` in an
address. `CameraConfig.rtspUrl` does that for you in the app.

**Send a command** with `curl`. Cameras want Digest login, and `-g` stops curl from trying to understand
square brackets:

```
curl -g --digest -u admin:PASSWORD "http://192.168.1.50/cgi-bin/magicBox.cgi?action=getDeviceType"
```

A wrong password a few times in a row locks many cameras for half an hour.

## RTSP, step by step

RTSP looks like HTTP: a request with some headers, and an answer with a number. This is what
`RtspClient` sends:

| Request | What it's for |
|---|---|
| `DESCRIBE` | "What do you have?" The answer is a list of tracks, in a format called SDP |
| `SETUP`, once per track | "I want this one, over this same connection" |
| `PLAY` | The packets start coming |
| `GET_PARAMETER`, every 30 seconds | "I'm still here." Without it, cameras hang up after a minute |
| `TEARDOWN` | Goodbye |

The first request gets a `401` with a puzzle in it. The answer to the puzzle proves you know the password
without sending it. That's Digest login, in `net/DigestAuth.kt`.

An SDP looks like this, shortened:

```
m=video 0 RTP/AVP 96
a=rtpmap:96 H264/90000
a=control:trackID=0
m=audio 0 RTP/AVP 97
a=rtpmap:97 MPEG4-GENERIC/16000/1
a=control:trackID=1
```

Two tracks: H.264 video, and AAC sound at 16,000 samples a second. The numbers after the slash are the
track's clock, which the time stamps in its packets count in.

After `PLAY`, everything comes over the same connection, mixed together. Each packet has a `$` in front, a
channel number that says which track it belongs to, and its length. A whole picture doesn't fit in one
packet, so `record/Depacketizers.kt` puts them back together. The comments there name the exact standard for
each format.

## Talk

Normal RTSP only goes from the camera to you. Cameras with a speaker have an extra audio track in the
other direction, called a **backchannel**. It's only listed if you ask for it, with this header in every
request:

```
Require: www.onvif.org/ver20/backchannel
```

The track is marked `a=sendonly`, and lists the sound formats the speaker takes. Vigil picks one, sets up
only that track, and sends packets instead of receiving them.

On Amcrest and Dahua cameras, `CameraConfig.talkUrl` adds `&unicast=true&proto=Onvif` to the stream address,
because they list more formats that way.

The HTTP way is one long upload to `audio.cgi`. Some cameras accept it, say everything is fine, and stay
silent. That's why it's only tried last, and why there's a speaker test.

## Amcrest and Dahua commands

Every address starts with `http://CAMERA/cgi-bin/`. These are all the ones Vigil uses:

| Address | What it does |
|---|---|
| `magicBox.cgi?action=getDeviceType` | The model |
| `magicBox.cgi?action=getSoftwareVersion` | The firmware version |
| `ptz.cgi?action=start&channel=0&code=Up&arg1=0&arg2=4&arg3=0` | Turns up at speed 4, until the same with `action=stop` |
| `ptz.cgi?action=start&channel=0&code=GotoPreset&arg1=0&arg2=1&arg3=0` | Goes to position 1. `SetPreset` saves it |
| `ptz.cgi?action=getCurrentProtocolCaps&channel=0` | What the motor can do |
| `snapshot.cgi?channel=1` | A picture |
| `eventManager.cgi?action=attach&codes=[VideoMotion]&heartbeat=5` | Stays open, and sends a line when motion starts or stops |
| `audio.cgi?action=postAudio&httptype=singlepart&channel=1` | Talk, the older way |
| `configManager.cgi?action=getConfig&name=Encode` | Reads a group of settings |
| `configManager.cgi?action=setConfig&Encode[0].MainFormat[0].AudioEnable=true` | Changes one |

The directions are `Up`, `Down`, `Left`, `Right`, `LeftUp`, `RightUp`, `LeftDown` and `RightDown`. A camera with a
zoom lens also takes `ZoomTele` and `ZoomWide`.

The groups of settings Vigil touches:

| Setting | What it is |
|---|---|
| `VideoInOptions[0].DayNightColor` | Night vision: 0 off, 1 automatic, 2 always on |
| `LeLensMask[0].Enable` | Privacy mode |
| `Encode[0].MainFormat[0].AudioEnable` | The camera's microphone, for the main stream. `ExtraFormat` is the light one |

Channels count from 0 in `ptz.cgi` and in settings, and from 1 everywhere else. Yes, really.

To find the name of another setting, read a group before and after changing it on the camera's own web
page, and compare. Useful groups are `Lighting`, `MotionDetect`, `VideoColor` and `AudioOutputVolume`.

## ONVIF

ONVIF is a standard most brands follow. Commands are XML, sent to addresses the camera tells you. Vigil
asks `GetCapabilities` for the addresses and `GetProfiles` for a profile, and then uses `ContinuousMove`, `Stop`
and `GetSnapshotUri`.

Each request carries a login that includes the time, so a camera with a wrong clock says no.

[ONVIF Device Manager](https://sourceforge.net/projects/onvifdm/) (Windows, free) shows what a camera
supports. If it can turn the camera and Vigil can't, the problem is in `camera/OnvifDriver.kt`.

This part of Vigil was written from the standard and hasn't been tried on a real camera yet.
