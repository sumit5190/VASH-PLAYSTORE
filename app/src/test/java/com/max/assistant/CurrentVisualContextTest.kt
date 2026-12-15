package com.max.assistant

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class CurrentVisualContextTest {

    @Before
    fun setUp() {
        CurrentVisualContext.clear()
    }

    @Test
    fun testVisualFrameFreshness() {
        val now = System.currentTimeMillis()
        val freshFrame = CurrentVisualContext.VisualFrame(
            timestamp = now,
            source = CurrentVisualContext.VisualSource.SCREEN,
            width = 1080,
            height = 2400,
            isValid = true,
            meanLuminance = 45.0,
            base64Jpeg = "fake_base64_jpeg_data"
        )

        assertTrue(freshFrame.isFresh(maxAgeMs = 4000L))

        val staleFrame = CurrentVisualContext.VisualFrame(
            timestamp = now - 10_000L,
            source = CurrentVisualContext.VisualSource.SCREEN,
            width = 1080,
            height = 2400,
            isValid = true,
            meanLuminance = 45.0,
            base64Jpeg = "fake_base64_jpeg_data"
        )

        assertFalse(staleFrame.isFresh(maxAgeMs = 4000L))

        val invalidFrame = CurrentVisualContext.VisualFrame(
            timestamp = now,
            source = CurrentVisualContext.VisualSource.SCREEN,
            width = 1080,
            height = 2400,
            isValid = false,
            meanLuminance = 0.0,
            base64Jpeg = null
        )

        assertFalse(invalidFrame.isFresh(maxAgeMs = 4000L))
    }

    @Test
    fun testZeroHallucinationFailureState() {
        CurrentVisualContext.clear()
        val freshScreen = CurrentVisualContext.getFreshFrame(CurrentVisualContext.VisualSource.SCREEN, maxAgeMs = 4000L)
        assertNull("Should return null when no valid screen frame is present", freshScreen)
        assertFalse(CurrentVisualContext.hasFreshScreenFrame())
    }
}
