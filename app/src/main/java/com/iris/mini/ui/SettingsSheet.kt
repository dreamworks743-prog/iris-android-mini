package com.iris.mini.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.iris.mini.BuildConfig
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private sealed class ConnectionTestUi {
    data object Idle : ConnectionTestUi()
    data object Testing : ConnectionTestUi()
    data class Success(val message: String) : ConnectionTestUi()
    data class Failure(val message: String) : ConnectionTestUi()
}

/**
 * Redesigned IRIS Settings sheet wired to all Phase 2-5 preferences:
 * - Android Keystore encrypted API key (masked + show/hide toggle)
 * - Live model field with default reset
 * - Optional Relay Proxy URL (no on-device API key required when set)
 * - Genuine HTTPS endpoint connectivity test (Gemini API or Relay URL)
 * - Voice selection (Lyra / Puck)
 * - SAF Workspace folder grant & Clear + Confirm writes/calls safety toggle
 * - Optional runtime permission chips (Contacts, Calls)
 * - SQLite saved memory count & Clear
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    prefs: Prefs,
    workspaceLabel: String,
    onPickWorkspace: () -> Unit,
    onClearWorkspace: () -> Unit,
    onRequestPermission: (String) -> Unit,
    onOpenPowers: () -> Unit,
    onOpenAuditLog: () -> Unit,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var apiKey by remember { mutableStateOf(prefs.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(prefs.model) }
    var serverUrl by remember { mutableStateOf(prefs.serverUrl) }
    var voice by remember { mutableStateOf(prefs.voice) }
    var confirmWrites by remember { mutableStateOf(prefs.confirmWrites) }
    var testState by remember { mutableStateOf<ConnectionTestUi>(ConnectionTestUi.Idle) }
    var memoryCount by remember { mutableIntStateOf(Memory.load(context).size) }

    val contactsGranted = isPermissionGranted(context, Manifest.permission.READ_CONTACTS)
    val callsGranted = isPermissionGranted(context, Manifest.permission.CALL_PHONE)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IrisSurface,
        contentColor = IrisText,
        scrimColor = IrisBackground.copy(alpha = 0.74f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Settings",
                        color = IrisText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "IRIS Mini · v${BuildConfig.VERSION_NAME}",
                        color = IrisMuted,
                        fontSize = 11.sp,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_close_button"),
                ) {
                    Icon(
                        imageVector = IrisIcons.Close,
                        contentDescription = "Close settings",
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Provider & Model Group
            SettingsSectionCard(title = "PROVIDER & RELAY") {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        testState = ConnectionTestUi.Idle
                    },
                    label = { Text("Gemini API key") },
                    singleLine = true,
                    visualTransformation = if (showKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showKey = !showKey },
                            modifier = Modifier.testTag("settings_toggle_key_visibility"),
                        ) {
                            Icon(
                                imageVector = if (showKey) IrisIcons.EyeOff else IrisIcons.Eye,
                                contentDescription = if (showKey) "Hide API key" else "Show API key",
                                tint = IrisMuted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_api_key"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )

                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Live model") },
                    supportingText = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Default: ${Prefs.DEFAULT_MODEL}",
                                color = IrisMuted,
                                fontSize = 11.sp,
                            )
                            if (model.trim() != Prefs.DEFAULT_MODEL) {
                                Text(
                                    text = "Reset",
                                    color = IrisGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { model = Prefs.DEFAULT_MODEL }
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_model_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )

                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = {
                        serverUrl = it
                        testState = ConnectionTestUi.Idle
                    },
                    label = { Text("Relay URL (optional)") },
                    placeholder = { Text("https://your-proxy.example.com", color = IrisDisabled, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_server_url"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )

                OutlinedButton(
                    onClick = {
                        val trimmedKey = apiKey.trim()
                        val trimmedRelay = serverUrl.trim().trimEnd('/')
                        if (trimmedKey.isEmpty() && trimmedRelay.isEmpty()) {
                            testState = ConnectionTestUi.Failure("Enter an API key or a Relay URL first.")
                            return@OutlinedButton
                        }
                        testState = ConnectionTestUi.Testing
                        SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Testing
                        scope.launch {
                            val result = if (trimmedRelay.isNotEmpty()) {
                                testRelayEndpoint(trimmedRelay)
                            } else {
                                testGeminiEndpoint(trimmedKey)
                            }
                            testState = result
                            SessionBus.connectionHealth.value = when (result) {
                                is ConnectionTestUi.Success ->
                                    SessionBus.ConnectionHealth.Verified(result.message)
                                is ConnectionTestUi.Failure ->
                                    SessionBus.ConnectionHealth.Failed(result.message)
                                else -> SessionBus.ConnectionHealth.Untested
                            }
                        }
                    },
                    enabled = testState !is ConnectionTestUi.Testing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("settings_test_connection"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = SolidColor(IrisStrokeBright),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                ) {
                    if (testState is ConnectionTestUi.Testing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = IrisGreen,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Testing connection…", fontSize = 13.sp)
                    } else {
                        Text("Test Connection", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                when (val result = testState) {
                    is ConnectionTestUi.Success -> {
                        Text(
                            text = result.message,
                            color = IrisGreen,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("settings_test_result"),
                        )
                    }
                    is ConnectionTestUi.Failure -> {
                        Text(
                            text = result.message,
                            color = IrisError,
                            fontSize = 12.sp,
                            modifier = Modifier.testTag("settings_test_result"),
                        )
                    }
                    else -> Unit
                }
            }

            // Voice Selection Group
            SettingsSectionCard(title = "VOICE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Prefs.VOICES.forEach { name ->
                        val selected = voice == name
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) IrisGreenDeep.copy(alpha = 0.55f) else IrisBackground)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) IrisGreen else IrisStroke,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable { voice = name }
                                .testTag("settings_voice_${name.lowercase()}")
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = IrisIcons.Check,
                                    contentDescription = null,
                                    tint = IrisGreen,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = name,
                                color = if (selected) IrisText else IrisMuted,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            // Workspace & Safety Group
            SettingsSectionCard(title = "WORKSPACE & SAFETY") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = workspaceLabel,
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Only this SAF folder is accessible to file tools.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (Workspace.isSet(context)) {
                            TextButton(
                                onClick = onClearWorkspace,
                                modifier = Modifier.testTag("settings_clear_workspace"),
                            ) {
                                Text("Clear", color = IrisError, fontSize = 12.sp)
                            }
                        }
                        TextButton(
                            onClick = onPickWorkspace,
                            modifier = Modifier.testTag("settings_pick_workspace"),
                        ) {
                            Text("Choose", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Confirm file writes & calls",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Ask for approval before destructive actions run.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = confirmWrites,
                        onCheckedChange = { confirmWrites = it },
                        modifier = Modifier.testTag("settings_confirm_writes_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IrisBackground,
                            checkedTrackColor = IrisGreen,
                            uncheckedThumbColor = IrisMuted,
                            uncheckedTrackColor = IrisBackground,
                            uncheckedBorderColor = IrisStroke,
                        ),
                    )
                }
            }

            // Device Permissions Group
            SettingsSectionCard(title = "OPTIONAL PERMISSIONS") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PermissionChip(
                        label = "Contacts",
                        granted = contactsGranted,
                        onClick = { onRequestPermission(Manifest.permission.READ_CONTACTS) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_perm_contacts"),
                    )
                    PermissionChip(
                        label = "Phone calls",
                        granted = callsGranted,
                        onClick = { onRequestPermission(Manifest.permission.CALL_PHONE) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_perm_calls"),
                    )
                }
            }

            // Memory & Tools Group
            SettingsSectionCard(title = "DATA & DIAGNOSTICS") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$memoryCount saved ${if (memoryCount == 1) "memory" else "memories"}",
                            color = IrisText,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = "Stored in local SQLite on this device.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    if (memoryCount > 0) {
                        TextButton(
                            onClick = {
                                Memory.clear(context)
                                memoryCount = 0
                            },
                            modifier = Modifier.testTag("settings_clear_memory"),
                        ) {
                            Text("Clear", color = IrisError, fontSize = 12.sp)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenPowers()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = SolidColor(IrisStroke),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                    ) {
                        Text("Skills (108)", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenAuditLog()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = SolidColor(IrisStroke),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                    ) {
                        Text("Audit Log", fontSize = 12.sp)
                    }
                }
            }

            // Truthful security notice matching SecureStore.kt + relay architecture
            Text(
                text = "Your API key is encrypted on-device with Android Keystore (AES-256-GCM). " +
                    "Set a Relay URL to keep the key off the device completely.",
                color = IrisMuted,
                fontSize = 11.sp,
                lineHeight = 16.sp,
            )

            // Save / Cancel Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_cancel_button"),
                    shape = RoundedCornerShape(14.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = SolidColor(IrisStroke),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisMuted),
                ) {
                    Text("Cancel", fontSize = 14.sp)
                }

                Button(
                    onClick = {
                        val credsChanged = prefs.apiKey != apiKey.trim() ||
                            prefs.serverUrl != serverUrl.trim().trimEnd('/')
                        prefs.apiKey = apiKey
                        prefs.model = model
                        prefs.serverUrl = serverUrl
                        prefs.voice = voice
                        prefs.confirmWrites = confirmWrites
                        if (credsChanged && testState !is ConnectionTestUi.Success) {
                            SessionBus.connectionHealth.value = SessionBus.ConnectionHealth.Untested
                        }
                        onSaved("Settings saved.")
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_save_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisGreen,
                        contentColor = IrisBackground,
                    ),
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun PermissionChip(
    label: String,
    granted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (granted) IrisGreenDeep.copy(alpha = 0.45f) else IrisBackground)
            .border(1.dp, if (granted) IrisGreen else IrisStroke, RoundedCornerShape(10.dp))
            .clickable(enabled = !granted, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (granted) {
            Icon(
                imageVector = IrisIcons.Check,
                contentDescription = null,
                tint = IrisGreen,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = if (granted) IrisText else IrisMuted,
            fontSize = 12.sp,
            fontWeight = if (granted) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(IrisSurfaceElevated.copy(alpha = 0.6f))
            .border(1.dp, IrisStroke, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = IrisMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.4.sp,
        )
        content()
    }
}

private fun isPermissionGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

private suspend fun testGeminiEndpoint(apiKey: String): ConnectionTestUi = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val encodedKey = URLEncoder.encode(apiKey, "UTF-8")
    val url = "https://generativelanguage.googleapis.com/v1beta/models?pageSize=1&key=$encodedKey"
    val request = Request.Builder().url(url).get().build()

    try {
        client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful ->
                    ConnectionTestUi.Success("Connected — Gemini API key verified (HTTP ${response.code}).")
                response.code == 400 || response.code == 401 || response.code == 403 ->
                    ConnectionTestUi.Failure("Authentication rejected (HTTP ${response.code}). Check your API key.")
                else ->
                    ConnectionTestUi.Failure("Endpoint returned HTTP ${response.code}.")
            }
        }
    } catch (t: Throwable) {
        val raw = t.message ?: t.javaClass.simpleName
        val safeMessage = raw.replace(apiKey, "[REDACTED]").replace(encodedKey, "[REDACTED]")
        ConnectionTestUi.Failure("Connection failed: $safeMessage")
    } finally {
        runCatching { client.dispatcher.executorService.shutdown() }
    }
}

private suspend fun testRelayEndpoint(serverUrl: String): ConnectionTestUi = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    val httpBase = when {
        serverUrl.startsWith("https://") || serverUrl.startsWith("http://") -> serverUrl
        serverUrl.startsWith("wss://") -> "https://" + serverUrl.removePrefix("wss://")
        serverUrl.startsWith("ws://") -> "http://" + serverUrl.removePrefix("ws://")
        else -> "https://$serverUrl"
    }
    val request = Request.Builder().url("$httpBase/health").get().build()

    try {
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) {
                ConnectionTestUi.Success("Relay reachable (HTTP ${response.code}).")
            } else {
                ConnectionTestUi.Failure("Relay returned HTTP ${response.code}.")
            }
        }
    } catch (t: Throwable) {
        ConnectionTestUi.Failure("Relay unreachable: ${t.message ?: t.javaClass.simpleName}")
    } finally {
        runCatching { client.dispatcher.executorService.shutdown() }
    }
}
