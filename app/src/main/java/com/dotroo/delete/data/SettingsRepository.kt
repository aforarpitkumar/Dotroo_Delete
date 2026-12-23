package com.dotroo.delete.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class HapticLevel { OFF, LIGHT, STANDARD }
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val haptics: HapticLevel = HapticLevel.STANDARD,
    val permanentDelete: Boolean = false,
    val includeFavorites: Boolean = false,
    val bigVideoMb: Int = 50,
    val weeklyGoalMb: Int = 500,
    val notifSuggestions: Boolean = true,
    val notifStorage: Boolean = true,
    val notifTrash: Boolean = true,
    val hidePreviews: Boolean = false,
    val reduceMotion: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val onboardingDone: Boolean = false,
    /** Easy mode shows only the essentials; Advanced adds every queue, stat and control. */
    val advancedMode: Boolean = false,
    val completedSessions: Int = 0,
    val notifPromptShown: Boolean = false,
    val explainerSeen: Boolean = false,
    val coachSeen: Boolean = false,
    val lastSuggestionNotifAt: Long = 0L,
    val lastStorageNotifAt: Long = 0L,
    val lastTrashNotifAt: Long = 0L,
) {
    /**
     * Whether confirming a review skips the trash. Only Advanced shows that switch, so Easy mode always uses the
     * trash, even if the switch was left on. Read this, not [permanentDelete], when deciding how to delete.
     */
    val deletesForever: Boolean get() = advancedMode && permanentDelete
}

class SettingsRepository(private val context: Context) {
    private object K {
        val haptics = intPreferencesKey("haptics")
        val permanent = booleanPreferencesKey("permanent_delete")
        val favorites = booleanPreferencesKey("include_favorites")
        val bigVideo = intPreferencesKey("big_video_mb")
        val goal = intPreferencesKey("weekly_goal_mb")
        val nSug = booleanPreferencesKey("n_suggestions")
        val nSto = booleanPreferencesKey("n_storage")
        val nTrash = booleanPreferencesKey("n_trash")
        val hide = booleanPreferencesKey("hide_previews")
        val reduce = booleanPreferencesKey("reduce_motion")
        val theme = intPreferencesKey("theme")
        val onboarded = booleanPreferencesKey("onboarding_done")
        val advanced = booleanPreferencesKey("advanced_mode")
        val sessions = intPreferencesKey("completed_sessions")
        val notifPrompt = booleanPreferencesKey("notif_prompt_shown")
        val explainer = booleanPreferencesKey("explainer_seen")
        val coach = booleanPreferencesKey("coach_seen")
        val lastSug = longPreferencesKey("last_sug_notif")
        val lastSto = longPreferencesKey("last_sto_notif")
        val lastTrash = longPreferencesKey("last_trash_notif")
    }

    val flow: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            haptics = HapticLevel.entries.getOrElse(p[K.haptics] ?: 2) { HapticLevel.STANDARD },
            permanentDelete = p[K.permanent] ?: false,
            includeFavorites = p[K.favorites] ?: false,
            bigVideoMb = p[K.bigVideo] ?: 50,
            weeklyGoalMb = p[K.goal] ?: 500,
            notifSuggestions = p[K.nSug] ?: true,
            notifStorage = p[K.nSto] ?: true,
            notifTrash = p[K.nTrash] ?: true,
            hidePreviews = p[K.hide] ?: false,
            reduceMotion = p[K.reduce] ?: false,
            theme = ThemeMode.entries.getOrElse(p[K.theme] ?: 0) { ThemeMode.SYSTEM },
            onboardingDone = p[K.onboarded] ?: false,
            // People who installed before modes existed keep the full experience they already had.
            advancedMode = p[K.advanced] ?: (p[K.onboarded] ?: false),
            completedSessions = p[K.sessions] ?: 0,
            notifPromptShown = p[K.notifPrompt] ?: false,
            explainerSeen = p[K.explainer] ?: false,
            coachSeen = p[K.coach] ?: false,
            lastSuggestionNotifAt = p[K.lastSug] ?: 0L,
            lastStorageNotifAt = p[K.lastSto] ?: 0L,
            lastTrashNotifAt = p[K.lastTrash] ?: 0L,
        )
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    suspend fun setHaptics(v: HapticLevel) = edit { it[K.haptics] = v.ordinal }
    suspend fun setPermanentDelete(v: Boolean) = edit { it[K.permanent] = v }
    suspend fun setIncludeFavorites(v: Boolean) = edit { it[K.favorites] = v }
    suspend fun setBigVideoMb(v: Int) = edit { it[K.bigVideo] = v }
    suspend fun setWeeklyGoalMb(v: Int) = edit { it[K.goal] = v }
    suspend fun setNotifSuggestions(v: Boolean) = edit { it[K.nSug] = v }
    suspend fun setNotifStorage(v: Boolean) = edit { it[K.nSto] = v }
    suspend fun setNotifTrash(v: Boolean) = edit { it[K.nTrash] = v }
    suspend fun setHidePreviews(v: Boolean) = edit { it[K.hide] = v }
    suspend fun setReduceMotion(v: Boolean) = edit { it[K.reduce] = v }
    suspend fun setTheme(v: ThemeMode) = edit { it[K.theme] = v.ordinal }
    suspend fun setOnboardingDone(v: Boolean) = edit { it[K.onboarded] = v }
    suspend fun setAdvancedMode(v: Boolean) = edit { it[K.advanced] = v }
    suspend fun incrementSessions() = edit { it[K.sessions] = (it[K.sessions] ?: 0) + 1 }
    suspend fun setNotifPromptShown() = edit { it[K.notifPrompt] = true }
    suspend fun setExplainerSeen() = edit { it[K.explainer] = true }
    suspend fun setCoachSeen() = edit { it[K.coach] = true }
    suspend fun markSuggestionNotif(at: Long) = edit { it[K.lastSug] = at }
    suspend fun markStorageNotif(at: Long) = edit { it[K.lastSto] = at }
    suspend fun markTrashNotif(at: Long) = edit { it[K.lastTrash] = at }
}
