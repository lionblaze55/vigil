/*
 * Robolectric 4.17 looks up this class, which only exists from Android 16 on, while the tests run
 * on its Android 15 image. An empty one is enough. Delete it when the tests move to a newer Android.
 */
package android.bluetooth

@Suppress("ClassName", "unused")
class `BluetoothDevice$BluetoothAddress`
