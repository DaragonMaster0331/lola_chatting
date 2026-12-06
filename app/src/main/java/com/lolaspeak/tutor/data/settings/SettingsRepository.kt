package com.lolaspeak.tutor.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lolaspeak.engine.model.CefrLevel
import com.lolaspeak.engine.model.ConversationDifficulty
import com.lolaspeak.engine.model.CorrectionFrequency
import com.lolaspeak.engine.model.EngineSettings
import com.lolaspeak.engine.model.ResponseComplexity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Learner preferences (DataStore). */
data class AppSettings(
    val level: CefrLevel = CefrLevel.A2,
    val corrections: CorrectionFrequency = CorrectionFrequency.MEDIUM,
    val complexity: ResponseComplexity = ResponseComplexity.BALANCED,
    val difficulty: ConversationDifficulty = ConversationDifficulty.NORMAL,
    val sessionLength: Int = 16,
    val showMinorCorrections: Boolean = false,
    val aiGrammar: Boolean = true,
    val ttsEnabled: Boolean = false,
    val speechRate: Float = 0.9f,
    val lastTopics: List<String> = emptyList(),
) {
    fun engineSettings() = EngineSettings(level, corrections, complexity, difficulty, sessionLength, showMinorCorrections, aiGrammar)
}

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object Keys {
        val level = stringPreferencesKey("level")
        val corrections = stringPreferencesKey("corrections")
        val complexity = stringPreferencesKey("complexity")
        val difficulty = stringPreferencesKey("difficulty")
        val sessionLength = intPreferencesKey("session_length")
        val minor = booleanPreferencesKey("minor_corrections")
        val aiGrammar = booleanPreferencesKey("ai_grammar")
        val tts = booleanPreferencesKey("tts")
        val speechRate = floatPreferencesKey("speech_rate")
        val lastTopics = stringPreferencesKey("last_topics")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            level = p[Keys.level]?.let { runCatching { CefrLevel.valueOf(it) }.getOrNull() } ?: d.level,
            corrections = p[Keys.corrections]?.let { runCatching { CorrectionFrequency.valueOf(it) }.getOrNull() } ?: d.corrections,
            complexity = p[Keys.complexity]?.let { runCatching { ResponseComplexity.valueOf(it) }.getOrNull() } ?: d.complexity,
            difficulty = p[Keys.difficulty]?.let { runCatching { ConversationDifficulty.valueOf(it) }.getOrNull() } ?: d.difficulty,
            sessionLength = p[Keys.sessionLength] ?: d.sessionLength,
            showMinorCorrections = p[Keys.minor] ?: d.showMinorCorrections,
                aiGrammar = p[Keys.aiGrammar] ?: d.aiGrammar,
            ttsEnabled = p[Keys.tts] ?: d.ttsEnabled,
            speechRate = p[Keys.speechRate] ?: d.speechRate,
            lastTopics = p[Keys.lastTopics]?.split(',')?.filter { it.isNotBlank() } ?: d.lastTopics,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val d = AppSettings()
            val now = AppSettings(
                level = p[Keys.level]?.let { runCatching { CefrLevel.valueOf(it) }.getOrNull() } ?: d.level,
                corrections = p[Keys.corrections]?.let { runCatching { CorrectionFrequency.valueOf(it) }.getOrNull() } ?: d.corrections,
                complexity = p[Keys.complexity]?.let { runCatching { ResponseComplexity.valueOf(it) }.getOrNull() } ?: d.complexity,
                difficulty = p[Keys.difficulty]?.let { runCatching { ConversationDifficulty.valueOf(it) }.getOrNull() } ?: d.difficulty,
                sessionLength = p[Keys.sessionLength] ?: d.sessionLength,
                showMinorCorrections = p[Keys.minor] ?: d.showMinorCorrections,
                aiGrammar = p[Keys.aiGrammar] ?: d.aiGrammar,
                ttsEnabled = p[Keys.tts] ?: d.ttsEnabled,
                speechRate = p[Keys.speechRate] ?: d.speechRate,
                lastTopics = p[Keys.lastTopics]?.split(',')?.filter { it.isNotBlank() } ?: d.lastTopics,
            )
            val n = transform(now)
            p[Keys.level] = n.level.name
            p[Keys.corrections] = n.corrections.name
            p[Keys.complexity] = n.complexity.name
            p[Keys.difficulty] = n.difficulty.name
            p[Keys.sessionLength] = n.sessionLength.coerceIn(6, 40)
            p[Keys.minor] = n.showMinorCorrections
            p[Keys.aiGrammar] = n.aiGrammar
            p[Keys.tts] = n.ttsEnabled
            p[Keys.speechRate] = n.speechRate.coerceIn(0.5f, 1.5f)
            p[Keys.lastTopics] = n.lastTopics.joinToString(",")
        }
    }
}
