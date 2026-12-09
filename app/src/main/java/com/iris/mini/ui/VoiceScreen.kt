package com.iris.mini.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Prefs
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.LocalRouter
import com.iris.mini.voice.OfflineVoice
import com.iris.mini.voice.SessionBus
import com.iris.mini.voice.VoiceSessionService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VoiceScreen() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    val state by SessionBus.state.collectAsState()
    val status by SessionBus.status.collectAsState()
    val amplitude by SessionBus.amplitude.collectAsState()
    val messages by SessionBus.messages.collectAsState()
    val pending by SessionBus.pending.collectAsState()

    var showSettings by remember { mutableStateOf(prefs.apiKey.isBlank()) }
    var showAudit by remember { mutableStateOf(false) }
    var showPowers by remember { mutableStateOf(false) }
    var offlineBusy by remember { mutableStateOf(false) }
    val offlineVoice = remember { OfflineVoice(context) }

    DisposableEffect(Unit) {
        onDispose { offlineVoice.shutdown() }
    }
    var draft by remember { mutableStateOf("") }
    var workspaceLabel by remember { mutableStateOf(Workspace.label(context)) }

    val running = state == SessionBus.State.Live || state == SessionBus.State.Connecting

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val mic = grants[Manifest.permission.RECORD_AUDIO]
            ?: hasPermission(context, Manifest.permission.RECORD_AUDIO)
        if (mic) {
            VoiceSessionService.start(context)
        } else {
            SessionBus.note("Microphone permission denied. Typed messages still work.")
        }
    }

    val workspaceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val kept = Workspace.set(context, uri)
            workspaceLabel = Workspace.label(context)
            SessionBus.note(
                if (kept) "Workspace set to \"$workspaceLabel\"."
                else "Android did not keep access to that folder."
            )
        }
    }

    val extraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants.values.any { it }
        SessionBus.note(if (granted) "Permission granted." else "Permission denied.")
    }

    fun askOffline() {
        offlineVoice.prepare()
        offlineBusy = true
        SessionBus.note("Listening offline…")
        offlineVoice.listen(
            onResult = { heard ->
                offlineBusy = false
                SessionBus.append(SessionBus.Role.USER, heard)
                val answer = LocalRouter.route(context, heard)
                if (answer != null) {
                    SessionBus.append(SessionBus.Role.AGENT, answer.text)
                    SessionBus.finishTurn()
                    offlineVoice.speak(answer.text)
                } else {
                    SessionBus.note(LocalRouter.fallbackMessage())
                }
            },
            onError = { message ->
                offlineBusy = false
                SessionBus.note(message)
            },
        )
    }

    fun beginSession() {
        val needed = buildList {
            if (!hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isEmpty()) VoiceSessionService.start(context)
        else permissionLauncher.launch(needed.toTypedArray())
    }

    Surface(color = IrisBackground, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Header(
                status = status,
                onSkills = { showPowers = true },
                onAudit = { showAudit = true },
                onSettings = { showSettings = true },
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1.15f),
                contentAlignment = Alignment.Center,
            ) {
                IrisSphere(
                    amplitude = amplitude,
                    active = running,
                    modifier = Modifier.fillMaxSize(),
                )
                StatusPill(state = state, status = status, modifier = Modifier.align(Alignment.BottomCenter))
            }

            Transcript(
                messages = messages,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 10.dp),
            )

            Controls(
                running = running,
                draft = draft,
                onDraftChange = { draft = it },
                onToggle = { if (running) VoiceSessionService.stop(context) else beginSession() },
                offlineBusy = offlineBusy,
                onOffline = { askOffline() },
                onSend = {
                    val text = draft.trim()
                    if (text.isNotEmpty()) {
                        draft = ""
                        val live = state == SessionBus.State.Live || state == SessionBus.State.Connecting
                        val send = SessionBus.sendText
                        if (live && send != null) {
                            send(text)
                        } else {
                            SessionBus.append(SessionBus.Role.USER, text)
                            val answer = LocalRouter.route(context, text)
                            if (answer != null) {
                                SessionBus.append(SessionBus.Role.AGENT, answer.text)
                                SessionBus.finishTurn()
                                offlineVoice.speak(answer.text)
                            } else {
                                SessionBus.note(LocalRouter.fallbackMessage())
                            }
                        }
                    }
                },
            )
        }
    }

    pending?.let { confirmation ->
        AlertDialog(
            onDismissRequest = { SessionBus.resolveConfirmation(false) },
            containerColor = IrisSurface,
            title = { Text("Approve ${confirmation.tool}?", color = IrisText, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(confirmation.summary, color = IrisText, fontSize = 14.sp)
                    Text(
                        "Nothing happens until you tap Allow.",
                        color = IrisMuted,
                        fontSize = 11.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { SessionBus.resolveConfirmation(true) }) {
                    Text("Allow", color = IrisGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { SessionBus.resolveConfirmation(false) }) {
                    Text("Deny", color = Color(0xFFFF7B72))
                }
            },
        )
    }

    if (showSettings) {
        SettingsDialog(
            prefs = prefs,
            workspaceLabel = workspaceLabel,
            onPickWorkspace = { workspaceLauncher.launch(null) },
            onRequestPermission = { permission -> extraPermissionLauncher.launch(arrayOf(permission)) },
            onDismiss = { showSettings = false },
            onSaved = {
                workspaceLabel = Workspace.label(context)
                showSettings = false
            },
        )
    }

    if (showAudit) {
        AuditDialog(onDismiss = { showAudit = false })
    }

    if (showPowers) {
        PowersDialog(onDismiss = { showPowers = false })
    }
}

@Composable
private fun Header(
    status: String,
    onSkills: () -> Unit,
    onAudit: () -> Unit,
    onSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "IRIS",
                color = IrisText,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 6.sp,
            )
            Text(text = status, color = IrisMuted, fontSize = 12.sp)
        }
        TextButton(onClick = onSkills) {
            Text("Skills", color = IrisMuted, fontSize = 13.sp)
        }
        TextButton(onClick = onAudit) {
            Text("Log", color = IrisMuted, fontSize = 13.sp)
        }
        TextButton(onClick = onSettings) {
            Text("Settings", color = IrisGreen, fontSize = 13.sp)
        }
    }
}

@Composable
private fun StatusPill(
    state: SessionBus.State,
    status: String,
    modifier: Modifier = Modifier,
) {
    val dot = when (state) {
        SessionBus.State.Live -> IrisGreen
        SessionBus.State.Connecting -> Color(0xFFFFC857)
        SessionBus.State.Error -> Color(0xFFFF7B72)
        SessionBus.State.Idle -> IrisMuted
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(IrisSurface)
            .border(1.dp, IrisStroke, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dot),
        )
        Spacer(Modifier.width(8.dp))
        Text(text = status, color = IrisText, fontSize = 12.sp)
    }
}

@Composable
private fun Transcript(messages: List<SessionBus.Message>, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    if (messages.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "Tap TALK and speak.\nTools: web, apps, time, memory, and files in your workspace.",
                color = IrisMuted,
                fontSize = 13.sp,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            val accent = when (message.role) {
                SessionBus.Role.USER -> IrisMuted
                SessionBus.Role.AGENT -> IrisGreen
                SessionBus.Role.SYSTEM -> Color(0xFF7AA2FF)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(IrisSurface.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = message.role.name,
                    color = accent,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(3.dp))
                Text(text = message.text, color = IrisText, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun Controls(
    running: Boolean,
    offlineBusy: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    onToggle: () -> Unit,
    onOffline: () -> Unit,
    onSend: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (running) Color(0xFF3A1210) else IrisGreenDeep)
                .border(1.dp, if (running) Color(0xFFFF7B72) else IrisGreen, CircleShape)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (running) "STOP" else "TALK",
                color = if (running) Color(0xFFFF9A93) else IrisText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }

        Spacer(Modifier.width(10.dp))

        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Type a message…", color = IrisMuted, fontSize = 13.sp) },
            textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        )

        Spacer(Modifier.width(8.dp))

            Button(
                onClick = onSend,
                colors = ButtonDefaults.buttonColors(containerColor = IrisGreenDeep, contentColor = IrisText),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Send", fontSize = 13.sp)
            }
        }

        TextButton(onClick = onOffline, enabled = !offlineBusy) {
            Text(
                text = if (offlineBusy) "Listening offline…" else "Ask offline · no data used",
                color = IrisMuted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun SettingsDialog(
    prefs: Prefs,
    workspaceLabel: String,
    onPickWorkspace: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    var key by remember { mutableStateOf(prefs.apiKey) }
    var model by remember { mutableStateOf(prefs.model) }
    var serverUrl by remember { mutableStateOf(prefs.serverUrl) }
    var voice by remember { mutableStateOf(prefs.voice) }
    var confirmWrites by remember { mutableStateOf(prefs.confirmWrites) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IrisSurface,
        title = { Text("Settings", color = IrisText) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Gemini API key") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Live model") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Relay URL (optional)") },
                    placeholder = { Text("https://your-proxy.example.com", color = IrisMuted, fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )

                Text("Voice", color = IrisMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Prefs.VOICES.forEach { name ->
                        val selected = voice == name
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) IrisGreenDeep else IrisBackground)
                                .border(1.dp, if (selected) IrisGreen else IrisStroke, RoundedCornerShape(10.dp))
                                .clickable { voice = name }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(name, color = IrisText, fontSize = 13.sp)
                        }
                    }
                }

                Text("Workspace folder", color = IrisMuted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = workspaceLabel,
                        color = IrisText,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onPickWorkspace) {
                        Text("Choose", color = IrisGreen, fontSize = 13.sp)
                    }
                    if (Workspace.isSet(context)) {
                        TextButton(onClick = { Workspace.clear(context) }) {
                            Text("Clear", color = IrisMuted, fontSize = 13.sp)
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ask before writing files", color = IrisText, fontSize = 13.sp)
                        Text(
                            "The assistant waits for your tap before any file write.",
                            color = IrisMuted,
                            fontSize = 10.sp,
                        )
                    }
                    Switch(checked = confirmWrites, onCheckedChange = { confirmWrites = it })
                }

                Text("Permissions", color = IrisMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionChip("Mic", hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                        onRequestPermission(Manifest.permission.RECORD_AUDIO)
                    }
                    PermissionChip("Contacts", hasPermission(context, Manifest.permission.READ_CONTACTS)) {
                        onRequestPermission(Manifest.permission.READ_CONTACTS)
                    }
                    PermissionChip("Phone", hasPermission(context, Manifest.permission.CALL_PHONE)) {
                        onRequestPermission(Manifest.permission.CALL_PHONE)
                    }
                }

                Text(
                    text = "The key is encrypted with a Keystore-backed AES/GCM key and never " +
                        "leaves this device. Set a relay URL to keep no key on the phone at all.",
                    color = IrisMuted,
                    fontSize = 10.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                prefs.apiKey = key
                prefs.model = model
                prefs.voice = voice
                prefs.serverUrl = serverUrl
                prefs.confirmWrites = confirmWrites
                onSaved()
            }) {
                Text("Save", color = IrisGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = IrisMuted)
            }
        },
    )
}

@Composable
private fun AuditDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val entries = remember(refresh) { AuditLog.recent(context) }
    val stamp = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.ENGLISH) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IrisSurface,
        title = { Text("Audit log", color = IrisText, fontSize = 17.sp) },
        text = {
            Column {
                if (entries.isEmpty()) {
                    Text("Nothing yet. Tool calls appear here as they happen.", color = IrisMuted, fontSize = 13.sp)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(entries, key = { it.id }) { entry ->
                            val colour = when (entry.status) {
                                "ok" -> IrisGreen
                                "denied" -> Color(0xFFFFC857)
                                else -> Color(0xFFFF7B72)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(IrisBackground)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Row {
                                    Text(entry.tool, color = colour, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.weight(1f))
                                    Text(stamp.format(Date(entry.timestamp)), color = IrisMuted, fontSize = 9.sp)
                                }
                                Text(
                                    text = entry.args.take(90),
                                    color = IrisMuted,
                                    fontSize = 10.sp,
                                )
                                Text(
                                    text = entry.result.take(160),
                                    color = IrisText,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = IrisGreen) }
        },
        dismissButton = {
            TextButton(onClick = {
                AuditLog.clear(context)
                refresh++
            }) {
                Text("Clear log", color = IrisMuted)
            }
        },
    )
}

@Composable
private fun PermissionChip(label: String, granted: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (granted) IrisGreenDeep else IrisBackground)
            .border(1.dp, if (granted) IrisGreen else IrisStroke, RoundedCornerShape(10.dp))
            .clickable(enabled = !granted) { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = if (granted) "$label ✓" else label,
            color = if (granted) IrisText else IrisMuted,
            fontSize = 12.sp,
        )
    }
}

private fun hasPermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
