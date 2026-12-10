package com.fjvc.camx

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fjvc.camx.ui.theme.CamXTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Ecrã inicial isolado: vistoria guardada, nova matrícula e as duas confirmações. */
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun str(@StringRes id: Int, vararg args: Any) = context.getString(id, *args)

    private var continued = 0
    private var discarded = 0
    private val started = mutableListOf<String>()

    private fun showHome(savedPlate: String = "", savedProofCount: Int = 0, sessionLoaded: Boolean = true, missingProofs: Int = 0) {
        compose.setContent {
            CamXTheme {
                HomeScreen(
                    sessionLoaded = sessionLoaded,
                    savedPlate = savedPlate,
                    savedProofCount = savedProofCount,
                    missingProofs = missingProofs,
                    onContinue = { continued++ },
                    onStartNew = { started += it },
                    onDiscard = { discarded++ },
                )
            }
        }
    }

    private fun typePlate(text: String) = compose.onNode(hasSetTextAction()).performTextInput(text)
    private fun startButton() = compose.onNodeWithText(str(R.string.home_start))

    // Clique pela semântica (como um serviço de acessibilidade). Num telemóvel, o teclado no ecrã anima
    // e desloca o layout a meio de um toque simulado, e o clique por coordenadas perdia-se às vezes.
    private fun SemanticsNodeInteraction.click() = performSemanticsAction(SemanticsActions.OnClick)

    @Test
    fun noSavedSession_showsOnlyNewInspection() {
        showHome()

        compose.onNodeWithText(str(R.string.home_saved_title)).assertDoesNotExist()
        startButton().assertIsNotEnabled()
    }

    @Test
    fun savedSessionWithLostFiles_saysHowManyProofsWereLost() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 1, missingProofs = 2)

        val lost = context.resources.getQuantityString(R.plurals.home_missing_proofs, 2, 2)
        compose.onNodeWithText(lost).assertIsDisplayed()
    }

    @Test
    fun savedSessionWithoutLostFiles_hasNoWarning() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 1)

        val lost = context.resources.getQuantityString(R.plurals.home_missing_proofs, 1, 1)
        compose.onNodeWithText(lost).assertDoesNotExist()
    }

    @Test
    fun sessionNotLoadedYet_keepsStartDisabled() {
        showHome(sessionLoaded = false)

        typePlate("AA-00-AA")

        startButton().assertIsNotEnabled()
    }

    @Test
    fun newPlateWithoutSavedSession_startsInUppercase() {
        showHome()

        typePlate("bb-11-bb")
        startButton().assertIsEnabled().click()

        assertEquals(listOf("BB-11-BB"), started)
        assertEquals(0, continued)
    }

    @Test
    fun keyboardGoAction_startsLikeTheButton() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 3)

        typePlate("BB-11-BB")
        compose.onNode(hasSetTextAction()).performImeAction()

        compose.onNodeWithText(str(R.string.replace_title)).assertIsDisplayed()
        assertTrue(started.isEmpty())
    }

    @Test
    fun savedSession_showsCardAndContinues() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 3)

        compose.onNodeWithText("AA-00-AA · 3 provas").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_continue, "AA-00-AA")).click()

        assertEquals(1, continued)
        assertTrue(started.isEmpty())
    }

    @Test
    fun samePlateWrittenDifferently_continuesSavedSession() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 3)

        typePlate("aa 00aa")
        startButton().click()

        assertEquals(1, continued)
        assertTrue(started.isEmpty())
        compose.onNodeWithText(str(R.string.replace_title)).assertDoesNotExist()
    }

    @Test
    fun otherPlateWithProofs_cancelKeepsSavedSession() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 3)

        typePlate("BB-11-BB")
        startButton().click()
        compose.onNodeWithText(str(R.string.replace_title)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.cancel)).click()

        compose.onNodeWithText(str(R.string.replace_title)).assertDoesNotExist()
        assertTrue(started.isEmpty())
        assertEquals(0, discarded)
    }

    @Test
    fun otherPlateWithProofs_confirmStartsNewInspection() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 3)

        typePlate("BB-11-BB")
        startButton().click()
        compose.onNodeWithText(str(R.string.replace_confirm, "BB-11-BB")).click()

        assertEquals(listOf("BB-11-BB"), started)
        assertEquals(0, continued)
    }

    @Test
    fun otherPlateWithoutProofs_startsWithoutAsking() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 0)

        typePlate("BB-11-BB")
        startButton().click()

        compose.onNodeWithText(str(R.string.replace_title)).assertDoesNotExist()
        assertEquals(listOf("BB-11-BB"), started)
    }

    @Test
    fun discard_asksBeforeDeletingProofs() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 1)

        compose.onNodeWithText(str(R.string.home_discard)).click()
        compose.onNodeWithText(str(R.string.discard_title, "AA-00-AA")).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.discard_text, "1 prova")).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.cancel)).click()
        assertEquals(0, discarded)

        compose.onNodeWithText(str(R.string.home_discard)).click()
        compose.onNodeWithText(str(R.string.discard_confirm)).click()
        assertEquals(1, discarded)
    }

    @Test
    fun discardWithoutProofs_saysThereAreNoProofs() {
        showHome(savedPlate = "AA-00-AA", savedProofCount = 0)

        compose.onNodeWithText("AA-00-AA · ${str(R.string.proof_count_zero)}").assertIsDisplayed()
        compose.onNodeWithText(str(R.string.home_discard)).click()

        compose.onNodeWithText(str(R.string.discard_text_empty)).assertIsDisplayed()
    }
}
