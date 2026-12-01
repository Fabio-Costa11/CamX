package com.fjvc.camx

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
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

/**
 * Hora para a prova: NTP com uma nova tentativa e, se ambas falharem ou o tempo total se esgotar,
 * a hora do sistema.
 */
class TimeManager(
    private val ntpClient: NtpClient,
    private val currentTimeMillis: () -> Long = System::currentTimeMillis,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val attempts: Int = NTP_ATTEMPTS,
    private val attemptTimeoutMs: Int = NTP_TIMEOUT_MS,
    private val totalTimeoutMs: Long = NTP_TOTAL_TIMEOUT_MS,
    private val logFailure: (Exception) -> Unit = { e ->
        Log.e("TimeManager", "Falha ao obter tempo NTP: ${e.message}")
    },
) {
    companion object {
        const val NTP_SERVER = "time.google.com"
        const val NTP_ATTEMPTS = 2
        const val NTP_TIMEOUT_MS = 3000 // Timeout de 3 segundos por tentativa
        const val NTP_TOTAL_TIMEOUT_MS = 6000L // Limite de toda a espera, incluindo o DNS

        // Constantes para as strings da UI
        const val NTP_SOURCE = "🔵 NTP" // Verde Ciano (a cor será aplicada na UI)
        const val SYSTEM_SOURCE = "🟠 Sistema" // Laranja (a cor será aplicada na UI)
    }

    // Os pedidos correm fora da coroutine de quem chama. O timeout do socket não cobre o DNS e uma
    // chamada bloqueante não pode ser cancelada, por isso a espera é cortada aqui e o pedido em curso
    // termina sozinho em segundo plano.
    private val requestScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    suspend fun getCertifiedTime(): CertifiedTime {
        val request = requestScope.async { requestWithRetry() }
        val ntpTime = try {
            withTimeout(totalTimeoutMs) { request.await() }
        } catch (e: TimeoutCancellationException) {
            request.cancel()
            logFailure(e)
            null
        }
        return if (ntpTime != null) {
            CertifiedTime(timestamp = ntpTime, source = NTP_SOURCE)
        } else {
            CertifiedTime(timestamp = currentTimeMillis(), source = SYSTEM_SOURCE)
        }
    }

    private suspend fun requestWithRetry(): Long? {
        repeat(attempts) {
            currentCoroutineContext().ensureActive() // Não tenta de novo depois de esgotado o tempo total.
            try {
                return ntpClient.fetchTimeMillis(NTP_SERVER, attemptTimeoutMs)
            } catch (e: Exception) {
                logFailure(e)
            }
        }
        return null
    }
}
