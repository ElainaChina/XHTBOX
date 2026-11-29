package io.github.sadami3066.sora.data.relay

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import io.github.sadami3066.sora.runtime.DataStoreKeyValueStore
import io.github.sadami3066.sora.runtime.EncryptedSecretStore

private val Context.relayDataStore by preferencesDataStore(name = "relay")

fun RelayStore(context: Context): RelayStore {
    val appContext = context.applicationContext
    return RelayStore(
        store = DataStoreKeyValueStore(appContext.relayDataStore),
        secrets = EncryptedSecretStore(appContext),
    )
}
