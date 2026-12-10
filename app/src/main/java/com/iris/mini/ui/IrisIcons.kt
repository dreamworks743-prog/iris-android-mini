package com.iris.mini.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Uniform thin-stroke vector icon set for IRIS so every capability tile and control
 * shares identical visual weight without pulling in the heavy extended icon artifact.
 */
object IrisIcons {

    private val stroke = SolidColor(Color.White)

    private fun lineIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    val Mic: ImageVector by lazy {
        lineIcon("IrisMic") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3f)
                curveTo(10.34f, 3f, 9f, 4.34f, 9f, 6f)
                verticalLineTo(12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f)
                verticalLineTo(6f)
                curveTo(15f, 4.34f, 13.66f, 3f, 12f, 3f)
                close()
                moveTo(5.5f, 11.5f)
                curveTo(5.5f, 15.09f, 8.41f, 18f, 12f, 18f)
                curveTo(15.59f, 18f, 18.5f, 15.09f, 18.5f, 11.5f)
                moveTo(12f, 18f)
                verticalLineTo(21f)
                moveTo(8.5f, 21f)
                horizontalLineTo(15.5f)
            }
        }
    }

    val Stop: ImageVector by lazy {
        lineIcon("IrisStop") {
            path(fill = stroke, pathFillType = PathFillType.NonZero) {
                moveTo(8f, 6.5f)
                horizontalLineTo(16f)
                curveTo(16.83f, 6.5f, 17.5f, 7.17f, 17.5f, 8f)
                verticalLineTo(16f)
                curveTo(17.5f, 16.83f, 16.83f, 17.5f, 16f, 17.5f)
                horizontalLineTo(8f)
                curveTo(7.17f, 17.5f, 6.5f, 16.83f, 6.5f, 16f)
                verticalLineTo(8f)
                curveTo(6.5f, 7.17f, 7.17f, 6.5f, 8f, 6.5f)
                close()
            }
        }
    }

    val Keyboard: ImageVector by lazy {
        lineIcon("IrisKeyboard") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 6.5f)
                horizontalLineTo(20f)
                curveTo(21.1f, 6.5f, 22f, 7.4f, 22f, 8.5f)
                verticalLineTo(15.5f)
                curveTo(22f, 16.6f, 21.1f, 17.5f, 20f, 17.5f)
                horizontalLineTo(4f)
                curveTo(2.9f, 17.5f, 2f, 16.6f, 2f, 15.5f)
                verticalLineTo(8.5f)
                curveTo(2f, 7.4f, 2.9f, 6.5f, 4f, 6.5f)
                close()
                moveTo(6f, 10f)
                horizontalLineTo(6.01f)
                moveTo(9.5f, 10f)
                horizontalLineTo(9.51f)
                moveTo(13f, 10f)
                horizontalLineTo(13.01f)
                moveTo(16.5f, 10f)
                horizontalLineTo(16.51f)
                moveTo(18f, 13.5f)
                horizontalLineTo(18.01f)
                moveTo(6f, 13.5f)
                horizontalLineTo(6.01f)
                moveTo(9f, 14f)
                horizontalLineTo(15f)
            }
        }
    }

    val Transcript: ImageVector by lazy {
        lineIcon("IrisTranscript") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5f, 5.5f)
                horizontalLineTo(19f)
                curveTo(20.1f, 5.5f, 21f, 6.4f, 21f, 7.5f)
                verticalLineTo(15.5f)
                curveTo(21f, 16.6f, 20.1f, 17.5f, 19f, 17.5f)
                horizontalLineTo(9f)
                lineTo(4.5f, 20.5f)
                verticalLineTo(17.5f)
                horizontalLineTo(5f)
                curveTo(3.9f, 17.5f, 3f, 16.6f, 3f, 15.5f)
                verticalLineTo(7.5f)
                curveTo(3f, 6.4f, 3.9f, 5.5f, 5f, 5.5f)
                close()
                moveTo(7.5f, 10f)
                horizontalLineTo(16.5f)
                moveTo(7.5f, 13.2f)
                horizontalLineTo(13.5f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        lineIcon("IrisSettings") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 9f)
                curveTo(10.34f, 9f, 9f, 10.34f, 9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f)
                curveTo(15f, 10.34f, 13.66f, 9f, 12f, 9f)
                close()
                moveTo(19.4f, 15f)
                lineTo(20.8f, 13.8f)
                lineTo(20.8f, 10.2f)
                lineTo(19.4f, 9f)
                lineTo(18.6f, 7.3f)
                lineTo(19.3f, 5.6f)
                lineTo(16.8f, 3.7f)
                lineTo(15.2f, 4.6f)
                lineTo(13.5f, 4f)
                lineTo(12.8f, 2.3f)
                lineTo(11.2f, 2.3f)
                lineTo(10.5f, 4f)
                lineTo(8.8f, 4.6f)
                lineTo(7.2f, 3.7f)
                lineTo(4.7f, 5.6f)
                lineTo(5.4f, 7.3f)
                lineTo(4.6f, 9f)
                lineTo(3.2f, 10.2f)
                lineTo(3.2f, 13.8f)
                lineTo(4.6f, 15f)
                lineTo(5.4f, 16.7f)
                lineTo(4.7f, 18.4f)
                lineTo(7.2f, 20.3f)
                lineTo(8.8f, 19.4f)
                lineTo(10.5f, 20f)
                lineTo(11.2f, 21.7f)
                lineTo(12.8f, 21.7f)
                lineTo(13.5f, 20f)
                lineTo(15.2f, 19.4f)
                lineTo(16.8f, 20.3f)
                lineTo(19.3f, 18.4f)
                lineTo(18.6f, 16.7f)
                close()
            }
        }
    }

    val WebSearch: ImageVector by lazy {
        lineIcon("IrisWebSearch") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(11f, 4.5f)
                curveTo(7.41f, 4.5f, 4.5f, 7.41f, 4.5f, 11f)
                curveTo(4.5f, 14.59f, 7.41f, 17.5f, 11f, 17.5f)
                curveTo(14.59f, 17.5f, 17.5f, 14.59f, 17.5f, 11f)
                curveTo(17.5f, 7.41f, 14.59f, 4.5f, 11f, 4.5f)
                close()
                moveTo(15.8f, 15.8f)
                lineTo(20f, 20f)
            }
        }
    }

    val LaunchApp: ImageVector by lazy {
        lineIcon("IrisLaunchApp") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.5f, 4.5f)
                horizontalLineTo(10f)
                verticalLineTo(10f)
                horizontalLineTo(4.5f)
                close()
                moveTo(14f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(10f)
                horizontalLineTo(14f)
                close()
                moveTo(4.5f, 14f)
                horizontalLineTo(10f)
                verticalLineTo(19.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(14.5f, 19.5f)
                lineTo(19.5f, 14.5f)
                moveTo(15f, 14.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(19f)
            }
        }
    }

    val Remember: ImageVector by lazy {
        lineIcon("IrisRemember") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.5f, 4.5f)
                horizontalLineTo(17.5f)
                curveTo(18.05f, 4.5f, 18.5f, 4.95f, 18.5f, 5.5f)
                verticalLineTo(20f)
                lineTo(12f, 16f)
                lineTo(5.5f, 20f)
                verticalLineTo(5.5f)
                curveTo(5.5f, 4.95f, 5.95f, 4.5f, 6.5f, 4.5f)
                close()
            }
        }
    }

    val QuickTools: ImageVector by lazy {
        lineIcon("IrisQuickTools") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(13.2f, 3.5f)
                lineTo(5.5f, 13.2f)
                horizontalLineTo(11.8f)
                lineTo(10.8f, 20.5f)
                lineTo(18.5f, 10.8f)
                horizontalLineTo(12.2f)
                close()
            }
        }
    }

    val SendArrow: ImageVector by lazy {
        lineIcon("IrisSendArrow") {
            path(
                stroke = stroke,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 18.5f)
                verticalLineTo(5.5f)
                moveTo(6.5f, 11f)
                lineTo(12f, 5.5f)
                lineTo(17.5f, 11f)
            }
        }
    }

    val Eye: ImageVector by lazy {
        lineIcon("IrisEye") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.5f, 12f)
                curveTo(4.5f, 8f, 8f, 6f, 12f, 6f)
                curveTo(16f, 6f, 19.5f, 8f, 21.5f, 12f)
                curveTo(19.5f, 16f, 16f, 18f, 12f, 18f)
                curveTo(8f, 18f, 4.5f, 16f, 2.5f, 12f)
                close()
                moveTo(12f, 9.5f)
                curveTo(10.62f, 9.5f, 9.5f, 10.62f, 9.5f, 12f)
                curveTo(9.5f, 13.38f, 10.62f, 14.5f, 12f, 14.5f)
                curveTo(13.38f, 14.5f, 14.5f, 13.38f, 14.5f, 12f)
                curveTo(14.5f, 10.62f, 13.38f, 9.5f, 12f, 9.5f)
                close()
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        lineIcon("IrisEyeOff") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 3.5f)
                lineTo(20.5f, 20.5f)
                moveTo(10.4f, 6.2f)
                curveTo(10.92f, 6.07f, 11.45f, 6f, 12f, 6f)
                curveTo(16f, 6f, 19.5f, 8f, 21.5f, 12f)
                curveTo(20.7f, 13.6f, 19.6f, 14.9f, 18.2f, 15.9f)
                moveTo(6.1f, 8.1f)
                curveTo(4.6f, 9.1f, 3.4f, 10.4f, 2.5f, 12f)
                curveTo(4.5f, 16f, 8f, 18f, 12f, 18f)
                curveTo(13.2f, 18f, 14.3f, 17.8f, 15.4f, 17.4f)
            }
        }
    }

    val Close: ImageVector by lazy {
        lineIcon("IrisClose") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        lineIcon("IrisCheck") {
            path(
                stroke = stroke,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5.5f, 12.5f)
                lineTo(10f, 17f)
                lineTo(18.5f, 7.5f)
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        lineIcon("IrisVolumeOn") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.5f, 9.5f)
                horizontalLineTo(8.5f)
                lineTo(13.5f, 5.5f)
                verticalLineTo(18.5f)
                lineTo(8.5f, 14.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(16.8f, 9.2f)
                curveTo(17.8f, 10.6f, 17.8f, 13.4f, 16.8f, 14.8f)
                moveTo(19.3f, 6.8f)
                curveTo(21.1f, 9.4f, 21.1f, 14.6f, 19.3f, 17.2f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        lineIcon("IrisVolumeOff") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.5f, 9.5f)
                horizontalLineTo(8.5f)
                lineTo(13.5f, 5.5f)
                verticalLineTo(18.5f)
                lineTo(8.5f, 14.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(16.5f, 9.5f)
                lineTo(20.5f, 14.5f)
                moveTo(20.5f, 9.5f)
                lineTo(16.5f, 14.5f)
            }
        }
    }

    val Camera: ImageVector by lazy {
        lineIcon("IrisCamera") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 8f)
                horizontalLineTo(7.5f)
                lineTo(9.2f, 5.5f)
                horizontalLineTo(14.8f)
                lineTo(16.5f, 8f)
                horizontalLineTo(20f)
                curveTo(21.1f, 8f, 22f, 8.9f, 22f, 10f)
                verticalLineTo(18f)
                curveTo(22f, 19.1f, 21.1f, 20f, 20f, 20f)
                horizontalLineTo(4f)
                curveTo(2.9f, 20f, 2f, 19.1f, 2f, 18f)
                verticalLineTo(10f)
                curveTo(2f, 8.9f, 2.9f, 8f, 4f, 8f)
                close()
                moveTo(12f, 10.5f)
                curveTo(10.07f, 10.5f, 8.5f, 12.07f, 8.5f, 14f)
                curveTo(8.5f, 15.93f, 10.07f, 17.5f, 12f, 17.5f)
                curveTo(13.93f, 17.5f, 15.5f, 15.93f, 15.5f, 14f)
                curveTo(15.5f, 12.07f, 13.93f, 10.5f, 12f, 10.5f)
                close()
            }
        }
    }

    val ScreenShare: ImageVector by lazy {
        lineIcon("IrisScreenShare") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4f, 5f)
                horizontalLineTo(20f)
                curveTo(21.1f, 5f, 22f, 5.9f, 22f, 7f)
                verticalLineTo(15.5f)
                curveTo(22f, 16.6f, 21.1f, 17.5f, 20f, 17.5f)
                horizontalLineTo(4f)
                curveTo(2.9f, 17.5f, 2f, 16.6f, 2f, 15.5f)
                verticalLineTo(7f)
                curveTo(2f, 5.9f, 2.9f, 5f, 4f, 5f)
                close()
                moveTo(8f, 20.5f)
                horizontalLineTo(16f)
                moveTo(12f, 14f)
                verticalLineTo(8.5f)
                moveTo(9.2f, 11.2f)
                lineTo(12f, 8.5f)
                lineTo(14.8f, 11.2f)
            }
        }
    }

    val Routines: ImageVector by lazy {
        lineIcon("IrisRoutines") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                curveTo(7.58f, 4f, 4f, 7.58f, 4f, 12f)
                curveTo(4f, 16.42f, 7.58f, 20f, 12f, 20f)
                curveTo(16.42f, 20f, 20f, 16.42f, 20f, 12f)
                curveTo(20f, 7.58f, 16.42f, 4f, 12f, 4f)
                close()
                moveTo(12f, 7.5f)
                verticalLineTo(12f)
                lineTo(15.2f, 13.8f)
            }
        }
    }

    val SelfCheck: ImageVector by lazy {
        lineIcon("IrisSelfCheck") {
            path(
                stroke = stroke,
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 12f)
                horizontalLineTo(7f)
                lineTo(9.5f, 6.5f)
                lineTo(13.5f, 17.5f)
                lineTo(16.2f, 12f)
                horizontalLineTo(20.5f)
            }
        }
    }
}
