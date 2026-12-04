package com.example

import com.example.engine.AsrMethod
import com.example.engine.BackupCryptoManager
import com.example.engine.CalculationMethod
import com.example.engine.PrayerTimeCalculator
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class ExampleUnitTest {
    @Test
    fun prayerTimeCalculator_returnsValidTimes() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 23, 12, 0, 0)
        }
        val schedule = PrayerTimeCalculator.calculate(
            calendar = cal,
            latitude = 30.0444, // Cairo
            longitude = 31.2357,
            timezoneHours = 2.0,
            method = CalculationMethod.EGYPT,
            asrMethod = AsrMethod.STANDARD
        )

        assertNotNull(schedule.fajr)
        assertNotNull(schedule.dhuhr)
        assertNotNull(schedule.asr)
        assertNotNull(schedule.maghrib)
        assertNotNull(schedule.isha)
        assertTrue(schedule.fajr.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(schedule.dhuhr.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(schedule.asr.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(schedule.maghrib.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(schedule.isha.matches(Regex("\\d{2}:\\d{2}")))
        assertTrue(schedule.nextPrayerName.isNotBlank())
    }

    @Test
    fun backupCrypto_previewValidationFailsOnWrongPassword() {
        // Construct a synthetic encrypted envelope with random salt/iv
        val fakeEnvelope = """
            {
              "format": "SYLHEX_FOCUS_ENCRYPTED",
              "version": 1,
              "salt": "AAAAAAAAAAAAAAAAAAAAAA==",
              "iv": "AAAAAAAAAAAA",
              "ciphertext": "AAAAAAAAAAAAAAAAAAAAAA==",
              "createdAt": 1700000000000
            }
        """.trimIndent()

        val result = BackupCryptoManager.previewBackup(fakeEnvelope, "wrong_password".toCharArray())
        assertTrue("Preview should fail with corrupted ciphertext or bad password", result.isFailure)
    }
}
