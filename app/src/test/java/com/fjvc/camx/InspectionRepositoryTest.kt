package com.fjvc.camx

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * A vistoria e os ficheiros das provas, com pastas temporárias no lugar de filesDir e da cache. Um
 * repositório novo sobre a mesma sessão guardada faz o papel da app reaberta depois de o processo morrer.
 */
class InspectionRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** Guarda a sessão como texto, tal como o DataStore: cada leitura passa pelo JSON. */
    private class FakeSessionStore : SessionStore {
        var stored: String? = null
        override suspend fun loadSession() = SessionManager.decode(stored)
        override suspend fun saveSession(sessionData: SessionData) { stored = SessionManager.encode(sessionData) }
        override suspend fun clearSession() { stored = null }
    }

    private val store = FakeSessionStore()
    private var clock = 1_796_000_000_000L
    private lateinit var cacheDir: File
    private lateinit var proofsDir: File
    private lateinit var shareDir: File

    @Before
    fun setUp() {
        cacheDir = tmp.newFolder("cache")
        proofsDir = File(tmp.root, "files/provas")
        shareDir = File(cacheDir, "partilha")
    }

    private fun repository() = InspectionRepository(store, proofsDir, shareDir, cacheDir, now = { clock }, io = Dispatchers.Unconfined)

    /** Uma foto acabada de tirar pela câmara, como a app a grava. */
    private fun capture(repo: InspectionRepository, content: String): ProofResult {
        clock += 1_000
        val file = repo.newProofFile().apply { writeText(content) }
        return ProofResult(sha256Hex(file), clock, "38.7223,-9.1393", TimeManager.NTP_SOURCE, file.absolutePath)
    }

    /** Vistoria [plate] com uma prova por cada texto de [contents]. */
    private fun inspection(plate: String, vararg contents: String): InspectionRepository = runBlocking {
        repository().also { repo ->
            repo.load()
            repo.startNew(plate)
            contents.forEach { repo.addProof(plate, capture(repo, it)) }
        }
    }

    private fun stored() = SessionManager.decode(store.stored)

    @Test
    fun newProof_isSavedOutsideTheCache() {
        val file = repository().newProofFile()

        assertEquals(proofsDir.absolutePath, file.parentFile?.absolutePath)
        assertFalse(file.absolutePath.startsWith(cacheDir.absolutePath))
    }

    @Test
    fun cancelledShare_keepsInspectionAndFiles() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1", "foto 2")

        val (_, copies) = repo.copyForSharing()!! // A partilha abre e o utilizador cancela: nada mais acontece.

        val proofs = stored()!!.proofs
        assertEquals(2, proofs.size)
        assertTrue(proofs.all { File(it.filePath).isFile })
        assertEquals(proofs.map { it.hash }, copies.map { sha256Hex(it) })
        val reopened = repository().load()
        assertEquals(proofs, reopened.session?.proofs)
        assertEquals(0, reopened.missingProofs)
    }

    @Test
    fun clearingTheCache_keepsProofs() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1", "foto 2")
        repo.copyForSharing()

        cacheDir.deleteRecursively() // "Limpar cache" nas definições, ou o sistema sem espaço.
        val reopened = repository().load()

        assertEquals(listOf("foto 1", "foto 2"), reopened.session!!.proofs.map { File(it.filePath).readText() })
        assertEquals(0, reopened.missingProofs)
    }

    @Test
    fun processRestart_restoresPlateProofsAndShareTime() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        val shared = repo.markShared()

        val reopened = repository().load()

        assertEquals(shared, reopened.session)
        assertEquals(clock, reopened.session?.lastSharedAt)
    }

    @Test
    fun load_movesProofsFromTheOldCacheFolder() = runBlocking {
        // A versão 1.0 gravava as provas na raiz da cache.
        val old = File(cacheDir, "forensic_proof_1.jpg").apply { writeText("foto antiga") }
        val proof = ProofResult(sha256Hex(old), clock, "38.7223,-9.1393", TimeManager.SYSTEM_SOURCE, old.absolutePath)
        store.saveSession(SessionData("AA-00-AA", listOf(proof)))

        val loaded = repository().load()

        val moved = File(proofsDir, "forensic_proof_1.jpg")
        assertEquals(listOf(proof.copy(filePath = moved.absolutePath)), loaded.session?.proofs)
        assertEquals("foto antiga", moved.readText())
        assertFalse(old.exists())
        assertEquals(loaded.session, stored())
    }

    @Test
    fun load_dropsProofsWithoutFile_andCountsThem() = runBlocking {
        inspection("AA-00-AA", "foto 1", "foto 2", "foto 3")
        val proofs = stored()!!.proofs
        File(proofs[0].filePath).delete()
        File(proofs[2].filePath).delete()

        val loaded = repository().load()

        assertEquals(2, loaded.missingProofs)
        assertEquals(listOf(proofs[1]), loaded.session?.proofs)
        assertEquals(loaded.session, stored())
    }

    @Test
    fun load_withoutSavedInspection_returnsNothing() = runBlocking {
        assertEquals(InspectionRepository.Loaded(null, 0), repository().load())
    }

    @Test
    fun load_removesOrphansAndOldSharedCopies_keepsEverythingElse() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        val kept = File(stored()!!.proofs.single().filePath)
        val orphan = File(proofsDir, "forensic_proof_9.jpg").apply { writeText("captura interrompida") }
        val oldOrphan = File(cacheDir, "forensic_proof_8.jpg").apply { writeText("órfã da versão 1.0") }
        val otherCache = File(cacheDir, "image_cache/miniatura").apply { parentFile!!.mkdirs(); writeText("coil") }
        repo.copyForSharing()
        val recentCopy = File(shareDir, kept.name)
        val oldCopy = File(shareDir, "forensic_proof_7.jpg").apply {
            writeText("enviada há dois dias")
            setLastModified(clock - 2 * InspectionRepository.SHARE_MAX_AGE_MS)
        }
        recentCopy.setLastModified(clock)

        repository().load()

        assertTrue(kept.isFile)
        assertFalse(orphan.exists())
        assertFalse(oldOrphan.exists())
        assertTrue(otherCache.isFile)
        assertTrue(recentCopy.isFile)
        assertFalse(oldCopy.exists())
    }

    @Test
    fun copyForSharing_replacesPreviousCopies() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        val previous = File(shareDir, "de outra vistoria.jpg").apply { parentFile!!.mkdirs(); writeText("antiga") }

        val (_, copies) = repo.copyForSharing()!!

        assertFalse(previous.exists())
        assertEquals(copies.map { it.name }.toSet(), shareDir.list()!!.toSet())
    }

    @Test
    fun copyForSharing_withoutProofs_returnsNull() = runBlocking {
        assertNull(inspection("AA-00-AA").copyForSharing())
        assertNull(repository().copyForSharing())
    }

    @Test
    fun changingProofsAfterSharing_clearsShareTime() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        repo.markShared()

        val afterAdd = repo.addProof("AA-00-AA", capture(repo, "foto 2"))
        assertNull(afterAdd?.lastSharedAt)

        repo.markShared()
        val afterRemove = repo.removeProof(afterAdd!!.proofs.first())
        assertNull(afterRemove?.lastSharedAt)
    }

    @Test
    fun removeProof_deletesFileAndSaves() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1", "foto 2")
        val (first, second) = stored()!!.proofs

        val session = repo.removeProof(first)

        assertFalse(File(first.filePath).exists())
        assertEquals(listOf(second), session?.proofs)
        assertEquals(session, stored())
    }

    @Test
    fun startNew_deletesThePreviousInspectionFiles() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        val old = File(stored()!!.proofs.single().filePath)

        val session = repo.startNew("BB-11-BB")

        assertFalse(old.exists())
        assertEquals(SessionData("BB-11-BB", emptyList()), session)
        assertEquals(session, stored())
    }

    @Test
    fun proofForAnotherPlate_isDiscarded() = runBlocking {
        // A captura começou na vistoria AA e terminou depois de se iniciar a BB.
        val repo = inspection("BB-11-BB")
        val late = capture(repo, "foto da AA")

        assertNull(repo.addProof("AA-00-AA", late))
        assertFalse(File(late.filePath).exists())
        assertEquals(SessionData("BB-11-BB", emptyList()), stored())
    }

    @Test
    fun finish_deletesProofsAndSession_keepsSentCopies() = runBlocking {
        val repo = inspection("AA-00-AA", "foto 1")
        val proof = File(stored()!!.proofs.single().filePath)
        val (_, copies) = repo.copyForSharing()!!

        repo.finish()

        assertFalse(proof.exists())
        assertNull(store.stored)
        assertTrue(copies.single().isFile) // A app de destino pode ainda estar a ler a cópia.
        assertNull(repository().load().session)
    }
}
