package com.personal.sotwidget
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[31,35])
class ChargingFeedbackTest {
    @Test fun profileAssetsAreDistinctAndReadable() {
        val app=RuntimeEnvironment.getApplication()
        val ids=ChargingStyle.values().map { ChargingSounds.profileResource(it) }
        assertEquals(6,ids.toSet().size)
        for(id in ids) app.resources.openRawResource(id).use {
            val header=ByteArray(12)
            assertEquals(12,it.read(header))
            assertEquals("RIFF",String(header,0,4,Charsets.US_ASCII))
            assertEquals("WAVE",String(header,8,4,Charsets.US_ASCII))
        }
    }
    @Test fun settingsAreOptInAndVolumeIsClamped() {
        val app=RuntimeEnvironment.getApplication()
        assertFalse(ChargingExperience.soundEnabled(app))
        assertFalse(ChargingExperience.hapticsEnabled(app))
        assertEquals(45,ChargingExperience.soundVolume(app))
        assertTrue(ChargingExperience.styleSounds(app))
        ChargingExperience.setSoundVolume(app,120)
        assertEquals(100,ChargingExperience.soundVolume(app))
        ChargingExperience.setSoundVolume(app,-5)
        assertEquals(0,ChargingExperience.soundVolume(app))
        ChargingExperience.setStyleSounds(app,false)
        ChargingExperience.setHapticsEnabled(app,true)
        assertFalse(ChargingExperience.styleSounds(app))
        assertTrue(ChargingExperience.hapticsEnabled(app))
        assertTrue(ChargingSounds.eventRate(ChargingEvent.CONNECTED)<ChargingSounds.eventRate(ChargingEvent.FULL))
    }
}
