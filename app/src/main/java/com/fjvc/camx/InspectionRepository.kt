package com.fjvc.camx

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A vistoria em curso: a sessão guardada e os ficheiros das provas.
 *
 * As provas vivem em [proofsDir] (dentro de filesDir), que o sistema nunca limpa. A cache só guarda
 * as cópias enviadas ([shareDir]) e, em versões antigas da app, as próprias provas ([legacyDir]): essas
 * passam para [proofsDir] ao carregar. As operações correm uma de cada vez, pela ordem em que são pedidas.
 */
class InspectionRepository(
    private val sessions: SessionStore,
    private val proofsDir: File,
    private val shareDir: File,
    private val legacyDir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        /** As cópias enviadas ficam este tempo na cache, para a app de destino as poder ler mais tarde. */
        const val SHARE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
        private const val PROOF_PREFIX = "forensic_proof_"
    }

    /** A vistoria recuperada (null se não houver) e quantas provas se perderam porque o ficheiro já não existe. */
    data class Loaded(val session: SessionData?, val missingProofs: Int)

    private val mutex = Mutex()
    private var current: SessionData? = null

    private suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock { withContext(io) { block() } }

    /** Ficheiro onde a câmara grava a próxima prova. */
    fun newProofFile(): File {
        proofsDir.mkdirs()
        return File(proofsDir, "$PROOF_PREFIX${now()}.jpg")
    }

    /**
     * Lê a vistoria guardada: muda para [proofsDir] as provas que ainda estejam noutra pasta, retira as
     * que já não têm ficheiro e apaga as fotos que nenhuma vistoria usa (capturas interrompidas) e as
     * cópias enviadas há mais de [SHARE_MAX_AGE_MS].
     */
    suspend fun load(): Loaded = locked {
        val saved = sessions.loadSession()?.takeIf { it.licensePlate.isNotBlank() }
        var missing = 0
        val session = saved?.let { s ->
            s.copy(proofs = s.proofs.mapNotNull { proof ->
                val file = File(proof.filePath)
                when {
                    !file.isFile -> { missing++; null }
                    file.parentFile?.absolutePath == proofsDir.absolutePath -> proof
                    else -> proof.copy(filePath = moveToProofsDir(file).absolutePath)
                }
            })
        }
        current = session
        if (session != null && session != saved) sessions.saveSession(session)
        cleanUp(session)
        Loaded(session, missing)
    }

    /** Começa a vistoria de [plate]. As provas da anterior são apagadas (a matrícula está gravada nelas). */
    suspend fun startNew(plate: String): SessionData = locked {
        current?.let { deleteFiles(it.proofs) }
        save(SessionData(plate.trim(), emptyList()))
    }

    /**
     * Junta [proof] à vistoria de [plate]. Se entretanto a vistoria terminou ou mudou de matrícula, a foto
     * não pertence a nenhuma: é apagada e devolve null.
     */
    suspend fun addProof(plate: String, proof: ProofResult): SessionData? = locked {
        val session = current
        if (session == null || session.licensePlate != plate) {
            File(proof.filePath).delete()
            null
        } else {
            save(session.copy(proofs = session.proofs + proof, lastSharedAt = null))
        }
    }

    suspend fun removeProof(proof: ProofResult): SessionData? = locked {
        val session = current ?: return@locked null
        File(proof.filePath).delete()
        save(session.copy(proofs = session.proofs - proof, lastSharedAt = null))
    }

    /**
     * Copia as provas para [shareDir] (esvaziada antes) e devolve a vistoria e as cópias, ou null se não
     * houver provas. Os originais e a vistoria ficam intactos: cancelar a partilha não perde nada.
     */
    suspend fun copyForSharing(): Pair<SessionData, List<File>>? = locked {
        val session = current?.takeIf { it.proofs.isNotEmpty() } ?: return@locked null
        shareDir.listFiles()?.forEach { it.delete() }
        shareDir.mkdirs()
        session to session.proofs.map { proof ->
            val source = File(proof.filePath)
            source.copyTo(File(shareDir, source.name), overwrite = true)
        }
    }

    /** Regista que o relatório foi entregue a uma app de destino. */
    suspend fun markShared(): SessionData? = locked {
        current?.let { save(it.copy(lastSharedAt = now())) }
    }

    /** Termina a vistoria: apaga as provas e a sessão. As cópias enviadas ficam até à limpeza em [load]. */
    suspend fun finish() = locked {
        current?.let { deleteFiles(it.proofs) }
        current = null
        sessions.clearSession()
    }

    private suspend fun save(session: SessionData): SessionData {
        current = session
        sessions.saveSession(session)
        return session
    }

    private fun moveToProofsDir(file: File): File = try {
        proofsDir.mkdirs()
        // Copia em vez de renomear: renomeado, o ficheiro mantinha o grupo da cache e o Android
        // continuava a contá-lo como cache.
        val target = file.copyTo(File(proofsDir, file.name), overwrite = true)
        if (target.length() == file.length()) {
            file.delete()
            target
        } else {
            target.delete()
            file
        }
    } catch (e: Exception) {
        file // Fica onde estava; volta a tentar no próximo arranque.
    }

    private fun cleanUp(session: SessionData?) {
        val used = session?.proofs.orEmpty().map { File(it.filePath).absolutePath }.toSet()
        proofsDir.listFiles()?.filter { it.isFile && it.absolutePath !in used }?.forEach { it.delete() }
        legacyDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(PROOF_PREFIX) && it.absolutePath !in used }
            ?.forEach { it.delete() }
        shareDir.listFiles()?.filter { now() - it.lastModified() > SHARE_MAX_AGE_MS }?.forEach { it.delete() }
    }

    private fun deleteFiles(proofs: List<ProofResult>) = proofs.forEach { File(it.filePath).delete() }
}
