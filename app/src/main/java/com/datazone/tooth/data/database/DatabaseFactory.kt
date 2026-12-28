package com.datazone.tooth.data.database

import android.content.Context
import androidx.room.Room
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import net.zetetic.database.LogTarget
import net.zetetic.database.Logger
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

interface DatabaseFactory {
    fun exists(): Boolean
    fun build(secret: ByteArray): ToothDatabase
}

private object SilentDatabaseLog : LogTarget {
    override fun isLoggable(tag: String?, priority: Int) = false
    override fun log(priority: Int, tag: String?, message: String?, error: Throwable?) = Unit
}

/** Check the native codec before allowing Room to create or open any clinic file. */
internal fun encryptedStorage(secret: ByteArray): SupportOpenHelperFactory {
    require(secret.size == 32)
    System.loadLibrary("sqlcipher")
    Logger.setTarget(SilentDatabaseLog)
    check(SQLiteDatabase.hasCodec()) { "Encrypted storage is unavailable." }
    return SupportOpenHelperFactory(secret)
}

class EncryptedDatabaseFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DatabaseFactory {
    override fun exists() = context.getDatabasePath(ToothDatabase.NAME).exists()

    override fun build(secret: ByteArray): ToothDatabase =
        Room.databaseBuilder(context, ToothDatabase::class.java, ToothDatabase.NAME)
            .openHelperFactory(encryptedStorage(secret))
            .addMigrations(*ToothDatabase.migrations)
            .build()
}
