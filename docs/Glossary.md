# Glossary

The words you'll meet in Vigil's code and in camera manuals.

## Cameras and streams

**RTSP**: the way cameras offer a live stream. You ask what they have, choose, and press play. Port 554.

**RTP**: the small packets the picture and sound travel in, once RTSP has started them. Each has a number
and a time.

**RTCP**: reports about the RTP packets. Vigil skips them.

**SDP**: the text a camera sends to describe its tracks: which formats, at which address.

**Interleaved**: RTP packets sent over the same connection as the RTSP requests, instead of separately. It's
what "RTSP over TCP" means.

**TCP and UDP**: two ways to send packets. TCP makes sure everything arrives, in order. UDP is a little
quicker, and loses some.

**Main stream, sub stream**: most cameras offer the same picture twice, full size and small. Vigil calls
them High and Light.

**Channel**: which camera, on a box that several cameras are connected to. 1 on a single camera. It's also the
number in front of each interleaved packet, which is something else.

**NVR**: a box that records several cameras.

**ONVIF**: a standard for controlling cameras of any brand.

**CGI**: the web addresses Amcrest and Dahua cameras take commands on, like `ptz.cgi`.

**PTZ**: pan, tilt, zoom. Turning left and right, up and down, and moving the lens.

**Preset**: a saved position to turn back to.

**Backchannel**: the audio track that goes to the camera instead of from it. It's how you talk through the
speaker.

**Digest login**: proving you know the password without sending it. The camera sends a random number (a
*nonce*), and you send back a calculation made from both.

## Video and sound

**Codec**: a way to compress video or sound. Both sides need to know it.

**H.264 and H.265**: the two video codecs cameras use. H.265 (also HEVC) makes smaller files, and older
phones struggle with it.

**AAC**: a good codec for sound. MP4 files hold it.

**G.711**: the old telephone codec, simple and a bit tinny. It comes as **A-law** (PCMA) and **u-law** (PCMU).

**PCM, L16**: sound that isn't compressed: just the samples, 16 bits each.

**Sample rate**: how many times a second the sound is measured. 8,000 for telephone quality, 16,000 and up
for better.

**Frame**: one picture of the video.

**Key frame**: a frame that's a complete picture. Also called an I-frame or IDR. Playing can only start
at one.

**P-frame**: a frame that only says what changed since the last one. Useless without its key frame.

**B-frame**: a frame that also looks at the one after it. Cameras rarely use them.

**GOP**: a key frame and everything that depends on it.

**NAL unit**: a piece of an H.264 or H.265 stream. A frame is one or more of them.

**SPS, PPS, VPS**: small NAL units that describe the video, such as its size. A decoder needs them before the
first frame.

**Depacketizer**: the code that turns RTP packets back into NAL units and frames.

**Timestamp wrap**: RTP time stamps count up to about four billion and then start again at 0. At 90,000 a
second that's every 13 hours.

**Muxer**: what puts video and sound together in one file.

## In Vigil

**Driver**: the code that controls one brand of camera (`CameraDriver`).

**Caps**: what a camera can do, short for capabilities. A button only shows if its cap is true.

**Probe**: asking a camera for its model and what it can do.

**Pre-roll, post-roll**: the seconds before and after the motion that a clip includes.

**The gate**: `MotionGate`, which decides what gets recorded.

**The loop**: the clips Vigil keeps. When it's full, the oldest go.

**Session**: one connection from start to end. There are recording sessions and talk sessions. Media3 also has a
**media session**, which is how Android knows Vigil is playing something.

**Sink**: something you pour data into. A `TalkSink` takes your voice, a `ClipSink` takes frames.

**Safety net**: code that notices something is stuck and starts it over.

## Android

**Activity**: what's on the screen. Vigil has one.

**Compose**: the way Vigil draws its screens. Functions marked `@Composable` describe what to show, and run
again when something changes.

**State, StateFlow**: a value that can be watched. Screens redraw when it changes.

**Coroutine**: work that can wait without blocking anything. `launch` starts one.

**Foreground service**: work that goes on without a screen. Android demands a notification in return.

**Wake lock, Wi-Fi lock**: a request to keep the processor or Wi-Fi awake.

**Doze**: the deep sleep Android puts a phone in when it's lying still.

**ExoPlayer, Media3**: Google's video player, and the library it's part of.

**Surface, TextureView**: the place on the screen a video is drawn into.

**Picture-in-picture (PiP)**: the small window that stays when you leave the app.

**APK**: the file an Android app is installed from.

**Gradle**: the tool that builds the app.

**R8, ProGuard**: the step that makes the release build smaller by leaving out unused code.

**Keystore**: two things. The file with the key that signs releases, and Android's safe for secret keys,
where Vigil keeps the one for passwords.
