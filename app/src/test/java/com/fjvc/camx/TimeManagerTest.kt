package com.fjvc.camx

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class TimeManagerTest {

    private val systemNow = 1_700_000_000_000L
    private val ntpNow = 1_800_000_000_000L
    private val failures = CopyOnWriteArrayList<Exception>()
    private val calls = AtomicInteger()

    private fun timeManager(totalTimeoutMs: Long = TimeManager.NTP_TOTAL_TIMEOUT_MS, client: NtpClient) = TimeManager(
        ntpClient = { server, timeoutMs -> calls.incrementAndGet(); client.fetchTimeMillis(server, timeoutMs) },
        currentTimeMillis = { systemNow },
        totalTimeoutMs = totalTimeoutMs,
        logFailure = { failures += it },
    )

    @Test
    fun defaults_twoAttemptsOfThreeSecondsWithinSixSeconds() {
        assertEquals(2, TimeManager.NTP_ATTEMPTS)
        assertEquals(3000, TimeManager.NTP_TIMEOUT_MS)
        assertEquals(6000L, TimeManager.NTP_TOTAL_TIMEOUT_MS)
    }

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
        assertEquals(1, calls.get())
        assertTrue(failures.isEmpty())
    }

    @Test
    fun firstAttemptTimesOut_secondSucceeds_usesNtp() = runBlocking {
        val result = timeManager { _, _ ->
            if (calls.get() == 1) throw SocketTimeoutException("Receive timed out") else ntpNow
        }.getCertifiedTime()

        assertEquals(CertifiedTime(ntpNow, TimeManager.NTP_SOURCE), result)
        assertEquals(2, calls.get())
        assertEquals(1, failures.size)
    }

    @Test
    fun bothAttemptsTimeOut_fallsBackToSystemClock() = runBlocking {
        val result = timeManager { _, _ -> throw SocketTimeoutException("Receive timed out") }.getCertifiedTime()

        assertEquals(CertifiedTime(systemNow, TimeManager.SYSTEM_SOURCE), result)
        assertEquals(2, calls.get())
        assertEquals(2, failures.size)
        assertTrue(failures.all { it is SocketTimeoutException })
    }

    @Test
    fun bothAttemptsThrow_fallsBackToSystemClock() = runBlocking {
        val result = timeManager { _, _ -> throw UnknownHostException("time.google.com") }.getCertifiedTime()

        assertEquals(CertifiedTime(systemNow, TimeManager.SYSTEM_SOURCE), result)
        assertEquals(2, calls.get())
    }

    @Test
    fun runtimeException_isCaughtAndRetried() = runBlocking {
        val result = timeManager { _, _ ->
            if (calls.get() == 1) throw IllegalStateException("resposta inválida") else ntpNow
        }.getCertifiedTime()

        assertEquals(TimeManager.NTP_SOURCE, result.source)
        assertEquals(2, calls.get())
    }

    @Test
    fun blockedRequest_isCutAtTotalTimeout() {
        // Um pedido bloqueado (por exemplo no DNS) não respeita o timeout do socket.
        val release = CountDownLatch(1)
        try {
            val start = System.nanoTime()
            val result = runBlocking {
                timeManager(totalTimeoutMs = 300) { _, _ ->
                    release.await(10, TimeUnit.SECONDS)
                    ntpNow
                }.getCertifiedTime()
            }
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)

            assertEquals(CertifiedTime(systemNow, TimeManager.SYSTEM_SOURCE), result)
            assertTrue("demorou $elapsedMs ms", elapsedMs < 2000)
            assertEquals(1, calls.get())
        } finally {
            release.countDown()
        }
    }
}
