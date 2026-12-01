package com.fjvc.camx

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Textos da prova: data/hora com fuso, coordenadas e as linhas da marca de água. */
object WatermarkText {
    private const val DATE_PATTERN = "yyyy-MM-dd HH:mm:ss z"
    const val GPS_UNAVAILABLE = "indisponível"

    fun formatDate(
        timestamp: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String = SimpleDateFormat(DATE_PATTERN, locale).apply { this.timeZone = timeZone }.format(Date(timestamp))

    fun formatGps(latitude: Double, longitude: Double): String = "$latitude,$longitude"

    /** Três linhas: matrícula; GPS e data/hora; fonte do tempo. Sem coordenadas, escreve "GPS: indisponível". */
    fun build(
        licensePlate: String,
        gps: String?,
        timestamp: Long,
        timeSource: String,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
    ): String {
        val date = formatDate(timestamp, timeZone, locale)
        return "Matrícula: $licensePlate\nGPS: ${gps ?: GPS_UNAVAILABLE} | $date\nFonte do Tempo: $timeSource"
    }
}
