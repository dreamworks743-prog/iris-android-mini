package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.data.AuditLog
import com.iris.mini.data.Memory
import com.iris.mini.tools.ToolRegistry
import com.iris.mini.tools.Workspace
import com.iris.mini.voice.SessionBus
import org.json.JSONObject

enum class QuickActionType {
    WebSearch,
    LaunchApps,
    Remember,
    QuickTools,
}

private data class CapabilityTileData(
    val type: QuickActionType,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tag: String,
)

private val RealCapabilities = listOf(
    CapabilityTileData(
        type = QuickActionType.WebSearch,
        title = "Web Search",
        subtitle = "Find info",
        icon = IrisIcons.WebSearch,
        tag = "quick_action_search",
    ),
    CapabilityTileData(
        type = QuickActionType.LaunchApps,
        title = "Launch Apps",
        subtitle = "Open an app",
        icon = IrisIcons.LaunchApp,
        tag = "quick_action_apps",
    ),
    CapabilityTileData(
        type = QuickActionType.Remember,
        title = "Remember",
        subtitle = "Save a fact",
        icon = IrisIcons.Remember,
        tag = "quick_action_remember",
    ),
    CapabilityTileData(
        type = QuickActionType.QuickTools,
        title = "Quick Tools",
        subtitle = "Skills & files",
        icon = IrisIcons.QuickTools,
        tag = "quick_action_tools",
    ),
)

/**
 * Compact capability strip wired exclusively to existing ToolRegistry, Memory, Workspace,
 * and QuickJS Powers functions.
 */
@Composable
fun QuickActionStrip(
    onSelect: (QuickActionType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(IrisSurface.copy(alpha = 0.85f))
            .border(1.dp, IrisStroke, shape),
    ) {
        val compact = maxWidth < 330.dp
        if (compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RealCapabilities.forEachIndexed { index, item ->
                    CapabilityTile(
                        item = item,
                        onClick = { onSelect(item.type) },
                        modifier = Modifier.width(88.dp),
                    )
                    if (index < RealCapabilities.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(34.dp)
                                .background(IrisStroke),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RealCapabilities.forEachIndexed { index, item ->
                    CapabilityTile(
                        item = item,
                        onClick = { onSelect(item.type) },
                        modifier = Modifier.weight(1f),
                    )
                    if (index < RealCapabilities.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(34.dp)
                                .background(IrisStroke),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityTile(
    item: CapabilityTileData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .testTag(item.tag)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.title,
            tint = IrisGreen,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = IrisText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = item.subtitle,
            color = IrisMuted,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Interactive action sheet backed directly by [ToolRegistry], [Memory], [Workspace],
 * and [AuditLog]. Every control executes the real underlying tool and logs its outcome.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickActionSheet(
    action: QuickActionType,
    onDismiss: () -> Unit,
    onOpenPowers: () -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenScreenAsk: () -> Unit,
    onOpenSelfCheck: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenPresence: () -> Unit = {},
    wakeWordActive: Boolean,
    onToggleWakeWord: () -> Unit,
    onToolResult: (String) -> Unit,
) {
    val context = LocalContext.current
    val registry = remember(context) { ToolRegistry(context) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun runTool(name: String, args: JSONObject = JSONObject()): String {
        val result = registry.execute(name, args)
        AuditLog.record(
            context,
            name,
            args.toString(),
            result.text,
            if (result.ok) "ok" else "error",
        )
        SessionBus.note(result.text)
        if (result.ok) {
            SessionBus.triggerSuccessPulse()
        }
        onToolResult(result.text)
        return result.text
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = IrisSurface,
        contentColor = IrisText,
        scrimColor = IrisBackground.copy(alpha = 0.72f),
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
            when (action) {
                QuickActionType.WebSearch -> WebSearchContent(
                    onSearchGoogle = { query ->
                        runTool("search_google", JSONObject().put("query", query))
                        onDismiss()
                    },
                    onSearchYouTube = { query ->
                        runTool("search_youtube", JSONObject().put("query", query))
                        onDismiss()
                    },
                )

                QuickActionType.LaunchApps -> LaunchAppContent(
                    onLaunch = { appName ->
                        runTool("open_app", JSONObject().put("app_name", appName))
                        onDismiss()
                    },
                )

                QuickActionType.Remember -> RememberContent(
                    onSaveFact = { fact ->
                        runTool("remember", JSONObject().put("text", fact))
                    },
                    onForgetFact = { fact ->
                        Memory.forget(context, fact)
                        val msg = "Removed saved memory."
                        SessionBus.note(msg)
                        onToolResult(msg)
                    },
                    onClearAll = {
                        Memory.clear(context)
                        val msg = "Cleared all saved memories."
                        SessionBus.note(msg)
                        onToolResult(msg)
                    },
                    onOpenStructuredMemory = {
                        onDismiss()
                        onOpenMemory()
                    },
                )

                QuickActionType.QuickTools -> QuickToolsContent(
                    workspaceLabel = Workspace.label(context),
                    hasWorkspace = Workspace.isSet(context),
                    wakeWordActive = wakeWordActive,
                    onOpenPowers = {
                        onDismiss()
                        onOpenPowers()
                    },
                    onOpenRoutines = {
                        onDismiss()
                        onOpenRoutines()
                    },
                    onOpenScreenAsk = {
                        onDismiss()
                        onOpenScreenAsk()
                    },
                    onOpenSelfCheck = {
                        onDismiss()
                        onOpenSelfCheck()
                    },
                    onOpenMemory = {
                        onDismiss()
                        onOpenMemory()
                    },
                    onOpenPresence = {
                        onDismiss()
                        onOpenPresence()
                    },
                    onToggleWakeWord = {
                        onToggleWakeWord()
                    },
                    onCheckTime = { runTool("get_time") },
                    onListFiles = { runTool("list_files") },
                    onMediaAction = { media -> runTool("media_control", JSONObject().put("action", media)) },
                    onOpenUrl = { url ->
                        runTool("open_url", JSONObject().put("url", url))
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun WebSearchContent(
    onSearchGoogle: (String) -> Unit,
    onSearchYouTube: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    Text("Web Search", color = IrisText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text(
        text = "Opens search results directly in your device browser.",
        color = IrisMuted,
        fontSize = 12.sp,
    )
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        label = { Text("Search query") },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_search_input"),
        shape = RoundedCornerShape(14.dp),
        colors = irisTextFieldColors(),
        textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = { onSearchGoogle(query.trim()) },
            enabled = query.isNotBlank(),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("quick_search_google_button"),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = IrisGreen,
                contentColor = IrisBackground,
                disabledContainerColor = IrisSurfaceElevated,
                disabledContentColor = IrisDisabled,
            ),
        ) {
            Text("Search Google", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        OutlinedButton(
            onClick = { onSearchYouTube(query.trim()) },
            enabled = query.isNotBlank(),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("quick_search_youtube_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = query.isNotBlank()).copy(
                brush = SolidColor(if (query.isNotBlank()) IrisStrokeBright else IrisStroke),
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = IrisText,
                disabledContentColor = IrisDisabled,
            ),
        ) {
            Text("YouTube", fontSize = 13.sp)
        }
    }
}

@Composable
private fun LaunchAppContent(onLaunch: (String) -> Unit) {
    var appName by remember { mutableStateOf("") }
    Text("Launch App", color = IrisText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text(
        text = "Enter an installed app's name (such as Camera, Clock, or Chrome).",
        color = IrisMuted,
        fontSize = 12.sp,
    )
    OutlinedTextField(
        value = appName,
        onValueChange = { appName = it },
        label = { Text("App name") },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_launch_input"),
        shape = RoundedCornerShape(14.dp),
        colors = irisTextFieldColors(),
        textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
    )
    Button(
        onClick = { onLaunch(appName.trim()) },
        enabled = appName.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("quick_launch_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = IrisGreen,
            contentColor = IrisBackground,
            disabledContainerColor = IrisSurfaceElevated,
            disabledContentColor = IrisDisabled,
        ),
    ) {
        Text("Launch", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
private fun RememberContent(
    onSaveFact: (String) -> String,
    onForgetFact: (String) -> Unit,
    onClearAll: () -> Unit,
    onOpenStructuredMemory: () -> Unit,
) {
    val context = LocalContext.current
    var fact by remember { mutableStateOf("") }
    var savedItems by remember { mutableStateOf(Memory.load(context)) }
    var feedback by remember { mutableStateOf<String?>(null) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Remember", color = IrisText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Stored in local SQLite and injected into IRIS at session start.",
                color = IrisMuted,
                fontSize = 12.sp,
            )
        }
        if (savedItems.isNotEmpty()) {
            TextButton(
                onClick = {
                    onClearAll()
                    savedItems = emptyList()
                    feedback = "All saved memories cleared."
                },
                modifier = Modifier.testTag("memory_clear_button"),
            ) {
                Text("Clear", color = IrisError, fontSize = 12.sp)
            }
        }
    }

    OutlinedTextField(
        value = fact,
        onValueChange = { fact = it },
        label = { Text("Fact to remember") },
        placeholder = { Text("e.g., I prefer concise morning briefings", color = IrisDisabled) },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_remember_input"),
        shape = RoundedCornerShape(14.dp),
        colors = irisTextFieldColors(),
        textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
    )

    Button(
        onClick = {
            val res = onSaveFact(fact.trim())
            fact = ""
            savedItems = Memory.load(context)
            feedback = res
        },
        enabled = fact.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("quick_remember_save_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = IrisGreen,
            contentColor = IrisBackground,
            disabledContainerColor = IrisSurfaceElevated,
            disabledContentColor = IrisDisabled,
        ),
    ) {
        Text("Save Fact", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }

    OutlinedButton(
        onClick = onOpenStructuredMemory,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("quick_remember_structured_button"),
        shape = RoundedCornerShape(12.dp),
        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisTurquoise)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisTurquoise),
    ) {
        Text("Open Structured Memory & Conflicts", fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }

    feedback?.let {
        Text(text = it, color = IrisGreen, fontSize = 12.sp)
    }

    Spacer(Modifier.height(2.dp))
    Text(
        text = "Saved memories (${savedItems.size})",
        color = IrisMuted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
    if (savedItems.isEmpty()) {
        Text("No saved memories yet.", color = IrisDisabled, fontSize = 13.sp)
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 190.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            savedItems.forEach { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(IrisSurfaceElevated)
                        .border(1.dp, IrisStroke, RoundedCornerShape(10.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "• $entry",
                        color = IrisText,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            onForgetFact(entry)
                            savedItems = Memory.load(context)
                        },
                    ) {
                        Icon(
                            imageVector = IrisIcons.Close,
                            contentDescription = "Forget fact",
                            tint = IrisMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolsContent(
    workspaceLabel: String,
    hasWorkspace: Boolean,
    wakeWordActive: Boolean,
    onOpenPowers: () -> Unit,
    onOpenRoutines: () -> Unit,
    onOpenScreenAsk: () -> Unit,
    onOpenSelfCheck: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPresence: () -> Unit,
    onToggleWakeWord: () -> Unit,
    onCheckTime: () -> String,
    onListFiles: () -> String,
    onMediaAction: (String) -> String,
    onOpenUrl: (String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var toolOutput by remember { mutableStateOf<String?>(null) }

    Text("Quick Tools", color = IrisText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    Text(
        text = "Run built-in device tools, routines, screen reading, or the 108 QuickJS skills library.",
        color = IrisMuted,
        fontSize = 12.sp,
    )

    Button(
        onClick = onOpenPowers,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("quick_tools_powers_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = IrisGreenDeep,
            contentColor = IrisText,
        ),
    ) {
        Text("Open 108 Skills Library (QuickJS)", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onOpenRoutines,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .testTag("quick_tools_routines_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisGreen)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisGreen),
        ) {
            Text("Routines", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        OutlinedButton(
            onClick = onOpenScreenAsk,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .testTag("quick_tools_screen_ask_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStrokeBright)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
        ) {
            Text("Read Screen", fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = onOpenSelfCheck,
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .testTag("quick_tools_self_check_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisTurquoise)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisTurquoise),
        ) {
            Text("Self-Check", fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        OutlinedButton(
            onClick = onOpenMemory,
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .testTag("quick_tools_memory_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStrokeBright)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
        ) {
            Text("Memory", fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        OutlinedButton(
            onClick = onOpenPresence,
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .testTag("quick_tools_presence_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStrokeBright)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
        ) {
            Text("Presence", fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }

    OutlinedButton(
        onClick = onToggleWakeWord,
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("quick_tools_wake_word_button"),
        shape = RoundedCornerShape(12.dp),
        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
            brush = SolidColor(if (wakeWordActive) IrisGreen else IrisStroke),
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = if (wakeWordActive) IrisGreen else IrisMuted,
        ),
    ) {
        Text(
            text = if (wakeWordActive) "Hey IRIS Wake Word: ON (tap to stop)" else "Hey IRIS Wake Word: OFF",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = { toolOutput = onCheckTime() },
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .testTag("quick_tools_time_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStrokeBright)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
        ) {
            Text("Local Time", fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }

        OutlinedButton(
            onClick = { toolOutput = onListFiles() },
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .testTag("quick_tools_files_button"),
            shape = RoundedCornerShape(12.dp),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                brush = SolidColor(if (hasWorkspace) IrisStrokeBright else IrisStroke),
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (hasWorkspace) IrisText else IrisMuted,
            ),
        ) {
            Text("List Files", fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }

    if (hasWorkspace) {
        Text("Workspace: $workspaceLabel", color = IrisMuted, fontSize = 11.sp)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("previous" to "Prev", "play" to "Play/Pause", "next" to "Next").forEach { (cmd, label) ->
            OutlinedButton(
                onClick = { toolOutput = onMediaAction(cmd) },
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp),
                shape = RoundedCornerShape(10.dp),
                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStroke)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisMuted),
            ) {
                Text(label, fontSize = 11.sp, maxLines = 1)
            }
        }
    }

    toolOutput?.let {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(IrisSurfaceElevated)
                .border(1.dp, IrisStroke, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(text = it, color = IrisGreen, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }

    OutlinedTextField(
        value = url,
        onValueChange = { url = it },
        label = { Text("Open web page URL") },
        placeholder = { Text("https://example.com", color = IrisDisabled) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quick_tools_url_input"),
        shape = RoundedCornerShape(14.dp),
        colors = irisTextFieldColors(),
        textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
    )
    Button(
        onClick = { onOpenUrl(url.trim()) },
        enabled = url.isNotBlank(),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("quick_tools_url_button"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = IrisGreen,
            contentColor = IrisBackground,
            disabledContainerColor = IrisSurfaceElevated,
            disabledContentColor = IrisDisabled,
        ),
    ) {
        Text("Open URL", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
internal fun irisTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = IrisGreen,
    unfocusedBorderColor = IrisStroke,
    focusedLabelColor = IrisGreen,
    unfocusedLabelColor = IrisMuted,
    cursorColor = IrisGreen,
    focusedContainerColor = IrisBackground,
    unfocusedContainerColor = IrisBackground,
    focusedTextColor = IrisText,
    unfocusedTextColor = IrisText,
)
