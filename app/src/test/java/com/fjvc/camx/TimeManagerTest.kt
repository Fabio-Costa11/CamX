package com.fjvc.camx

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class TimeManagerTest {

    private val systemNow = 1_700_000_000_000L
    private val ntpNow = 1_800_000_000_000L
    private val failures = mutableListOf<Exception>()

    private fun timeManager(client: NtpClient) = TimeManager(
        ntpClient = client,
        currentTimeMillis = { systemNow },
        ioDispatcher = Dispatchers.Unconfined,
        logFailure = { failures += it },
    )

    @Test
    fun ntpSuccess_usesServerTimeAndNtpSource() = runBlocking {
        var askedServer = ""
        var askedTimeout = 0
        val result = timeManager { server, timeoutMs ->
            askedServer = server
            askedTimeout = timeoutMs
            ntpNow
        }.getCertifiedTime()

        assertEquals(CertifiedTime(ntpNow, TimeManager.NTP_SOURCE), result)
        assertEquals(TimeManager.NTP_SERVER, askedServer)
        assertEquals(TimeManager.NTP_TIMEOUT_MS, askedTimeout)
        assertTrue(failures.isEmpty())
    }

    @Test
    fun ntpTimeout_fallsBackToSystemClock() = runBlocking {
        val result = timeManager { _, _ -> throw SocketTimeoutException("Receive timed out") }.getCertifiedTime()

        assertEquals(CertifiedTime(systemNow, TimeManager.SYSTEM_SOURCE), result)
        assertEquals(1, failures.size)
        assertTrue(failures.single() is SocketTimeoutException)
    }

    @Test
    fun ntpException_fallsBackToSystemClock() = runBlocking {
        val result = timeManager { _, _ -> throw UnknownHostException("time.google.com") }.getCertifiedTime()

        assertEquals(CertifiedTime(systemNow, TimeManager.SYSTEM_SOURCE), result)
        assertEquals(1, failures.size)
    }

    @Test
    fun ntpRuntimeException_fallsBackToSystemClock() = runBlocking {
        val result = timeManager { _, _ -> throw IllegalStateException("resposta inválida") }.getCertifiedTime()

        assertEquals(TimeManager.SYSTEM_SOURCE, result.source)
        assertEquals(systemNow, result.timestamp)
    }
}
