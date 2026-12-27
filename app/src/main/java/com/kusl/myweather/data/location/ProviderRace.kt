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
    graceMs: Long = 0,
    isUsable: (T) -> Boolean = { true },
    isGoodEnough: (T) -> Boolean = { true },
    isBetter: (T, T) -> Boolean = { _, _ -> false },
    attempt: suspend (P) -> T?,
): RaceResult<T> = coroutineScope {
    val standings = Standings(providers.size, isBetter)
    providers.forEach { provider -> launch { standings.answers.send(attempt(provider)) } }
    val finishedInTime = withTimeoutOrNull(timeoutMs) { standings.listenUntil(isUsable) } != null
    if (finishedInTime && standings.best != null) {
        withTimeoutOrNull(graceMs) { standings.listenUntil(isGoodEnough) }
    }
    coroutineContext.cancelChildren()
    val best = standings.best
    when {
        best != null -> RaceResult.Won(best)
        finishedInTime -> RaceResult.NobodyFinished
        else -> RaceResult.TimedOut
    }
}

private class Standings<T : Any>(private var pending: Int, private val isBetter: (T, T) -> Boolean) {
    val answers = Channel<T?>(Channel.UNLIMITED)
    var best: T? = null
        private set

    suspend fun listenUntil(isDone: (T) -> Boolean) {
        while (pending > 0 && best?.let(isDone) != true) {
            val answer = answers.receive()
            pending--
            val leader = best
            if (answer != null && (leader == null || isBetter(answer, leader))) best = answer
        }
    }
}
