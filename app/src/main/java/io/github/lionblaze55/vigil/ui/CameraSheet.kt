/*
 * Camera settings on the live screen (the sliders button), as a sheet from the bottom.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.vigil.camera.NightMode
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.StreamQuality
import io.github.lionblaze55.vigil.data.TalkPath
import io.github.lionblaze55.vigil.data.VideoFit
import io.github.lionblaze55.vigil.data.ViewRatio

/** Stream quality, fit and shape, night vision and privacy, in a sheet from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraSheet(
    cam: CameraConfig,
    controls: CameraControls,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    save: ((CameraConfig) -> CameraConfig) -> Unit,
    player: LivePlayer
) {
    val caps = controls.driver.caps
    val night by controls.night.collectAsState()
    val privacy by controls.privacy.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surface1) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(cam.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 18.dp))
            if (cam.model.isNotBlank()) Text(cam.model, color = TextDim, modifier = Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(8.dp))
            if (cam.hasSubStream) {
                ChoiceRow("Live picture", null, cam.liveQuality, StreamQuality.entries, { it.label }) { q ->
                    save { it.copy(liveQuality = q) }
                    player.play(cam.copy(liveQuality = q), listen = player.listenOnly)
                }
            }
            ChoiceRow("Fit", null, cam.fit, VideoFit.entries, { it.label }) { f -> save { it.copy(fit = f) } }
            ChoiceRow("Shape", null, cam.ratio, ViewRatio.entries, { it.label }) { r -> save { it.copy(ratio = r) } }
            if (caps.nightVision) {
                ChoiceRow("Night vision", night?.label ?: "…", night ?: NightMode.AUTO, NightMode.entries, {
                    it.label
                }, controls::setNight)
            }
            if (caps.privacyMode) {
                SwitchRow("Privacy mode", "Turns the lens away and stops the picture", privacy == true) {
                    controls.setPrivacy(it)
                }
            }
            if (caps.talk) {
                val test by controls.speakerTest.collectAsState()
                Row2("Test the camera's speaker", test ?: "Plays three beeps through the camera", onClick = controls::testSpeaker)
                ChoiceRow("Talk through", null, cam.talkPath, TalkPath.entries, { it.label }) { p -> save { it.copy(talkPath = p) } }
            }
            Row2("Edit camera", "Address, login, name", onClick = onEdit)
        }
    }
}
