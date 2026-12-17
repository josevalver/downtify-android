package com.henriquesebastiao.downtify.feature.report

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.core.model.Track
import com.henriquesebastiao.downtify.core.model.buildReportText
import com.henriquesebastiao.downtify.core.network.session.Session
import com.henriquesebastiao.downtify.core.network.session.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * Why a track is being reported. The label is a UI string, so the enum lives
 * in `:app` while the text builder in `:core:model` only receives the
 * resolved label.
 */
enum class ReportReason(@StringRes val labelRes: Int) {
    WrongSong(R.string.report_reason_wrong_song),
    WrongLyrics(R.string.report_reason_wrong_lyrics),
    WrongCover(R.string.report_reason_wrong_cover),
    Other(R.string.report_reason_other),
}

/**
 * Compositional handle used by track rows and the lyrics screen to ask the
 * shared report host to open the reason picker (or skip it) and share a
 * report.
 */
val LocalReportTrack = compositionLocalOf<((Track, ReportReason?) -> Unit)?> { null }

private data class ReportRequest(val track: Track, val reason: ReportReason?)

@HiltViewModel
class ReportTrackViewModel @Inject constructor(val sessionStore: SessionStore) : ViewModel()

/**
 * Provides [LocalReportTrack] to the whole app and shows the reason bottom
 * sheet / share flow for any track that asks for it.
 */
@Composable
fun ReportTrackHost(content: @Composable () -> Unit) {
    val model: ReportTrackViewModel = hiltViewModel()
    val context = LocalContext.current
    var request by remember { mutableStateOf<ReportRequest?>(null) }
    val report = remember(model) {
        { track: Track, reason: ReportReason? -> request = ReportRequest(track, reason) }
    }
    CompositionLocalProvider(LocalReportTrack provides report, content = content)

    val current = request ?: return
    if (current.reason == null) {
        ReportReasonSheet(
            onSelect = { reason -> request = current.copy(reason = reason) },
            onDismiss = { request = null },
        )
    } else {
        LaunchedEffect(current) {
            shareReport(context, model.sessionStore.current, current.track, current.reason)
            request = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportReasonSheet(onSelect: (ReportReason) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                stringResource(R.string.report_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            ReportReason.entries.forEach { reason ->
                ListItem(
                    headlineContent = { Text(stringResource(reason.labelRes)) },
                    leadingContent = {
                        Icon(
                            painterResource(DowntifyIcons.Flag),
                            contentDescription = null,
                        )
                    },
                    modifier = Modifier.clickable { onSelect(reason) },
                )
            }
        }
    }
}

private fun shareReport(context: Context, session: Session?, track: Track, reason: ReportReason) {
    val label = context.getString(reason.labelRes)
    val text = buildReportText(track, label, session?.baseUrl, session?.username)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.report_share_subject, label))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, context.getString(R.string.report_share_chooser)))
}
