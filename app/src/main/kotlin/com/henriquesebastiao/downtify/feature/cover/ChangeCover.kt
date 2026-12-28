package com.henriquesebastiao.downtify.feature.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.library.CoverCandidate
import com.henriquesebastiao.downtify.core.designsystem.component.Artwork
import com.henriquesebastiao.downtify.core.designsystem.component.CircleButton
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyShape
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Album
import com.henriquesebastiao.downtify.core.model.Artist
import com.henriquesebastiao.downtify.core.model.Track
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user is editing in the cover picker. */
sealed interface CoverEditTarget {
    data class Track(val track: com.henriquesebastiao.downtify.core.model.Track) : CoverEditTarget
    data class Album(val album: com.henriquesebastiao.downtify.core.model.Album) : CoverEditTarget
    data class Artist(val artist: com.henriquesebastiao.downtify.core.model.Artist) : CoverEditTarget
    data class Playlist(val playlist: com.henriquesebastiao.downtify.core.model.Playlist) : CoverEditTarget
}

/** Handle passed to track rows and screen headers to open the shared cover editor. */
val LocalChangeCover = compositionLocalOf<((CoverEditTarget) -> Unit)?> { null }

private const val MAX_IMAGE_BYTES = 15L * 1024 * 1024

/** Hosts the cover/photo editor sheet and provides [LocalChangeCover] to its content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeCoverHost(content: @Composable () -> Unit) {
    val model: ChangeCoverViewModel = hiltViewModel()
    val state by model.uiState.collectAsStateWithLifecycle()
    var request by remember { mutableStateOf<CoverEditTarget?>(null) }
    val open = remember(model) { { target: CoverEditTarget -> request = target } }

    CompositionLocalProvider(LocalChangeCover provides open, content = content)

    val current = request ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = {
            request = null
            model.dismiss()
        },
        sheetState = sheetState,
    ) {
        CoverPickerSheet(
            target = current,
            state = state,
            onSelectCandidate = model::selectCandidate,
            onUpload = model::upload,
            onRemove = model::remove,
            onApply = model::apply,
            onDismiss = {
                request = null
                model.dismiss()
            },
        )
    }

    LaunchedEffect(state) {
        if (state is ChangeCoverUiState.Hidden) request = null
    }

    if (state is ChangeCoverUiState.WebSignIn) {
        val signInState = state as ChangeCoverUiState.WebSignIn
        WebSignInDialog(
            title = stringResource(R.string.cover_change_sign_in_title),
            body = stringResource(R.string.cover_change_sign_in_body),
            busy = signInState.busy,
            error = signInState.error,
            onSignIn = model::signInWebSession,
            onDismiss = {
                request = null
                model.dismiss()
            },
        )
    }

    LaunchedEffect(current) { model.open(current) }
}

@Composable
private fun CoverPickerSheet(
    target: CoverEditTarget,
    state: ChangeCoverUiState,
    onSelectCandidate: (CoverCandidate?) -> Unit,
    onUpload: (ByteArray, String) -> Unit,
    onRemove: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val result = readUploadBytes(context, uri)
            when (result) {
                is UploadBytes.Error -> error = result.message
                is UploadBytes.TooLarge -> error = context.getString(R.string.cover_change_file_too_large)
                is UploadBytes.Ok -> onUpload(result.bytes, result.contentType)
            }
        }
    }

    val candidates = (state as? ChangeCoverUiState.Ready)?.candidates ?: emptyList()
    val busy = state is ChangeCoverUiState.Loading || state is ChangeCoverUiState.Applying
    val titleRes = titleFor(target)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screen, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text(
            stringResource(titleRes),
            style = MaterialTheme.typography.headlineSmallEmphasized,
        )

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        (state as? ChangeCoverUiState.Ready)?.serverMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        when (state) {
            is ChangeCoverUiState.Unsupported -> {
                Text(
                    stringResource(R.string.cover_change_unsupported),
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }

            is ChangeCoverUiState.AdminRequired -> {
                Text(
                    stringResource(R.string.cover_change_admin_required),
                    style = MaterialTheme.typography.bodyMedium,
                )
                return@Column
            }

            else -> {}
        }

        if (state is ChangeCoverUiState.Loading) {
            Box(Modifier.fillMaxWidth().aspectRatio(2.5f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        if (candidates.isNotEmpty()) {
            Text(
                stringResource(R.string.cover_change_candidates),
                style = MaterialTheme.typography.titleMedium,
            )
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.fillMaxWidth().aspectRatio(2.5f),
                contentPadding = PaddingValues(vertical = Spacing.xs),
            ) {
                items(candidates, key = { it.url }) { candidate ->
                    CandidateTile(
                        candidate = candidate,
                        selected = (state as? ChangeCoverUiState.Ready)?.selected?.url == candidate.url,
                        onClick = { onSelectCandidate(candidate) },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Button(
                onClick = {
                    launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.cover_change_upload))
            }
            if (showRemoveButton(target)) {
                TextButton(onClick = onRemove) {
                    Text(stringResource(removeLabelFor(target)))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
        ) {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            Button(
                onClick = onApply,
                enabled = !busy && (state as? ChangeCoverUiState.Ready)?.selected != null,
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.cover_change_apply))
                }
            }
        }
    }
}

@Composable
private fun CandidateTile(candidate: CoverCandidate, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(DowntifyShape.ArtworkThumb)
            .clickable(onClick = onClick),
    ) {
        Artwork(
            url = candidate.url,
            contentDescription = null,
            shape = DowntifyShape.ArtworkThumb,
            crossfade = false,
            modifier = Modifier.fillMaxSize(),
        )
        if (selected) {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircleButton(
                    icon = DowntifyIcons.CheckCircle,
                    contentDescription = stringResource(R.string.cover_change_apply),
                    onClick = {},
                )
            }
        }
        if (candidate.isDefault) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.xs),
            ) {
                Surface(
                    shape = DowntifyShape.ArtworkThumb,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                ) {
                    Text(
                        text = stringResource(R.string.cover_change_default),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                }
            }
        }
        Box(
            modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.xs),
        ) {
            Surface(
                shape = DowntifyShape.ArtworkThumb,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f),
            ) {
                Text(
                    sourceLabel(candidate.source),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun WebSignInDialog(
    title: String,
    body: String,
    busy: Boolean,
    error: SignInError?,
    onSignIn: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val errorText = error?.let { e ->
        when (e) {
            is SignInError.WrongPassword -> stringResource(R.string.podcasts_sign_in_wrong_password)
            is SignInError.RateLimited -> stringResource(R.string.podcasts_sign_in_rate_limited, e.seconds)
            is SignInError.Disabled -> stringResource(R.string.podcasts_sign_in_disabled)
            is SignInError.Failed -> stringResource(R.string.load_error_failed)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.sign_in_username)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.sign_in_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSignIn(username, password) }),
                    modifier = Modifier.fillMaxWidth(),
                )
                errorText?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSignIn(username, password) },
                enabled = !busy && username.isNotBlank() && password.isNotBlank(),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.sign_in_action))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@StringRes
private fun titleFor(target: CoverEditTarget): Int = when (target) {
    is CoverEditTarget.Track -> R.string.cover_change_title_track
    is CoverEditTarget.Album -> R.string.cover_change_title_album
    is CoverEditTarget.Artist -> R.string.cover_change_title_artist
    is CoverEditTarget.Playlist -> R.string.cover_change_title_playlist
}

@StringRes
private fun removeLabelFor(target: CoverEditTarget): Int = when (target) {
    is CoverEditTarget.Artist -> R.string.cover_change_remove_photo
    else -> R.string.cover_change_remove
}

private fun showRemoveButton(target: CoverEditTarget): Boolean = when (target) {
    is CoverEditTarget.Track -> target.track.hasCover
    is CoverEditTarget.Album -> target.album.coverTrackId != null
    is CoverEditTarget.Artist -> true
    is CoverEditTarget.Playlist -> target.playlist.cover.isNotBlank()
}

@Composable
private fun sourceLabel(source: String): String = when (source.lowercase()) {
    "spotify" -> stringResource(R.string.cover_change_source_spotify)
    "itunes" -> stringResource(R.string.cover_change_source_itunes)
    "youtube-music", "youtube_music" -> stringResource(R.string.cover_change_source_youtube_music)
    "deezer" -> stringResource(R.string.cover_change_source_deezer)
    "upload" -> stringResource(R.string.cover_change_source_upload)
    else -> source.replaceFirstChar { it.uppercase() }
}

private sealed interface UploadBytes {
    data class Ok(val bytes: ByteArray, val contentType: String) : UploadBytes
    data object TooLarge : UploadBytes
    data class Error(val message: String) : UploadBytes
}

@Suppress("SwallowedException")
private suspend fun readUploadBytes(context: Context, uri: Uri): UploadBytes = withContext(Dispatchers.IO) {
    try {
        readUploadBytesOrThrow(context, uri)
    } catch (_: IOException) {
        UploadBytes.Error(context.getString(R.string.cover_change_not_image))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        UploadBytes.Error(context.getString(R.string.cover_change_not_image))
    }
}

private suspend fun readUploadBytesOrThrow(context: Context, uri: Uri): UploadBytes = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: return@withContext UploadBytes.Error(context.getString(R.string.cover_change_not_image))
    if (bytes.size > MAX_IMAGE_BYTES) return@withContext UploadBytes.TooLarge

    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        ?: return@withContext UploadBytes.Error(context.getString(R.string.cover_change_not_image))

    val scaled = scaleForUpload(bitmap)
    val output = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, UPLOAD_QUALITY, output)
    if (scaled != bitmap) scaled.recycle()
    bitmap.recycle()

    val jpegBytes = output.toByteArray()
    if (jpegBytes.size > MAX_IMAGE_BYTES) return@withContext UploadBytes.TooLarge
    UploadBytes.Ok(jpegBytes, "image/jpeg")
}

private fun scaleForUpload(bitmap: Bitmap): Bitmap {
    val maxDimension = max(bitmap.width, bitmap.height)
    if (maxDimension <= MAX_UPLOAD_DIMENSION) return bitmap
    val scale = MAX_UPLOAD_DIMENSION.toFloat() / maxDimension
    val newWidth = (bitmap.width * scale).toInt()
    val newHeight = (bitmap.height * scale).toInt()
    return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
}

private const val MAX_UPLOAD_DIMENSION = 2048
private const val UPLOAD_QUALITY = 90
