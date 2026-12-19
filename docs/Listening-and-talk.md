# Listening and talk

## Listening with the screen off

Tap **Listen** on the live screen or on a camera's card. The picture stops and a calm screen
shows rings that move with the room's sound, so you can see it's still listening. Lock the phone
or switch apps and the sound keeps playing.

This works like a music app: Vigil runs a media session with a notification you can pause or stop
from. Android keeps it running with the screen off. The video isn't decoded while listening,
which keeps battery use low.

If the connection drops, Vigil reconnects by itself (after 1, 2, 4… up to 15 seconds) for as long
as you're listening.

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

### How it works

The phone records at 8 kHz with Android's call-style echo cancelling and noise reduction,
encodes it as G.711 A-law and streams it to the camera with
`POST /cgi-bin/audio.cgi?action=postAudio&httptype=singlepart&channel=1`, in 40 ms pieces. This is
the same way the Amcrest apps do it. There's typically about half a second of delay.
