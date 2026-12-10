package com.iris.mini.ui

import android.app.Activity
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.mini.voice.ScreenCaptureService

/**
 * F12 — Explicit per-use consent sheet for one-frame screen reading.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenAskSheet(
    sessionLive: Boolean,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var prompt by remember { mutableStateOf("") }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val question = prompt.trim().ifBlank { ScreenCaptureService.DEFAULT_PROMPT }
            ScreenCaptureService.startOneShot(
                context = context,
                resultCode = result.resultCode,
                resultData = data,
                prompt = question,
            )
            onMessage("Capturing one screenshot for IRIS…")
            onDismiss()
        } else {
            onMessage("Screen sharing cancelled.")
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
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Read my screen",
                color = IrisText,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "IRIS sees one screenshot, then stops. Nothing is recorded.",
                color = IrisMuted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            if (!sessionLive) {
                Text(
                    text = "Add a Gemini API key in Settings so IRIS can look at your screen and answer aloud.",
                    color = IrisAmber,
                    fontSize = 12.sp,
                )
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("What should IRIS check? (optional)") },
                placeholder = { Text("e.g. Ye form kaise bharu?", color = IrisDisabled, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("screen_ask_prompt_input"),
                shape = RoundedCornerShape(14.dp),
                colors = irisTextFieldColors(),
                textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
            )

            Button(
                onClick = {
                    if (!sessionLive) {
                        onMessage("Add a Gemini API key in Settings first.")
                        return@Button
                    }
                    val activity = context as? Activity
                    val flags = activity?.window?.attributes?.flags ?: 0
                    if (ScreenCaptureService.isSecureWindow(flags)) {
                        onMessage("Skipped screen capture on a protected screen.")
                        return@Button
                    }
                    val mgr = context.getSystemService(MediaProjectionManager::class.java)
                    if (mgr == null) {
                        onMessage("Error: Screen capture is not supported on this device.")
                        return@Button
                    }
                    projectionLauncher.launch(mgr.createScreenCaptureIntent())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("screen_ask_share_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = IrisGreen,
                    contentColor = IrisBackground,
                ),
            ) {
                Text("Share screen and ask", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}
