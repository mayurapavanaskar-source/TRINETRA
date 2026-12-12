package com.example

import com.example.ai.IntentSchemaValidator
import com.example.ai.TrinetraIntentType
import com.example.ai.TrinetraModule
import com.example.auth.hashPasscode
import com.example.healthcare.MedicineReminderScheduler
import com.example.navigation.LocationAndPlacesService
import com.example.viewmodel.TrinetraViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrinetraCoreUnitTest {

    @Test
    fun intentDefaultModulesMapAllCoreAssistiveWorkflows() {
        assertEquals(TrinetraModule.VISION_OBJECTS, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.OBJECT_DETECTION))
        assertEquals(TrinetraModule.VISION_OBSTACLES, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.OBSTACLE_DETECTION))
        assertEquals(TrinetraModule.VISION_SURROUNDINGS, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.SURROUNDINGS_DESCRIPTION))
        assertEquals(TrinetraModule.VISION_OCR, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.OCR_READ_TEXT))
        assertEquals(TrinetraModule.VISION_OCR, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.HEALTHCARE_PRESCRIPTION_READ))
        assertEquals(TrinetraModule.HEALTHCARE, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.HEALTHCARE_ADD_REMINDER))
        assertEquals(TrinetraModule.NAVIGATION, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.HEALTHCARE_FIND_HOSPITAL))
        assertEquals(TrinetraModule.BUS_BOOKING, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.BUS_SEARCH))
        assertEquals(TrinetraModule.EMERGENCY_SOS, IntentSchemaValidator.defaultModuleFor(TrinetraIntentType.EMERGENCY_SOS))
    }

    @Test
    fun voiceRegistrationPhoneParsingAndPasscodeHashingWorkSecurely() {
        val extracted = TrinetraViewModel.extractPhoneDigits("nine eight seven six five four three two one zero")
        assertEquals("9876543210", extracted)
        assertEquals("9 8 7 6 5 4 3 2 1 0", TrinetraViewModel.spellDigits(extracted))

        assertTrue(TrinetraViewModel.isAffirmative("Yes please"))
        assertTrue(TrinetraViewModel.isNegative("No, repeat"))
        assertFalse(TrinetraViewModel.isAffirmative("maybe later"))

        val hash1 = hashPasscode("uid_123", "SecretPass99")
        val hash2 = hashPasscode("uid_456", "SecretPass99")
        assertEquals(64, hash1.length)
        assertNotEquals("SecretPass99", hash1)
        assertNotEquals(hash1, hash2)
    }

    @Test
    fun medicineTimeParserAndDistanceFormatterWorkAccurately() {
        assertEquals(20 to 30, MedicineReminderScheduler.parseHourMinute("8:30 pm"))
        assertEquals(8 to 0, MedicineReminderScheduler.parseHourMinute("8 am"))
        assertEquals(14 to 15, MedicineReminderScheduler.parseHourMinute("14:15"))

        assertEquals("450 meters", LocationAndPlacesService.formatDistance(450))
        assertEquals("2.4 kilometers", LocationAndPlacesService.formatDistance(2400))

        val dist = LocationAndPlacesService.haversineMeters(12.9141, 74.8560, 12.9241, 74.8560)
        assertTrue("Expected ~1111m, got $dist", dist in 1050..1200)
    }
}
