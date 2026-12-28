# Settings

Everything on the Settings screen, in the same order. Changes are saved as you make them.

Settings for one camera (its address, login, picture shape, night vision) aren't here. They're on
the camera's edit page and behind the sliders button in the [live view](Live-view.md).

## Start-up

| Setting | Default | What it does |
|---|---|---|
| **Open on start** | Camera list | Opens one camera as soon as Vigil starts |
| **Open it** | Watching | Whether that camera opens with its picture or with sound only. Only shown once you've picked a camera |

## Live view

| Setting | Default | What it does |
|---|---|---|
| **When you leave the app** | Keep listening | Stop, keep listening (sound only), or keep watching in a small window |
| **Delay vs smoothness** | 500 ms | How much Vigil buffers, from 200 to 3000 ms. Lower is closer to real time. Raise it if the picture stutters |
| **Stream over TCP** | On | The most reliable way to stream. Off uses UDP, which can be a little faster on a strong network |
| **Keep the screen on** | On | While you're watching |
| **Pan/tilt speed** | 4 | How fast the camera turns, 1 to 8 |

A new value for **Delay vs smoothness** applies the next time playback starts from nothing: stop
the camera, close Vigil and open it again.

## Talk

| Setting | Default | What it does |
|---|---|---|
| **Hold to talk** | Off | Off: tap once to talk and again to stop. On: talk while you hold the button |
| **Mute the camera while talking** | On | So you don't hear yourself come back a moment later |
| **Voice volume** | 1.5× | How loud you are through the camera, 0.5× to 4×. Very high settings distort |

## Recording

These apply to all cameras. [Motion recording](Motion-recording.md) explains how they work together.

| Setting | Default | What it does |
|---|---|---|
| **Loop length** | 1 h | Motion footage kept per camera, 10 minutes to 12 hours. Once full, the oldest clips go |
| **Storage cap** | 4 GB | Most space all clips together may take, up to 20 GB. All the way left is no cap |
| **Motion from** | Automatic | The camera's own alerts, detection on this phone, or recording all the time |
| **On-phone sensitivity** | 6 | 1 to 10. Higher catches smaller movements, and more false alarms. Only shown when the phone may do the detecting |
| **Before motion** | 5 s | How much from before the movement each clip includes, up to 20 seconds |
| **After motion** | 15 s | How long it keeps recording once things are still, 5 to 120 seconds |
| **Longest clip** | 5 min | Longer motion is split into several clips, 1 to 30 minutes |
| **Recording quality** | High | The full picture, or the light one for much smaller files |
| **Record sound** | On | |
| **Resume after restart** | On | Starts recording again after the phone reboots |
| **Run without battery limits** | | Asks Android not to put Vigil to sleep. Worth turning on for recording, and for listening all night |

## App updates

| Setting | Default | What it does |
|---|---|---|
| **Check when the app opens** | On | Asks GitHub for a new version, at most every 6 hours |
| **Check for updates now** | | Asks right away |
| **Allow Vigil to install updates** | | Only shown until you've allowed it once |
| **All releases and changelog** | | Opens the releases page |

More about this in [Updates and your data](Updates-and-data.md).

## Help

- **Share log** makes a text file with what Vigil did lately, for a bug report. Logins are left out.
  Nothing is sent until you choose where.
- **Report a problem** opens the issues page on GitHub.

## About

The version you have, and links to the **Website and wiki**, the **Source code**, **Support
development** and the **Open-source licences**.
