package com.tongting.tv

import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.domain.DpadPinValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DpadPinValidatorTest {

    @Test
    fun unlocksOnExactFourDirectionSequence() {
        val pin = listOf(DpadDirection.UP, DpadDirection.UP, DpadDirection.DOWN, DpadDirection.DOWN)
        val validator = DpadPinValidator(pin)

        assertEquals(DpadPinValidator.InputResult.Progress(1), validator.onDirection(DpadDirection.UP))
        assertEquals(DpadPinValidator.InputResult.Progress(2), validator.onDirection(DpadDirection.UP))
        assertEquals(DpadPinValidator.InputResult.Progress(3), validator.onDirection(DpadDirection.DOWN))
        assertEquals(DpadPinValidator.InputResult.Unlocked, validator.onDirection(DpadDirection.DOWN))
    }

    @Test
    fun triggersCooldownAfterFiveWrongAttemptsAndRecovers() {
        var now = 1000L
        val pin = listOf(DpadDirection.UP, DpadDirection.DOWN, DpadDirection.LEFT, DpadDirection.RIGHT)
        val validator = DpadPinValidator(
            expectedPin = pin,
            maxFailuresBeforeLock = 5,
            cooldownMillis = 10_000L,
            clock = { now }
        )

        repeat(4) { attempt ->
            repeat(3) { validator.onDirection(DpadDirection.LEFT) }
            val res = validator.onDirection(DpadDirection.LEFT)
            assertTrue(res is DpadPinValidator.InputResult.WrongPin)
            assertEquals(4 - attempt, (res as DpadPinValidator.InputResult.WrongPin).remainingAttempts)
        }

        // 5th failure triggers 10s cooldown
        repeat(3) { validator.onDirection(DpadDirection.LEFT) }
        val locked = validator.onDirection(DpadDirection.LEFT)
        assertTrue(locked is DpadPinValidator.InputResult.Cooldown)
        assertEquals(10, (locked as DpadPinValidator.InputResult.Cooldown).remainingSeconds)

        // Still locked at +5s
        now += 5000L
        val stillLocked = validator.onDirection(DpadDirection.UP)
        assertTrue(stillLocked is DpadPinValidator.InputResult.Cooldown)

        // Unlocked after cooldown expires
        now += 6000L
        assertEquals(DpadPinValidator.InputResult.Progress(1), validator.onDirection(DpadDirection.UP))
        assertEquals(DpadPinValidator.InputResult.Progress(2), validator.onDirection(DpadDirection.DOWN))
        assertEquals(DpadPinValidator.InputResult.Progress(3), validator.onDirection(DpadDirection.LEFT))
        assertEquals(DpadPinValidator.InputResult.Unlocked, validator.onDirection(DpadDirection.RIGHT))
    }
}
