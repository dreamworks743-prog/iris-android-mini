package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.iris.mini.data.Memory
import com.iris.mini.memory.MemoryStore
import com.iris.mini.tools.Workspace
import java.util.Locale

/**
 * Feature C6 — Structured Memory inspector with amber conflict resolution banner,
 * live search, subject grouping, confidence badges, pin/delete controls, JSON export,
 * and confirmed "Delete all" wipe.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemorySheet(
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var refresh by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var statusNote by remember { mutableStateOf<String?>(null) }
    var showConfirmClear by remember { mutableStateOf(false) }

    val conflicts = remember(refresh) { MemoryStore.conflicts(context) }
    val allFacts = remember(refresh, searchQuery) {
        if (searchQuery.isBlank()) MemoryStore.all(context) else MemoryStore.search(context, searchQuery, limit = 50)
    }
    val grouped = remember(allFacts) { allFacts.groupBy { it.subject } }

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
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Memory",
                        color = IrisText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${allFacts.size} ${if (allFacts.size == 1) "fact" else "facts"}" +
                            if (conflicts.isNotEmpty()) " · ${conflicts.size} to review" else " · stored locally",
                        color = if (conflicts.isNotEmpty()) IrisAmber else IrisMuted,
                        fontSize = 12.sp,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("memory_close_button"),
                ) {
                    Icon(
                        imageVector = IrisIcons.Close,
                        contentDescription = "Close memory",
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Unresolved conflicts pinned at top in amber
            if (conflicts.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IrisSurfaceElevated)
                        .border(1.dp, IrisAmber.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "NEEDS CLARIFICATION (${conflicts.size})",
                        color = IrisAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.3.sp,
                    )
                    conflicts.take(4).forEach { conflict ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(IrisBackground)
                                .border(1.dp, IrisStroke, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "${conflict.subject} · ${conflict.predicate}",
                                color = IrisText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Saved: ${conflict.oldValue}\nNew: ${conflict.newValue}",
                                color = IrisMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        MemoryStore.resolveConflict(context, conflict.id, useNew = false)
                                        statusNote = "Kept saved value for ${conflict.predicate}."
                                        refresh++
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("memory_conflict_old_${conflict.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                        brush = SolidColor(IrisStrokeBright),
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                                ) {
                                    Text("Use old", fontSize = 12.sp)
                                }
                                Button(
                                    onClick = {
                                        MemoryStore.resolveConflict(context, conflict.id, useNew = true)
                                        statusNote = "Updated ${conflict.predicate} to new value."
                                        refresh++
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("memory_conflict_new_${conflict.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = IrisAmber,
                                        contentColor = IrisBackground,
                                    ),
                                ) {
                                    Text("Use new", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search people, dates, preferences…", color = IrisDisabled) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("memory_search_input"),
                shape = RoundedCornerShape(12.dp),
                colors = irisTextFieldColors(),
                textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
            )

            statusNote?.let { msg ->
                Text(text = msg, color = IrisGreen, fontSize = 12.sp)
            }

            if (grouped.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IrisBackground)
                        .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                        .padding(vertical = 26.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (searchQuery.isBlank()) "No structured memories yet." else "No facts match \"$searchQuery\".",
                        color = IrisMuted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Mention people, dates, or preferences while chatting and IRIS will keep them here.",
                        color = IrisDisabled,
                        fontSize = 11.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    grouped.forEach { (subject, facts) ->
                        item(key = "header_$subject") {
                            Text(
                                text = subject.uppercase(Locale.ROOT),
                                color = IrisTurquoise,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.3.sp,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                            )
                        }
                        items(facts, key = { it.id }) { fact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(IrisBackground)
                                    .border(
                                        width = 1.dp,
                                        color = if (fact.pinned) IrisGreen.copy(alpha = 0.55f) else IrisStroke,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${fact.predicate}: ${fact.value}",
                                        color = IrisText,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val pct = (fact.confidence * 100).toInt().coerceIn(1, 100)
                                        Text(
                                            text = "$pct% · ${fact.source}",
                                            color = IrisMuted,
                                            fontSize = 10.sp,
                                        )
                                        if (fact.pinned) {
                                            Text(
                                                text = "PINNED",
                                                color = IrisGreen,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (fact.pinned) "Unpin" else "Pin",
                                    color = if (fact.pinned) IrisGreen else IrisMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            MemoryStore.pin(context, fact.id, !fact.pinned)
                                            refresh++
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                )
                                IconButton(
                                    onClick = {
                                        MemoryStore.forget(context, fact.id)
                                        refresh++
                                    },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(
                                        imageVector = IrisIcons.Close,
                                        contentDescription = "Delete fact",
                                        tint = IrisMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Export + Delete All footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (!Workspace.isSet(context)) {
                            statusNote = "Pick a workspace folder in Settings to export JSON."
                        } else {
                            val file = MemoryStore.exportToWorkspace(context)
                            if (file != null) {
                                statusNote = "Exported memory to $file."
                                onFeedback("Exported memory to $file.")
                            } else {
                                statusNote = "Export failed — check workspace permissions."
                            }
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("memory_export_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = SolidColor(IrisStrokeBright),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                ) {
                    Text("Export JSON", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                OutlinedButton(
                    onClick = { showConfirmClear = true },
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("memory_delete_all_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                        brush = SolidColor(IrisError.copy(alpha = 0.6f)),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisError),
                ) {
                    Text("Delete all", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    if (showConfirmClear) {
        AlertDialog(
            onDismissRequest = { showConfirmClear = false },
            containerColor = IrisSurface,
            titleContentColor = IrisText,
            textContentColor = IrisMuted,
            title = { Text("Delete all memory?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text("This permanently erases all saved facts, conflict history, episodes, people notes, and legacy notes on this device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        MemoryStore.forgetAll(context)
                        Memory.clear(context)
                        showConfirmClear = false
                        statusNote = "All memory cleared."
                        onFeedback("All memory deleted.")
                        refresh++
                    },
                ) {
                    Text("Delete all", color = IrisError, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClear = false }) {
                    Text("Cancel", color = IrisMuted)
                }
            },
        )
    }
}
