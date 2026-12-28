/*
 * Add or edit a camera. Pick the kind, fill in the address and login, and tap Test: Vigil logs
 * in, reads the model and checks the camera's sound is switched on (offering to fix it if not).
 *
 * For the IP4M-1041B: kind "Amcrest / Dahua", the camera's wired IP address (see your router's
 * device list, or the Amcrest app under Device Info), user "admin" and the camera's password.
 */
package io.github.lionblaze55.vigil.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.vigil.VigilApp
import io.github.lionblaze55.vigil.camera.driverFor
import io.github.lionblaze55.vigil.data.CameraConfig
import io.github.lionblaze55.vigil.data.CameraKind
import io.github.lionblaze55.vigil.log.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Edits [existing], or adds a new camera if that's null. Nothing is saved until you tap Save. */
@Composable
fun CameraEditScreen(existing: CameraConfig?, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as VigilApp
    val scope = rememberCoroutineScope()
    var cam by remember { mutableStateOf(existing ?: CameraConfig(name = "Camera ${app.cameras.cameras.value.size + 1}")) }
    var test by remember { mutableStateOf<TestResult?>(null) }
    var askRemove by remember { mutableStateOf(false) }
    val startCamera = app.settings.app.startCamera
    var isDefault by remember { mutableStateOf(existing != null && startCamera.value == existing.id) }

    /** Saves the camera and whether it's the one Vigil opens with. */
    fun save() {
        app.cameras.save(cam)
        // Default camera: set it to this one, or clear it if this one was the default.
        if (isDefault) {
            startCamera.set(cam.id)
        } else if (startCamera.value == cam.id) {
            startCamera.set("")
        }
    }

    /** Tries the connection with what's filled in now. */
    fun runTest() {
        test = TestResult.Running
        scope.launch {
            val result = testConnection(cam)
            test = result
            // Keep the model it reported, to show in the camera list.
            if (result is TestResult.Ok && result.probe.model.isNotBlank()) cam = cam.copy(model = result.probe.model)
        }
    }

    /** Fixes a camera that ships with its microphone switched off. */
    fun switchSoundOn(found: TestResult.Ok) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { driverFor(cam).enableAudio() }
                    .onFailure { AppLog.w("Camera", "can't switch sound on", it) }.isSuccess
            }
            test = if (ok) {
                found.copy(probe = found.probe.copy(audioEnabled = true))
            } else {
                TestResult.Failed("Couldn't switch the camera's sound on")
            }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().imePadding()) {
        EditTopBar(if (existing == null) "Add camera" else "Edit camera", canSave = cam.isComplete, onBack = onDone) {
            save()
            onDone()
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            SectionTitle("Kind of camera")
            KindPicker(cam.kind) {
                cam = cam.copy(kind = it)
                test = null
            }
            SectionTitle("Camera")
            AddressFields(cam) { cam = it }
            SectionTitle("Login")
            LoginFields(cam) { cam = it }
            Spacer(Modifier.height(12.dp))
            Card {
                val summary = "Makes this the default camera. Change how it opens in Settings"
                SwitchRow("Open when Vigil starts", summary, isDefault) { isDefault = it }
            }
            Spacer(Modifier.height(20.dp))
            TestButton(running = test == TestResult.Running, enabled = cam.isComplete, onClick = ::runTest)
            when (val result = test) {
                is TestResult.Ok -> TestCard(result, cam.kind == CameraKind.AMCREST) { switchSoundOn(result) }
                is TestResult.Failed -> Text(result.message, color = Danger, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
                else -> {}
            }
            if (existing != null) {
                Spacer(Modifier.height(28.dp))
                TextButton(onClick = { askRemove = true }, modifier = Modifier.fillMaxWidth()) { Text("Remove camera", color = Danger) }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (askRemove && existing != null) {
        RemoveDialog(existing.name, onDismiss = { askRemove = false }) {
            app.cameras.delete(existing.id)
            askRemove = false
            onDone()
        }
    }
}

@Composable
private fun EditTopBar(title: String, canSave: Boolean, onBack: () -> Unit, onSave: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        TextButton(onClick = onSave, enabled = canSave) {
            Text("Save", color = if (canSave) Accent else TextDim, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One box per [CameraKind]. A new kind shows up here by itself. */
@Composable
private fun KindPicker(current: CameraKind, onPick: (CameraKind) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CameraKind.entries.forEach { kind ->
            val on = current == kind
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Accent.copy(alpha = 0.12f) else Surface1)
                    .border(1.dp, if (on) Accent else Line, RoundedCornerShape(16.dp)).clickable { onPick(kind) }
                    .padding(14.dp)
            ) {
                Text(kind.label, color = if (on) Accent else TextMain, fontWeight = FontWeight.Medium)
                Text(kind.blurb, color = TextDim, fontSize = 13.sp)
            }
        }
    }
}

/** The name, and how to reach the camera. Which fields there are depends on its kind. */
@Composable
private fun AddressFields(cam: CameraConfig, onChange: (CameraConfig) -> Unit) {
    Field("Name", cam.name, "Nursery, Living room…") { onChange(cam.copy(name = it)) }
    if (cam.kind == CameraKind.AMCREST) {
        // Vigil works out the stream addresses of these cameras itself (see CameraConfig.rtspUrl).
        Field("IP address", cam.host, "192.168.1.50", KeyboardType.Uri) { onChange(cam.copy(host = it.trim())) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NumberField("HTTP port", cam.httpPort, Modifier.weight(1f)) { onChange(cam.copy(httpPort = it)) }
            NumberField("RTSP port", cam.rtspPort, Modifier.weight(1f)) { onChange(cam.copy(rtspPort = it)) }
            NumberField("Channel", cam.channel, Modifier.weight(1f)) { onChange(cam.copy(channel = it.coerceAtLeast(1))) }
        }
        return
    }
    Field("Main stream (RTSP address)", cam.mainUrl, "rtsp://192.168.1.60:554/stream1", KeyboardType.Uri) {
        onChange(cam.copy(mainUrl = it.trim()))
    }
    Field("Sub stream (optional)", cam.subUrl, "rtsp://192.168.1.60:554/stream2", KeyboardType.Uri) {
        onChange(cam.copy(subUrl = it.trim()))
    }
    if (cam.kind == CameraKind.ONVIF) NumberField("ONVIF port", cam.httpPort) { onChange(cam.copy(httpPort = it)) }
}

@Composable
private fun LoginFields(cam: CameraConfig, onChange: (CameraConfig) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Field("Username", cam.user, "admin") { onChange(cam.copy(user = it.trim())) }
    Field(
        "Password",
        cam.password,
        "",
        KeyboardType.Password,
        visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Show password", tint = TextDim)
            }
        }
    ) { onChange(cam.copy(password = it)) }
    Text(
        "Saved encrypted on this phone. Vigil only talks to the camera on your network.",
        color = TextDim,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun TestButton(running: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(if (enabled) Surface2 else Surface1)
            .border(1.dp, Line, CircleShape).clickable(enabled = enabled && !running, onClick = onClick).padding(14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (running) {
            CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), color = Accent, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(if (running) "Testing…" else "Test connection", color = TextMain, fontWeight = FontWeight.Medium)
    }
}

/** What the test found: model, firmware, video and sound, plus a fix button if sound is off. */
@Composable
private fun TestCard(t: TestResult.Ok, canFixAudio: Boolean, fixAudio: () -> Unit) {
    Card(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Connected", color = Accent, fontWeight = FontWeight.SemiBold)
            if (t.probe.model.isNotBlank()) Text("Model: ${t.probe.model}", color = TextMain)
            if (t.probe.firmware.isNotBlank()) Text("Firmware: ${t.probe.firmware}", color = TextDim, fontSize = 13.sp)
            Text("Video: ${t.video}", color = TextDim, fontSize = 13.sp)
            Text(
                "Sound: " + if (t.probe.audioEnabled) t.probe.audioCodec.ifEmpty { "yes" } else "switched off on the camera",
                color = TextDim,
                fontSize = 13.sp
            )
            val c = t.probe.caps
            val feats = listOfNotNull(
                "pan/tilt".takeIf { c.panTilt },
                "lens zoom".takeIf { c.opticalZoom },
                "talk".takeIf { c.talk },
                "motion alerts".takeIf { c.motionEvents },
                "night vision".takeIf { c.nightVision },
                "privacy mode".takeIf { c.privacyMode }
            )
            if (feats.isNotEmpty()) Text("Controls: " + feats.joinToString(), color = TextDim, fontSize = 13.sp)
            if (!t.probe.audioEnabled && canFixAudio) TextButton(onClick = fixAudio) { Text("Turn the camera's sound on", color = Accent) }
        }
    }
}

@Composable
private fun RemoveDialog(name: String, onDismiss: () -> Unit, onRemove: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove $name?") },
        text = { Text("Its settings are removed from Vigil. Recorded clips stay in the Clips list until you delete them.") },
        confirmButton = { TextButton(onClick = onRemove) { Text("Remove", color = Danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextMain) } },
        containerColor = Surface1
    )
}

/** A whole number. Anything that isn't one is ignored while typing. */
@Composable
private fun NumberField(label: String, value: Int, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (Int) -> Unit) =
    Field(label, value.toString(), "", KeyboardType.Number, modifier) { text -> text.toIntOrNull()?.let(onChange) }

/** A text box in Vigil's colours. [hint] shows while it's empty. */
@Composable
private fun Field(
    label: String,
    value: String,
    hint: String,
    type: KeyboardType = KeyboardType.Text,
    modifier: Modifier = Modifier.fillMaxWidth(),
    visual: VisualTransformation = VisualTransformation.None,
    trailing: @Composable (() -> Unit)? = null,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value, onChange, modifier.padding(vertical = 4.dp),
        label = { Text(label) }, placeholder = { Text(hint, color = TextDim.copy(alpha = 0.5f)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type), visualTransformation = visual, trailingIcon = trailing,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Accent, unfocusedBorderColor = Line, focusedLabelColor = Accent,
            unfocusedLabelColor = TextDim, cursorColor = Accent, focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
            focusedTextColor = TextMain, unfocusedTextColor = TextMain
        )
    )
}
