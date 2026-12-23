package com.farmcrop.app.data

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppSettingsTest {
    private val settings = AppSettings(ApplicationProvider.getApplicationContext())

    @Test
    fun newPhoneHasNoModeAndNoPin() {
        assertNull(settings.deviceMode)
        assertFalse(settings.hasPin)
    }

    @Test
    fun correctPinAcceptedWrongPinRefused() {
        settings.setPin("4821")
        assertTrue(settings.hasPin)
        assertTrue(settings.checkPin("4821"))
        assertFalse(settings.checkPin("4822"))
        assertFalse(settings.checkPin(""))
    }

    @Test
    fun deviceModeIsRemembered() {
        settings.deviceMode = DeviceMode.FARM
        assertEquals(DeviceMode.FARM, settings.deviceMode)
    }

    @Test
    fun pinIsSavedLikeOnTheWebsite() {
        // sha256("salt:4821")
        assertTrue(checkPin("4821", "salt:" + java.security.MessageDigest.getInstance("SHA-256").digest("salt:4821".toByteArray()).joinToString("") { "%02x".format(it) }))
        assertFalse(checkPin("4821", null))
    }
}
