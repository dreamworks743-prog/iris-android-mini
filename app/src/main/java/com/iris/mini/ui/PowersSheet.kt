package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.data.AuditLog
import com.iris.mini.powers.Power
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.powers.PowersRuntime
import com.iris.mini.voice.SessionBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Redesigned Skills Library (108 QuickJS Powers plugins) sheet.
 * Supports searching plugins, running any runnable skill directly with JSON arguments,
 * and running the full on-device QuickJS self-test suite.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PowersSheet(
    onDismiss: () -> Unit,
    onSkillOutput: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val powers = remember(context) { PowersCatalog.load(context) }
    val results = remember { mutableStateMapOf<String, String>() }
    var search by remember { mutableStateOf("") }
    var runningSelfTest by remember { mutableStateOf(false) }
    var testedCount by remember { mutableIntStateOf(0) }
    var selectedPower by remember { mutableStateOf<Power?>(null) }
    var argsText by remember { mutableStateOf("{}") }
    var runOutput by remember { mutableStateOf<String?>(null) }
    var runningSkill by remember { mutableStateOf(false) }

    val runnableCount = remember(powers) { powers.count { !it.desktopOnly } }
    val filtered = remember(powers, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) powers
        else powers.filter {
            it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.keywords.lowercase().contains(q)
        }
    }
    val passes = results.count { it.value == "pass" }
    val fails = results.count { it.value == "fail" }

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
                        text = "Skills Library",
                        color = IrisText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "$runnableCount of ${powers.size} QuickJS plugins run on Android",
                        color = IrisMuted,
                        fontSize = 12.sp,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("powers_close_button"),
                ) {
                    Icon(
                        imageVector = IrisIcons.Close,
                        contentDescription = "Close skills library",
                        tint = IrisMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Self-test row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        runningSelfTest = true
                        testedCount = 0
                        results.clear()
                        scope.launch {
                            val runtime = PowersRuntime(context)
                            for (power in powers) {
                                val res = withContext(Dispatchers.IO) { runtime.selfTest(power) }
                                results[power.name] = when {
                                    power.desktopOnly -> "skipped"
                                    res.ok && res.value.equals("true", ignoreCase = true) -> "pass"
                                    else -> "fail"
                                }
                                testedCount++
                            }
                            runningSelfTest = false
                        }
                    },
                    enabled = !runningSelfTest,
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("powers_selftest_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = !runningSelfTest).copy(
                        brush = SolidColor(IrisStrokeBright),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisGreen),
                ) {
                    Text(
                        text = if (runningSelfTest) "Testing $testedCount/${powers.size}…" else "Run self-test",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                if (!runningSelfTest && results.isNotEmpty()) {
                    Text(
                        text = "$passes pass · $fails fail",
                        color = if (fails == 0) IrisGreen else IrisAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Search box
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search skills (emi, bmi, crypto, password…)", color = IrisDisabled, fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("powers_search_input"),
                shape = RoundedCornerShape(12.dp),
                colors = irisTextFieldColors(),
                textStyle = TextStyle(color = IrisText, fontSize = 13.sp),
            )

            // Selected skill runner panel
            selectedPower?.let { power ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IrisSurfaceElevated)
                        .border(1.dp, IrisStrokeBright, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = power.name,
                            color = IrisGreen,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Close",
                            color = IrisMuted,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clickable {
                                    selectedPower = null
                                    runOutput = null
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (power.description.isNotBlank()) {
                        Text(power.description, color = IrisMuted, fontSize = 12.sp)
                    }
                    if (power.argsHint.isNotBlank()) {
                        Text("Args: ${power.argsHint}", color = IrisDisabled, fontSize = 11.sp)
                    }
                    OutlinedTextField(
                        value = argsText,
                        onValueChange = { argsText = it },
                        label = { Text("JSON arguments") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = irisTextFieldColors(),
                        textStyle = TextStyle(color = IrisText, fontSize = 12.sp),
                    )
                    Button(
                        onClick = {
                            runningSkill = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    PowersRuntime(context).run(power, argsText)
                                }
                                AuditLog.record(
                                    context,
                                    "power:${power.name}",
                                    argsText,
                                    res.value,
                                    if (res.ok) "ok" else "error",
                                )
                                runOutput = res.value
                                SessionBus.note("${power.name}: ${res.value}")
                                if (res.ok) SessionBus.triggerSuccessPulse()
                                onSkillOutput(res.value)
                                runningSkill = false
                            }
                        },
                        enabled = !runningSkill && !power.desktopOnly,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("powers_run_selected_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IrisGreen,
                            contentColor = IrisBackground,
                            disabledContainerColor = IrisBackground,
                            disabledContentColor = IrisDisabled,
                        ),
                    ) {
                        Text(
                            text = if (runningSkill) "Running…" else "Run ${power.name}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    runOutput?.let { out ->
                        Text(
                            text = out,
                            color = IrisText,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(IrisBackground)
                                .padding(10.dp),
                        )
                    }
                }
            }

            // Skills list
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { it.id }) { power ->
                    val status = results[power.name]
                    val statusColor = when (status) {
                        "pass" -> IrisGreen
                        "fail" -> IrisError
                        "skipped" -> IrisDisabled
                        else -> if (power.desktopOnly) IrisDisabled else IrisMuted
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(IrisBackground)
                            .border(
                                1.dp,
                                if (selectedPower?.id == power.id) IrisGreen else IrisStroke,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable(enabled = !power.desktopOnly) {
                                selectedPower = power
                                argsText = power.sampleArgs.ifBlank { "{}" }
                                runOutput = null
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = power.name,
                                color = if (power.desktopOnly) IrisDisabled else IrisText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (power.description.isNotBlank()) {
                                Text(
                                    text = power.description,
                                    color = IrisMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Box {
                            Text(
                                text = status ?: if (power.desktopOnly) "desktop" else "run",
                                color = statusColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}
