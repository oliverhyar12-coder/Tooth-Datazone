package com.datazone.tooth.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.datazone.tooth.domain.SortOrder
import com.datazone.tooth.domain.SortPreference
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

// Keep all identifying values, including search text and selection, out of DataStore.
private val Context.patientPreferences by preferencesDataStore("directory")
private val key = stringPreferencesKey("sort_order")

@Singleton
class PatientSortStore @Inject constructor(@ApplicationContext context: Context) : SortPreference {
    private val store = context.patientPreferences

    override suspend fun read(): SortOrder {
        val value = store.data.first()[key]
        return SortOrder.entries.firstOrNull { it.name == value } ?: SortOrder.NEWEST
    }

    override suspend fun write(order: SortOrder) {
        store.edit { it[key] = order.name }
    }
}
