package com.iris.mini.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.data.TranscriptStore
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * F10 — Saved conversation transcript sheet with live search, tap-to-copy,
 * Markdown export into the SAF workspace, and one-tap DPDP "Delete all".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscriptSheet(
    liveMessages: List<SessionBus.Message>,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var query by remember { mutableStateOf("") }
    var savedRows by remember { mutableStateOf<List<TranscriptStore.Row>>(emptyList()) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val hasWorkspace = remember(context) { Workspace.isSet(context) }

    val timeFmt = remember { DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.ENGLISH) }

    LaunchedEffect(query, liveMessages.size) {
        savedRows = withContext(Dispatchers.IO) {
            if (query.isBlank()) TranscriptStore.recent(context, limit = 100)
            else TranscriptStore.search(context, query, limit = 50)
        }
    }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Transcript",
                        color = IrisText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Saved locally in SQLite · tap any line to copy",
                        color = IrisMuted,
                        fontSize = 11.sp,
                    )
                }
                TextButton(
                    onClick = { confirmDeleteAll = true },
                    modifier = Modifier.testTag("transcript_delete_all_button"),
                ) {
                    Text("Delete all", color = IrisError, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search conversations") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("transcript_search_input"),
                shape = RoundedCornerShape(14.dp),
                colors = irisTextFieldColors(),
                textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            val name = withContext(Dispatchers.IO) {
                                TranscriptStore.exportToWorkspace(context)
                            }
                            if (name != null) {
                                onFeedback("Exported $name to ${Workspace.label(context)}.")
                            } else {
                                onFeedback("Could not export — set a workspace folder in Settings.")
                            }
                        }
                    },
                    enabled = hasWorkspace && savedRows.isNotEmpty(),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("transcript_export_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = hasWorkspace && savedRows.isNotEmpty()).copy(
                        brush = SolidColor(if (hasWorkspace) IrisStrokeBright else IrisStroke),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = IrisText,
                        disabledContentColor = IrisDisabled,
                    ),
                ) {
                    Text("Export .md", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }

                Text(
                    text = if (hasWorkspace) {
                        "Exports to ${Workspace.label(context)}"
                    } else {
                        "Pick a workspace in Settings to enable Markdown export."
                    },
                    color = IrisMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
            }

            if (savedRows.isEmpty() && liveMessages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (query.isBlank()) "No saved conversations yet." else "No matches for \"$query\".",
                        color = IrisMuted,
                        fontSize = 13.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 380.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (query.isBlank() && liveMessages.isNotEmpty() && savedRows.isEmpty()) {
                        items(liveMessages, key = { "live-${it.id}" }) { msg ->
                            TranscriptItemCard(
                                speaker = when (msg.role) {
                                    SessionBus.Role.USER -> "YOU"
                                    SessionBus.Role.AGENT -> "IRIS"
                                    SessionBus.Role.SYSTEM -> "SYSTEM"
                                },
                                time = "Live",
                                text = msg.text,
                                isAgent = msg.role == SessionBus.Role.AGENT,
                                onClick = {
                                    copyToClipboard(context, msg.text)
                                    onFeedback("Copied to clipboard.")
                                },
                            )
                        }
                    } else {
                        items(savedRows, key = { it.id }) { row ->
                            val formattedTime = runCatching {
                                Instant.ofEpochMilli(row.ts)
                                    .atZone(ZoneId.systemDefault())
                                    .format(timeFmt)
                            }.getOrDefault("")
                            val speaker = when (row.role.uppercase(Locale.ROOT)) {
                                "USER" -> "YOU"
                                "AGENT" -> "IRIS"
                                else -> "SYSTEM"
                            }
                            TranscriptItemCard(
                                speaker = speaker,
                                time = formattedTime,
                                text = row.text,
                                isAgent = row.role.equals("AGENT", ignoreCase = true),
                                onClick = {
                                    copyToClipboard(context, row.text)
                                    onFeedback("Copied to clipboard.")
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            containerColor = IrisSurface,
            title = { Text("Delete all local data?", color = IrisText, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "This permanently clears all saved transcripts, the tool audit log, and saved memories on this device.",
                    color = IrisMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDeleteAll = false
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                TranscriptStore.deleteAllUserData(context)
                            }
                            SessionBus.clear()
                            savedRows = emptyList()
                            onFeedback("Deleted all transcripts, audit logs, and memories.")
                        }
                    },
                    modifier = Modifier.testTag("transcript_confirm_delete_all"),
                ) {
                    Text("Delete all", color = IrisError, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text("Cancel", color = IrisMuted)
                }
            },
        )
    }
}

@Composable
private fun TranscriptItemCard(
    speaker: String,
    time: String,
    text: String,
    isAgent: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(IrisSurfaceElevated)
            .border(1.dp, IrisStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = speaker,
                color = if (isAgent) IrisGreen else IrisMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
            )
            Spacer(Modifier.width(8.dp))
            Text(text = time, color = IrisDisabled, fontSize = 10.sp)
        }
        Text(text = text, color = IrisText, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

private fun copyToClipboard(context: android.content.Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText("IRIS Transcript", text))
}
