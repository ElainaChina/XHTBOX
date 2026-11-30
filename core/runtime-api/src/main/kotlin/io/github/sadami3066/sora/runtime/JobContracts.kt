package io.github.sadami3066.sora.runtime

import kotlinx.coroutines.flow.StateFlow

enum class JobStatus {
    RUNNING,
    DONE,
    FAILED,
    KILLED,
    INTERRUPTED,
}

data class JobSnapshot(
    val id: String,
    val sessionId: String,
    val label: String,
    val command: String,
    val status: JobStatus,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val exitCode: Int? = null,
    val detail: String? = null,
    val outputBytes: Long = 0,
    val logPath: String? = null,
)

data class JobStart(
    val id: String?,
    val error: String? = null,
    val logPath: String? = null,
)

data class JobRead(
    val output: String,
    val status: JobStatus,
    val exitCode: Int? = null,
    val dropped: Boolean = false,
    val logPath: String? = null,
)

interface JobController {
    val jobs: StateFlow<List<JobSnapshot>>

    fun start(sessionId: String, command: String, label: String): JobStart

    suspend fun read(jobId: String): JobRead

    suspend fun kill(jobId: String, reason: String?): Boolean

    fun clearSettled()

    fun clearSettled(sessionId: String?) {
        clearSettled()
    }

    fun clearSession(sessionId: String)
}

fun interface BackgroundCommandRunner {
    suspend fun run(command: String, onOutput: (String) -> Unit): Int
}
