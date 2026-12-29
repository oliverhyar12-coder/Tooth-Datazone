package com.datazone.tooth

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.security.SecureRandom
import kotlinx.coroutines.runBlocking
import com.datazone.tooth.data.database.encryptedStorage
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EncryptedUpgradeTest {
    @Test fun upgradeFromV1() = migrate(SCHEMA_V1)
    @Test fun upgradeFromV2() = migrate(SCHEMA_V2)

    @Test fun upgradeFromV5() = migrate(SCHEMA_V5)
    @Test fun upgradeFromV6() = migrate(SCHEMA_V6)
    @Test fun upgradeFromV7() = migrate(SCHEMA_V7)
    @Test fun upgradeFromV8() = migrate(SCHEMA_V8)
    @Test fun upgradeFromV4() = migrate(SCHEMA_V4)
    @Test fun upgradeFromV3() = migrate(SCHEMA_V3)

    private fun migrate(asset: String) = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val schema = instrumentation.context.assets.open(asset).bufferedReader().use { it.readText() }
        val secret = ByteArray(32).also(SecureRandom()::nextBytes)
        try {
            verifyUpgrade(instrumentation.targetContext, schema, encryptedStorage(secret))
        } finally {
            secret.fill(0)
        }
    }
}
