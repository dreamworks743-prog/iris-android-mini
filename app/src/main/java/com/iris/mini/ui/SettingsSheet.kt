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
import android.content.ClipData
import android.content.ClipboardManager
import com.iris.mini.BuildConfig
import com.iris.mini.data.CrashReporter
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.memory.MemoryStore
import com.iris.mini.presence.Signals
import com.iris.mini.tools.BatteryGuide
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.GeminiLiveModels
import com.iris.mini.voice.SessionBus
import com.iris.mini.voice.WakeWordService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

private sealed class ConnectionTestUi {
    data object Idle : ConnectionTestUi()
    data object Testing : ConnectionTestUi()
    data class Success(
        val message: String,
        val liveModels: List<String> = emptyList(),
    ) : ConnectionTestUi()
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
    onOpenSelfCheck: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenPresence: () -> Unit = {},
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
    var voiceLanguage by remember { mutableStateOf(prefs.voiceLanguage) }
    var confirmWrites by remember { mutableStateOf(prefs.confirmWrites) }
    var wakeWordEnabled by remember { mutableStateOf(prefs.wakeWordEnabled) }
    var wakeWordChargingOnly by remember { mutableStateOf(prefs.wakeWordChargingOnly) }
    var crashUploadEnabled by remember { mutableStateOf(prefs.crashUploadEnabled) }
    var crashCopyNote by remember { mutableStateOf<String?>(null) }
    var testState by remember { mutableStateOf<ConnectionTestUi>(ConnectionTestUi.Idle) }
    var memoryCount by remember { mutableIntStateOf(Memory.load(context).size) }
    var structuredFactCount by remember { mutableIntStateOf(MemoryStore.all(context).size) }
    var conflictCount by remember { mutableIntStateOf(MemoryStore.conflicts(context).size) }

    val contactsGranted = isPermissionGranted(context, Manifest.permission.READ_CONTACTS)
    val callsGranted = isPermissionGranted(context, Manifest.permission.CALL_PHONE)
    val calendarGranted = isPermissionGranted(context, Manifest.permission.READ_CALENDAR)
    val cameraGranted = isPermissionGranted(context, Manifest.permission.CAMERA)
    val usageAccessGranted = remember(context) { Signals.hasUsageAccess(context) }
    val batteryAllowed = remember(context) { BatteryGuide.isIgnoringBatteryOptimizations(context) }
    val lastCrashTs = remember(context) { CrashReporter.lastCrashTimestamp(context) }
    val crashTimeFmt = remember { DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.ENGLISH) }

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
                        if (result.liveModels.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Available Live voice models on your key (tap to use):",
                                    color = IrisMuted,
                                    fontSize = 11.sp,
                                )
                                result.liveModels.take(4).forEach { liveModel ->
                                    val selected = model.trim().equals(liveModel, ignoreCase = true)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) IrisGreenDeep.copy(alpha = 0.45f) else IrisBackground,
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (selected) IrisGreen else IrisStroke,
                                                shape = RoundedCornerShape(10.dp),
                                            )
                                            .clickable { model = liveModel }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = liveModel,
                                            color = if (selected) IrisText else IrisMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (selected) {
                                            Icon(
                                                imageVector = IrisIcons.Check,
                                                contentDescription = "Selected model",
                                                tint = IrisGreen,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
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

            // Voice Selection Group (verified Gemini Live neural voices in a clean 2x2 grid)
            SettingsSectionCard(title = "GEMINI NEURAL VOICE") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Prefs.VOICES.chunked(2).forEach { rowVoices ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowVoices.forEach { name ->
                                val selected = voice.equals(name, ignoreCase = true)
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
                }
            }

            // Voice Language Group (F3: Auto / English / Hindi / Hinglish)
            SettingsSectionCard(title = "VOICE LANGUAGE") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Prefs.VOICE_LANGUAGES.chunked(2).forEach { rowLanguages ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowLanguages.forEach { (code, label) ->
                                val selected = voiceLanguage == code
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
                                        .clickable { voiceLanguage = code }
                                        .testTag("settings_lang_$code")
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
                                        text = label,
                                        color = if (selected) IrisText else IrisMuted,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Hinglish works best in live voice sessions; offline mode falls back cleanly if Hindi voice data is not installed.",
                        color = IrisMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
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

                // Battery Optimisation status row (F2)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Battery optimisation · ${if (batteryAllowed) "Allowed" else "Restricted"}",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Allow unrestricted background activity so voice sessions stay alive.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(
                        onClick = { BatteryGuide.openBatterySettings(context) },
                        modifier = Modifier.testTag("settings_battery_fix_button"),
                    ) {
                        Text("Fix", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Wake Word (Beta) Group (F9)
            SettingsSectionCard(title = "WAKE WORD (BETA)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hey IRIS wake word",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Listens offline for \"Hey IRIS\". Auto-stops after 30 min idle. Uses extra battery.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && !isPermissionGranted(context, Manifest.permission.RECORD_AUDIO)) {
                                onRequestPermission(Manifest.permission.RECORD_AUDIO)
                                wakeWordEnabled = false
                            } else {
                                wakeWordEnabled = enabled
                                prefs.wakeWordEnabled = enabled
                                if (enabled) {
                                    WakeWordService.start(context)
                                } else {
                                    WakeWordService.stop(context)
                                }
                            }
                        },
                        modifier = Modifier.testTag("settings_wake_word_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IrisBackground,
                            checkedTrackColor = IrisGreen,
                            uncheckedThumbColor = IrisMuted,
                            uncheckedTrackColor = IrisBackground,
                            uncheckedBorderColor = IrisStroke,
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Only while charging",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Stop listening automatically when unplugged.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = wakeWordChargingOnly,
                        onCheckedChange = { checked ->
                            wakeWordChargingOnly = checked
                            prefs.wakeWordChargingOnly = checked
                        },
                        modifier = Modifier.testTag("settings_wake_charging_switch"),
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PermissionChip(
                        label = "Calendar",
                        granted = calendarGranted,
                        onClick = { onRequestPermission(Manifest.permission.READ_CALENDAR) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_perm_calendar"),
                    )
                    PermissionChip(
                        label = "Camera",
                        granted = cameraGranted,
                        onClick = { onRequestPermission(Manifest.permission.CAMERA) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_perm_camera"),
                    )
                }
                PermissionChip(
                    label = if (usageAccessGranted) "Usage access (Presence)" else "Usage access (opt-in for Presence)",
                    granted = usageAccessGranted,
                    onClick = { Signals.openUsageAccessSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_perm_usage_access"),
                )
            }

            // Mind Upgrade v0.7.0 Sections: Self-Model, Structured Memory, Presence
            SettingsSectionCard(title = "SELF-MODEL") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Self-Check & Bug Diagnosis",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Read-only bundled source index, live diagnostics, and bug reports.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenSelfCheck()
                        },
                        modifier = Modifier.testTag("settings_open_self_check"),
                    ) {
                        Text("Open", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            SettingsSectionCard(title = "MEMORY") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Structured Memory · $structuredFactCount ${if (structuredFactCount == 1) "fact" else "facts"}",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (conflictCount > 0) {
                                "$conflictCount ${if (conflictCount == 1) "conflict" else "conflicts"} waiting for your choice."
                            } else {
                                "Subject-grouped facts, pinning, contradiction review, and JSON export."
                            },
                            color = if (conflictCount > 0) IrisAmber else IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenMemory()
                        },
                        modifier = Modifier.testTag("settings_open_memory"),
                    ) {
                        Text("Inspect", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            SettingsSectionCard(title = "PRESENCE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                !prefs.presenceEnabled -> "Presence · Off"
                                prefs.presenceAutoSpeak -> "Presence · Active + Auto-Speak"
                                else -> "Presence · Dry-run (log only)"
                            },
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Private on-device focus nudges, quiet hours, and private-app exclusions.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenPresence()
                        },
                        modifier = Modifier.testTag("settings_open_presence"),
                    ) {
                        Text("Configure", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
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
                        val totalSaved = memoryCount + structuredFactCount
                        Text(
                            text = "$totalSaved saved ${if (totalSaved == 1) "memory" else "memories"}",
                            color = IrisText,
                            fontSize = 13.sp,
                        )
                        Text(
                            text = "Stored in local SQLite on this device.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    if (memoryCount > 0 || structuredFactCount > 0) {
                        TextButton(
                            onClick = {
                                Memory.clear(context)
                                MemoryStore.forgetAll(context)
                                memoryCount = 0
                                structuredFactCount = 0
                                conflictCount = 0
                            },
                            modifier = Modifier.testTag("settings_clear_memory"),
                        ) {
                            Text("Clear", color = IrisError, fontSize = 12.sp)
                        }
                    }
                }

                // Crash reporting toggle & last report copy (F1)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Send crash reports",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (lastCrashTs != null) {
                                val formatted = Instant.ofEpochMilli(lastCrashTs)
                                    .atZone(ZoneId.systemDefault())
                                    .format(crashTimeFmt)
                                "Last crash: $formatted (relay-only upload)."
                            } else {
                                "Last crash: None"
                            },
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = crashUploadEnabled,
                        onCheckedChange = { crashUploadEnabled = it },
                        modifier = Modifier.testTag("settings_crash_upload_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IrisBackground,
                            checkedTrackColor = IrisGreen,
                            uncheckedThumbColor = IrisMuted,
                            uncheckedTrackColor = IrisBackground,
                            uncheckedBorderColor = IrisStroke,
                        ),
                    )
                }

                if (lastCrashTs != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = crashCopyNote ?: "Copy sanitized crash JSON for bug reports.",
                            color = if (crashCopyNote != null) IrisGreen else IrisMuted,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                val report = CrashReporter.lastCrashReport(context)
                                if (report != null) {
                                    val cm = context.getSystemService(ClipboardManager::class.java)
                                    cm?.setPrimaryClip(ClipData.newPlainText("IRIS Crash Report", report))
                                    crashCopyNote = "Copied last crash report."
                                } else {
                                    crashCopyNote = "No crash report on disk."
                                }
                            },
                            modifier = Modifier.testTag("settings_copy_crash_button"),
                        ) {
                            Text("Copy last report", color = IrisGreen, fontSize = 12.sp)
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
                        prefs.voiceLanguage = voiceLanguage
                        prefs.confirmWrites = confirmWrites
                        prefs.wakeWordEnabled = wakeWordEnabled
                        prefs.wakeWordChargingOnly = wakeWordChargingOnly
                        prefs.crashUploadEnabled = crashUploadEnabled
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

private suspend fun testGeminiEndpoint(apiKey: String): ConnectionTestUi {
    return when (val result = GeminiLiveModels.discoverLiveModels(apiKey)) {
        is GeminiLiveModels.DiscoveryResult.Success -> {
            val count = result.liveModels.size
            val summary = if (count > 0) {
                "Connected — Gemini API verified (HTTP ${result.httpCode}). Found $count Live voice ${if (count == 1) "model" else "models"}."
            } else {
                "Connected (HTTP ${result.httpCode}), but no Live audio models were listed for this key."
            }
            ConnectionTestUi.Success(message = summary, liveModels = result.liveModels)
        }
        is GeminiLiveModels.DiscoveryResult.Failure -> {
            ConnectionTestUi.Failure(result.message)
        }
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
