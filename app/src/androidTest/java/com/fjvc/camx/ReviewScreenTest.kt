package com.fjvc.camx

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fjvc.camx.ui.theme.CamXTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.DateFormat
import java.util.Date

/** Revisão isolada: enviar mantém a vistoria, terminar e eliminar pedem confirmação. */
@RunWith(AndroidJUnit4::class)
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun str(@StringRes id: Int, vararg args: Any) = context.getString(id, *args)
    private fun count(n: Int) = context.resources.getQuantityString(R.plurals.proof_count, n, n)

    private val proofs = (1..2).map {
        ProofResult("hash$it", 1_796_000_000_000L + it, "38.7223,-9.1393", TimeManager.NTP_SOURCE, "/nao/existe/forensic_proof_$it.jpg")
    }
    private var shares = 0
    private var finishes = 0
    private val deleted = mutableListOf<ProofResult>()

    private fun showReview(proofs: List<ProofResult> = this.proofs, lastSharedAt: Long? = null) {
        compose.setContent {
            CamXTheme {
                ReviewScreen(
                    licensePlate = "AA-00-AA",
                    proofs = proofs,
                    lastSharedAt = lastSharedAt,
                    onShare = { shares++ },
                    onDeleteProof = { deleted += it },
                    onFinish = { finishes++ },
                    onBack = {},
                )
            }
        }
    }

    private fun SemanticsNodeInteraction.click() = performSemanticsAction(SemanticsActions.OnClick)
    private fun sendButton() = compose.onNodeWithText(str(R.string.review_send))
    private fun finishButton() = compose.onNodeWithText(str(R.string.review_finish))

    @Test
    fun noProofs_sendIsDisabled() {
        showReview(proofs = emptyList())

        compose.onNodeWithText(str(R.string.review_empty)).assertIsDisplayed()
        sendButton().assertIsNotEnabled()
        finishButton().assertIsEnabled()
    }

    @Test
    fun send_sharesWithoutFinishing() {
        showReview()

        sendButton().assertIsEnabled().click()

        assertEquals(1, shares)
        assertEquals(0, finishes)
    }

    @Test
    fun afterSharing_showsTimeAndFinishAsksFirst() {
        val sharedAt = 1_796_000_100_000L
        showReview(lastSharedAt = sharedAt)
        val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(sharedAt))
        compose.onNodeWithText(str(R.string.review_last_shared, time)).assertIsDisplayed()

        finishButton().click()

        compose.onNodeWithText(str(R.string.finish_text_shared, count(2))).assertIsDisplayed()
        assertEquals(0, finishes)
        compose.onNodeWithText(str(R.string.finish_confirm)).click()
        assertEquals(1, finishes)
    }

    @Test
    fun finishBeforeSharing_warnsThatProofsWereNotSent_cancelKeeps() {
        showReview()

        finishButton().click()
        compose.onNodeWithText(str(R.string.finish_text_not_shared, count(2))).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.cancel)).click()

        assertEquals(0, finishes)
        compose.onNodeWithText(str(R.string.finish_confirm)).assertDoesNotExist()
    }

    @Test
    fun deleteProof_asksFirst_cancelKeepsIt() {
        showReview()

        compose.onAllNodesWithContentDescription(str(R.string.cd_delete))[1].click()
        compose.onNodeWithText(str(R.string.delete_proof_title, 2)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.cancel)).click()

        assertEquals(emptyList<ProofResult>(), deleted)
    }

    @Test
    fun deleteProof_confirmDeletesTheChosenOne() {
        showReview()

        compose.onAllNodesWithContentDescription(str(R.string.cd_delete))[1].click()
        compose.onNodeWithText(str(R.string.delete_proof_confirm)).click()

        assertEquals(listOf(proofs[1]), deleted)
    }
}
