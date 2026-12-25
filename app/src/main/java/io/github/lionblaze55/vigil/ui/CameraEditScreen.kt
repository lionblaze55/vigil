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

@Composable
fun CameraEditScreen(existing: CameraConfig?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext as VigilApp
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf(existing ?: CameraConfig(name = "Camera ${app.cameras.cameras.value.size + 1}")) }
    var test by remember { mutableStateOf<TestResult?>(null) }
    var showPw by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val startCamera = app.settings.app.startCamera
    var isDefault by remember { mutableStateOf(existing != null && startCamera.value == existing.id) }
    fun save() {
        app.cameras.save(c)
        // Default camera: set it to this one, or clear it if this one was the default.
        if (isDefault) {
            startCamera.set(c.id)
        } else if (startCamera.value == c.id) {
            startCamera.set("")
        }
    }

    fun runTest() {
        test = TestResult.Running
        val cam = c
        scope.launch {
            test = testConnection(cam)
            (test as? TestResult.Ok)?.probe?.model?.takeIf { it.isNotBlank() }?.let { m -> c = c.copy(model = m) }
        }
    }

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = TextMain) }
            Text(
                if (existing ==
                    null
                ) {
                    "Add camera"
                } else {
                    "Edit camera"
                },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = {
                save()
                onDone()
            }, enabled = c.isComplete) {
                Text("Save", color = if (c.isComplete) Accent else TextDim, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            SectionTitle("Kind of camera")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CameraKind.entries.forEach { k ->
                    val on = c.kind == k
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) Accent.copy(alpha = 0.12f) else Surface1)
                            .border(1.dp, if (on) Accent else Line, RoundedCornerShape(16.dp)).clickable {
                                c = c.copy(kind = k)
                                test = null
                            }
                            .padding(14.dp)
                    ) {
                        Text(k.label, color = if (on) Accent else TextMain, fontWeight = FontWeight.Medium)
                        Text(k.blurb, color = TextDim, fontSize = 13.sp)
                    }
                }
            }

            SectionTitle("Camera")
            Field("Name", c.name, "Nursery, Living room…") { c = c.copy(name = it) }
            if (c.kind == CameraKind.AMCREST) {
                Field("IP address", c.host, "192.168.1.50", KeyboardType.Uri) { c = c.copy(host = it.trim()) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Field("HTTP port", c.httpPort.toString(), "80", KeyboardType.Number, Modifier.weight(1f)) { v ->
                        v.toIntOrNull()?.let {
                            c =
                                c.copy(httpPort = it)
                        }
                    }
                    Field("RTSP port", c.rtspPort.toString(), "554", KeyboardType.Number, Modifier.weight(1f)) { v ->
                        v.toIntOrNull()?.let {
                            c =
                                c.copy(rtspPort = it)
                        }
                    }
                    Field("Channel", c.channel.toString(), "1", KeyboardType.Number, Modifier.weight(1f)) { v ->
                        v.toIntOrNull()?.let {
                            c =
                                c.copy(channel = it.coerceAtLeast(1))
                        }
                    }
                }
            } else {
                Field("Main stream (RTSP address)", c.mainUrl, "rtsp://192.168.1.60:554/stream1", KeyboardType.Uri) {
                    c =
                        c.copy(mainUrl = it.trim())
                }
                Field("Sub stream (optional)", c.subUrl, "rtsp://192.168.1.60:554/stream2", KeyboardType.Uri) {
                    c =
                        c.copy(subUrl = it.trim())
                }
                if (c.kind ==
                    CameraKind.ONVIF
                ) {
                    Field("ONVIF port", c.httpPort.toString(), "80", KeyboardType.Number) { v ->
                        v.toIntOrNull()?.let {
                            c =
                                c.copy(httpPort = it)
                        }
                    }
                }
            }

            SectionTitle("Login")
            Field("Username", c.user, "admin") { c = c.copy(user = it.trim()) }
            Field(
                "Password",
                c.password,
                "",
                KeyboardType.Password,
                visual = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                trailing = {
                    IconButton(onClick = {
                        showPw = !showPw
                    }) { Icon(if (showPw) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Show password", tint = TextDim) }
                }
            ) {
                c = c.copy(password = it)
            }
            Text(
                "Saved encrypted on this phone. Vigil only talks to the camera on your network.",
                color = TextDim,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )

            Spacer(Modifier.height(12.dp))
            Card {
                SwitchRow("Open when Vigil starts", "Makes this the default camera. Change how it opens in Settings", isDefault) {
                    isDefault =
                        it
                }
            }

            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(if (c.isComplete) Surface2 else Surface1)
                    .border(1.dp, Line, CircleShape).clickable(enabled = c.isComplete && test != TestResult.Running) {
                        runTest()
                    }.padding(14.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (test ==
                    TestResult.Running
                ) {
                    CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), color = Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (test == TestResult.Running) "Testing…" else "Test connection", color = TextMain, fontWeight = FontWeight.Medium)
            }
            when (val t = test) {
                is TestResult.Ok -> TestCard(t, c.kind == CameraKind.AMCREST) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            runCatching { driverFor(c).enableAudio() }
                                .onFailure { AppLog.w("Camera", "can't switch sound on", it) }.isSuccess
                        }
                        test =
                            if (ok) {
                                t.copy(
                                    probe = t.probe.copy(audioEnabled = true)
                                )
                            } else {
                                TestResult.Failed("Couldn't switch the camera's sound on")
                            }
                    }
                }
                is TestResult.Failed -> Text(t.message, color = Danger, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
                else -> {}
            }

            if (existing != null) {
                Spacer(Modifier.height(28.dp))
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Remove camera", color = Danger) }
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove ${existing.name}?") },
            text = { Text("Its settings are removed from Vigil. Recorded clips stay in the Clips list until you delete them.") },
            confirmButton = {
                TextButton(onClick = {
                    app.cameras.delete(existing.id)
                    confirmDelete = false
                    onDone()
                }) { Text("Remove", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = TextMain) } },
            containerColor = Surface1
        )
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
                "Sound: " + if (t.probe.audioEnabled) {
                    t.probe.audioCodec.ifEmpty {
                        "yes"
                    }
                } else {
                    "switched off on the camera"
                },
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
