package com.iris.mini.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** UI state for IRIS's real Gemini Live neural voice orb reactions. */
sealed interface OrbReactionState {
    data object Idle : OrbReactionState
    data class Connecting(
        val emotion: OrbEmotion,
        val label: String = "IRIS is feeling that…",
    ) : OrbReactionState
    data class Speaking(
        val text: String,
        val emotion: OrbEmotion,
        val isPlayingAudio: Boolean,
    ) : OrbReactionState
    data class NeedApiKey(val emotion: OrbEmotion) : OrbReactionState
    data class Error(val message: String) : OrbReactionState
}

/**
 * Translucent, emotion-tinted Gemini Live voice bubble displayed beneath the orb when IRIS
 * speaks aloud in neural audio, with a built-in mute/unmute toggle and quick Settings recovery.
 */
@Composable
fun OrbReactionBubble(
    state: OrbReactionState,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state is OrbReactionState.Idle) return

    val accent = when (state) {
        is OrbReactionState.Connecting -> state.emotion.primaryColor
        is OrbReactionState.Speaking -> state.emotion.primaryColor
        is OrbReactionState.NeedApiKey -> state.emotion.primaryColor
        is OrbReactionState.Error -> IrisError
        OrbReactionState.Idle -> IrisGreen
    }
    val borderColor by animateColorAsState(
        targetValue = accent.copy(alpha = 0.44f),
        animationSpec = tween(260),
        label = "orbBubbleBorder",
    )

    val pulseTransition = rememberInfiniteTransition(label = "orbVoicePulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orbVoicePulseAlpha",
    )

    val showSettingsCta = state is OrbReactionState.NeedApiKey || state is OrbReactionState.Error

    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("orb_reaction_bubble")
            .clip(RoundedCornerShape(16.dp))
            .background(IrisSurface.copy(alpha = 0.90f))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .padding(
                start = 14.dp,
                end = if (showSettingsCta) 10.dp else 4.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val isAnimatedDot = state is OrbReactionState.Connecting ||
            (state is OrbReactionState.Speaking && state.isPlayingAudio)

        Box(
            modifier = Modifier
                .size(7.dp)
                .alpha(if (isAnimatedDot) pulseAlpha else 0.85f)
                .clip(CircleShape)
                .background(accent),
        )

        Spacer(Modifier.width(10.dp))

        AnimatedContent(
            targetState = state,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            modifier = Modifier.weight(1f),
            label = "orbBubbleText",
        ) { current ->
            when (current) {
                is OrbReactionState.Connecting -> Text(
                    text = current.label,
                    color = IrisMuted,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                is OrbReactionState.Speaking -> Text(
                    text = current.text,
                    color = IrisText,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                is OrbReactionState.NeedApiKey -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Add your Gemini API key so IRIS can speak in neural voice.",
                        color = IrisMuted,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .testTag("orb_open_settings_hint")
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.16f))
                            .border(1.dp, accent.copy(alpha = 0.36f), RoundedCornerShape(50))
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Settings",
                            color = accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                is OrbReactionState.Error -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = current.message,
                        color = IrisError,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("orb_error_message"),
                    )
                    Box(
                        modifier = Modifier
                            .testTag("orb_error_fix_settings")
                            .clip(RoundedCornerShape(50))
                            .background(IrisError.copy(alpha = 0.14f))
                            .border(1.dp, IrisError.copy(alpha = 0.40f), RoundedCornerShape(50))
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Fix in Settings",
                            color = IrisError,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                OrbReactionState.Idle -> Unit
            }
        }

        if (!showSettingsCta) {
            Box(
                modifier = Modifier
                    .testTag("orb_voice_mute_button")
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMute),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (muted) IrisIcons.VolumeOff else IrisIcons.VolumeOn,
                    contentDescription = if (muted) "Unmute Gemini orb voice" else "Mute Gemini orb voice",
                    tint = if (muted) IrisDisabled else accent,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
