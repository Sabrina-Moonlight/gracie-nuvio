package com.gracie.app.features.library

internal expect object LibraryClock {
    fun nowEpochMs(): Long
}
