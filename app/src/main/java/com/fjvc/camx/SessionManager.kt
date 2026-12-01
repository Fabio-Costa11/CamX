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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json // Cria uma instância de DataStore para a aplicação

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "session_prefs")

@Serializable
data class SerializableProofResult(
    val hash: String,
    val timestamp: Long,
    val gps: String,
    val timeSource: String,
    val filePath: String,
)

@Serializable
data class SessionData(val licensePlate: String, val proofs: List<SerializableProofResult>)
class SessionManager(private val context: Context) {
    companion object {
        private val SESSION_KEY = stringPreferencesKey("current_session")

        fun encode(sessionData: SessionData): String = Json.encodeToString(sessionData)

        fun decode(jsonString: String?): SessionData? {
            return if (jsonString != null && jsonString.isNotEmpty()) {
                try {
                    Json.decodeFromString<SessionData>(jsonString)
                } catch (e: Exception) {
                    null // Retorna nulo se houver um erro de deserialização
                }
            } else {
                null
            }
        }
    }

    suspend fun saveSession(sessionData: SessionData) {
        context.dataStore.edit { preferences ->
            preferences[SESSION_KEY] = encode(sessionData)
        }
    }

    suspend fun loadSession(): SessionData? {
        val jsonString = context.dataStore.data.map { preferences ->
            preferences[SESSION_KEY]
        }.first()
        return decode(jsonString)
    }

    suspend fun clearSession() {
        context.dataStore.edit { preferences ->
            preferences.remove(SESSION_KEY)
        }
    }
}