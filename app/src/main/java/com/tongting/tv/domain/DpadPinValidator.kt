package com.tongting.tv.domain

import com.tongting.tv.data.prefs.DpadDirection

/**
 * Stateful 4-direction D-pad PIN validator with brute-force cooldown.
 */
class DpadPinValidator(
    private val expectedPin: List<DpadDirection>,
    private val maxFailuresBeforeLock: Int = 5,
    private val cooldownMillis: Long = 10_000L,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val buffer = mutableListOf<DpadDirection>()
    private var consecutiveFailures = 0
    private var lockedUntilMs = 0L

    sealed interface InputResult {
        data class Progress(val enteredCount: Int) : InputResult
        data object Unlocked : InputResult
        data class WrongPin(val remainingAttempts: Int) : InputResult
        data class Cooldown(val remainingSeconds: Int) : InputResult
    }

    fun enteredCount(): Int = buffer.size

    fun resetBuffer() {
        buffer.clear()
    }

    fun isCoolingDown(): Boolean = remainingCooldownSeconds() > 0

    fun remainingCooldownSeconds(): Int {
        val diff = lockedUntilMs - clock()
        if (diff <= 0L) return 0
        return ((diff + 999L) / 1000L).toInt()
    }

    fun onDirection(direction: DpadDirection): InputResult {
        val coolSec = remainingCooldownSeconds()
        if (coolSec > 0) {
            buffer.clear()
            return InputResult.Cooldown(coolSec)
        }

        buffer.add(direction)
        if (buffer.size < expectedPin.size) {
            return InputResult.Progress(buffer.size)
        }

        val matched = buffer == expectedPin
        buffer.clear()
        if (matched) {
            consecutiveFailures = 0
            lockedUntilMs = 0L
            return InputResult.Unlocked
        }

        consecutiveFailures += 1
        return if (consecutiveFailures >= maxFailuresBeforeLock) {
            consecutiveFailures = 0
            lockedUntilMs = clock() + cooldownMillis
            InputResult.Cooldown(remainingCooldownSeconds())
        } else {
            InputResult.WrongPin(maxFailuresBeforeLock - consecutiveFailures)
        }
    }
}
