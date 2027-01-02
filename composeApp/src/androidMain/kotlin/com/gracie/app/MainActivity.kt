package com.gracie.app

import android.content.Intent
import android.content.res.Configuration
import com.gracie.app.features.subtitlesync.AutoSyncPreferencesAndroid
import com.gracie.app.features.pillnav.PillNavPreferencesAndroid
import com.gracie.app.features.player.volumeboost.VolumeBoostPreferencesAndroid
import android.os.Bundle
import androidx.activity.compose.setContent

import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.gracie.app.core.auth.AuthStorage
import com.gracie.app.core.network.ServerConfigurationStorage
import com.gracie.app.core.diagnostics.SentryInitializer
import com.gracie.app.core.deeplink.handleAppUrl
import com.gracie.app.core.storage.PlatformLocalAccountDataCleaner
import com.gracie.app.core.sync.SyncClientIdentityStorage
import com.gracie.app.features.addons.AddonHttpClientProvider
import com.gracie.app.features.addons.AddonStorage
import com.gracie.app.features.collection.CollectionMobileSettingsStorage
import com.gracie.app.features.collection.CollectionStorage
import com.gracie.app.features.debrid.DebridSettingsStorage
import com.gracie.app.features.downloads.DownloadsLiveStatusPlatform
import com.gracie.app.features.downloads.DownloadsPlatformDownloader
import com.gracie.app.features.downloads.DownloadsStorage
import com.gracie.app.features.library.LibraryDisplaySettingsStorage
import com.gracie.app.features.membership.MemberAssetStorage
import com.gracie.app.features.calendar.CalendarStorage
import com.gracie.app.features.library.LibraryStorage
import com.gracie.app.features.details.MetaScreenSettingsStorage
import com.gracie.app.features.home.HomeCatalogSettingsStorage
import com.gracie.app.features.mdblist.MdbListSettingsStorage
import com.gracie.app.features.notifications.EpisodeReleaseNotificationPlatform
import com.gracie.app.features.notifications.EpisodeReleaseNotificationsStorage
import com.gracie.app.features.player.PlayerSettingsStorage
import com.gracie.app.features.player.PlayerTrackPreferenceStorage
import com.gracie.app.features.player.ExternalPlayerPlatform
import com.gracie.app.features.player.SubtitleFileCache
import com.gracie.app.features.player.PlayerPictureInPictureManager
import com.gracie.app.features.player.PipRemoteActionReceiver
import com.gracie.app.features.p2p.P2pSettingsStorage
import com.gracie.app.features.p2p.P2pStreamingEngine
import com.gracie.app.features.plugins.PluginStorage
import com.gracie.app.features.profiles.AvatarStorage
import com.gracie.app.features.profiles.ProfilePinCacheStorage
import com.gracie.app.features.profiles.ProfileStorage
import com.gracie.app.features.details.SeasonViewModeStorage
import com.gracie.app.features.search.DiscoverSelectionStorage
import com.gracie.app.features.search.SearchHistoryStorage
import com.gracie.app.features.settings.SentrySettingsStorage
import com.gracie.app.features.settings.AppIconOption
import com.gracie.app.features.settings.AppIconPlatform
import com.gracie.app.features.settings.ThemeSettingsStorage
import com.gracie.app.features.trakt.TraktAuthStorage
import com.gracie.app.features.trakt.TraktCommentsStorage
import com.gracie.app.features.trakt.TraktLibraryStorage
import com.gracie.app.features.trakt.TraktSyncStorage
import com.gracie.app.features.trakt.TraktSettingsStorage
import com.gracie.app.features.mdblist.PlatformMdbListAuthPersistence
import com.gracie.app.features.mdblist.PlatformMdbListSyncStorage
import com.gracie.app.features.servers.ServerStorage
import com.gracie.app.features.simkl.SimklAuthStorage
import com.gracie.app.features.simkl.SimklSyncStorage
import com.gracie.app.features.tmdb.TmdbSettingsStorage
import com.gracie.app.features.updater.AndroidAppUpdaterPlatform
import com.gracie.app.core.ui.CardDepthStyleStorage
import com.gracie.app.core.ui.PosterCardStyleStorage
import com.gracie.app.core.poster.CustomPosterUrlStorage
import com.gracie.app.features.usenet.UsenetPlatform
import com.gracie.app.features.watched.WatchedStorage
import com.gracie.app.features.streams.StreamLinkCacheStorage
import com.gracie.app.features.streams.StreamBadgeSettingsStorage
import com.gracie.app.features.streams.BingeGroupCacheStorage
import com.gracie.app.features.watchprogress.ContinueWatchingEnrichmentStorage
import com.gracie.app.features.watchprogress.ContinueWatchingPreferencesStorage
import com.gracie.app.features.watchprogress.ResumePromptStorage
import com.gracie.app.features.watchprogress.WatchProgressStorage

open class MainActivity : AppCompatActivity() {
    private var pipRemoteActionReceiver: PipRemoteActionReceiver? = null

    private fun applyEdgeToEdge() {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(scrim = android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(
                scrim = 0xFF020404.toInt(),
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        applyEdgeToEdge()
        ThemeSettingsStorage.initialize(applicationContext)
        AppIconPlatform.initialize(applicationContext)
        SentrySettingsStorage.initialize(applicationContext)
        SentryInitializer.start(application)
        super.onCreate(savedInstanceState)
        AutoSyncPreferencesAndroid.initialize(applicationContext) // AutoSync hook
        PillNavPreferencesAndroid.initialize(applicationContext) // Pill nav hook
        VolumeBoostPreferencesAndroid.initialize(applicationContext) // Volume boost hook
        window.setBackgroundDrawableResource(R.color.nuvio_background)
        pipRemoteActionReceiver = PipRemoteActionReceiver.register(this)
        SyncClientIdentityStorage.initialize(applicationContext)
        AddonHttpClientProvider.initialize(applicationContext)
        AddonStorage.initialize(applicationContext)
        AuthStorage.initialize(applicationContext)
        ServerConfigurationStorage.initialize(applicationContext)
        LibraryStorage.initialize(applicationContext)
        WatchedStorage.initialize(applicationContext)
        MetaScreenSettingsStorage.initialize(applicationContext)
        com.gracie.app.features.shuffle.EpisodeShuffleStorage.initialize(applicationContext)
        HomeCatalogSettingsStorage.initialize(applicationContext)
        PlayerSettingsStorage.initialize(applicationContext)
        PlayerTrackPreferenceStorage.initialize(applicationContext)
        P2pSettingsStorage.initialize(applicationContext)
        P2pStreamingEngine.initialize(applicationContext)
        UsenetPlatform.initialize(applicationContext)
        ExternalPlayerPlatform.initialize(applicationContext)
        SubtitleFileCache.initialize(applicationContext)
        ProfileStorage.initialize(applicationContext)
        AvatarStorage.initialize(applicationContext)
        ProfilePinCacheStorage.initialize(applicationContext)
        MemberAssetStorage.initialize(applicationContext)
        DiscoverSelectionStorage.initialize(applicationContext)
        SearchHistoryStorage.initialize(applicationContext)
        SeasonViewModeStorage.initialize(applicationContext)
        PosterCardStyleStorage.initialize(applicationContext)
        CustomPosterUrlStorage.initialize(applicationContext)
        CardDepthStyleStorage.initialize(applicationContext)
        DebridSettingsStorage.initialize(applicationContext)
        TmdbSettingsStorage.initialize(applicationContext)
        MdbListSettingsStorage.initialize(applicationContext)
        TraktAuthStorage.initialize(applicationContext)
        TraktCommentsStorage.initialize(applicationContext)
        TraktLibraryStorage.initialize(applicationContext)
        TraktSettingsStorage.initialize(applicationContext)
        TraktSyncStorage.initialize(applicationContext)
        PlatformMdbListAuthPersistence.initialize(applicationContext)
        ServerStorage.initialize(applicationContext)
        PlatformMdbListSyncStorage.initialize(applicationContext)
        SimklAuthStorage.initialize(applicationContext)
        SimklSyncStorage.initialize(applicationContext)
        LibraryDisplaySettingsStorage.initialize(applicationContext)
        ContinueWatchingPreferencesStorage.initialize(applicationContext)
        ResumePromptStorage.initialize(applicationContext)
        ContinueWatchingEnrichmentStorage.initialize(applicationContext)
        EpisodeReleaseNotificationsStorage.initialize(applicationContext)
        CalendarStorage.initialize(applicationContext)
        WatchProgressStorage.initialize(applicationContext)
        StreamLinkCacheStorage.initialize(applicationContext)
        StreamBadgeSettingsStorage.initialize(applicationContext)
        BingeGroupCacheStorage.initialize(applicationContext)
        PluginStorage.initialize(applicationContext)
        CollectionMobileSettingsStorage.initialize(applicationContext)
        CollectionStorage.initialize(applicationContext)
        DownloadsStorage.initialize(applicationContext)
        DownloadsPlatformDownloader.initialize(applicationContext)
        DownloadsLiveStatusPlatform.initialize(applicationContext)
        AndroidAppUpdaterPlatform.initialize(applicationContext)
        PlatformLocalAccountDataCleaner.initialize(applicationContext)
        EpisodeReleaseNotificationPlatform.initialize(applicationContext)
        EpisodeReleaseNotificationPlatform.bindActivity(this)
        handleIncomingAppIntent(intent)

        var loadingAnimation = false
        val launchIcon = AppIconOption.fromPlatformName(intent?.component?.className?.substringAfterLast('.'))
        splashScreen.setKeepOnScreenCondition { loadingAnimation }
        splashScreen.setOnExitAnimationListener {
            it.remove()
            applyEdgeToEdge()
        }
        setContent {
            CompositionLocalProvider(
                LocalLaunchAnimationLoading provides { loadingAnimation = it },
                LocalLaunchIcon provides launchIcon,
            ) {
                App()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAppIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PlayerPictureInPictureManager.onUserLeaveHint(this)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PlayerPictureInPictureManager.onPictureInPictureModeChanged(this, isInPictureInPictureMode)
    }

    override fun onDestroy() {
        EpisodeReleaseNotificationPlatform.unbindActivity(this)
        val receiver = pipRemoteActionReceiver
        if (receiver != null) {
            runCatching { unregisterReceiver(receiver) }
            pipRemoteActionReceiver = null
        }
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        if (EpisodeReleaseNotificationPlatform.handlePermissionRequestResult(requestCode, grantResults)) {
            return
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    private fun handleIncomingAppIntent(intent: Intent?) {
        val appUrl = (intent?.dataString ?: intent?.getStringExtra(LinkActivity.EXTRA_LINK))?.trim().orEmpty()
        if (appUrl.isBlank()) return
        handleAppUrl(appUrl)
    }
}
