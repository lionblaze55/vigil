# Troubleshooting

## Reporting a problem

If nothing here helps, open Vigil right after it happens, tap **Settings › Share log**, and attach
the file to an [issue](https://github.com/lionblaze55/vigil/issues). It says what Vigil did, which
phone and Android version you have, your cameras' models and names, and the settings you changed.
Usernames and passwords are left out. Your cameras' addresses on your network can appear in it.
Nothing is sent until you choose where.

## Can't connect / "Can't reach the camera"

- The phone must be on the same network as the camera (or connected to it by VPN). Mobile data
  on its own won't reach a camera at home.
- Check the address: open `http://<camera address>` in the phone's browser. If the camera's
  login page appears, the address is right.
- If the address changed after a power cut, give the camera a fixed address in your router.
- Ports: 80 for HTTP and 554 for RTSP unless you changed them in the camera.

## "The camera didn't accept the username or password"

Use the camera's own login (the one for its web page), usually `admin`. Amcrest cloud accounts
don't work here. After several wrong passwords, Amcrest cameras lock logins for a while; wait 30
minutes or restart the camera.

## Picture but no sound

- The camera's audio may be off. Edit the camera, tap Test connection, and if it says the sound
  is switched off, tap **Turn the camera's sound on**.
- Check the mute button on the picture and the phone's media volume.

## Black picture but the status says LIVE

Vigil watches for this: if the stream is live but no picture has been drawn for 5 seconds, it
restarts the stream by itself. Coming back from another app or from screen-off also restarts the
video, because the RTSP player can't always resume a picture that was switched off while you were
away. If it still happens, switch to Listen and back to Watch, and please
[report it](#reporting-a-problem) with the log.

## "This phone can't decode the camera's video"

Older or budget phones may not decode 4MP H.265. Switch the live picture to **Light (sub stream)**
in the Camera sheet, or set the camera's main stream to H.264.

## The picture is delayed or stutters

Settings › Live view › Delay vs smoothness: lower is closer to real time, higher rides out weak
Wi-Fi. If the camera is on Wi-Fi, the light stream helps a lot.

## Listening stops with the screen off

- Update Vigil. Up to 0.1.6 it could stop for good after a short dropout, usually overnight. 0.1.7
  reconnects.
- Give Vigil unrestricted battery use: Settings › Recording › Run without battery limits.
- Some phone makers (Samsung, Xiaomi, OnePlus, Huawei) also have their own app sleeping lists.
  Take Vigil off them. [dontkillmyapp.com](https://dontkillmyapp.com) has steps for each phone.
- If it still stops, tap **Settings › Share log** when you notice it. The log says when the sound was
  lost, what Vigil tried, and whether the phone closed the app. Then
  [report it](#reporting-a-problem).

## Talk doesn't work

- Talk is for Amcrest and Dahua cameras only.
- Run **Test the camera's speaker** in Camera settings on the live screen. If the three beeps don't
  play, switch **Talk through** to the other method and test again
  ([Testing the speaker](Listening-and-talk.md#testing-the-speaker)).
- Allow the microphone when Android asks (or in Android's app settings for Vigil).
- Only one app can talk to the camera at a time. Close the Amcrest app if it's in a talk session.
- Some firmware (the AD410 doorbell's, for one) accepts talk over HTTP and never plays it. Use the
  RTSP speaker channel there.

## Recording shows OFFLINE

The recorder can't reach the camera. It retries by itself with growing gaps (up to a minute).
Check the camera's address and network. The card shows the reason underneath.

## No motion clips appear

- With "Camera's motion alerts", motion detection must be on in the camera's own settings.
- Try **Detect on this phone** to see if the camera's events are the problem.
- Check the loop length isn't tiny and that the storage cap isn't already full of kept clips.
