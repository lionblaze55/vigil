# Updates and your data

## Updating

When a new version is out, Vigil shows what changed and offers to install it. The first time,
Android asks whether Vigil may install apps. Your cameras, settings and clips stay.

You can also download the APK from the
[download page](https://lionblaze55.github.io/vigil/download.html) and open it. It installs over the
version you have.

To stop the popups, turn off Settings › App updates › Check when the app opens, or tap **Don't show
again** on one of them.

If Android says **App not installed**, the APK is signed with a different key than the one on your
phone. That happens with a build someone else made. Use the one from the download page.

## What's stored where

| What | Where |
|---|---|
| Cameras and settings | On your phone, in Vigil's private storage |
| Camera passwords | The same place, encrypted with a key that can't leave the phone |
| Clips | `Android/data/io.github.lionblaze55.vigil/files/Movies/Vigil/` on the phone |
| Snapshots | Pictures/Vigil, where your gallery finds them |
| Clips saved with **To gallery** | Movies/Vigil, also in your gallery |

Nothing is uploaded, and Vigil isn't part of Google's phone backup.

## Moving to a new phone

There's no export yet, so add your cameras again on the new phone. To take clips along, use **To
gallery** or **Share** on the ones you want, or copy the folder above with a USB cable.

## Uninstalling

Uninstalling deletes the cameras, settings and all clips in the loop, kept ones included. Snapshots
and clips you saved to the gallery stay.
