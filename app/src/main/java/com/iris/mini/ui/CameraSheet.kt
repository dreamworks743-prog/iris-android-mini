package com.iris.mini.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * F4 Step A — Single photo or gallery ask (zero new dependencies).
 *
 * Uses `TakePicturePreview` (runtime CAMERA permission) and Android's zero-permission
 * `PickVisualMedia` Photo Picker, downscales to <= 1280 px on the long edge, and encodes
 * JPEG at quality 80 before sending to the active Gemini Live session.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CameraSheet(
    sessionLive: Boolean,
    onPhotoReady: (jpeg: ByteArray, prompt: String?) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicturePreview(),
    ) { bitmap ->
        if (bitmap == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                CameraImageUtils.encodeBitmapToJpeg(bitmap)
            }
            busy = false
            if (bytes != null && bytes.isNotEmpty()) {
                onPhotoReady(bytes, prompt.trim().ifBlank { null })
                onDismiss()
            } else {
                onError("Error: could not compress that photo.")
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            takePictureLauncher.launch(null)
        } else {
            onError("Error: I need camera access for that.")
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                CameraImageUtils.encodeUriToJpeg(context, uri)
            }
            busy = false
            if (bytes != null && bytes.isNotEmpty()) {
                onPhotoReady(bytes, prompt.trim().ifBlank { null })
                onDismiss()
            } else {
                onError("Error: could not read that image.")
            }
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
                text = "Ask with a photo",
                color = IrisText,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = if (sessionLive) {
                    "Snap a bill, object, or sign — or pick one from your gallery."
                } else {
                    "Add a Gemini API key in Settings so IRIS can look at your photo and answer aloud."
                },
                color = if (sessionLive) IrisMuted else IrisAmber,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )

            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Question (optional)") },
                placeholder = { Text("e.g. Yeh kya hai? / Is bill ka total kitna?", color = IrisDisabled, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("camera_prompt_input"),
                shape = RoundedCornerShape(14.dp),
                colors = irisTextFieldColors(),
                textStyle = TextStyle(color = IrisText, fontSize = 14.sp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        if (!sessionLive) {
                            onError("Add a Gemini API key in Settings first.")
                            return@Button
                        }
                        val hasCam = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCam) {
                            takePictureLauncher.launch(null)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("camera_take_photo_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IrisGreen,
                        contentColor = IrisBackground,
                    ),
                ) {
                    Text(if (busy) "Working…" else "Take photo", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = {
                        if (!sessionLive) {
                            onError("Add a Gemini API key in Settings first.")
                            return@OutlinedButton
                        }
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("camera_gallery_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = ButtonDefaults.outlinedButtonBorder(enabled = !busy).copy(
                        brush = SolidColor(IrisStrokeBright),
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IrisText),
                ) {
                    Text("Gallery", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}

object CameraImageUtils {
    const val MAX_LONG_EDGE_PX = 1280
    const val JPEG_QUALITY = 80

    /** Pure JVM-testable helper ensuring the long edge never exceeds [maxEdge] px. */
    fun computeDownscaledDimensions(
        width: Int,
        height: Int,
        maxEdge: Int = MAX_LONG_EDGE_PX,
    ): Pair<Int, Int> {
        val safeW = width.coerceAtLeast(1)
        val safeH = height.coerceAtLeast(1)
        val longest = maxOf(safeW, safeH)
        if (longest <= maxEdge) return safeW to safeH
        val scale = maxEdge.toDouble() / longest.toDouble()
        return (safeW * scale).toInt().coerceAtLeast(1) to (safeH * scale).toInt().coerceAtLeast(1)
    }

    fun encodeBitmapToJpeg(
        bitmap: Bitmap,
        maxEdge: Int = MAX_LONG_EDGE_PX,
        quality: Int = JPEG_QUALITY,
    ): ByteArray? = runCatching {
        val (targetW, targetH) = computeDownscaledDimensions(bitmap.width, bitmap.height, maxEdge)
        val scaled = if (targetW != bitmap.width || targetH != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== bitmap) scaled.recycle()
        out.toByteArray()
    }.getOrNull()

    fun encodeUriToJpeg(
        context: Context,
        uri: Uri,
        maxEdge: Int = MAX_LONG_EDGE_PX,
        quality: Int = JPEG_QUALITY,
    ): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (maxDim / sampleSize > maxEdge * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return@runCatching null
        try {
            encodeBitmapToJpeg(decoded, maxEdge, quality)
        } finally {
            decoded.recycle()
        }
    }.getOrNull()
}
