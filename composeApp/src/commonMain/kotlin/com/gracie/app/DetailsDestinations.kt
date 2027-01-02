package com.gracie.app

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.gracie.app.features.details.MetaDetailsScreen
import com.gracie.app.features.details.PersonDetailScreen
import com.gracie.app.features.details.TmdbEntityBrowseScreen
import com.gracie.app.features.home.MetaPreview
import com.gracie.app.features.profiles.ProfileRepository
import com.gracie.app.features.streams.DownloadQueueEpisode
import com.gracie.app.features.streams.StreamLaunch
import com.gracie.app.features.streams.StreamLaunchStore
import com.gracie.app.navigation.StreamRoute
import com.gracie.app.features.tmdb.TmdbEntityKind
import com.gracie.app.features.tmdb.TmdbService
import com.gracie.app.navigation.DetailRoute
import com.gracie.app.navigation.EntityBrowseRoute
import com.gracie.app.navigation.NuvioNavigator
import com.gracie.app.navigation.PersonDetailRoute
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.person_role_creator
import nuvio.composeapp.generated.resources.person_role_director
import nuvio.composeapp.generated.resources.person_role_writer
import org.jetbrains.compose.resources.stringResource

internal typealias ContentPlayAction = (
    type: String,
    videoId: String,
    parentMetaId: String,
    parentMetaType: String,
    title: String,
    logo: String?,
    poster: String?,
    background: String?,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeTitle: String?,
    episodeThumbnail: String?,
    pauseDescription: String?,
    resumePositionMs: Long?,
) -> Unit

@Composable
internal fun rememberOpenMeta(navController: NuvioNavigator): (MetaPreview) -> Unit {
    val scope = rememberCoroutineScope()
    return { preview ->
        scope.launch { navController.openMeta(preview) }
    }
}

internal suspend fun NuvioNavigator.openMeta(
    preview: MetaPreview,
    tmdbToImdb: suspend (tmdbId: Int, mediaType: String) -> String? = { tmdbId, mediaType ->
        TmdbService.tmdbToImdb(tmdbId = tmdbId, mediaType = mediaType)
    },
) {
    if (isShowingDetailFor(preview)) return
    val resolvedId = if (preview.id.startsWith("tmdb:")) {
        preview.id.removePrefix("tmdb:").toIntOrNull()
            ?.let { tmdbToImdb(it, preview.type) }
            ?: preview.id
    } else {
        preview.id
    }
    openPreview(preview.copy(id = resolvedId))
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun DetailsDestination(
    route: DetailRoute,
    navController: NuvioNavigator,
    onPlay: ContentPlayAction,
    onPlayManually: ContentPlayAction,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    val onOpenMeta = rememberOpenMeta(navController)
    val directorRole = stringResource(Res.string.person_role_director)
    val writerRole = stringResource(Res.string.person_role_writer)
    val creatorRole = stringResource(Res.string.person_role_creator)
    MetaDetailsScreen(
        type = route.type,
        id = route.id,
        episodeFocus = route.episodeFocus,
        onBack = onBack,
        onPlay = onPlay,
        onPlayManually = onPlayManually,
        onDownloadSeason = { meta, episodes ->
            // Gracie: abre la pantalla de streams del primer capítulo en "modo descarga";
            // al elegir un resultado se descarga y se pasa al siguiente capítulo.
            val ordered = episodes.sortedBy { it.episode ?: Int.MAX_VALUE }
            val first = ordered.firstOrNull()
            if (first != null) {
                val launchId = StreamLaunchStore.put(
                    StreamLaunch(
                        profileId = ProfileRepository.activeProfileId,
                        type = meta.type,
                        videoId = first.id,
                        parentMetaId = meta.id,
                        parentMetaType = meta.type,
                        title = meta.name,
                        logo = meta.logo,
                        poster = meta.poster,
                        background = meta.background,
                        seasonNumber = first.season,
                        episodeNumber = first.episode,
                        episodeTitle = first.title,
                        episodeThumbnail = first.thumbnail,
                        manualSelection = true,
                        startFromBeginning = true,
                        downloadQueue = ordered.drop(1).map {
                            DownloadQueueEpisode(
                                videoId = it.id,
                                seasonNumber = it.season,
                                episodeNumber = it.episode,
                                title = it.title,
                                thumbnail = it.thumbnail,
                            )
                        },
                        downloadPosition = 1,
                        downloadTotal = ordered.size,
                    ),
                )
                navController.navigate(StreamRoute(launchId = launchId, title = meta.name))
            }
        },
        onOpenMeta = onOpenMeta,
        onCastClick = { person, avatarTransitionKey ->
            val tmdbId = person.tmdbId
            if (tmdbId != null && tmdbId > 0) {
                navController.navigate(
                    PersonDetailRoute(
                        personId = tmdbId,
                        personName = person.name,
                        personPhoto = person.photo,
                        castAvatarTransitionKey = avatarTransitionKey,
                        preferCrew = person.role?.let {
                            it.equals("Director", ignoreCase = true) ||
                                it.equals(directorRole, ignoreCase = true) ||
                                it.equals("Writer", ignoreCase = true) ||
                                it.equals(writerRole, ignoreCase = true) ||
                                it.equals("Creator", ignoreCase = true) ||
                                it.equals(creatorRole, ignoreCase = true)
                        } ?: false,
                    ),
                )
            }
        },
        onCompanyClick = { company, entityKind ->
            val tmdbId = company.tmdbId
            if (tmdbId != null && tmdbId > 0) {
                navController.navigate(
                    EntityBrowseRoute(
                        entityKind = entityKind,
                        entityId = tmdbId,
                        entityName = company.name,
                        sourceType = route.type,
                    ),
                )
            }
        },
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = Modifier.fillMaxSize(),
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PersonDestination(
    route: PersonDetailRoute,
    navController: NuvioNavigator,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    PersonDetailScreen(
        personId = route.personId,
        personName = route.personName,
        initialProfilePhoto = route.personPhoto,
        avatarTransitionKey = route.castAvatarTransitionKey,
        preferCrew = route.preferCrew,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun EntityDestination(
    route: EntityBrowseRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    TmdbEntityBrowseScreen(
        entityKind = TmdbEntityKind.fromRouteValue(route.entityKind),
        entityId = route.entityId,
        entityName = route.entityName,
        sourceType = route.sourceType,
        onBack = onBack,
        onOpenMeta = rememberOpenMeta(navController),
        modifier = Modifier.fillMaxSize(),
    )
}
