# Motion recording

Turn on **Record** for a camera and Vigil records clips whenever there's motion, keeping a loop:
once the clips add up to the loop length (an hour by default), the oldest are deleted to make
room. Recording runs in the background with a notification, screen on or off.

## How a clip is made

1. Vigil keeps the last few seconds of video in memory all the time.
2. When motion starts, a clip opens with those seconds in it, so you see what led up to the motion.
3. Recording continues while there's motion, and for a while after it stops. New motion in that
   window extends the same clip.
4. Long motion is split into clips of at most the longest-clip length.
5. After each clip, the oldest clips are deleted until the loop fits.

Clips are saved exactly as the camera sent them, with no re-encoding, so recording uses very
little battery. Sound is included (G.711 sound is converted to AAC).

## Settings (Settings › Recording)

| Setting | Default | What it does |
|---|---|---|
| Loop length | 60 min | Motion footage kept per camera. When it's full, the oldest clips go first |
| Storage cap | 4 GB | Limit for all cameras' clips together. 0 = no cap |
| Motion from | Automatic | Where the "something moved" signal comes from (below) |
| On-phone sensitivity | 6 | 1 catches only big movement, 10 the slightest change |
| Before motion | 5 s | Seconds kept from before the motion started |
| After motion | 15 s | Keeps recording this long after things go still |
| Longest clip | 5 min | Long motion is split into clips this long |
| Recording quality | High | Main stream (best picture) or sub stream (much smaller files) |
| Record sound | On | |
| Resume after restart | On | Starts recording again after the phone reboots |

Changing a setting restarts the recorders so it applies straight away.

### Motion from

- **Automatic:** the camera's own motion alerts when it has them (Amcrest / Dahua), otherwise
  detection on the phone.
- **Camera's motion alerts:** Vigil listens to the camera's event feed
  (`eventManager.cgi?action=attach&codes=[VideoMotion]`). The camera's own motion zones and
  sensitivity apply. Motion detection must be on in the camera's settings.
- **Detect on this phone:** Vigil decodes a key frame every second or two, shrinks it to a
  32 × 18 grid and compares it with the last one. Enough cells changing means motion; nearly all
  of them changing at once means the light changed (night vision switching, a lamp), which is
  ignored.
- **Record all the time:** no motion needed; the loop keeps the newest footage.

## Kept clips

Open a clip and tap **Keep** (the star). Kept clips move out of the loop and are never deleted
automatically. Tap again to put a clip back in the loop.

## Where clips are stored

On the phone, in `Android/data/io.github.lionblaze55.vigil/files/Movies/Vigil/<camera>/`. File
names hold the start time and length, like `2026-12-18_22-04-05_93s.mp4`. That folder is removed
if you uninstall Vigil, so use **To gallery** (copies to Movies/Vigil) or **Share** for clips you
want to keep elsewhere.

## Battery and background limits

The recorder holds a wake lock and a Wi-Fi lock while it runs, because a sleeping recorder
misses motion. Android may still pause it if battery optimisation is on for Vigil: use
Settings › Recording › **Run without battery limits**. Some phone makers add their own limits;
see [dontkillmyapp.com](https://dontkillmyapp.com) for your phone.
