package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tabaqlyDataStore: DataStore<Preferences> by preferencesDataStore(name = "tabaqly_prefs")

data class LocalAppSettings(
    val languageCode: String = "en",
    val hideNutritionDetails: Boolean = false
)

class AppPreferencesRepository(private val appContext: Context) {

    private val keyLanguage = stringPreferencesKey("language_code")
    private val keyHideNutrition = booleanPreferencesKey("hide_nutrition_details")

    val settingsFlow: Flow<LocalAppSettings> = appContext.tabaqlyDataStore.data.map { prefs ->
        LocalAppSettings(
            languageCode = prefs[keyLanguage] ?: "en",
            hideNutritionDetails = prefs[keyHideNutrition] ?: false
        )
    }

    suspend fun setLanguageCode(code: String) {
        val safeCode = if (code == "ar") "ar" else "en"
        appContext.tabaqlyDataStore.edit { prefs ->
            prefs[keyLanguage] = safeCode
        }
    }

    suspend fun setHideNutritionDetails(hide: Boolean) {
        appContext.tabaqlyDataStore.edit { prefs ->
            prefs[keyHideNutrition] = hide
        }
    }
}
