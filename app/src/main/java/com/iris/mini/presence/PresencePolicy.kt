package com.iris.mini.presence

/**
 * Feature B4 — Deterministic Presence policy engine.
 *
 * The AI model never decides when to interrupt; this pure function decides `Speak` vs `Suppress`
 * using app category, study goal, duration, deep-flow protection, quiet hours, rate budgets,
 * and relationship depth from Structured Memory.
 */
data class PresenceContext(
    val nowMinutes: Int,
    val category: String,
    val appPackage: String,
    val screenOn: Boolean,
    val headphones: Boolean,
    val moving: Boolean,
    val minutesInCurrentApp: Int,
    val nudgesLastHour: Int,
    val nudgesToday: Int,
    val lastNudgeMinutesAgo: Int,
    val quietStart: Int,
    val quietEnd: Int,
    val hasStudyGoal: Boolean,
    val enabled: Boolean,
    val maxPerHour: Int = 2,
)

sealed interface Decision {
    data class Speak(val salience: Int, val score: Double, val reason: String) : Decision
    data class Suppress(val reason: String, val score: Double = 0.0) : Decision
}

object PresencePolicy {

    private const val SPEAK_THRESHOLD = 6.0
    private const val MAX_NUDGES_PER_DAY = 6
    private const val MIN_COOLDOWN_MINUTES = 20

    fun decide(ctx: PresenceContext, relationship: Double): Decision {
        if (!ctx.enabled) return Decision.Suppress("presence disabled")
        if (!ctx.screenOn) return Decision.Suppress("screen off")
        if (ctx.moving) return Decision.Suppress("user is moving")
        if (isInQuietWindow(ctx.nowMinutes, ctx.quietStart, ctx.quietEnd)) {
            return Decision.Suppress("quiet hours")
        }

        val base = when (ctx.category) {
            AppCategories.SOCIAL, AppCategories.VIDEO -> 4
            AppCategories.GAME -> 3
            AppCategories.CHAT -> 2
            AppCategories.STUDY, AppCategories.WORK, AppCategories.CODING -> 1
            else -> 0
        }

        val goalBonus = if (ctx.hasStudyGoal && AppCategories.isDistracting(ctx.category)) 3 else 0
        val durationBonus = (ctx.minutesInCurrentApp.coerceAtLeast(0) / 15).coerceAtMost(4)
        val isFlowApp = ctx.category == AppCategories.STUDY ||
            ctx.category == AppCategories.WORK ||
            ctx.category == AppCategories.CODING
        val flowPenalty = if (isFlowApp && ctx.minutesInCurrentApp >= 10) -6 else 0

        val salience = base + goalBonus + durationBonus + flowPenalty
        val clampedRelationship = relationship.coerceIn(0.0, 1.0)
        val score = salience * clampedRelationship - ctx.nudgesLastHour * 2.5

        if (isFlowApp && ctx.minutesInCurrentApp >= 10) {
            return Decision.Suppress("deep focus flow protected", score)
        }
        val hourlyCap = ctx.maxPerHour.coerceIn(1, 6)
        if (ctx.nudgesLastHour >= hourlyCap) {
            return Decision.Suppress("hourly budget used", score)
        }
        if (ctx.nudgesToday >= MAX_NUDGES_PER_DAY) {
            return Decision.Suppress("daily budget used", score)
        }
        if (ctx.lastNudgeMinutesAgo < MIN_COOLDOWN_MINUTES) {
            return Decision.Suppress("cooldown active", score)
        }
        if (score < SPEAK_THRESHOLD) {
            return Decision.Suppress("score below threshold", score)
        }

        val reason = "${ctx.minutesInCurrentApp} min in ${ctx.category}" +
            if (ctx.hasStudyGoal && AppCategories.isDistracting(ctx.category)) " with study goal" else ""
        return Decision.Speak(salience = salience, score = score, reason = reason)
    }

    internal fun isInQuietWindow(nowMinutes: Int, quietStartHour: Int, quietEndHour: Int): Boolean {
        val hour = ((nowMinutes % 1440) + 1440) % 1440 / 60
        val start = quietStartHour.coerceIn(0, 23)
        val end = quietEndHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start > end) {
            // Wraps midnight (e.g. 23 -> 7 means 23, 0, 1, 2, 3, 4, 5, 6)
            hour >= start || hour < end
        } else {
            hour in start until end
        }
    }
}
