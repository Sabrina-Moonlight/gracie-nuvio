package com.gracie.app.features.watchprogress

internal expect object WatchProgressClock {
    fun nowEpochMs(): Long
}
