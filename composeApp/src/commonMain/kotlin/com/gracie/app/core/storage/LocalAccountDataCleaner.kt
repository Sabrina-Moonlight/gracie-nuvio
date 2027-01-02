package com.gracie.app.core.storage

import com.gracie.app.core.build.AppFeaturePolicy
import com.gracie.app.core.sync.SyncManager
import com.gracie.app.core.sync.ProfileSettingsSync
import com.gracie.app.core.tracking.ensureTrackingProvidersRegistered
import com.gracie.app.features.addons.AddonRepository
import com.gracie.app.features.catalog.CatalogRepository
import com.gracie.app.features.cloud.CloudLibraryRepository
import com.gracie.app.features.collection.CollectionMobileSettingsRepository
import com.gracie.app.features.collection.CollectionRepository
import com.gracie.app.features.debrid.DebridSettingsRepository
import com.gracie.app.features.details.MetaDetailsRepository
import com.gracie.app.features.details.MetaScreenSettingsRepository
import com.gracie.app.features.home.HomeCatalogSettingsRepository
import com.gracie.app.features.home.HomeRepository
import com.gracie.app.features.calendar.CalendarRepository
import com.gracie.app.features.library.LibraryRepository
import com.gracie.app.features.membership.MemberAccessRepository
import com.gracie.app.features.library.LibraryDisplaySettingsRepository
import com.gracie.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.gracie.app.features.player.PlayerLaunchStore
import com.gracie.app.features.player.PlayerSettingsRepository
import com.gracie.app.features.p2p.P2pSettingsRepository
import com.gracie.app.features.plugins.PluginRepository
import com.gracie.app.features.player.SubtitleRepository
import com.gracie.app.features.profiles.ProfileRepository
import com.gracie.app.features.profiles.MAX_PROFILES
import com.gracie.app.features.search.SearchRepository
import com.gracie.app.features.servers.ServerRepository
import com.gracie.app.features.settings.ThemeSettingsRepository
import com.gracie.app.features.streams.StreamContextStore
import com.gracie.app.features.streams.StreamBadgeSettingsRepository
import com.gracie.app.features.streams.StreamLaunchStore
import com.gracie.app.features.streams.StreamsRepository
import com.gracie.app.features.tracking.TrackingProviderRegistry
import com.gracie.app.features.tracking.TrackingSettingsRepository
import com.gracie.app.core.ui.CardDepthStyleRepository
import com.gracie.app.core.ui.PosterCardStyleRepository
import com.gracie.app.features.usenet.UsenetRepository
import com.gracie.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.gracie.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.gracie.app.features.watchprogress.WatchProgressRepository
import com.gracie.app.features.watchprogress.WatchProgressSourceCoordinator
import com.gracie.app.features.watched.WatchedRepository

internal object LocalAccountDataCleaner {
    fun wipe() {
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.removeStoredProfiles(1..MAX_PROFILES)
        SyncManager.cancelAccountSync()
        WatchProgressSourceCoordinator.clearLocalState()
        ProfileSettingsSync.clearAccountState()
        ContinueWatchingEnrichmentCache.clearLocalState()
        WatchProgressRepository.clearLocalState()
        WatchedRepository.clearLocalState()
        LibraryRepository.runAccountStorageWipe {
            wipePlatformStorage()
        }

        ProfileRepository.clearInMemory()
        MemberAccessRepository.clearLocalState()
        AddonRepository.clearLocalState()
        ServerRepository.clearLocalState()
        if (AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.clearLocalState()
        }
        HomeRepository.clear()
        HomeCatalogSettingsRepository.clearLocalState()
        MetaScreenSettingsRepository.clearLocalState()
        com.gracie.app.features.shuffle.EpisodeShuffleRepository.clearLocalState()
        LibraryRepository.clearLocalState()
        LibraryDisplaySettingsRepository.clearLocalState()
        ContinueWatchingPreferencesRepository.clearLocalState()
        EpisodeReleaseNotificationsRepository.clearLocalState()
        CalendarRepository.clearLocalState()
        CollectionMobileSettingsRepository.clearLocalState()
        CollectionRepository.clearLocalState()
        ThemeSettingsRepository.clearLocalState()
        PosterCardStyleRepository.clearLocalState()
        CardDepthStyleRepository.clearLocalState()
        TrackingProviderRegistry.clearLocalState()
        TrackingSettingsRepository.clearLocalState()
        PlayerSettingsRepository.clearLocalState()
        StreamBadgeSettingsRepository.clearLocalState()
        P2pSettingsRepository.clearLocalState()
        UsenetRepository.clearLocalState()
        CatalogRepository.clear()
        StreamsRepository.clear()
        MetaDetailsRepository.clear()
        SearchRepository.reset()
        SubtitleRepository.clear()
        PlayerLaunchStore.clear()
        StreamLaunchStore.clear()
        StreamContextStore.clear()
    }

    internal fun wipePlatformStorage(wipeStorage: () -> Unit = PlatformLocalAccountDataCleaner::wipe) {
        try {
            wipeStorage()
        } finally {
            DebridSettingsRepository.clearLocalState()
            CloudLibraryRepository.clearLocalState()
            ContinueWatchingEnrichmentCache.clearLocalState()
        }
    }
}

internal expect object PlatformLocalAccountDataCleaner {
    fun wipe()
}
