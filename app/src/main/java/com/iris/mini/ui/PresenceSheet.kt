package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.mini.data.Prefs
import com.iris.mini.presence.Decision
import com.iris.mini.presence.PresenceObserver
import com.iris.mini.presence.Signals
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Feature B9 — Presence sheet with transparent privacy disclosure, master switch (OFF by default),
 * dry-run Auto-Speak toggle, live "What I see now" trust card, quiet hours, hourly budget,
 * private apps exclusion list, and local decision audit log.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresenceSheet(
    prefs: Prefs,
    onTogglePresence: (Boolean) -> Boolean,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val observing by PresenceObserver.observing.collectAsStateWithLifecycle()

    var refresh by remember { mutableIntStateOf(0) }
    var enabled by remember { mutableStateOf(prefs.presenceEnabled) }
    var autoSpeak by remember { mutableStateOf(prefs.presenceAutoSpeak) }
    var quietStart by remember { mutableIntStateOf(prefs.presenceQuietStart) }
    var quietEnd by remember { mutableIntStateOf(prefs.presenceQuietEnd) }
    var maxPerHour by remember { mutableIntStateOf(prefs.presenceMaxPerHour) }
    var privateApps by remember { mutableStateOf(prefs.presencePrivateApps) }
    var statusNote by remember { mutableStateOf<String?>(null) }

    val hasUsageAccess = remember(refresh) { Signals.hasUsageAccess(context) }
    val snapshot = remember(refresh, enabled, quietStart, quietEnd, maxPerHour) {
        PresenceObserver.evaluateNow(context, recordEvent = false)
    }
    val recentEvents = remember(refresh, observing) { PresenceObserver.recentEvents(context, limit = 8) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.ENGLISH) }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Presence",
                        color = IrisText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (observing) "Observing locally · on-device only" else "Off by default · private & local",
                        color = if (observing) IrisGreen else IrisMuted,
                        fontSize = 12.sp,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("presence_close_button"),
                ) {
                    Icon(
                        imageVector = IrisIcons.Close,
                        contentDescription = "Close presence",
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Transparent privacy disclosure
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "WHAT PRESENCE RECORDS",
                    color = IrisMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
                Text(
                    text = "Only which app category is in front, how long it stays open, screen state, " +
                        "headphones, and motion — all evaluated by a local formula on this phone. " +
                        "No camera, no screenshots, no cloud upload, and private apps are ignored.",
                    color = IrisText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }

            // Usage Access + Master Switch + Auto-Speak
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Android Usage Access",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = if (hasUsageAccess) "Granted" else "Required before Presence can observe",
                            color = if (hasUsageAccess) IrisGreen else IrisAmber,
                            fontSize = 11.sp,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            Signals.openUsageAccessSettings(context)
                            refresh++
                        },
                        modifier = Modifier.testTag("presence_usage_access_button"),
                        shape = RoundedCornerShape(10.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                            brush = SolidColor(if (hasUsageAccess) IrisGreen else IrisAmber),
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (hasUsageAccess) IrisGreen else IrisAmber,
                        ),
                    ) {
                        Text(if (hasUsageAccess) "Open" else "Grant", fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable Presence",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Starts in dry-run log mode until Auto-Speak is enabled.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { wantOn ->
                            if (wantOn && !Signals.hasUsageAccess(context)) {
                                statusNote = "Cannot start: grant Usage Access first."
                                enabled = false
                            } else {
                                prefs.presenceEnabled = wantOn
                                val started = onTogglePresence(wantOn)
                                enabled = if (wantOn) started else false
                                statusNote = if (wantOn && !started) {
                                    "Usage Access is required to start Presence."
                                } else if (wantOn) {
                                    "Presence observation started."
                                } else {
                                    "Presence observation stopped."
                                }
                                refresh++
                            }
                        },
                        modifier = Modifier.testTag("presence_master_switch"),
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
                            text = "Auto-Speak nudges",
                            color = IrisText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "When off, IRIS only logs decisions so you can verify tuning first.",
                            color = IrisMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Switch(
                        checked = autoSpeak,
                        onCheckedChange = {
                            autoSpeak = it
                            prefs.presenceAutoSpeak = it
                            statusNote = if (it) "Auto-Speak nudges enabled." else "Dry-run mode (log only)."
                        },
                        modifier = Modifier.testTag("presence_autospeak_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = IrisBackground,
                            checkedTrackColor = IrisTurquoise,
                            uncheckedThumbColor = IrisMuted,
                            uncheckedTrackColor = IrisBackground,
                            uncheckedBorderColor = IrisStroke,
                        ),
                    )
                }
            }

            statusNote?.let {
                Text(text = it, color = IrisGreen, fontSize = 12.sp)
            }

            // Live "What I see now" trust card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(IrisBackground)
                    .border(1.dp, IrisStrokeBright, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "WHAT I SEE NOW",
                        color = IrisTurquoise,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                    )
                    TextButton(onClick = { refresh++ }) {
                        Text("Refresh", color = IrisGreen, fontSize = 11.sp)
                    }
                }
                if (!snapshot.usageAccessGranted) {
                    Text(
                        text = "I cannot see your screen activity — Usage Access is off.",
                        color = IrisMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    val decisionLabel = when (val d = snapshot.decision) {
                        is Decision.Speak -> "SPEAK (score ${String.format(Locale.ENGLISH, "%.1f", d.score)}) — ${d.reason}"
                        is Decision.Suppress -> "SUPPRESS — ${d.reason}"
                    }
                    Text(
                        text = "${snapshot.appLabel} (${snapshot.category}), ${snapshot.minutesInApp} min",
                        color = IrisText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Decision: $decisionLabel",
                        color = if (snapshot.decision is Decision.Speak) IrisGreen else IrisMuted,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "Relationship depth: ${String.format(Locale.ENGLISH, "%.2f", snapshot.relationshipScore)} · " +
                            if (snapshot.headphones) "Headphones connected" else "Phone speaker",
                        color = IrisDisabled,
                        fontSize = 11.sp,
                    )
                }
            }

            // Quiet hours + hourly budget + private apps
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "BOUNDARIES & QUIET HOURS",
                    color = IrisMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quiet hours: ${String.format(Locale.ENGLISH, "%02d:00", quietStart)} – ${String.format(Locale.ENGLISH, "%02d:00", quietEnd)}",
                        color = IrisText,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = {
                            quietStart = (quietStart + 1) % 24
                            prefs.presenceQuietStart = quietStart
                        }) { Text("Start +1h", color = IrisGreen, fontSize = 11.sp) }
                        TextButton(onClick = {
                            quietEnd = (quietEnd + 1) % 24
                            prefs.presenceQuietEnd = quietEnd
                        }) { Text("End +1h", color = IrisGreen, fontSize = 11.sp) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Max nudges per hour: $maxPerHour",
                        color = IrisText,
                        fontSize = 12.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1, 2, 3).forEach { cap ->
                            OutlinedButton(
                                onClick = {
                                    maxPerHour = cap
                                    prefs.presenceMaxPerHour = cap
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                    brush = SolidColor(if (maxPerHour == cap) IrisGreen else IrisStroke),
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (maxPerHour == cap) IrisGreen else IrisMuted,
                                ),
                            ) {
                                Text("$cap", fontSize = 12.sp)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = privateApps,
                    onValueChange = { privateApps = it },
                    label = { Text("Private apps (comma-separated)") },
                    placeholder = { Text("e.g. com.bank.app, notes", color = IrisDisabled) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("presence_private_apps_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 12.sp),
                )
                Button(
                    onClick = {
                        prefs.presencePrivateApps = privateApps
                        statusNote = "Saved Presence boundaries."
                        onFeedback("Presence settings saved.")
                        refresh++
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("presence_save_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisGreen,
                        contentColor = IrisBackground,
                    ),
                ) {
                    Text("Save Private Apps", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }

            // Local decision log
            if (recentEvents.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IrisSurfaceElevated.copy(alpha = 0.5f))
                        .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "RECENT PRESENCE LOG",
                        color = IrisMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                    )
                    recentEvents.forEach { ev ->
                        Text(
                            text = "${timeFmt.format(Date(ev.ts))} · ${ev.kind} · ${ev.category} · ${ev.text}",
                            color = if (ev.kind == "NUDGE") IrisGreen else IrisMuted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
    }
}
