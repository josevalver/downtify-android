package com.henriquesebastiao.downtify.feature.artist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.LibrarySnapshot
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.ResolvedArtist
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.resolveArtists
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/**
 * Lets a track row or Now Playing ask the shared artist picker to choose which artist page
 * to open. The host resolves the names against the current library snapshot and either navigates
 * directly (single page-artist) or shows a bottom sheet (multiple page-artists / guests).
 */
val LocalArtistPicker = compositionLocalOf<((Track) -> Unit)?> { null }

@HiltViewModel
class ArtistPickerViewModel @Inject constructor(library: LibraryRepository) : ViewModel() {
    val snapshot: StateFlow<LibrarySnapshot?> = library.library
}

@Composable
fun ArtistPickerHost(onArtist: (String) -> Unit, content: @Composable () -> Unit) {
    val model: ArtistPickerViewModel = hiltViewModel()
    val snapshot by model.snapshot.collectAsStateWithLifecycle()
    var request by remember { mutableStateOf<Track?>(null) }
    val open = remember(model) { { track: Track -> request = track } }
    CompositionLocalProvider(LocalArtistPicker provides open, content = content)

    val track = request ?: return
    val resolved = track.resolveArtists(snapshot?.artistsByName ?: emptyMap())
    if (resolved.size <= 1) {
        val target = resolved.firstOrNull()?.artistId ?: track.artistId
        LaunchedEffect(track) {
            onArtist(target)
            request = null
        }
    } else {
        ArtistPickerSheet(
            artists = resolved,
            onArtist = { artistId ->
                onArtist(artistId)
                request = null
            },
            onDismiss = { request = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistPickerSheet(artists: List<ResolvedArtist>, onArtist: (String) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                stringResource(R.string.track_go_to_artist),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            artists.forEach { artist ->
                ListItem(
                    headlineContent = {
                        Text(
                            artist.name,
                            color = if (artist.artistId == null) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    leadingContent = if (artist.artistId != null) {
                        {
                            Icon(
                                painterResource(DowntifyIcons.Artist),
                                contentDescription = null,
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.clickable(
                        enabled = artist.artistId != null,
                        onClick = { artist.artistId?.let(onArtist) },
                    ),
                )
            }
        }
    }
}
