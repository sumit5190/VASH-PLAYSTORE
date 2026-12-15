package com.max.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReliabilityRegressionTest {

    @Test
    fun testPronounCallDoesNotHijackContactName() {
        val t1 = IntentClassifier.classify("isko call lagao")
        assertFalse(
            "Pronoun 'isko' should not be treated as a concrete contact name",
            t1.type == IntentType.COMMUNICATION_CALL && t1.parameters["name"] == "isko"
        )

        val t2 = IntentClassifier.classify("call lagao")
        assertFalse(
            "Verb 'lagao' should not be treated as a concrete contact name",
            t2.type == IntentType.COMMUNICATION_CALL && t2.parameters["name"] == "lagao"
        )

        val t3 = IntentClassifier.classify("Ankit ko call lagao")
        assertEquals(IntentType.COMMUNICATION_CALL, t3.type)
        assertEquals("ankit", t3.parameters["name"]?.toString()?.lowercase())
    }

    @Test
    fun testActiveContextClearsStalePersonOnSessionReset() {
        ActiveContextManager.updateFromToolExecution("call:Rahul", "Rahul ko call kar diya Boss!")
        assertEquals("Rahul", ActiveContextManager.resolveReferent("isko"))

        ActiveContextManager.clearWorkingContext()
        assertNull(
            "Stale last_person must not persist after clearWorkingContext()",
            ActiveContextManager.resolveReferent("isko")
        )
    }

    @Test
    fun testToolHandlerEvaluateResultDetectsAllFailures() {
        val r1 = ToolHandler.evaluateResult("whatsapp:Rahul:hi", "Accessibility service off hai Boss!")
        assertFalse(r1.isSuccess)
        assertEquals(ToolStatus.FAILED, r1.status)

        val r2 = ToolHandler.evaluateResult("open_app:XYZ", "App phone mein install nahi hai")
        assertFalse(r2.isSuccess)
        assertEquals(ToolStatus.FAILED, r2.status)

        val r3 = ToolHandler.evaluateResult("whatsapp:Rahul:hi", "WhatsApp message nahi ja paya Boss")
        assertFalse(r3.isSuccess)
        assertEquals(ToolStatus.FAILED, r3.status)

        val r4 = ToolHandler.evaluateResult("youtube:songs", "Ye kaam time par complete nahi ho paya (timeout) Boss")
        assertFalse(r4.isSuccess)
        assertEquals(ToolStatus.TIMEOUT, r4.status)

        val r5 = ToolHandler.evaluateResult("flashlight_on", "Flashlight on kar diya Boss!")
        assertTrue(r5.isSuccess)
        assertEquals(ToolStatus.SUCCESS, r5.status)
    }

    @Test
    fun testTieredToolTimeoutsForHeavyAndLowEndDevices() {
        assertEquals(45_000L, ToolHandler.resolveToolTimeoutMs("rapido_book:Airport:Bike"))
        assertEquals(45_000L, ToolHandler.resolveToolTimeoutMs("amazon_search:shoes"))
        assertEquals(45_000L, ToolHandler.resolveToolTimeoutMs("whatsapp:Rahul:hello"))
        assertEquals(45_000L, ToolHandler.resolveToolTimeoutMs("youtube:lofi"))
        assertEquals(45_000L, ToolHandler.resolveToolTimeoutMs("spotify_play:kesariya"))

        assertEquals(22_000L, ToolHandler.resolveToolTimeoutMs("maps_nav:Delhi"))
        assertEquals(22_000L, ToolHandler.resolveToolTimeoutMs("qr_pay:500"))
        assertEquals(22_000L, ToolHandler.resolveToolTimeoutMs("analyze_screen"))

        assertEquals(10_000L, ToolHandler.resolveToolTimeoutMs("flashlight_on"))
    }
}
