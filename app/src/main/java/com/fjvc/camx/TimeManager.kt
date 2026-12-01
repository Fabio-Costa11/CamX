package com.fjvc.camx

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ntp.NTPUDPClient
import java.net.InetAddress
import java.time.Duration

// Modelo atualizado para encapsular o resultado
data class CertifiedTime(
    val timestamp: Long,
    val source: String // Fonte do tempo (NTP ou Sistema)
)

/** Cliente NTP: devolve a hora do servidor em milissegundos desde 1970 ou lança uma exceção. */
fun interface NtpClient {
    fun fetchTimeMillis(server: String, timeoutMs: Int): Long
}

/** Cliente NTP real, sobre UDP, do Apache Commons Net. */
class ApacheNtpClient : NtpClient {
    override fun fetchTimeMillis(server: String, timeoutMs: Int): Long {
        val client = NTPUDPClient()
        client.setDefaultTimeout(Duration.ofMillis(timeoutMs.toLong()))
        try {
            val timeInfo = client.getTime(InetAddress.getByName(server))
            return timeInfo.message.transmitTimeStamp.time
        } finally {
            // O getTime abre o socket UDP mas não o fecha.
            client.close()
        }
    }
}

class TimeManager(
    private val ntpClient: NtpClient,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val logFailure: (Exception) -> Unit = { e ->
        Log.e("TimeManager", "Falha ao obter tempo NTP: ${e.message}. Usando fallback.")
    },
) {
    companion object {
        const val NTP_SERVER = "time.google.com"
        const val NTP_TIMEOUT_MS = 3000 // Timeout de 3 segundos

        // Constantes para as strings da UI
        const val NTP_SOURCE = "🔵 NTP" // Verde Ciano (a cor será aplicada na UI)
        const val SYSTEM_SOURCE = "🟠 Sistema" // Laranja (a cor será aplicada na UI)
    }

    suspend fun getCertifiedTime(): CertifiedTime {
        return withContext(ioDispatcher) {
            try {
                val ntpTime = ntpClient.fetchTimeMillis(NTP_SERVER, NTP_TIMEOUT_MS)

                // Sucesso: Usa a string NTP_SOURCE
                CertifiedTime(
                    timestamp = ntpTime,
                    source = NTP_SOURCE
                )
            } catch (e: Exception) {
                logFailure(e)

                // Falha: Usa a string SYSTEM_SOURCE
                CertifiedTime(
                    timestamp = currentTimeMillis(),
                    source = SYSTEM_SOURCE
                )
            }
        }
    }
}
