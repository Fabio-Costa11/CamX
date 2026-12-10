package com.fjvc.camx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionSerializationTest {

    private val session = SessionData(
        licensePlate = "AA-00-AA",
        proofs = listOf(
            ProofResult(
                hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                timestamp = 1_796_135_405_000L,
                gps = "38.7223,-9.1393",
                timeSource = TimeManager.NTP_SOURCE,
                filePath = "/data/user/0/com.fjvc.camx/cache/forensic_proof_1796135405000.jpg",
            ),
            ProofResult(
                hash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                timestamp = 1_796_135_465_000L,
                gps = "38.7224,-9.1392",
                timeSource = TimeManager.SYSTEM_SOURCE,
                filePath = "/data/user/0/com.fjvc.camx/cache/forensic_proof_1796135465000.jpg",
            ),
        ),
    )

    @Test
    fun roundTrip_keepsEveryField() {
        assertEquals(session, SessionManager.decode(SessionManager.encode(session)))
    }

    @Test
    fun roundTrip_emptySession() {
        val empty = SessionData("AA-00-AA", emptyList())
        assertEquals(empty, SessionManager.decode(SessionManager.encode(empty)))
    }

    @Test
    fun roundTrip_keepsShareTime() {
        val shared = session.copy(lastSharedAt = 1_796_135_500_000L)
        assertEquals(shared, SessionManager.decode(SessionManager.encode(shared)))
    }

    @Test
    fun decode_sessionSavedByVersion1_0() {
        // Formato gravado pela versão 1.0: sem lastSharedAt e com as provas na cache.
        val json = "{\"licensePlate\":\"AA-00-AA\",\"proofs\":[{\"hash\":\"ab\",\"timestamp\":1796135405000," +
            "\"gps\":\"38.7223,-9.1393\",\"timeSource\":\"🔵 NTP\",\"filePath\":\"/data/user/0/com.fjvc.camx/cache/forensic_proof_1.jpg\"}]}"

        val decoded = SessionManager.decode(json)

        assertEquals("AA-00-AA", decoded?.licensePlate)
        assertEquals("/data/user/0/com.fjvc.camx/cache/forensic_proof_1.jpg", decoded?.proofs?.single()?.filePath)
        assertNull(decoded?.lastSharedAt)
    }

    @Test
    fun decode_ignoresFieldsFromNewerVersions() {
        val json = "{\"licensePlate\":\"AA-00-AA\",\"proofs\":[],\"campoFuturo\":1}"
        assertEquals(SessionData("AA-00-AA", emptyList()), SessionManager.decode(json))
    }

    @Test
    fun decode_missingOrEmpty_returnsNull() {
        assertNull(SessionManager.decode(null))
        assertNull(SessionManager.decode(""))
    }

    @Test
    fun decode_corrupted_returnsNull() {
        assertNull(SessionManager.decode("{\"licensePlate\":\"AA-00-AA\",\"proofs\":["))
        assertNull(SessionManager.decode("isto não é JSON"))
    }
}
