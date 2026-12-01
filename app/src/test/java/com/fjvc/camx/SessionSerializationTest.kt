package com.fjvc.camx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionSerializationTest {

    private val session = SessionData(
        licensePlate = "AA-00-AA",
        proofs = listOf(
            SerializableProofResult(
                hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                timestamp = 1_796_135_405_000L,
                gps = "38.7223,-9.1393",
                timeSource = TimeManager.NTP_SOURCE,
                filePath = "/data/user/0/com.fjvc.camx/cache/forensic_proof_1796135405000.jpg",
            ),
            SerializableProofResult(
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
