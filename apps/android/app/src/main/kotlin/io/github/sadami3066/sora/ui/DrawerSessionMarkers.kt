package io.github.sadami3066.sora.ui

import io.github.sadami3066.sora.runtime.JobSnapshot
import io.github.sadami3066.sora.runtime.JobStatus
import io.github.sadami3066.sora.runtime.Timer

internal fun sessionIdsWithEnabledTimers(timers: List<Timer>): Set<String> =
    timers.asSequence()
        .filter { it.enabled && it.sessionId.isNotBlank() }
        .map { it.sessionId }
        .toSet()

internal fun sessionIdsWithRunningJobs(jobs: List<JobSnapshot>): Set<String> =
    jobs.asSequence()
        .filter { it.status == JobStatus.RUNNING && it.sessionId.isNotBlank() }
        .map { it.sessionId }
        .toSet()
