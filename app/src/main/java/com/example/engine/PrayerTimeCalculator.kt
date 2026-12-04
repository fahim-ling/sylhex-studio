package com.example.engine

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.*

enum class CalculationMethod(val title: String, val fajrAngle: Double, val ishaAngle: Double, val isIshaFixedMinutes: Boolean = false, val ishaMinutes: Double = 0.0) {
    MWL("Muslim World League", 18.0, 17.0),
    ISNA("Islamic Society of North America", 15.0, 15.0),
    EGYPT("Egyptian General Authority", 19.5, 17.5),
    UMM_AL_QURA("Umm Al-Qura (Makkah)", 18.5, 0.0, isIshaFixedMinutes = true, ishaMinutes = 90.0),
    KARACHI("Univ. of Islamic Sciences Karachi", 18.0, 18.0)
}

enum class AsrMethod(val title: String, val shadowFactor: Double) {
    STANDARD("Standard (Shafi'i, Maliki, Hanbali)", 1.0),
    HANAFI("Hanafi", 2.0)
}

data class PrayerSchedule(
    val dateStr: String,
    val fajr: String,
    val sunrise: String,
    val dhuhr: String,
    val asr: String,
    val maghrib: String,
    val isha: String,
    val nextPrayerName: String,
    val nextPrayerTime: String,
    val minutesUntilNext: Long
)

data class CityPreset(
    val name: String,
    val country: String,
    val lat: Double,
    val lng: Double,
    val timezoneHours: Double
)

object PrayerTimeCalculator {

    val POPULAR_CITIES = listOf(
        CityPreset("Mecca", "Saudi Arabia", 21.4225, 39.8262, 3.0),
        CityPreset("Medina", "Saudi Arabia", 24.5247, 39.5692, 3.0),
        CityPreset("Cairo", "Egypt", 30.0444, 31.2357, 2.0),
        CityPreset("Istanbul", "Turkey", 41.0082, 28.9784, 3.0),
        CityPreset("London", "United Kingdom", 51.5074, -0.1278, 0.0),
        CityPreset("New York", "United States", 40.7128, -74.0060, -5.0),
        CityPreset("Los Angeles", "United States", 34.0522, -118.2437, -8.0),
        CityPreset("Chicago", "United States", 41.8781, -87.6298, -6.0),
        CityPreset("Toronto", "Canada", 43.6532, -79.3832, -5.0),
        CityPreset("Dubai", "UAE", 25.2048, 55.2708, 4.0),
        CityPreset("Kuala Lumpur", "Malaysia", 3.1390, 101.6869, 8.0),
        CityPreset("Jakarta", "Indonesia", -6.2088, 106.8456, 7.0),
        CityPreset("Dhaka", "Bangladesh", 23.8103, 90.4125, 6.0),
        CityPreset("Karachi", "Pakistan", 24.8607, 67.0011, 5.0),
        CityPreset("Tokyo", "Japan", 35.6762, 139.6503, 9.0),
        CityPreset("Sydney", "Australia", -33.8688, 151.2093, 10.0)
    )

    fun calculate(
        calendar: Calendar = Calendar.getInstance(),
        latitude: Double,
        longitude: Double,
        timezoneHours: Double,
        method: CalculationMethod = CalculationMethod.MWL,
        asrMethod: AsrMethod = AsrMethod.STANDARD
    ): PrayerSchedule {
        val year = calendar.get(Calendar.YEAR)
        val month = calendar.get(Calendar.MONTH) + 1
        val day = calendar.get(Calendar.DAY_OF_MONTH)

        // Julian date
        val jd = julianDate(year, month, day) - (longitude / (15.0 * 24.0))

        // Sun parameters
        val (declination, eqTime) = sunPosition(jd)

        // Solar noon (Dhuhr) in fractional hours
        val dhuhr = fixHour(12.0 + timezoneHours - (longitude / 15.0) - (eqTime / 60.0))

        // Sunrise & Sunset (alpha = 0.8333)
        val sunAlt = 0.8333
        val sunriseHour = dhuhr - hourAngle(sunAlt, latitude, declination)
        val sunsetHour = dhuhr + hourAngle(sunAlt, latitude, declination)

        // Fajr
        val fajrHour = dhuhr - hourAngle(method.fajrAngle, latitude, declination)

        // Asr: Angle = arccot(t + tan(|lat - declination|))
        val latRad = Math.toRadians(latitude)
        val decRad = Math.toRadians(declination)
        val asrAngleRad = atan(1.0 / (asrMethod.shadowFactor + tan(abs(latRad - decRad))))
        val asrAngleDeg = Math.toDegrees(asrAngleRad)
        val asrHour = dhuhr + hourAngleDegrees(asrAngleDeg, latitude, declination)

        // Maghrib = Sunset
        val maghribHour = sunsetHour

        // Isha
        val ishaHour = if (method.isIshaFixedMinutes) {
            maghribHour + (method.ishaMinutes / 60.0)
        } else {
            dhuhr + hourAngle(method.ishaAngle, latitude, declination)
        }

        val fajrStr = formatTime(fajrHour)
        val sunriseStr = formatTime(sunriseHour)
        val dhuhrStr = formatTime(dhuhr)
        val asrStr = formatTime(asrHour)
        val maghribStr = formatTime(maghribHour)
        val ishaStr = formatTime(ishaHour)

        val nowHours = calendar.get(Calendar.HOUR_OF_DAY) + calendar.get(Calendar.MINUTE) / 60.0

        val (nextName, nextTimeStr, minutesUntil) = findNextPrayer(
            nowHours,
            listOf(
                Triple("Fajr", fajrHour, fajrStr),
                Triple("Sunrise", sunriseHour, sunriseStr),
                Triple("Dhuhr", dhuhrHour(dhuhr), dhuhrStr),
                Triple("Asr", asrHour, asrStr),
                Triple("Maghrib", maghribHour, maghribStr),
                Triple("Isha", ishaHour, ishaStr)
            )
        )

        val dateStr = String.format("%04d-%02d-%02d", year, month, day)

        return PrayerSchedule(
            dateStr = dateStr,
            fajr = fajrStr,
            sunrise = sunriseStr,
            dhuhr = dhuhrStr,
            asr = asrStr,
            maghrib = maghribStr,
            isha = ishaStr,
            nextPrayerName = nextName,
            nextPrayerTime = nextTimeStr,
            minutesUntilNext = minutesUntil
        )
    }

    private fun dhuhrHour(dhuhr: Double): Double = dhuhr

    private fun findNextPrayer(now: Double, prayers: List<Triple<String, Double, String>>): Triple<String, String, Long> {
        for (item in prayers) {
            if (item.second > now) {
                val diffHours = item.second - now
                val diffMin = (diffHours * 60).toLong()
                return Triple(item.first, item.third, diffMin)
            }
        }
        // Tomorrow Fajr
        val first = prayers.first()
        val diffHours = (24.0 - now) + first.second
        val diffMin = (diffHours * 60).toLong()
        return Triple(first.first, first.third, diffMin)
    }

    private fun hourAngle(angle: Double, latitude: Double, declination: Double): Double {
        val latR = Math.toRadians(latitude)
        val decR = Math.toRadians(declination)
        val altR = Math.toRadians(-angle)
        val cosH = (sin(altR) - sin(latR) * sin(decR)) / (cos(latR) * cos(decR))
        val clamped = cosH.coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(clamped)) / 15.0
    }

    private fun hourAngleDegrees(altitudeAngle: Double, latitude: Double, declination: Double): Double {
        val latR = Math.toRadians(latitude)
        val decR = Math.toRadians(declination)
        val altR = Math.toRadians(altitudeAngle)
        val cosH = (sin(altR) - sin(latR) * sin(decR)) / (cos(latR) * cos(decR))
        val clamped = cosH.coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(clamped)) / 15.0
    }

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun sunPosition(jd: Double): Pair<Double, Double> {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sin(Math.toRadians(g)) + 0.020 * sin(Math.toRadians(2 * g)))
        val e = 23.439 - 0.00000036 * d
        val ra = fixHour(Math.toDegrees(atan2(cos(Math.toRadians(e)) * sin(Math.toRadians(l)), cos(Math.toRadians(l)))) / 15.0)
        val declination = Math.toDegrees(asin(sin(Math.toRadians(e)) * sin(Math.toRadians(l))))
        val eqTime = (q / 15.0) - ra
        return Pair(declination, eqTime * 60.0)
    }

    private fun fixHour(hour: Double): Double {
        var h = hour - 24.0 * floor(hour / 24.0)
        if (h < 0) h += 24.0
        return h
    }

    private fun fixAngle(angle: Double): Double {
        var a = angle - 360.0 * floor(angle / 360.0)
        if (a < 0) a += 360.0
        return a
    }

    private fun formatTime(hoursVal: Double): String {
        val fixed = fixHour(hoursVal)
        val h = fixed.toInt()
        val m = ((fixed - h) * 60.0).roundToInt()
        val adjustedH = if (m == 60) (h + 1) % 24 else h
        val adjustedM = if (m == 60) 0 else m
        return String.format("%02d:%02d", adjustedH, adjustedM)
    }
}
