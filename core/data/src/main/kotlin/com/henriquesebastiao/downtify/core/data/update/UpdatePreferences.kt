package com.henriquesebastiao.downtify.core.data.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class UpdatePreferences @Inject constructor(private val store: DataStore<Preferences>) {

    suspend fun lastCheckMillis(): Long = store.data.first()[LAST_CHECK] ?: 0L

    suspend fun setLastCheckMillis(value: Long) {
        store.edit { it[LAST_CHECK] = value }
    }

    suspend fun skippedReleaseId(): Long? = store.data.first()[SKIPPED_RELEASE_ID]

    suspend fun setSkippedReleaseId(value: Long) {
        store.edit { it[SKIPPED_RELEASE_ID] = value }
    }

    suspend fun eTag(): String? = store.data.first()[ETAG]

    suspend fun setETag(value: String?) {
        store.edit { prefs -> if (value == null) prefs.remove(ETAG) else prefs[ETAG] = value }
    }

    private companion object {
        val LAST_CHECK = longPreferencesKey("update_last_check_millis")
        val SKIPPED_RELEASE_ID = longPreferencesKey("update_skipped_release_id")
        val ETAG = stringPreferencesKey("update_etag")
    }
}
