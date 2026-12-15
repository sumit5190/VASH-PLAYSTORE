package com.max.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentClassifierTest {

    @Test
    fun testScreenAnalysisVsScreenShowVsScreenRead() {
        // 1. Screen Visual Analysis (Multimodal Gemini)
        val t1 = IntentClassifier.classify("screen pe kya hai?")
        assertEquals(IntentType.SCREEN_ANALYSIS, t1.type)
        assertEquals(ConfidenceLevel.HIGH, t1.confidenceLevel)

        val t2 = IntentClassifier.classify("screen analyze karo")
        assertEquals(IntentType.SCREEN_ANALYSIS, t2.type)

        val t3 = IntentClassifier.classify("ye screen pe kya dikh raha hai")
        assertEquals(IntentType.SCREEN_ANALYSIS, t3.type)

        // 2. Screen Show / Mirroring UI
        val t4 = IntentClassifier.classify("screen dikhao")
        assertEquals(IntentType.SCREEN_MONITOR_UI, t4.type)

        // 3. Screen Text Reading (OCR)
        val t5 = IntentClassifier.classify("screen padho")
        assertEquals(IntentType.SCREEN_READ, t5.type)

        val t6 = IntentClassifier.classify("screen par kya likha hai")
        assertEquals(IntentType.SCREEN_READ, t6.type)
    }

    @Test
    fun testCameraVisionDisambiguation() {
        // 1. Front Camera / Selfie / Outfit
        val t1 = IntentClassifier.classify("main kaisa lag raha hoon?")
        assertEquals(IntentType.VISION_CAMERA_FRONT, t1.type)
        assertEquals(ConfidenceLevel.HIGH, t1.confidenceLevel)

        val t2 = IntentClassifier.classify("mera look kaisa hai")
        assertEquals(IntentType.VISION_CAMERA_FRONT, t2.type)

        val t3 = IntentClassifier.classify("take a selfie")
        assertEquals(IntentType.VISION_CAMERA_FRONT, t3.type)

        val t4 = IntentClassifier.classify("mujhe dekh ke batao")
        assertEquals(IntentType.VISION_CAMERA_FRONT, t4.type)

        // 2. Rear Camera / Natural Real World Observation
        val t5 = IntentClassifier.classify("ye dekho")
        assertEquals(IntentType.VISION_CAMERA_REAR, t5.type)
        assertEquals(ConfidenceLevel.HIGH, t5.confidenceLevel)

        val t6 = IntentClassifier.classify("ye dekh ke batao")
        assertEquals(IntentType.VISION_CAMERA_REAR, t6.type)

        val t7 = IntentClassifier.classify("isko dekh ke batao")
        assertEquals(IntentType.VISION_CAMERA_REAR, t7.type)

        val t8 = IntentClassifier.classify("samne kya hai?")
        assertEquals(IntentType.VISION_CAMERA_REAR, t8.type)

        val t9 = IntentClassifier.classify("wahan kya hai?")
        assertEquals(IntentType.VISION_CAMERA_REAR, t9.type)

        val t10 = IntentClassifier.classify("ye kya hai?")
        assertEquals(IntentType.VISION_CAMERA_REAR, t10.type)

        val t11 = IntentClassifier.classify("camera se dekh ke batao")
        assertEquals(IntentType.VISION_CAMERA_REAR, t11.type)

        val t12 = IntentClassifier.classify("dekhna zara")
        assertEquals(IntentType.VISION_CAMERA_REAR, t12.type)

        // 3. Continuous Observation Mode
        val t13 = IntentClassifier.classify("camera on rakho aur dekhte raho")
        assertEquals(IntentType.VISION_CAMERA_REAR, t13.type)
        assertEquals("start_camera_watch", t13.matchedTarget)

        val t14 = IntentClassifier.classify("jo saamne ho raha hai batate rehna")
        assertEquals(IntentType.VISION_CAMERA_REAR, t14.type)
        assertEquals("start_camera_watch", t14.matchedTarget)

        // 4. Camera App Launch
        val t15 = IntentClassifier.classify("camera kholo")
        assertEquals(IntentType.VISION_CAMERA_OPEN, t15.type)

        val t16 = IntentClassifier.classify("open camera")
        assertEquals(IntentType.VISION_CAMERA_OPEN, t16.type)
    }

    @Test
    fun testScrollingCommandsAndCounts() {
        // 1. Generic scroll
        val t1 = IntentClassifier.classify("scroll karo")
        assertEquals(IntentType.SCROLL_ACTION, t1.type)
        assertEquals("AUTO", t1.parameters["mode"])
        assertEquals(1, t1.parameters["count"])

        val t2 = IntentClassifier.classify("neeche scroll karo")
        assertEquals(IntentType.SCROLL_ACTION, t2.type)
        assertEquals("AUTO", t2.parameters["mode"])
        assertEquals(1, t2.parameters["count"])

        // 2. Explicit Reel scroll
        val t3 = IntentClassifier.classify("reel scroll karo")
        assertEquals(IntentType.SCROLL_ACTION, t3.type)
        assertEquals("REEL", t3.parameters["mode"])
        assertEquals(1, t3.parameters["count"])

        val t4 = IntentClassifier.classify("next reel")
        assertEquals(IntentType.SCROLL_ACTION, t4.type)
        assertEquals("REEL", t4.parameters["mode"])
        assertEquals(1, t4.parameters["count"])

        // 3. Multi-count reel scroll
        val t5 = IntentClassifier.classify("5 reels scroll karo")
        assertEquals(IntentType.SCROLL_ACTION, t5.type)
        assertEquals("REEL", t5.parameters["mode"])
        assertEquals(5, t5.parameters["count"])

        // 4. Stop scroll
        val t6 = IntentClassifier.classify("stop scroll")
        assertEquals(IntentType.SCROLL_STOP, t6.type)
    }

    @Test
    fun testFalsePositiveRejection() {
        // "lightning" should NOT trigger flashlight
        val t1 = IntentClassifier.classify("lightning ho rahi hai bahar")
        assertFalse(t1.type == IntentType.DEVICE_FLASHLIGHT_ON || t1.type == IntentType.DEVICE_FLASHLIGHT_OFF)

        // "doubt" should NOT trigger bluetooth
        val t2 = IntentClassifier.classify("mujhe ek doubt hai")
        assertFalse(t2.type == IntentType.DEVICE_BLUETOOTH_TOGGLE)

        // "sometimes" should NOT trigger get_time
        val t3 = IntentClassifier.classify("sometimes aisa hota hai")
        assertFalse(t3.type == IntentType.SYSTEM_GET_TIME)

        // "candidate" should NOT trigger get_date
        val t4 = IntentClassifier.classify("candidate select ho gaya")
        assertFalse(t4.type == IntentType.SYSTEM_GET_DATE)

        // "planet" should NOT trigger mobile data / internet
        val t5 = IntentClassifier.classify("planet earth is round")
        assertFalse(t5.type == IntentType.DEVICE_DATA_ON || t5.type == IntentType.DEVICE_DATA_OFF)
    }

    @Test
    fun testCommunicationsAndMessages() {
        val t1 = IntentClassifier.classify("Jayesh ko call karo")
        assertEquals(IntentType.COMMUNICATION_CALL, t1.type)
        assertEquals("jayesh", t1.parameters["name"]?.toString()?.lowercase())

        val t2 = IntentClassifier.classify("Jayesh ko WhatsApp call karo")
        assertEquals(IntentType.COMMUNICATION_WHATSAPP_CALL, t2.type)
        assertEquals("jayesh", t2.parameters["name"]?.toString()?.lowercase())

        val t3 = IntentClassifier.classify("Rahul ko WhatsApp karo main aa raha hoon")
        assertEquals(IntentType.COMMUNICATION_WHATSAPP_MSG, t3.type)
        assertEquals("rahul", t3.parameters["name"]?.toString()?.lowercase())
        assertEquals("main aa raha hoon", t3.parameters["message"]?.toString()?.lowercase())

        val t4 = IntentClassifier.classify("call uthao")
        assertEquals(IntentType.CALL_ACCEPT, t4.type)

        val t5 = IntentClassifier.classify("call reject karo")
        assertEquals(IntentType.CALL_REJECT, t5.type)
    }

    @Test
    fun testDeviceAndHardwareControls() {
        val t1 = IntentClassifier.classify("batti jalao")
        assertEquals(IntentType.DEVICE_FLASHLIGHT_ON, t1.type)

        val t2 = IntentClassifier.classify("torch band karo")
        assertEquals(IntentType.DEVICE_FLASHLIGHT_OFF, t2.type)

        val t3 = IntentClassifier.classify("volume 75% karo")
        assertEquals(IntentType.DEVICE_VOLUME_SET, t3.type)
        assertEquals(75, t3.parameters["percent"])

        val t4 = IntentClassifier.classify("volume badhao")
        assertEquals(IntentType.DEVICE_VOLUME_UP, t4.type)

        val t5 = IntentClassifier.classify("wifi on karo")
        assertEquals(IntentType.DEVICE_WIFI_ON, t5.type)

        val t6 = IntentClassifier.classify("touch guard on karo")
        assertEquals(IntentType.DEVICE_TOUCH_GUARD_ON, t6.type)

        val t7 = IntentClassifier.classify("home screen kholo")
        assertEquals(IntentType.GO_HOME, t7.type)
    }

    @Test
    fun testAppLaunchAndMediaPlay() {
        val t1 = IntentClassifier.classify("YouTube kholo")
        assertEquals(IntentType.APP_OPEN, t1.type)
        assertEquals("YouTube", t1.parameters["appName"])

        val t2 = IntentClassifier.classify("YouTube pe funny videos chalao")
        assertEquals(IntentType.MEDIA_PLAY, t2.type)
        assertEquals("youtube", t2.parameters["platform"])
        assertEquals("funny videos", t2.parameters["query"])

        val t3 = IntentClassifier.classify("Arijit Singh ke gaane chalao")
        assertEquals(IntentType.MEDIA_PLAY, t3.type)
        assertEquals("spotify", t3.parameters["platform"])
        assertTrue(t3.parameters["query"]?.toString()?.contains("Arijit Singh", ignoreCase = true) == true)

        val t4 = IntentClassifier.classify("gaana roko")
        assertEquals(IntentType.MEDIA_PAUSE, t4.type)

        val t5 = IntentClassifier.classify("next song")
        assertEquals(IntentType.MEDIA_NEXT, t5.type)
    }

    @Test
    fun testContextualFollowUpsAndConversational() {
        val t1 = IntentClassifier.classify("ab next karo")
        assertEquals(IntentType.CONTEXTUAL_FOLLOW_UP, t1.type)

        val t2 = IntentClassifier.classify("agla chalao")
        assertEquals(IntentType.CONTEXTUAL_FOLLOW_UP, t2.type)

        val t3 = IntentClassifier.classify("Bharat ki rajdhani kya hai?")
        assertEquals(IntentType.CONVERSATIONAL_QA, t3.type)
        assertTrue(t3.fallbackToGemini)
    }
}
