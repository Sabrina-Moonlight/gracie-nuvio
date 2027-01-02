package com.gracie.app.core.tracking

import com.gracie.app.features.simkl.SimklAuthRepository
import com.gracie.app.features.simkl.SimklMutationRepository
import com.gracie.app.features.simkl.SimklLibraryRepository
import com.gracie.app.features.simkl.SimklProgressRepository
import com.gracie.app.features.simkl.SimklRatings
import com.gracie.app.features.simkl.SimklTrackingLibraryProvider
import com.gracie.app.features.simkl.SimklTrackingProgressProvider
import com.gracie.app.features.simkl.SimklWatchedSyncAdapter
import com.gracie.app.features.simkl.SimklSyncRepository
import com.gracie.app.features.tracking.TrackingProviderRegistry
import com.gracie.app.features.mdblist.MdbListTracker
import com.gracie.app.features.trakt.TraktAuthRepository
import com.gracie.app.features.trakt.TraktLibraryRepository
import com.gracie.app.features.trakt.TraktRatings
import com.gracie.app.features.trakt.TraktScrobbleRepository
import com.gracie.app.features.trakt.TraktSyncRepository
import com.gracie.app.features.trakt.TraktTrackingLibraryProvider
import com.gracie.app.features.trakt.TraktTrackingProgressProvider
import com.gracie.app.features.watching.sync.TraktWatchedSyncAdapter

fun ensureTrackingProvidersRegistered() {
    MdbListTracker.register()
    TraktAuthRepository.descriptor
    TraktScrobbleRepository.ensureRegistered()
    TraktSyncRepository.state
    TraktLibraryRepository.uiState
    SimklAuthRepository.descriptor
    SimklSyncRepository.state
    SimklLibraryRepository.uiState
    SimklProgressRepository.uiState
    SimklMutationRepository.ensureRegistered()
    TrackingProviderRegistry.registerLibraryProvider(TraktTrackingLibraryProvider)
    TrackingProviderRegistry.registerLibraryProvider(SimklTrackingLibraryProvider)
    TrackingProviderRegistry.registerWatchedProvider(TraktWatchedSyncAdapter)
    TrackingProviderRegistry.registerWatchedProvider(SimklWatchedSyncAdapter)
    TrackingProviderRegistry.registerProgressProvider(TraktTrackingProgressProvider)
    TrackingProviderRegistry.registerProgressProvider(SimklTrackingProgressProvider)
    TrackingProviderRegistry.registerRatingProvider(TraktRatings)
    TrackingProviderRegistry.registerRatingProvider(SimklRatings)
}
