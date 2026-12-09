package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.iris.mini.data.RoutineStore
import com.iris.mini.routines.RoutineRunner
import com.iris.mini.tools.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class DraftStep(
    val tool: String,
    val args: String,
)

/**
 * F11 — Deterministic routine builder, editor, and test runner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoutinesSheet(
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var routines by remember { mutableStateOf<List<RoutineStore.Routine>>(emptyList()) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    var draftName by remember { mutableStateOf("") }
    var draftTrigger by remember { mutableStateOf(RoutineStore.TRIGGER_MANUAL) }
    var draftHour by remember { mutableStateOf("08") }
    var draftMinute by remember { mutableStateOf("00") }
    var draftDaysMask by remember { mutableIntStateOf(RoutineStore.ALL_DAYS_MASK) }
    val draftSteps = remember { mutableStateListOf<DraftStep>() }

    val availableTools = remember { ToolRegistry.declaredToolNames() }
    val exactAlarmsAllowed = remember(context) { RoutineRunner.canUseExactAlarms(context) }

    fun reload() {
        scope.launch {
            routines = withContext(Dispatchers.IO) { RoutineStore.list(context) }
        }
    }

    LaunchedEffect(Unit) { reload() }

    fun startNewRoutine() {
        editingId = null
        draftName = ""
        draftTrigger = RoutineStore.TRIGGER_MANUAL
        draftHour = "08"
        draftMinute = "00"
        draftDaysMask = RoutineStore.ALL_DAYS_MASK
        draftSteps.clear()
        draftSteps.add(DraftStep("get_weather", """{"city":"Pune"}"""))
        showEditor = true
    }

    fun startEditRoutine(routine: RoutineStore.Routine) {
        scope.launch {
            val steps = withContext(Dispatchers.IO) { RoutineStore.stepsFor(context, routine.id) }
            editingId = routine.id
            draftName = routine.name
            draftTrigger = routine.trigger
            draftHour = String.format(Locale.ENGLISH, "%02d", routine.hour ?: 8)
            draftMinute = String.format(Locale.ENGLISH, "%02d", routine.minute ?: 0)
            draftDaysMask = routine.daysMask
            draftSteps.clear()
            if (steps.isEmpty()) {
                draftSteps.add(DraftStep("get_time", "{}"))
            } else {
                steps.forEach { draftSteps.add(DraftStep(it.tool, it.args)) }
            }
            showEditor = true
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
                .verticalScroll(rememberScrollState())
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
                        text = if (showEditor) (if (editingId == null) "New Routine" else "Edit Routine") else "Routines",
                        color = IrisText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Deterministic tool chains — no silent calls or file writes.",
                        color = IrisMuted,
                        fontSize = 11.sp,
                    )
                }
                if (!exactAlarmsAllowed) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IrisSurfaceElevated)
                            .border(1.dp, IrisAmber.copy(alpha = 0.6f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("Approximate time", color = IrisAmber, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (!showEditor) {
                Button(
                    onClick = { startNewRoutine() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("routines_add_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IrisGreen, contentColor = IrisBackground),
                ) {
                    Text("+ New routine", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }

                if (routines.isEmpty()) {
                    Text(
                        text = "No routines yet. Build a morning briefing (weather, calendar, volume) and trigger it manually or on a schedule.",
                        color = IrisMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                } else {
                    routines.forEach { routine ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(IrisSurfaceElevated)
                                .border(1.dp, IrisStroke, RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(routine.name, color = IrisText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    val schedule = if (routine.trigger == RoutineStore.TRIGGER_TIME &&
                                        routine.hour != null && routine.minute != null
                                    ) {
                                        String.format(Locale.ENGLISH, "Scheduled · %02d:%02d", routine.hour, routine.minute)
                                    } else {
                                        "Manual trigger"
                                    }
                                    Text(schedule, color = IrisMuted, fontSize = 11.sp)
                                }
                                Switch(
                                    checked = routine.enabled,
                                    onCheckedChange = { enabled ->
                                        scope.launch(Dispatchers.IO) {
                                            RoutineStore.setEnabled(context, routine.id, enabled)
                                            RoutineRunner.scheduleAll(context)
                                        }
                                        reload()
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = IrisBackground,
                                        checkedTrackColor = IrisGreen,
                                    ),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val result = RoutineRunner.runSuspend(context, routine.id)
                                            onFeedback(result.summary)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("routine_test_run_${routine.id}"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                        brush = SolidColor(IrisGreen),
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisGreen),
                                ) {
                                    Text("Test run", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }

                                OutlinedButton(
                                    onClick = { startEditRoutine(routine) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                        brush = SolidColor(IrisStroke),
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                                ) {
                                    Text("Edit", fontSize = 12.sp)
                                }

                                TextButton(
                                    onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            RoutineRunner.cancel(context, routine.id)
                                            RoutineStore.delete(context, routine.id)
                                        }
                                        reload()
                                    },
                                ) {
                                    Text("Delete", color = IrisError, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("Routine name") },
                    placeholder = { Text("e.g. Morning briefing", color = IrisDisabled) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("routine_name_input"),
                    shape = RoundedCornerShape(12.dp),
                    colors = irisTextFieldColors(),
                    textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
                )

                // Trigger selector: Manual vs Time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        RoutineStore.TRIGGER_MANUAL to "Manual",
                        RoutineStore.TRIGGER_TIME to "Daily / Time",
                    ).forEach { (key, label) ->
                        val selected = draftTrigger == key
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) IrisGreenDeep.copy(alpha = 0.55f) else IrisBackground)
                                .border(1.dp, if (selected) IrisGreen else IrisStroke, RoundedCornerShape(10.dp))
                                .clickable { draftTrigger = key },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) IrisText else IrisMuted,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }

                if (draftTrigger == RoutineStore.TRIGGER_TIME) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = draftHour,
                            onValueChange = { draftHour = it.filter(Char::isDigit).take(2) },
                            label = { Text("Hour (0-23)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = irisTextFieldColors(),
                            textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
                        )
                        OutlinedTextField(
                            value = draftMinute,
                            onValueChange = { draftMinute = it.filter(Char::isDigit).take(2) },
                            label = { Text("Minute (0-59)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = irisTextFieldColors(),
                            textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { idx, label ->
                            val bit = 1 shl idx
                            val on = (draftDaysMask and bit) != 0
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (on) IrisGreenDeep.copy(alpha = 0.55f) else IrisBackground)
                                    .border(1.dp, if (on) IrisGreen else IrisStroke, RoundedCornerShape(8.dp))
                                    .clickable {
                                        draftDaysMask = if (on) draftDaysMask and bit.inv() else draftDaysMask or bit
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(label, color = if (on) IrisText else IrisMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }

                Text(
                    text = "Steps (confirmation-gated tools like write_file, call_contact, create_event, and run_routine are automatically skipped at run time):",
                    color = IrisMuted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )

                draftSteps.forEachIndexed { idx, step ->
                    var menuOpen by remember(idx) { mutableStateOf(false) }
                    val confirmBlocked = ToolRegistry.isConfirmationRequired(step.tool)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(IrisSurfaceElevated)
                            .border(1.dp, if (confirmBlocked) IrisAmber else IrisStroke, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box {
                                OutlinedButton(
                                    onClick = { menuOpen = true },
                                    shape = RoundedCornerShape(8.dp),
                                    border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                        brush = SolidColor(IrisStrokeBright),
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                                ) {
                                    Text("${idx + 1}. ${step.tool}", fontSize = 12.sp)
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    availableTools.forEach { toolName ->
                                        DropdownMenuItem(
                                            text = { Text(toolName) },
                                            onClick = {
                                                draftSteps[idx] = step.copy(tool = toolName)
                                                menuOpen = false
                                            },
                                        )
                                    }
                                }
                            }
                            if (draftSteps.size > 1) {
                                TextButton(onClick = { draftSteps.removeAt(idx) }) {
                                    Text("Remove", color = IrisError, fontSize = 11.sp)
                                }
                            }
                        }

                        if (confirmBlocked) {
                            Text(
                                text = "Warning: '${step.tool}' needs approval and will be skipped when this routine runs.",
                                color = IrisAmber,
                                fontSize = 11.sp,
                            )
                        }

                        OutlinedTextField(
                            value = step.args,
                            onValueChange = { draftSteps[idx] = step.copy(args = it) },
                            label = { Text("JSON args") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = irisTextFieldColors(),
                            textStyle = TextStyle(color = IrisText, fontSize = 12.sp),
                        )
                    }
                }

                TextButton(
                    onClick = { draftSteps.add(DraftStep("get_time", "{}")) },
                    modifier = Modifier.testTag("routine_add_step_button"),
                ) {
                    Text("+ Add step", color = IrisGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showEditor = false },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(brush = SolidColor(IrisStroke)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisMuted),
                    ) {
                        Text("Back", fontSize = 13.sp)
                    }

                    Button(
                        onClick = {
                            val name = draftName.trim()
                            if (name.isEmpty()) {
                                onFeedback("Give the routine a name first.")
                                return@Button
                            }
                            val h = draftHour.toIntOrNull()?.coerceIn(0, 23) ?: 8
                            val m = draftMinute.toIntOrNull()?.coerceIn(0, 59) ?: 0
                            val routine = RoutineStore.Routine(
                                id = editingId ?: 0L,
                                name = name,
                                trigger = draftTrigger,
                                hour = if (draftTrigger == RoutineStore.TRIGGER_TIME) h else null,
                                minute = if (draftTrigger == RoutineStore.TRIGGER_TIME) m else null,
                                daysMask = draftDaysMask,
                                enabled = true,
                            )
                            val steps = draftSteps.mapIndexed { i, s ->
                                RoutineStore.Step(position = i, tool = s.tool, args = s.args)
                            }
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    RoutineStore.save(context, routine, steps)
                                    RoutineRunner.scheduleAll(context)
                                }
                                showEditor = false
                                reload()
                                onFeedback("Saved routine '$name'.")
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("routine_save_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IrisGreen, contentColor = IrisBackground),
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
