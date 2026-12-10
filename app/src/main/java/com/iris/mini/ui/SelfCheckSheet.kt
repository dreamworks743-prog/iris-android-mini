package com.iris.mini.ui

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.selfmodel.Diagnostics
import com.iris.mini.selfmodel.SelfTools
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Feature A6 — Self-Check sheet for evidence-backed self-diagnosis, runtime diagnostics
 * copying, and quick access to the last 3 saved Markdown bug reports.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelfCheckSheet(
    onDiagnose: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var problemText by remember { mutableStateOf("") }
    var copyFeedback by remember { mutableStateOf<String?>(null) }
    val diagnostics = remember { Diagnostics.bundle(context) }
    val recentReports = remember { SelfTools.recentReports(context, limit = 3) }
    val dateFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.ENGLISH) }

    fun copyText(label: String, text: String, note: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        copyFeedback = note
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
                        text = "Self-Check",
                        color = IrisText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Read-only source inspection & runtime diagnostics",
                        color = IrisMuted,
                        fontSize = 12.sp,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("self_check_close_button"),
                ) {
                    Icon(
                        imageVector = IrisIcons.Close,
                        contentDescription = "Close self-check",
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Diagnose prompt box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "ASK IRIS TO DIAGNOSE",
                    color = IrisMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
                OutlinedTextField(
                    value = problemText,
                    onValueChange = { problemText = it },
                    label = { Text("What is wrong?") },
                    placeholder = { Text("e.g. Voice input stops after switching apps", color = IrisDisabled) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("self_check_problem_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
                )
                Button(
                    onClick = {
                        val cleaned = problemText.trim()
                        if (cleaned.isNotEmpty()) {
                            onDismiss()
                            onDiagnose(
                                "Diagnose this issue in your own app using get_runtime_diagnostics, " +
                                    "search_own_source, and write_bug_report: $cleaned",
                            )
                        }
                    },
                    enabled = problemText.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("self_check_diagnose_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisGreen,
                        contentColor = IrisBackground,
                        disabledContainerColor = IrisBackground,
                        disabledContentColor = IrisDisabled,
                    ),
                ) {
                    Text("Diagnose", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }

            copyFeedback?.let { msg ->
                Text(
                    text = msg,
                    color = IrisGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            // System Diagnostics card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "SYSTEM",
                        color = IrisMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                    )
                    TextButton(
                        onClick = { copyText("IRIS Diagnostics", diagnostics, "Diagnostics copied to clipboard.") },
                        modifier = Modifier.testTag("self_check_copy_diagnostics"),
                    ) {
                        Text("Copy", color = IrisGreen, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Text(
                    text = diagnostics,
                    color = IrisText,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(IrisBackground)
                        .border(1.dp, IrisStroke, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                )
            }

            // Last 3 bug reports
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisSurfaceElevated.copy(alpha = 0.65f))
                    .border(1.dp, IrisStroke, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "RECENT REPORTS (TAP TO COPY)",
                    color = IrisMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
                if (recentReports.isEmpty()) {
                    Text(
                        text = "No bug reports written yet. Run Diagnose above or ask IRIS to inspect a bug.",
                        color = IrisMuted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                } else {
                    recentReports.forEach { report ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(IrisBackground)
                                .border(1.dp, IrisStroke, RoundedCornerShape(12.dp))
                                .clickable {
                                    copyText(
                                        "IRIS Bug Report",
                                        report.content,
                                        "Copied \"${report.title}\" to clipboard.",
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = report.title,
                                    color = IrisText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "Copy",
                                    color = IrisGreen,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${dateFmt.format(Date(report.timestamp))} · ${report.name}",
                                color = IrisMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
