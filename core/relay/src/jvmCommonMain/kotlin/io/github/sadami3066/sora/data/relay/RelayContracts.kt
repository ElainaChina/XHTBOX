package io.github.sadami3066.sora.data.relay

import kotlinx.coroutines.flow.Flow

interface RelayAccountStore {
    val account: Flow<RelayAccount?>

    suspend fun read(): RelayAccount?

    suspend fun token(): String?

    suspend fun save(account: RelayAccount, token: String)

    suspend fun clear()
}

interface RelayEnroller {
    suspend fun fetchCa(origin: String): String?

    suspend fun enroll(
        origin: String,
        caPem: String?,
        deviceName: String,
        pairCode: String?,
        loginSecret: String?,
    ): RelayEnrollment

    suspend fun createPairCode(account: RelayAccount, token: String): RelayPairCode

    suspend fun revokeDevice(account: RelayAccount, token: String, deviceId: String)

    suspend fun renameDevice(account: RelayAccount, token: String, deviceId: String, name: String) {}

    fun fingerprintOf(caPem: String): String?
}

interface RelaySuperHostApi {
    suspend fun fetchSuperHost(account: RelayAccount, token: String): RelaySuperHostInfo?
    suspend fun setSuperHost(
        account: RelayAccount,
        token: String,
        targetDeviceId: String,
        expectedEpoch: Long?,
    ): RelaySuperHostInfo
    suspend fun pushSuperSnapshot(
        account: RelayAccount,
        token: String,
        epoch: Long,
        gzipBytes: ByteArray,
    ): RelaySuperSnapshotResult
    suspend fun pullSuperSnapshot(
        account: RelayAccount,
        token: String,
    ): RelaySuperSnapshotDownload?
}

interface RelayProfileApi {
    suspend fun fetchUserProfile(account: RelayAccount, token: String): RelayUserProfile?

    suspend fun updateUserProfile(
        account: RelayAccount,
        token: String,
        nickname: String? = null,
        avatarDataUrl: String? = null,
        clearAvatar: Boolean = false,
        updatedAt: Long? = null,
    ): RelayUserProfile
}
