package io.github.aloft.data

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** How the app looks and feels, chosen in settings. */
data class Look(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Upper limit for the living scene and the rate asked of the display. */
    val fps: Int = 60,
    val haptics: Boolean = true,
) {
    /** Shortest time between two scene frames. Drifting clouds need half the rate of falling rain. */
    fun frameNanos(falling: Boolean): Long {
        val rate = if (falling) fps else (fps / 2).coerceAtLeast(24)
        // A little slack, so a frame that comes a touch early is not skipped for a whole refresh.
        return 1_000_000_000L / rate - 1_500_000L
    }

    companion object {
        val FPS = listOf(30, 60, 120)
    }
}