package com.gracie.app.features.downloads

internal expect object DownloadsClock {
    fun nowEpochMs(): Long
}
