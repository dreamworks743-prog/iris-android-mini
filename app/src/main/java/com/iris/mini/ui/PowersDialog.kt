package com.iris.mini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.powers.PowersCatalog
import com.iris.mini.powers.PowersRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Powers self-test screen: every installed plugin runs its own `selfTest` on this phone
 * and reports pass or fail. This is the proof that the QuickJS bridge actually works, rather
 * than a claim that it should.
 */
@Composable
fun PowersDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val powers = remember { PowersCatalog.load(context) }
    val results = remember { mutableStateMapOf<String, String>() }
    var running by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    val runnable = powers.count { !it.desktopOnly }
    val passes = results.count { it.value == "pass" }
    val fails = results.count { it.value == "fail" }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IrisSurface,
        title = { Text("Skills library", color = IrisText, fontSize = 17.sp) },
        text = {
            Column {
                Text(
                    text = "$runnable of ${powers.size} plugins run on Android. " +
                        "${powers.size - runnable} need desktop file access and are skipped.",
                    color = IrisMuted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.padding(top = 8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            running = true
                            tested = 0
                            results.clear()
                            scope.launch {
                                val runtime = PowersRuntime(context)
                                for (power in powers) {
                                    val result = withContext(Dispatchers.IO) { runtime.selfTest(power) }
                                    results[power.name] = when {
                                        power.desktopOnly -> "skipped"
                                        result.ok && result.value.equals("true", ignoreCase = true) -> "pass"
                                        else -> "fail"
                                    }
                                    tested++
                                }
                                running = false
                            }
                        },
                        enabled = !running,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IrisGreenDeep,
                            contentColor = IrisText,
                        ),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (running) "Testing $tested/${powers.size}…" else "Run self-test", fontSize = 13.sp)
                    }

                    Spacer(Modifier.padding(start = 10.dp))
                    if (!running && results.isNotEmpty()) {
                        Text("$passes pass · $fails fail", color = IrisMuted, fontSize = 11.sp)
                    }
                }

                Spacer(Modifier.padding(top = 8.dp))

                LazyColumn(
                    modifier = Modifier.heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    items(powers, key = { it.id }) { power ->
                        val status = results[power.name]
                        val colour = when (status) {
                            "pass" -> IrisGreen
                            "fail" -> Color(0xFFFF7B72)
                            "skipped" -> IrisMuted
                            else -> IrisMuted
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(IrisBackground)
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = power.name,
                                color = IrisText,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Box {
                                Text(
                                    text = status ?: "—",
                                    color = colour,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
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
    )
}
