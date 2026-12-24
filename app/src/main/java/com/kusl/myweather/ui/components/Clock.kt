package com.kusl.myweather.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kusl.myweather.core.SystemTimeSource
import kotlinx.coroutines.delay

private const val TICK_MS = 20_000L

@Composable
fun rememberNow(): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(SystemTimeSource.nowMs(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = SystemTimeSource.nowMs()
                delay(TICK_MS)
            }
        }
    }
    return now
}
