# Listening and talk

## Listening with the screen off

Tap **Listen** on the live screen or on a camera's card. The picture stops and a calm screen
shows rings that move with the room's sound, so you can see it's still listening. Lock the phone
or switch apps and the sound keeps playing.

This works like a music app: Vigil runs a media session with a notification you can pause or stop
from. Android keeps it running with the screen off. The video isn't decoded while listening,
which keeps battery use low.

### Listening all night

If the camera or the Wi-Fi drops out, Vigil keeps trying (after 1, 2, 4… up to 15 seconds) until the
sound is back or you stop it. It also starts the stream over if the sound stops without an error.
While it's reconnecting, its notification says "Lost the camera. Reconnecting…".

Vigil doesn't make a noise when the connection is lost, so please don't rely on it as the only
monitor for someone who needs watching.

For a whole night, plug the phone in and turn off battery limits for Vigil:
Settings › Recording › Run without battery limits.

Tips:

- Turn the phone's media volume up; the camera's microphone is quiet.
- Some phones are aggressive about background apps. If listening stops after a while, see
  [Troubleshooting](Troubleshooting.md#listening-stops-with-the-screen-off).

## Talk

Talk sends your voice to the camera's speaker. It's for Amcrest and Dahua cameras.

- **Tap to talk:** tap the mic once to start and again to stop (the default).
- **Hold to talk:** Settings › Talk › Hold to talk. Hold the button like a walkie-talkie.

While you talk, a ring around the button follows your voice. The camera's sound is muted at the
same time (Settings › Talk › Mute the camera while talking) so you don't hear yourself echo back
a moment later. **Voice volume** boosts your voice if it's too quiet through the camera.

The first time, Android asks for the microphone. Vigil only uses it while Talk is on.

Wait for the label to change from "Connecting…" before you speak; it usually takes under a second.

### Testing the speaker

Open **Camera settings** (the sliders button on the live screen) and tap **Test the camera's
speaker**. It plays three beeps through the camera without using your phone's microphone, and shows
how the sound was sent.

- **You hear the beeps:** the camera side works. If your voice still doesn't come through, check the
  phone's microphone permission and **Voice volume**.
- **You don't hear them:** change **Talk through**, just below, and test again.

### How it works

The phone records with Android's call-style echo cancelling and noise reduction and sends 40 ms
pieces to the camera. There are two ways in:

- **RTSP speaker channel:** Vigil opens a second RTSP session, asks for the camera's speaker track
  (ONVIF calls it a backchannel) and sends the audio in a format the camera lists, usually G.711.
- **HTTP:** `POST /cgi-bin/audio.cgi?action=postAudio`, G.711 A-law at 8 kHz. Some firmware accepts
  this and never plays it.

**Automatic** tries RTSP first and uses HTTP if the camera has no usable speaker track.
