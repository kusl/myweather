package com.kusl.myweather.testing

import com.kusl.myweather.core.TimeSource

class MutableTimeSource(var now: Long) : TimeSource {
    override fun nowMs(): Long = now

    fun advanceBy(ms: Long) {
        now += ms
    }
}
