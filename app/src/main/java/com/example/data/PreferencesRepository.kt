package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.i18n.AppLang
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "autowire_prefs")

class PreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.appPrefsDataStore

    val languageFlow: Flow<AppLang> = dataStore.data.map { prefs ->
        AppLang.fromCode(prefs[KEY_LANG])
    }

    val currencyCodeFlow: Flow<String> = dataStore.data.map { prefs ->
        prefs[KEY_CURRENCY] ?: "IRT"
    }

    suspend fun setLanguage(lang: AppLang) {
        dataStore.edit { it[KEY_LANG] = lang.code }
    }

    suspend fun setCurrencyCode(code: String) {
        dataStore.edit { it[KEY_CURRENCY] = code.uppercase() }
    }

    private companion object {
        val KEY_LANG = stringPreferencesKey("selected_language")
        val KEY_CURRENCY = stringPreferencesKey("selected_currency")
    }
}
