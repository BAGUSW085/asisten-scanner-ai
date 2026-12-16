package com.smartscanning.efi.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.smartscanning.efi.core.ai.GeminiNarratorClient
import com.smartscanning.efi.core.model.AnimationLevel
import com.smartscanning.efi.core.model.RuleThresholds
import com.smartscanning.efi.core.model.ThemeMode
import com.smartscanning.efi.core.model.WorkshopProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class AppSettingsState(
    val themeMode: ThemeMode = ThemeMode.TERANG,
    val soundEnabled: Boolean = true,
    val hapticEnabled: Boolean = true,
    val voiceGuidanceEnabled: Boolean = true,
    val animationLevel: AnimationLevel = AnimationLevel.PENUH,
    val geminiApiKey: String = "",
    val geminiModel: String = GeminiNarratorClient.DEFAULT_MODEL,
    val onboardingCompleted: Boolean = false,
    val workshopProfile: WorkshopProfile = WorkshopProfile(),
    val thresholds: RuleThresholds = RuleThresholds()
)

class AppPreferences(context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val regularPrefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("agos_scanning_settings", Context.MODE_PRIVATE)

    private val securePrefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    private val _state = MutableStateFlow(loadState())
    val state: StateFlow<AppSettingsState> = _state.asStateFlow()

    private fun createSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "agos_scanning_secure_keys",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("agos_scanning_keys_fallback", Context.MODE_PRIVATE)
        }
    }

    private fun loadState(): AppSettingsState {
        val themeStr = regularPrefs.getString("theme_mode", ThemeMode.TERANG.name) ?: ThemeMode.TERANG.name
        val animStr = regularPrefs.getString("anim_level", AnimationLevel.PENUH.name) ?: AnimationLevel.PENUH.name
        val threshJson = regularPrefs.getString("rule_thresholds", null)
        val thresholds = if (threshJson != null) {
            runCatching { json.decodeFromString<RuleThresholds>(threshJson) }.getOrDefault(RuleThresholds())
        } else RuleThresholds()

        val workshopJson = regularPrefs.getString("workshop_profile", null)
        val workshop = if (workshopJson != null) {
            runCatching { json.decodeFromString<WorkshopProfile>(workshopJson) }.getOrDefault(WorkshopProfile())
        } else WorkshopProfile()

        return AppSettingsState(
            themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.TERANG),
            soundEnabled = regularPrefs.getBoolean("sound_enabled", true),
            hapticEnabled = regularPrefs.getBoolean("haptic_enabled", true),
            voiceGuidanceEnabled = regularPrefs.getBoolean("voice_guidance", true),
            animationLevel = runCatching { AnimationLevel.valueOf(animStr) }.getOrDefault(AnimationLevel.PENUH),
            geminiApiKey = securePrefs.getString("gemini_api_key", "") ?: "",
            geminiModel = regularPrefs.getString("gemini_model", GeminiNarratorClient.DEFAULT_MODEL)
                ?: GeminiNarratorClient.DEFAULT_MODEL,
            onboardingCompleted = regularPrefs.getBoolean("onboarding_completed", false),
            workshopProfile = workshop,
            thresholds = thresholds
        )
    }

    fun updateTheme(mode: ThemeMode) {
        regularPrefs.edit().putString("theme_mode", mode.name).apply()
        _state.value = _state.value.copy(themeMode = mode)
    }

    fun updateSound(enabled: Boolean) {
        regularPrefs.edit().putBoolean("sound_enabled", enabled).apply()
        _state.value = _state.value.copy(soundEnabled = enabled)
    }

    fun updateHaptic(enabled: Boolean) {
        regularPrefs.edit().putBoolean("haptic_enabled", enabled).apply()
        _state.value = _state.value.copy(hapticEnabled = enabled)
    }

    fun updateVoiceGuidance(enabled: Boolean) {
        regularPrefs.edit().putBoolean("voice_guidance", enabled).apply()
        _state.value = _state.value.copy(voiceGuidanceEnabled = enabled)
    }

    fun updateAnimationLevel(level: AnimationLevel) {
        regularPrefs.edit().putString("anim_level", level.name).apply()
        _state.value = _state.value.copy(animationLevel = level)
    }

    fun updateGeminiApiKey(key: String) {
        securePrefs.edit().putString("gemini_api_key", key.trim()).apply()
        _state.value = _state.value.copy(geminiApiKey = key.trim())
    }

    fun updateGeminiModel(model: String) {
        val clean = model.trim().ifBlank { GeminiNarratorClient.DEFAULT_MODEL }
        regularPrefs.edit().putString("gemini_model", clean).apply()
        _state.value = _state.value.copy(geminiModel = clean)
    }

    fun updateWorkshopProfile(profile: WorkshopProfile) {
        regularPrefs.edit().putString("workshop_profile", json.encodeToString(profile)).apply()
        _state.value = _state.value.copy(workshopProfile = profile)
    }

    fun markOnboardingCompleted() {
        regularPrefs.edit().putBoolean("onboarding_completed", true).apply()
        _state.value = _state.value.copy(onboardingCompleted = true)
    }

    fun updateThresholds(thresholds: RuleThresholds) {
        regularPrefs.edit().putString("rule_thresholds", json.encodeToString(thresholds)).apply()
        _state.value = _state.value.copy(thresholds = thresholds)
    }

    fun resetThresholds() {
        updateThresholds(RuleThresholds())
    }
}
