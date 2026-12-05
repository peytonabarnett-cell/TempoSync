package com.example

import com.example.ai.StudioCommandAction
import com.example.ai.applyStudioCommandAction
import com.example.model.SpeedCurve
import com.example.model.StudioUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TempoSyncLogicTest {

    @Test
    fun `speed curve evaluates piecewise linear interpolation and clamps bounds`() {
        val curve = SpeedCurve(start = 0.96f, middle = 1.00f, end = 1.04f)
        assertEquals(0.96f, curve.speedAtProgress(0f), 0.001f)
        assertEquals(0.98f, curve.speedAtProgress(0.25f), 0.001f)
        assertEquals(1.00f, curve.speedAtProgress(0.50f), 0.001f)
        assertEquals(1.02f, curve.speedAtProgress(0.75f), 0.001f)
        assertEquals(1.04f, curve.speedAtProgress(1.0f), 0.001f)
    }

    @Test
    fun `gemini command sets all three dots to 0_98x and nudges left by 0_05s`() {
        val initial = StudioUiState()
        val setAll = StudioCommandAction(
            reply = "Set all three speed dots to 0.98x.",
            setStartSpeed = 0.98f,
            setMiddleSpeed = 0.98f,
            setEndSpeed = 0.98f
        )
        val (afterSetAll, _) = applyStudioCommandAction(initial, setAll)
        assertEquals(0.98f, afterSetAll.speedCurve.start, 0.001f)
        assertEquals(0.98f, afterSetAll.speedCurve.middle, 0.001f)
        assertEquals(0.98f, afterSetAll.speedCurve.end, 0.001f)

        val bumpMiddle = StudioCommandAction(
            reply = "Sped up middle dot by 0.01x.",
            deltaMiddleSpeed = 0.01f,
            deltaNudgeSeconds = -0.05f,
            keepPitch = false,
            trackBRotation = -90
        )
        val (afterBump, _) = applyStudioCommandAction(afterSetAll, bumpMiddle)
        assertEquals(0.99f, afterBump.speedCurve.middle, 0.001f)
        assertEquals(-50L, afterBump.nudgeOffsetMs)
        assertFalse(afterBump.keepPitch)
        assertEquals(-90, afterBump.trackB.rotationDegrees)
    }
}
