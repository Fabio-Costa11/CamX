package com.fjvc.camx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InspectionStartTest {

    @Test
    fun noSavedSession_startsNew() {
        assertEquals(StartAction.START_NEW, decideStart("AA-00-AA", savedPlate = "", savedProofCount = 0))
    }

    @Test
    fun samePlate_continuesSaved() {
        assertEquals(StartAction.CONTINUE_SAVED, decideStart("AA-00-AA", savedPlate = "AA-00-AA", savedProofCount = 3))
    }

    @Test
    fun samePlateWrittenDifferently_continuesSaved() {
        assertEquals(StartAction.CONTINUE_SAVED, decideStart(" aa 00aa ", savedPlate = "AA-00-AA", savedProofCount = 3))
    }

    @Test
    fun otherPlateWithSavedProofs_asksBeforeReplacing() {
        assertEquals(StartAction.CONFIRM_REPLACE, decideStart("BB-11-BB", savedPlate = "AA-00-AA", savedProofCount = 1))
    }

    @Test
    fun otherPlateWithoutSavedProofs_startsNew() {
        assertEquals(StartAction.START_NEW, decideStart("BB-11-BB", savedPlate = "AA-00-AA", savedProofCount = 0))
    }

    @Test
    fun samePlate_ignoresSeparatorsAndCase() {
        assertTrue(samePlate("aa-00-aa", "AA 00 AA"))
        assertFalse(samePlate("AA-00-AA", "AA-00-AB"))
    }
}
