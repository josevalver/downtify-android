package com.henriquesebastiao.downtify.feature.report

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.data.report.ReportRepository
import com.henriquesebastiao.downtify.core.data.report.ReportResult
import com.henriquesebastiao.downtify.core.data.session.ServerRepository
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.buildReportText
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Why a track is being reported. The label is a UI string, so the enum lives
 * in `:app`; [wire] is the name the server's `/api/v1/reports` expects.
 */
enum class ReportReason(@StringRes val labelRes: Int, val wire: String) {
    WrongSong(R.string.report_reason_wrong_song, "wrong_song"),
    WrongLyrics(R.string.report_reason_wrong_lyrics, "wrong_lyrics"),
    WrongCover(R.string.report_reason_wrong_cover, "wrong_cover"),
    Other(R.string.report_reason_other, "other"),
}

/**
 * Compositional handle used by track rows and the lyrics screen to ask the
 * shared report host to open the reason picker (or skip it) and send or share a
 * report.
 */
val LocalReportTrack = compositionLocalOf<((Track, ReportReason?) -> Unit)?> { null }

private data class ReportRequest(val track: Track, val reason: ReportReason?, val note: String = "")

@HiltViewModel
class ReportTrackViewModel @Inject constructor(
    sessionStore: SessionStore,
    serverRepository: ServerRepository,
    private val reportRepository: ReportRepository,
) : ViewModel() {
    val session = sessionStore.session
    val serverInfo = serverRepository.serverInfo

    suspend fun send(trackId: String, reason: String, note: String): ReportResult =
        reportRepository.send(trackId, reason, note)
}

/**
 * Provides [LocalReportTrack] to the whole app and shows the reason bottom
 * sheet / send-or-share flow for any track that asks for it.
 */
@Composable
fun ReportTrackHost(
    onMessage: (String) -> Unit,
    viewModel: ReportTrackViewModel = hiltViewModel(),
    content: @Composable () -> Unit,
) {
    val model = viewModel
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by model.session.collectAsStateWithLifecycle()
    val serverInfo by model.serverInfo.collectAsStateWithLifecycle()
    var request by remember { mutableStateOf<ReportRequest?>(null) }
    val report: (Track, ReportReason?) -> Unit = { track, reason ->
        request = ReportRequest(track, reason, "")
    }
    CompositionLocalProvider(LocalReportTrack provides report, content = content)

    val current = request
    if (current != null) {
        val supportsReports = serverInfo?.capabilities?.reports == true
        ReportTrackSheet(
            selectedReason = current.reason,
            note = current.note,
            supportsReports = supportsReports,
            onReasonChange = { request = current.copy(reason = it) },
            onNoteChange = { request = current.copy(note = it.take(MAX_NOTE_LENGTH)) },
            onSubmit = {
                val reason = current.reason ?: return@ReportTrackSheet
                val note = current.note.take(MAX_NOTE_LENGTH)
                if (supportsReports) {
                    scope.launch {
                        when (model.send(current.track.id, reason.wire, note)) {
                            is ReportResult.Sent -> onMessage(context.getString(R.string.report_sent))

                            is ReportResult.Duplicate ->
                                onMessage(context.getString(R.string.report_sent_duplicate))

                            is ReportResult.Failed -> {
                                onMessage(context.getString(R.string.report_failed))
                                shareReport(context, session, current.track, reason, note)
                            }
                        }
                        request = null
                    }
                } else {
                    shareReport(context, session, current.track, reason, note)
                    request = null
                }
            },
            onDismiss = { request = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportTrackSheet(
    selectedReason: ReportReason?,
    note: String,
    supportsReports: Boolean,
    onReasonChange: (ReportReason) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                stringResource(R.string.report_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            ReportReason.entries.forEach { reason ->
                val selected = reason == selectedReason
                ListItem(
                    headlineContent = { Text(stringResource(reason.labelRes)) },
                    leadingContent = {
                        Icon(
                            painterResource(DowntifyIcons.Flag),
                            contentDescription = null,
                        )
                    },
                    trailingContent = {
                        if (selected) {
                            Icon(
                                painterResource(DowntifyIcons.Check),
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.clickable { onReasonChange(reason) },
                )
            }
            OutlinedTextField(
                value = note,
                onValueChange = { onNoteChange(it) },
                label = { Text(stringResource(R.string.report_note_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onSubmit,
                enabled = selectedReason != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (supportsReports) R.string.report_send else R.string.report_share_chooser,
                    ),
                )
            }
        }
    }
}

private fun shareReport(context: Context, session: Session?, track: Track, reason: ReportReason, note: String) {
    val label = context.getString(reason.labelRes)
    val text = buildReportText(track, label, session?.baseUrl, session?.username, note)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.report_share_subject, label))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.report_share_chooser)))
}

private const val MAX_NOTE_LENGTH = 2_000
