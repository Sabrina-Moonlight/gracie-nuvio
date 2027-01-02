package com.gracie.app.features.watchprogress

internal expect object WatchProgressStorage {
    fun loadPayload(profileId: Int): String?
    fun savePayload(profileId: Int, payload: String)
    fun loadPendingScrobbles(profileId: Int): String?
    fun savePendingScrobbles(profileId: Int, payload: String)
}
