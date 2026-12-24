package com.kusl.myweather.data.location

import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface RaceResult<out T> {
    data class Won<T>(val value: T) : RaceResult<T>
    data object NobodyFinished : RaceResult<Nothing>
    data object TimedOut : RaceResult<Nothing>
}

internal suspend fun <P, T : Any> raceProviders(
    providers: List<P>,
    timeoutMs: Long,
    attempt: suspend (P) -> T?,
): RaceResult<T> = withTimeoutOrNull(timeoutMs) { firstAnswer(providers, attempt) } ?: RaceResult.TimedOut

private suspend fun <P, T : Any> firstAnswer(providers: List<P>, attempt: suspend (P) -> T?): RaceResult<T> =
    coroutineScope {
        val answers = Channel<T?>(providers.size.coerceAtLeast(1))
        providers.forEach { provider -> launch { answers.send(attempt(provider)) } }
        var winner: T? = null
        var pending = providers.size
        while (winner == null && pending > 0) {
            winner = answers.receive()
            pending--
        }
        coroutineContext.cancelChildren()
        winner?.let { RaceResult.Won(it) } ?: RaceResult.NobodyFinished
    }
