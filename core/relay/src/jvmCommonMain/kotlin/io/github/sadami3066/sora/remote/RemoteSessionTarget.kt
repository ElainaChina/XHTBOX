package io.github.sadami3066.sora.remote

data class RemoteSessionTarget(
    val deviceId: String,
    val deviceName: String,
    val botId: String,
    val botName: String,
    val isOnline: () -> Boolean,
)
