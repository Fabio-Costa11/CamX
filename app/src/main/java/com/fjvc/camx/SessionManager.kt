package com.fjvc.camx

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "session_prefs")

/** Uma prova: a foto com marca de água em [filePath] e os dados que a acompanham no relatório. */
@Serializable
data class ProofResult(
    val hash: String,
    val timestamp: Long,
    val gps: String,
    val timeSource: String,
    val filePath: String,
)

/**
 * A vistoria guardada. [lastSharedAt] é a hora em que o relatório foi entregue a uma app de destino;
 * volta a null quando as provas mudam, porque o relatório enviado deixa de corresponder.
 */
@Serializable
data class SessionData(
    val licensePlate: String,
    val proofs: List<ProofResult>,
    val lastSharedAt: Long? = null,
)

/** Onde a vistoria fica guardada entre execuções da app. */
interface SessionStore {
    suspend fun loadSession(): SessionData?
    suspend fun saveSession(sessionData: SessionData)
    suspend fun clearSession()
}

class SessionManager(private val context: Context) : SessionStore {
    companion object {
        private val SESSION_KEY = stringPreferencesKey("current_session")

        // ignoreUnknownKeys: se uma versão futura juntar campos à sessão, esta continua a conseguir lê-la.
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(sessionData: SessionData): String = json.encodeToString(SessionData.serializer(), sessionData)

        /** Devolve null se não houver sessão ou se o texto estiver corrompido. */
        fun decode(jsonString: String?): SessionData? {
            if (jsonString.isNullOrEmpty()) return null
            return try {
                json.decodeFromString(SessionData.serializer(), jsonString)
            } catch (e: Exception) {
                null
            }
        }
    }

    override suspend fun saveSession(sessionData: SessionData) {
        context.dataStore.edit { preferences ->
            preferences[SESSION_KEY] = encode(sessionData)
        }
    }

    override suspend fun loadSession(): SessionData? {
        val jsonString = context.dataStore.data.map { preferences ->
            preferences[SESSION_KEY]
        }.first()
        return decode(jsonString)
    }

    override suspend fun clearSession() {
        context.dataStore.edit { preferences ->
            preferences.remove(SESSION_KEY)
        }
    }
}
