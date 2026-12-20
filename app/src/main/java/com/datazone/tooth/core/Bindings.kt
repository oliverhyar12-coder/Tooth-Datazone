package com.datazone.tooth.core

import com.datazone.tooth.core.security.AndroidDeviceKeys
import com.datazone.tooth.data.repository.PatientSortStore
import com.datazone.tooth.domain.SortPreference
import com.datazone.tooth.core.security.DeviceKeys
import com.datazone.tooth.data.database.DatabaseFactory
import com.datazone.tooth.data.database.EncryptedDatabaseFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class Bindings {
    @Binds abstract fun sort(store: PatientSortStore): SortPreference
    @Binds abstract fun keys(keys: AndroidDeviceKeys): DeviceKeys
    @Binds abstract fun database(factory: EncryptedDatabaseFactory): DatabaseFactory
}
