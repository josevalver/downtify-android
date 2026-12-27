package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.ArtworkTone
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.EmptyState
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.component.SectionHeader
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.ListStyle
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.ArtistAddStatus
import com.henriquesebastiao.downtify.core.model.ArtistDiscover
import com.henriquesebastiao.downtify.core.model.ArtistPhotoHeaderState
import com.henriquesebastiao.downtify.core.model.CatalogSource
import com.henriquesebastiao.downtify.core.model.RemoteAlbum
import com.henriquesebastiao.downtify.core.model.RemoteSong
import com.henriquesebastiao.downtify.core.model.TextSearch
import com.henriquesebastiao.downtify.core.network.ServerUrls
import com.henriquesebastiao.downtify.feature.cover.CoverEditTarget
import com.henriquesebastiao.downtify.feature.cover.LocalChangeCover
import com.henriquesebastiao.downtify.feature.report.LocalReportTrack
import com.henriquesebastiao.downtify.feature.search.RemoteAlbumRow
import com.henriquesebastiao.downtify.feature.search.RemoteSongRow
import com.henriquesebastiao.downtify.feature.trash.LocalMoveToTrash
import com.henriquesebastiao.downtify.ui.common.CoverCard
import com.henriquesebastiao.downtify.ui.common.LocalCoverUrls
import com.henriquesebastiao.downtify.ui.common.PreviewData
import com.henriquesebastiao.downtify.ui.common.TrackActions
import com.henriquesebastiao.downtify.ui.common.TrackItem
import com.henriquesebastiao.downtify.ui.common.artistSubtitle
import com.henriquesebastiao.downtify.ui.common.plusBottomBars

@Composable
fun ArtistRoute(
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    onOpenLink: (String) -> Unit = {},
    onSimilar: (String, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadAllBusy by viewModel.discoverActions.downloadAllBusy.collectAsStateWithLifecycle()
    val downloadAllError by viewModel.discoverActions.downloadAllError.collectAsStateWithLifecycle()
    val downloadAllCompleted by viewModel.discoverActions.downloadAllCompleted.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            viewModel.onResume()
        }
    }
    ArtistScreen(
        state = state.copy(
            discoverDownloadBusy = downloadAllBusy,
            discoverDownloadError = downloadAllError,
            discoverAddCompleted = downloadAllCompleted,
        ),
        onBack = onBack,
        onAlbum = onAlbum,
        onOpenLink = onOpenLink,
        onSimilar = onSimilar,
        onPlayVisible = viewModel::playVisible,
        onPlayOrPause = viewModel::playOrPause,
        onShuffle = viewModel::shuffle,
        onQueryChange = viewModel::onQueryChange,
        onToggleShowAll = viewModel::toggleShowAll,
        onToggleLove = viewModel::toggleLove,
        trackActions = TrackActions(
            onToggleLike = viewModel::toggleLike,
            onAddToQueue = viewModel::addToQueue,
            onGoToAlbum = { onAlbum(it.albumId) },
            onGoToArtist = LocalArtistPicker.current?.let { pick -> { track -> pick(track) } },
            onReport = LocalReportTrack.current?.let { report -> { track -> report(track, null) } },
            onChangeCover = LocalChangeCover.current?.let { change ->
                { track -> change(CoverEditTarget.Track(track)) }
            },
            onMoveToTrash = LocalMoveToTrash.current,
        ),
        discoverActions = viewModel.discoverActions,
        onDownloadAll = viewModel.discoverActions::downloadAll,
        onRequestMerge = viewModel::requestMerge,
        onCancelMerge = viewModel::cancelMerge,
        onConfirmMerge = viewModel::confirmMerge,
        onClearMergeMessage = viewModel::clearMergeMessage,
        onChangeArtistPhoto = state.artist?.let { artist ->
            LocalChangeCover.current?.let { change -> { change(CoverEditTarget.Artist(artist)) } }
        },
        onArtistPhotoLoadError = viewModel::onPhotoLoadFailed,
        modifier = modifier,
    )
}

/**
 * An artist (v3): their picture in a Material shape, the name, play and shuffle, their albums as a
 * carousel, their top songs as cards, an in-artist search bar, and a way to love the artist.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArtistScreen(
    state: ArtistUiState,
    onBack: () -> Unit,
    onAlbum: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    onSimilar: (String, String) -> Unit,
    onPlayVisible: (Int) -> Unit,
    onPlayOrPause: () -> Unit,
    onShuffle: () -> Unit,
    onQueryChange: (String) -> Unit,
    onToggleShowAll: () -> Unit,
    onToggleLove: () -> Unit,
    modifier: Modifier = Modifier,
    trackActions: TrackActions = TrackActions(),
    discoverActions: ArtistViewModel.DiscoverActions = ArtistViewModel.DiscoverActions(),
    onDownloadAll: () -> Unit = {},
    onRequestMerge: (MergeVariant) -> Unit = {},
    onCancelMerge: () -> Unit = {},
    onConfirmMerge: (MergeVariant) -> Unit = {},
    onClearMergeMessage: () -> Unit = {},
    onChangeArtistPhoto: (() -> Unit)? = null,
    onArtistPhotoLoadError: () -> Unit = {},
) {
    val covers = LocalCoverUrls.current
    val visibleSongs = remember(state.songs, state.topSongs, state.query, state.showAll) {
        when {
            state.query.isNotBlank() -> state.songs.filter {
                TextSearch.matches(state.query, it.displayTitle, it.album, it.artist)
            }

            state.showAll -> state.songs

            else -> state.topSongs
        }
    }
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    CircleButton(
                        DowntifyIcons.Back,
                        stringResource(R.string.action_back),
                        onBack,
                        Modifier.padding(start = Spacing.xs),
                    )
                },
            )
        },
    ) { padding ->
        val artist = state.artist
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }

            artist == null -> EmptyState(
                icon = DowntifyIcons.Artist,
                title = stringResource(R.string.collection_not_found),
                hero = true,
                modifier = Modifier.padding(padding),
            )

            else -> {
                (state.mergeDialog as? MergeDialogState.Confirm)?.let { confirm ->
                    MergeConfirmDialog(
                        variant = confirm.variant,
                        canonicalName = artist.name,
                        onConfirm = { onConfirmMerge(confirm.variant) },
                        onDismiss = onCancelMerge,
                    )
                }
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(bottom = Spacing.xl).plusBottomBars(),
                    verticalArrangement = Arrangement.spacedBy(ListStyle.Separated.gap),
                ) {
                    item(key = "header") {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            val photoUrl = state.artistPhotoUrl
                            val fallbackUrl = covers.track(artist.coverTrackId, ServerUrls.COVER_LARGE)
                            var lastGoodPhotoUrl by rememberSaveable { mutableStateOf<String?>(null) }
                            var failedPhotoUrl by rememberSaveable { mutableStateOf<String?>(null) }
                            val headerState = remember(lastGoodPhotoUrl, failedPhotoUrl) {
                                ArtistPhotoHeaderState(lastGoodPhotoUrl, failedPhotoUrl)
                            }
                            val displayUrl = headerState.displayUrl(photoUrl, fallbackUrl)
                            val placeholderKey = lastGoodPhotoUrl.takeIf { it != displayUrl }
                            Artwork(
                                url = displayUrl,
                                contentDescription = null,
                                shape = MaterialShapes.Cookie9Sided.toShape(),
                                placeholderIcon = DowntifyIcons.Artist,
                                tone = ArtworkTone.Secondary,
                                onFinalState = { success ->
                                    if (displayUrl == photoUrl && photoUrl != null) {
                                        if (success) {
                                            lastGoodPhotoUrl = photoUrl
                                            failedPhotoUrl = null
                                        } else if (failedPhotoUrl != photoUrl) {
                                            failedPhotoUrl = photoUrl
                                            onArtistPhotoLoadError()
                                        }
                                    }
                                },
                                placeholderMemoryCacheKey = placeholderKey,
                                onLongClick = onChangeArtistPhoto,
                                onLongClickLabel = onChangeArtistPhoto?.let {
                                    stringResource(R.string.cover_change_title_artist)
                                },
                                modifier = Modifier
                                    .size(AVATAR_SIZE)
                                    .semantics { testTag = "artist-photo" },
                            )
                            Text(
                                artist.name,
                                style = MaterialTheme.typography.headlineLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                artistSubtitle(artist),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item(key = "search") {
                        ArtistSearchBar(
                            query = state.query,
                            onQueryChange = onQueryChange,
                        )
                    }
                    item(key = "actions") {
                        Actions(
                            state = state,
                            name = artist.name,
                            onPlayOrPause = onPlayOrPause,
                            onShuffle = onShuffle,
                            onToggleLove = onToggleLove,
                            onAddArtist = onDownloadAll,
                            onChangeArtistPhoto = onChangeArtistPhoto,
                        )
                    }
                    if (showMergeSection(state)) {
                        item(key = "merge") {
                            MergeVariantsSection(
                                state = state,
                                canonicalName = artist.name,
                                onRequestMerge = onRequestMerge,
                                onClearMessage = onClearMergeMessage,
                                modifier = Modifier.padding(top = Spacing.sm),
                            )
                        }
                    }
                    if (artist.albums.isNotEmpty()) {
                        item(key = "albums-header") { SectionHeader(stringResource(R.string.artist_albums)) }
                        item(key = "albums") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = Spacing.screen),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                items(artist.albums, key = { it.id }) { album ->
                                    CoverCard(
                                        title = album.title,
                                        subtitle = album.year.ifBlank { null },
                                        coverUrl = covers.track(album.coverTrackId),
                                        onClick = { onAlbum(album.id) },
                                        modifier = Modifier.width(148.dp),
                                    )
                                }
                            }
                        }
                    }
                    item(key = "songs-header") {
                        SectionHeader(
                            title = stringResource(R.string.artist_songs),
                            actionLabel = if (state.query.isNotBlank() || state.songs.size <= state.topSongs.size) {
                                null
                            } else if (state.showAll) {
                                stringResource(R.string.artist_show_top)
                            } else {
                                stringResource(R.string.artist_show_all)
                            },
                            onAction = if (state.query.isNotBlank() || state.songs.size <= state.topSongs.size) {
                                null
                            } else {
                                onToggleShowAll
                            },
                            modifier = Modifier.padding(top = Spacing.lg),
                        )
                    }
                    if (visibleSongs.isEmpty()) {
                        item(key = "songs-empty") {
                            Empty(
                                title = if (state.query.isNotBlank()) {
                                    stringResource(R.string.artist_no_matches, state.query)
                                } else {
                                    stringResource(R.string.artist_more_from_empty, artist.name)
                                },
                            )
                        }
                    } else {
                        itemsIndexed(visibleSongs, key = { index, track -> "$index:${track.id}" }) { index, track ->
                            TrackItem(
                                track = track,
                                onClick = { onPlayVisible(index) },
                                coverUrl = covers.track(track.takeIf { it.hasCover }, ServerUrls.COVER_SMALL),
                                isCurrent = track.id == state.currentTrackId,
                                isPlaying = state.isPlaying,
                                isLiked = track.id in state.likedIds,
                                actions = trackActions,
                                modifier = Modifier.padding(horizontal = Spacing.screen),
                            )
                        }
                    }
                    state.discover?.let { discover ->
                        item(key = "discover") {
                            DiscoverSection(
                                state = discover,
                                artistName = artist.name,
                                actions = discoverActions,
                                onOpenLink = onOpenLink,
                                onSimilar = onSimilar,
                                downloadAllError = state.discoverDownloadError,
                                modifier = Modifier.padding(top = Spacing.lg),
                            )
                        }
                    }
                    item(key = "system-bar") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
                }
            }
        }
    }
}

private fun showMergeSection(state: ArtistUiState): Boolean {
    if (!state.isAdmin) return false
    return state.mergeVariants.isNotEmpty() ||
        state.mergeProgress != null ||
        state.mergeMessage != null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArtistSearchBar(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    SearchBar(
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = onQueryChange,
                onSearch = {},
                expanded = false,
                onExpandedChange = {},
                placeholder = {
                    Text(
                        stringResource(R.string.artist_search_hint),
                        maxLines = 1,
                    )
                },
                leadingIcon = { Icon(painterResource(DowntifyIcons.Search), contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        CircleButton(
                            DowntifyIcons.Close,
                            stringResource(R.string.search_clear),
                            onClick = { onQueryChange("") },
                        )
                    }
                } else {
                    null
                },
            )
        },
        expanded = false,
        onExpandedChange = {},
        windowInsets = WindowInsets(0),
        modifier = modifier.fillMaxWidth().padding(horizontal = Spacing.screen),
    ) {}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Actions(
    state: ArtistUiState,
    name: String,
    onPlayOrPause: () -> Unit,
    onShuffle: () -> Unit,
    onToggleLove: () -> Unit,
    onAddArtist: () -> Unit,
    onChangeArtistPhoto: (() -> Unit)?,
) {
    val playing = state.isCurrentContext && state.isPlaying
    val ready = state.discover as? ArtistDiscoverState.Ready
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalAlignment = Alignment.End,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
        ) {
            CircleButton(
                icon = if (state.isLoved) DowntifyIcons.FavoriteFilled else DowntifyIcons.Favorite,
                contentDescription = stringResource(
                    if (state.isLoved) R.string.artist_unlove else R.string.artist_love,
                ),
                onClick = onToggleLove,
                containerColor = if (state.isLoved) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                contentColor = if (state.isLoved) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (ready != null) {
                val done = state.discoverAddCompleted || state.discoverAllAdded || state.artistAdded
                when {
                    done -> CircleButton(
                        DowntifyIcons.Check,
                        stringResource(R.string.artist_added_to_server),
                        onClick = {},
                        enabled = false,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )

                    else -> CircleButton(
                        DowntifyIcons.Add,
                        stringResource(R.string.artist_add_all),
                        onAddArtist,
                        enabled = !state.discoverDownloadBusy,
                    )
                }
            }
            onChangeArtistPhoto?.let { change ->
                CircleButton(
                    DowntifyIcons.Artist,
                    stringResource(R.string.cover_change_title_artist),
                    change,
                )
            }
            Spacer(Modifier.weight(1f))
            CircleButton(DowntifyIcons.Shuffle, stringResource(R.string.collection_shuffle), onShuffle)
            FilledIconButton(
                onClick = onPlayOrPause,
                shapes = IconButtonShapes(shape = DowntifyShape.Fab, pressedShape = RoundedCornerShape(16.dp)),
                modifier = Modifier.size(64.dp),
            ) {
                Icon(
                    painterResource(if (playing) DowntifyIcons.Pause else DowntifyIcons.Play),
                    contentDescription = stringResource(
                        if (playing) R.string.collection_pause else R.string.collection_play,
                        name,
                    ),
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        if (state.artistAdded) {
            val statusLabel = artistAddStatusLabel(state)
            if (statusLabel != null) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun artistAddStatusLabel(state: ArtistUiState): String? = when (state.artistAddStatus) {
    ArtistAddStatus.Queued -> stringResource(R.string.artist_add_status_queued)

    ArtistAddStatus.Downloading -> stringResource(
        R.string.artist_add_status_downloading,
        state.artistAddPresentTracks,
        state.artistAddRequestedTracks,
    )

    ArtistAddStatus.Downloaded -> stringResource(R.string.artist_add_status_downloaded)

    ArtistAddStatus.SomeFailed -> stringResource(R.string.artist_add_status_some_failed)

    ArtistAddStatus.Failed -> stringResource(R.string.artist_add_status_failed)

    ArtistAddStatus.Unknown -> null
}

@Composable
private fun Empty(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.lg),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DiscoverSection(
    state: ArtistDiscoverState,
    artistName: String,
    actions: ArtistViewModel.DiscoverActions,
    onOpenLink: (String) -> Unit,
    onSimilar: (String, String) -> Unit,
    downloadAllError: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val header = when (state) {
        is ArtistDiscoverState.Idle,
        is ArtistDiscoverState.Loading,
        -> Quad(
            title = stringResource(R.string.artist_more_from),
            subtitle = null,
            actionLabel = null,
            onAction = null,
        )

        is ArtistDiscoverState.Ready -> {
            val remoteName = state.discover.remoteName
            val sub = if (remoteName != artistName) remoteName else null
            Quad(
                title = stringResource(R.string.artist_more_from),
                subtitle = sub,
                actionLabel = null,
                onAction = null,
                actionIcon = null,
            )
        }

        is ArtistDiscoverState.Failed -> Quad(
            title = stringResource(R.string.artist_more_from),
            subtitle = null,
            actionLabel = stringResource(R.string.action_retry),
            onAction = actions::retry,
        )
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        SectionHeader(
            title = header.title,
            subtitle = header.subtitle,
            actionLabel = header.actionLabel,
            onAction = header.onAction,
            actionIcon = header.actionIcon,
        )
        if (state is ArtistDiscoverState.Ready && downloadAllError) {
            Text(
                text = stringResource(R.string.artist_add_all_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = Spacing.screen),
            )
        }
        when (state) {
            is ArtistDiscoverState.Idle,
            is ArtistDiscoverState.Loading,
            -> Box(Modifier.fillMaxWidth().padding(vertical = Spacing.lg), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(40.dp))
            }

            is ArtistDiscoverState.Failed -> Text(
                text = stringResource(R.string.artist_more_from_failed, artistName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.screen),
            )

            is ArtistDiscoverState.Ready -> ReadyDiscoverSection(
                state = state,
                artistName = artistName,
                actions = actions,
                onOpenLink = onOpenLink,
                onSimilar = onSimilar,
            )
        }
    }
}

private data class Quad(
    val title: String,
    val subtitle: String?,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val actionIcon: Painter? = null,
)

@Composable
private fun ReadyDiscoverSection(
    state: ArtistDiscoverState.Ready,
    artistName: String,
    actions: ArtistViewModel.DiscoverActions,
    onOpenLink: (String) -> Unit,
    onSimilar: (String, String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ListStyle.Separated.gap)) {
        if (state.songs.isNotEmpty()) {
            state.songs.forEach { row ->
                RemoteSongRow(
                    song = row.song,
                    job = row.job,
                    playing = row.isPlaying,
                    resolving = row.isResolving,
                    onPlay = { actions.playRemote(row.song) },
                    onSimilar = { onSimilar(row.song.artist, row.song.title) },
                    onDownload = { actions.download(row.song) },
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                )
            }
        }
        if (state.discover.albums.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = Spacing.screen),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                items(state.discover.albums, key = { it.id }) { album ->
                    RemoteAlbumRow(
                        album = album,
                        progress = state.albumProgress[album.id],
                        onDownload = { actions.downloadAlbum(album) },
                        onOpen = { onOpenLink(album.url) },
                        modifier = Modifier.width(148.dp),
                    )
                }
            }
        }
        if (state.songs.isEmpty() && state.discover.albums.isEmpty()) {
            Text(
                text = stringResource(R.string.artist_more_from_empty, artistName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Spacing.screen),
            )
        }
    }
}

@Composable
private fun MergeVariantsSection(
    state: ArtistUiState,
    canonicalName: String,
    onRequestMerge: (MergeVariant) -> Unit,
    onClearMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.screen),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SectionHeader(stringResource(R.string.artist_merge_variants_title))
        Text(
            stringResource(R.string.artist_merge_variants_body, canonicalName),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.mergeVariants.forEach { variant ->
            Surface(
                shape = DowntifyShape.Section,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(variant.aliasName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            pluralStringResource(
                                R.plurals.artist_merge_track_count,
                                variant.trackCount,
                                variant.trackCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = { onRequestMerge(variant) },
                        enabled = !state.merging && state.mergeProgress == null,
                    ) {
                        Text(stringResource(R.string.artist_merge_action, canonicalName))
                    }
                }
            }
        }
        state.mergeProgress?.let { progress ->
            Text(
                stringResource(R.string.artist_merge_progress, progress.processed.coerceAtLeast(1), progress.total),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        state.mergeMessage?.let { message ->
            MergeMessageRow(message = message, onClear = onClearMessage)
        }
    }
}

@Composable
private fun MergeMessageRow(message: MergeMessage, onClear: () -> Unit) {
    val text = when (message) {
        is MergeMessage.Success -> stringResource(
            R.string.artist_merge_success,
            message.aliasName,
            message.canonicalName,
        )

        is MergeMessage.Partial -> stringResource(
            R.string.artist_merge_partial,
            message.aliasName,
            message.changed,
            message.failed,
        )

        is MergeMessage.Failed -> stringResource(R.string.artist_merge_failed, message.aliasName, message.failed)
    }
    val color = if (message is MergeMessage.Success) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f))
        TextButton(onClick = onClear) { Text(stringResource(R.string.action_close)) }
    }
}

@Composable
private fun MergeConfirmDialog(
    variant: MergeVariant,
    canonicalName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.artist_merge_confirm_title, variant.aliasName, canonicalName)) },
        text = {
            Text(
                pluralStringResource(
                    R.plurals.artist_merge_confirm_body,
                    variant.trackCount,
                    variant.trackCount,
                    canonicalName,
                ),
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.artist_merge_confirm_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private val AVATAR_SIZE = 184.dp

private fun sampleRemoteSong(artist: String) = RemoteSong(
    id = "remote-song",
    title = "Remote Song",
    artists = listOf(artist),
    album = "Remote Album",
    coverUrl = "",
    durationSeconds = 200,
    url = "https://music.youtube.com/watch?v=remote_song",
    source = CatalogSource.YouTube,
    previewUrl = "",
    year = "",
    raw = "{}",
)

private fun sampleRemoteAlbum(artist: String) = RemoteAlbum(
    id = "remote-album",
    title = "Remote Album",
    artist = artist,
    coverUrl = "",
    year = "2024",
    url = "https://music.youtube.com/browse/remote_album",
    releaseType = "Album",
)

@PhonePreviews
@Composable
private fun ArtistPreview() {
    val artist = PreviewData.artists.first()
    DowntifyTheme {
        ArtistScreen(
            state = ArtistUiState(
                loading = false,
                artist = artist,
                songs = artist.tracks,
                topSongs = artist.tracks,
            ),
            onBack = {},
            onAlbum = {},
            onOpenLink = {},
            onSimilar = { _, _ -> },
            onPlayVisible = {},
            onPlayOrPause = {},
            onShuffle = {},
            onQueryChange = {},
            onToggleShowAll = {},
            onToggleLove = {},
        )
    }
}

@PhonePreviews
@Composable
private fun ArtistDiscoverPreview() {
    val artist = PreviewData.artists.first()
    val discover = ArtistDiscover(
        remoteName = artist.name,
        coverUrl = null,
        songs = listOf(sampleRemoteSong(artist.name)),
        albums = listOf(sampleRemoteAlbum(artist.name)),
    )
    DowntifyTheme {
        ArtistScreen(
            state = ArtistUiState(
                loading = false,
                artist = artist,
                songs = artist.tracks,
                topSongs = artist.tracks,
                discover = ArtistDiscoverState.Ready(discover, emptyList(), emptyMap()),
            ),
            onBack = {},
            onAlbum = {},
            onOpenLink = {},
            onSimilar = { _, _ -> },
            onPlayVisible = {},
            onPlayOrPause = {},
            onShuffle = {},
            onQueryChange = {},
            onToggleShowAll = {},
            onToggleLove = {},
        )
    }
}

@PhonePreviews
@Composable
private fun ArtistDiscoverLoadingPreview() {
    val artist = PreviewData.artists.first()
    DowntifyTheme {
        ArtistScreen(
            state = ArtistUiState(
                loading = false,
                artist = artist,
                songs = artist.tracks,
                topSongs = artist.tracks,
                discover = ArtistDiscoverState.Loading,
            ),
            onBack = {},
            onAlbum = {},
            onOpenLink = {},
            onSimilar = { _, _ -> },
            onPlayVisible = {},
            onPlayOrPause = {},
            onShuffle = {},
            onQueryChange = {},
            onToggleShowAll = {},
            onToggleLove = {},
        )
    }
}

@PhonePreviews
@Composable
private fun ArtistDiscoverFailedPreview() {
    val artist = PreviewData.artists.first()
    DowntifyTheme {
        ArtistScreen(
            state = ArtistUiState(
                loading = false,
                artist = artist,
                songs = artist.tracks,
                topSongs = artist.tracks,
                discover = ArtistDiscoverState.Failed(null),
            ),
            onBack = {},
            onAlbum = {},
            onOpenLink = {},
            onSimilar = { _, _ -> },
            onPlayVisible = {},
            onPlayOrPause = {},
            onShuffle = {},
            onQueryChange = {},
            onToggleShowAll = {},
            onToggleLove = {},
        )
    }
}
