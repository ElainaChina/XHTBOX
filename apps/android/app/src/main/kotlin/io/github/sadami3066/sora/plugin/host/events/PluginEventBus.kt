package io.github.sadami3066.sora.plugin.host.events

import io.github.sadami3066.sora.plugin.api.PluginEvent
import io.github.sadami3066.sora.plugin.api.BusEventReceived
import io.github.sadami3066.sora.plugin.api.CompactionFailedEvent
import io.github.sadami3066.sora.plugin.api.CompactionFinishedEvent
import io.github.sadami3066.sora.plugin.api.CompactionStartedEvent
import io.github.sadami3066.sora.plugin.api.McpStatusChangedEvent
import io.github.sadami3066.sora.plugin.api.McpToolsChangedEvent
import io.github.sadami3066.sora.plugin.api.MessageDeltaEvent
import io.github.sadami3066.sora.plugin.api.MessageFinishedEvent
import io.github.sadami3066.sora.plugin.api.MessageStartedEvent
import io.github.sadami3066.sora.plugin.api.ModelChangedEvent
import io.github.sadami3066.sora.plugin.api.RetryExhaustedEvent
import io.github.sadami3066.sora.plugin.api.RetryScheduledEvent
import io.github.sadami3066.sora.plugin.api.RetrySucceededEvent
import io.github.sadami3066.sora.plugin.api.RunFinishedEvent
import io.github.sadami3066.sora.plugin.api.RunStartedEvent
import io.github.sadami3066.sora.plugin.api.SessionClosedEvent
import io.github.sadami3066.sora.plugin.api.SessionStartedEvent
import io.github.sadami3066.sora.plugin.api.ThinkingLevelChangedEvent
import io.github.sadami3066.sora.plugin.api.ToolExecutionUpdateEvent
import io.github.sadami3066.sora.plugin.api.TurnFinishedEvent
import io.github.sadami3066.sora.plugin.api.TurnStartedEvent
import io.github.sadami3066.sora.plugin.api.PluginHooks
import io.github.sadami3066.sora.plugin.host.PluginHooksEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

internal class PluginEventBus(
    private val source: PluginHookSource,
    private val reporter: PluginHookReporter = PluginHookReporter.Logging,
    private val timeoutMs: Long = PluginHooks.OBSERVE_TIMEOUT_MS,
) {
    suspend fun emit(event: PluginEvent): List<PluginHookFailure> {
        val failures = mutableListOf<PluginHookFailure>()
        for (entry in source.entries()) {
            val failure = observe(entry, event) ?: continue
            failures += failure
            reporter.report(failure)
        }
        return failures
    }

    private suspend fun observe(entry: PluginHooksEntry, event: PluginEvent): PluginHookFailure? = try {
        withTimeout(timeoutMs) { entry.hooks.observe(event) }
        null
    } catch (error: TimeoutCancellationException) {
        PluginHookFailure(
            pluginId = entry.pluginId,
            stage = PluginHookStage.OBSERVE,
            message = "${event.javaClass.simpleName} timed out after ${timeoutMs}ms",
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        PluginHookFailure(
            pluginId = entry.pluginId,
            stage = PluginHookStage.OBSERVE,
            message = error.message ?: error.javaClass.simpleName,
            cause = error,
        )
    }
}

private suspend fun PluginHooks.observe(event: PluginEvent) {
    when (event) {
        is SessionStartedEvent -> sessionStarted(event)
        is SessionClosedEvent -> sessionClosed(event)
        is RunStartedEvent -> runStarted(event)
        is RunFinishedEvent -> runFinished(event)
        is TurnStartedEvent -> turnStarted(event)
        is TurnFinishedEvent -> turnFinished(event)
        is MessageStartedEvent -> messageStarted(event)
        is MessageDeltaEvent -> messageDelta(event)
        is MessageFinishedEvent -> messageFinished(event)
        is ToolExecutionUpdateEvent -> toolExecutionUpdate(event)
        is CompactionStartedEvent -> compactionStarted(event)
        is CompactionFinishedEvent -> compactionFinished(event)
        is CompactionFailedEvent -> compactionFailed(event)
        is ModelChangedEvent -> modelChanged(event)
        is ThinkingLevelChangedEvent -> thinkingLevelChanged(event)
        is RetryScheduledEvent -> retryScheduled(event)
        is RetrySucceededEvent -> retrySucceeded(event)
        is RetryExhaustedEvent -> retryExhausted(event)
        is McpStatusChangedEvent -> mcpStatusChanged(event)
        is McpToolsChangedEvent -> mcpToolsChanged(event)
        is BusEventReceived -> busEvent(event)
    }
}
