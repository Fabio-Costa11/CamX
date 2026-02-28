package com.example.camx

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ntp.NTPUDPClient
import java.net.InetAddress

// Modelo atualizado para encapsular o resultado
data class CertifiedTime(
    val timestamp: Long,
    val source: String // Fonte do tempo (NTP ou Sistema)
)

object TimeManager {
    private const val NTP_SERVER = "time.google.com"
    private const val NTP_TIMEOUT_MS = 3000 // Timeout de 3 segundos

    // Constantes para as strings da UI
    const val NTP_SOURCE = "🔵 NTP" // Verde Ciano (a cor será aplicada na UI)
    const val SYSTEM_SOURCE = "🟠 Sistema" // Laranja (a cor será aplicada na UI)

    suspend fun getCertifiedTime(): CertifiedTime {
        return withContext(Dispatchers.IO) {
            try {
                val client = NTPUDPClient()
                client.defaultTimeout = NTP_TIMEOUT_MS

                val inetAddress = InetAddress.getByName(NTP_SERVER)
                val timeInfo = client.getTime(inetAddress)
                val ntpTime = timeInfo.message.transmitTimeStamp.time

                // Sucesso: Usa a string NTP_SOURCE
                CertifiedTime(
                    timestamp = ntpTime,
                    source = NTP_SOURCE
                )
            } catch (e: Exception) {
                Log.e("TimeManager", "Falha ao obter tempo NTP: ${e.message}. Usando fallback.")
                
                // Falha: Usa a string SYSTEM_SOURCE
                CertifiedTime(
                    timestamp = System.currentTimeMillis(),
                    source = SYSTEM_SOURCE
                )
            }
        }
    }
}