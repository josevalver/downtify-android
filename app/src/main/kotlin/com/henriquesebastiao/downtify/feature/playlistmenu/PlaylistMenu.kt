package com.henriquesebastiao.downtify.feature.playlistmenu

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.LibraryRepository
import com.henriquesebastiao.downtify.core.data.library.PlaylistManageResult
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Capabilities
import com.henriquesebastiao.downtify.core.model.Playlist
import com.henriquesebastiao.downtify.core.model.ServerInfo
import com.henriquesebastiao.downtify.feature.cover.CoverEditTarget
import com.henriquesebastiao.downtify.feature.cover.LocalChangeCover
import com.henriquesebastiao.downtify.feature.library.PlaylistItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Handle passed to playlist rows to open the long-press menu. */
val LocalPlaylistMenu = compositionLocalOf<((PlaylistItem) -> Unit)?> { null }

enum class PlaylistMenuOption(@StringRes val label: Int, @DrawableRes val icon: Int, val danger: Boolean = false) {
    Favorite(R.string.playlist_favorite, DowntifyIcons.Favorite),
    Unfavorite(R.string.playlist_unfavorite, DowntifyIcons.FavoriteFilled),
    Rename(R.string.playlist_rename, DowntifyIcons.Edit),
    ChangeCover(R.string.playlist_change_cover, DowntifyIcons.Album),
    Share(R.string.playlist_share, DowntifyIcons.Share),
    ChangeOwner(R.string.playlist_change_owner, DowntifyIcons.Person),
    Delete(R.string.playlist_delete, DowntifyIcons.Delete, danger = true),
}

sealed interface PlaylistMenuState {
    data object Hidden : PlaylistMenuState
    data class Menu(val item: PlaylistItem) : PlaylistMenuState
    data class Rename(val item: PlaylistItem, val error: String? = null) : PlaylistMenuState
    data class Share(
        val item: PlaylistItem,
        val usernames: List<String> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
    ) : PlaylistMenuState

    data class Transfer(
        val item: PlaylistItem,
        val usernames: List<String> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
    ) : PlaylistMenuState

    data class DeleteConfirm(val item: PlaylistItem) : PlaylistMenuState
}

@HiltViewModel
class PlaylistMenuViewModel @Inject constructor(
    private val library: LibraryRepository,
    serverRepository: ServerRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val serverInfo: StateFlow<ServerInfo?> = serverRepository.serverInfo
    val isAdmin: StateFlow<Boolean> = serverRepository.isAdmin

    private val _uiState = MutableStateFlow<PlaylistMenuState>(PlaylistMenuState.Hidden)
    val uiState: StateFlow<PlaylistMenuState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun open(item: PlaylistItem) {
        _uiState.value = PlaylistMenuState.Menu(item)
    }

    fun dismiss() {
        _uiState.value = PlaylistMenuState.Hidden
    }

    fun onOption(option: PlaylistMenuOption, item: PlaylistItem) {
        when (option) {
            PlaylistMenuOption.Favorite,
            PlaylistMenuOption.Unfavorite,
            -> favorite(item)

            PlaylistMenuOption.Rename -> _uiState.value = PlaylistMenuState.Rename(item)

            PlaylistMenuOption.Share -> showShare(item)

            PlaylistMenuOption.ChangeOwner -> showTransfer(item)

            PlaylistMenuOption.Delete -> _uiState.value = PlaylistMenuState.DeleteConfirm(item)

            PlaylistMenuOption.ChangeCover -> Unit // handled by the sheet using LocalChangeCover
        }
    }

    fun favorite(item: PlaylistItem) {
        val playlist = item.playlist ?: return
        viewModelScope.launch {
            if (library.setPlaylistFavorite(playlist.name, !playlist.favorite)) {
                _uiState.value = PlaylistMenuState.Hidden
            } else {
                _events.emit(context.getString(R.string.playlist_favorite_failed))
            }
        }
    }

    fun rename(item: PlaylistItem, newName: String) {
        val playlist = item.playlist ?: return
        val current = _uiState.value as? PlaylistMenuState.Rename ?: return
        viewModelScope.launch {
            when (val result = library.renamePlaylist(playlist.name, newName)) {
                is PlaylistManageResult.Success -> _uiState.value = PlaylistMenuState.Hidden
                is PlaylistManageResult.Error -> _uiState.value = current.copy(error = renameError(result.code))
            }
        }
    }

    fun showShare(item: PlaylistItem) {
        _uiState.value = PlaylistMenuState.Share(item, loading = true)
        viewModelScope.launch {
            val users = library.usernames()
            val state = _uiState.value as? PlaylistMenuState.Share
            if (state?.item == item) {
                _uiState.value = state.copy(usernames = users, loading = false)
            }
        }
    }

    fun share(item: PlaylistItem, visibility: String, sharedWith: List<String>, editors: List<String>) {
        val playlist = item.playlist ?: return
        val current = _uiState.value as? PlaylistMenuState.Share ?: return
        viewModelScope.launch {
            _uiState.value = current.copy(error = null)
            when (
                val result = library.setPlaylistVisibility(
                    playlist.name,
                    visibility,
                    sharedWith,
                    editors,
                )
            ) {
                is PlaylistManageResult.Success -> _uiState.value = PlaylistMenuState.Hidden
                is PlaylistManageResult.Error -> _uiState.value = current.copy(error = shareError(result.code))
            }
        }
    }

    fun showTransfer(item: PlaylistItem) {
        _uiState.value = PlaylistMenuState.Transfer(item, loading = true)
        viewModelScope.launch {
            val users = library.usernames()
            val state = _uiState.value as? PlaylistMenuState.Transfer
            if (state?.item == item) {
                _uiState.value = state.copy(usernames = users, loading = false)
            }
        }
    }

    fun transfer(item: PlaylistItem, newOwner: String) {
        val playlist = item.playlist ?: return
        val current = _uiState.value as? PlaylistMenuState.Transfer ?: return
        viewModelScope.launch {
            _uiState.value = current.copy(error = null)
            when (val result = library.transferPlaylist(playlist.name, newOwner)) {
                is PlaylistManageResult.Success -> _uiState.value = PlaylistMenuState.Hidden
                is PlaylistManageResult.Error -> _uiState.value = current.copy(error = transferError(result.code))
            }
        }
    }

    fun delete(item: PlaylistItem) {
        val playlist = item.playlist ?: return
        viewModelScope.launch {
            when (val result = library.deletePlaylist(playlist.name)) {
                is PlaylistManageResult.Success -> _uiState.value = PlaylistMenuState.Hidden

                is PlaylistManageResult.Error -> {
                    _uiState.value = PlaylistMenuState.Hidden
                    _events.emit(deleteError(result.code))
                }
            }
        }
    }

    private fun renameError(code: String?): String = when (code) {
        "name_taken" -> context.getString(R.string.playlist_rename_name_taken)
        else -> context.getString(R.string.playlist_rename_failed)
    }

    private fun shareError(code: String?): String = when (code) {
        "not_found" -> context.getString(R.string.playlist_share_not_found)
        else -> context.getString(R.string.playlist_share_failed)
    }

    private fun transferError(code: String?): String = when (code) {
        "not_found" -> context.getString(R.string.playlist_transfer_not_found)
        "admin_required" -> context.getString(R.string.playlist_change_owner_admin_only)
        else -> context.getString(R.string.playlist_transfer_failed)
    }

    private fun deleteError(code: String?): String = when (code) {
        "not_found" -> context.getString(R.string.playlist_delete_not_found)
        else -> context.getString(R.string.playlist_delete_failed)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistMenuHost(
    viewModel: PlaylistMenuViewModel = hiltViewModel(),
    onMessage: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val serverInfo by viewModel.serverInfo.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { onMessage(it) }
    }

    CompositionLocalProvider(LocalPlaylistMenu provides viewModel::open, content = content)

    when (val s = state) {
        is PlaylistMenuState.Menu -> PlaylistMenuSheet(
            item = s.item,
            isAdmin = isAdmin,
            capabilities = serverInfo?.capabilities ?: Capabilities(),
            onOption = { viewModel.onOption(it, s.item) },
            onDismiss = viewModel::dismiss,
        )

        is PlaylistMenuState.Share -> ShareSheet(
            item = s.item,
            usernames = s.usernames,
            loading = s.loading,
            error = s.error,
            onShare = { visibility, sharedWith, editors ->
                viewModel.share(s.item, visibility, sharedWith, editors)
            },
            onDismiss = viewModel::dismiss,
        )

        is PlaylistMenuState.Transfer -> TransferSheet(
            item = s.item,
            usernames = s.usernames,
            loading = s.loading,
            error = s.error,
            onTransfer = { viewModel.transfer(s.item, it) },
            onDismiss = viewModel::dismiss,
        )

        else -> {}
    }

    (state as? PlaylistMenuState.Rename)?.let {
        RenameDialog(
            item = it.item,
            error = it.error,
            onConfirm = { newName -> viewModel.rename(it.item, newName) },
            onDismiss = viewModel::dismiss,
        )
    }

    (state as? PlaylistMenuState.DeleteConfirm)?.let {
        DeleteDialog(
            item = it.item,
            onConfirm = { viewModel.delete(it.item) },
            onDismiss = viewModel::dismiss,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistMenuSheet(
    item: PlaylistItem,
    isAdmin: Boolean,
    capabilities: Capabilities,
    onOption: (PlaylistMenuOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val changeCover = LocalChangeCover.current
    val options = playlistMenuOptions(item, isAdmin, capabilities)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                item.playlist?.title ?: stringResource(R.string.liked_songs),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            options.forEach { option ->
                val danger = option.danger
                ListItem(
                    headlineContent = {
                        Text(
                            stringResource(option.label),
                            color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    },
                    leadingContent = {
                        Icon(
                            painterResource(option.icon),
                            contentDescription = null,
                            tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    modifier = Modifier.clickable {
                        if (option == PlaylistMenuOption.ChangeCover) {
                            item.playlist?.let { playlist ->
                                changeCover?.invoke(CoverEditTarget.Playlist(playlist))
                            }
                            onDismiss()
                        } else {
                            onOption(option)
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun RenameDialog(item: PlaylistItem, error: String?, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_rename_title)) },
        text = { RenameDialogContent(item, error, onConfirm, onDismiss) },
        confirmButton = {},
        dismissButton = {},
    )
}

@Composable
internal fun RenameDialogContent(
    item: PlaylistItem,
    error: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.playlist_rename_hint)) },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
        ) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            Button(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank() && name != item.playlist?.name,
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        }
    }
}

@Composable
internal fun DeleteDialog(item: PlaylistItem, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_delete_title)) },
        text = {
            Text(
                stringResource(
                    R.string.playlist_delete_body,
                    item.playlist?.title ?: stringResource(R.string.liked_songs),
                ),
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) {
                Text(stringResource(R.string.playlist_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ShareSheet(
    item: PlaylistItem,
    usernames: List<String>,
    loading: Boolean,
    error: String?,
    onShare: (String, List<String>, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val playlist = item.playlist ?: return
    val valid = listOf("private", "shared", "public")
    var visibility by remember {
        mutableStateOf(valid.firstOrNull { it.equals(playlist.visibility, ignoreCase = true) } ?: "private")
    }
    val sharedWith = remember { mutableStateListOf<String>() }
    val editors = remember { mutableStateListOf<String>() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                stringResource(R.string.playlist_share_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Column(Modifier.selectableGroup()) {
                valid.forEach { value ->
                    ListItem(
                        headlineContent = { Text(visibilityLabel(value)) },
                        leadingContent = { RadioButton(selected = visibility == value, onClick = null) },
                        modifier = Modifier
                            .selectable(
                                selected = visibility == value,
                                onClick = { visibility = value },
                                role = Role.RadioButton,
                            )
                            .fillMaxWidth(),
                    )
                }
            }
            if (visibility == "shared") {
                Text(
                    stringResource(R.string.playlist_share_shared_hint),
                    style = MaterialTheme.typography.titleMedium,
                )
                UserPicker(
                    usernames = usernames,
                    selected = sharedWith,
                    loading = loading,
                )
            }
            Text(
                stringResource(R.string.playlist_share_editors_hint),
                style = MaterialTheme.typography.titleMedium,
            )
            UserPicker(
                usernames = usernames,
                selected = editors,
                loading = loading,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Button(
                    onClick = { onShare(visibility, sharedWith.toList(), editors.toList()) },
                    enabled = !loading && (visibility != "shared" || sharedWith.isNotEmpty()),
                ) {
                    Text(stringResource(R.string.playlist_share_action))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransferSheet(
    item: PlaylistItem,
    usernames: List<String>,
    loading: Boolean,
    error: String?,
    onTransfer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Text(
                stringResource(R.string.playlist_change_owner_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                stringResource(
                    R.string.playlist_change_owner_body,
                    item.playlist?.title ?: stringResource(R.string.liked_songs),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (loading && usernames.isEmpty()) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                LazyColumn {
                    items(usernames, key = { it }) { name ->
                        ListItem(
                            headlineContent = { Text(name) },
                            leadingContent = {
                                RadioButton(selected = selected == name, onClick = null)
                            },
                            modifier = Modifier
                                .selectable(
                                    selected = selected == name,
                                    onClick = { selected = name },
                                    role = Role.RadioButton,
                                )
                                .fillMaxWidth(),
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
                Button(
                    onClick = { onTransfer(selected) },
                    enabled = selected.isNotBlank() && !loading,
                ) {
                    Text(stringResource(R.string.playlist_change_owner_action))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UserPicker(usernames: List<String>, selected: MutableList<String>, loading: Boolean) {
    if (loading && usernames.isEmpty()) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        return
    }
    if (usernames.isEmpty()) {
        Text(
            stringResource(R.string.playlist_user_picker_empty),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        usernames.forEach { name ->
            val checked = name in selected
            FilterChip(
                selected = checked,
                onClick = {
                    if (checked) selected.remove(name) else selected.add(name)
                },
                label = { Text(name) },
                leadingIcon = if (checked) {
                    {
                        Icon(
                            painterResource(DowntifyIcons.Check),
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
internal fun visibilityLabel(value: String): String = when (value) {
    "private" -> stringResource(R.string.playlist_visibility_private)
    "shared" -> stringResource(R.string.playlist_visibility_shared)
    "public" -> stringResource(R.string.playlist_visibility_public)
    else -> value.replaceFirstChar { it.uppercase() }
}

internal fun playlistMenuOptions(
    item: PlaylistItem,
    isAdmin: Boolean,
    capabilities: Capabilities,
): List<PlaylistMenuOption> {
    val playlist = item.playlist
    val editable = playlist?.manual == true && (playlist.mine || isAdmin)
    val canEdit = capabilities.playlistEditing
    val canDelete = capabilities.playlistDelete
    val canManage = editable && canEdit
    return buildList {
        if (playlist != null) {
            add(if (playlist.favorite) PlaylistMenuOption.Unfavorite else PlaylistMenuOption.Favorite)
        }
        if (canManage) {
            add(PlaylistMenuOption.Rename)
            add(PlaylistMenuOption.ChangeCover)
            add(PlaylistMenuOption.Share)
        }
        if (isAdmin && playlist?.manual == true) add(PlaylistMenuOption.ChangeOwner)
        if (editable && canDelete) add(PlaylistMenuOption.Delete)
    }
}
