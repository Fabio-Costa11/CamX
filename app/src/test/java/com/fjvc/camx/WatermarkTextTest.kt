package com.fjvc.camx

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class WatermarkTextTest {

    // 2026-12-01 14:30:05 UTC
    private val timestamp = 1_796_135_405_000L
    // Fuso com nome fixo ("GMT+01:00") em qualquer JDK e localidade.
    private val plusOne = TimeZone.getTimeZone("GMT+01:00")
    private val locale = Locale.forLanguageTag("pt-PT")

    @Test
    fun withGps() {
        val text = WatermarkText.build(
            licensePlate = "AA-00-AA",
            gps = WatermarkText.formatGps(38.7223, -9.1393),
            timestamp = timestamp,
            timeSource = TimeManager.NTP_SOURCE,
            timeZone = plusOne,
            locale = locale,
        )

        assertEquals(
            "Matrícula: AA-00-AA\n" +
                "GPS: 38.7223,-9.1393 | 2026-12-01 15:30:05 GMT+01:00\n" +
                "Fonte do Tempo: 🔵 NTP",
            text,
        )
    }

    @Test
    fun withoutGps() {
        val text = WatermarkText.build(
            licensePlate = "AA-00-AA",
            gps = null,
            timestamp = timestamp,
            timeSource = TimeManager.SYSTEM_SOURCE,
            timeZone = plusOne,
            locale = locale,
        )

        assertEquals(
            "Matrícula: AA-00-AA\n" +
                "GPS: indisponível | 2026-12-01 15:30:05 GMT+01:00\n" +
                "Fonte do Tempo: 🟠 Sistema",
            text,
        )
    }

    @Test
    fun dateUsesGivenTimeZone() {
        assertEquals("2026-12-01 14:30:05 GMT", WatermarkText.formatDate(timestamp, TimeZone.getTimeZone("GMT"), Locale.ROOT))
        assertEquals("2026-12-01 15:30:05 GMT+01:00", WatermarkText.formatDate(timestamp, plusOne, locale))
    }

    @Test
    fun gpsKeepsSignsAndDecimalPoint() {
        // Interpolação de Double: ponto decimal mesmo em localidades com vírgula.
        assertEquals("-33.8688,151.2093", WatermarkText.formatGps(-33.8688, 151.2093))
    }
}
