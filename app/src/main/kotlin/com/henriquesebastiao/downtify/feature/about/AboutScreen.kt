package com.henriquesebastiao.downtify.feature.about

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.henriquesebastiao.downtify.BuildConfig
import com.henriquesebastiao.downtify.R
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyIcons
import com.henriquesebastiao.downtify.core.designsystem.component.DowntifyLogo
import com.henriquesebastiao.downtify.core.designsystem.component.PageHeader
import com.henriquesebastiao.downtify.core.designsystem.component.PhonePreviews
import com.henriquesebastiao.downtify.core.designsystem.component.Tag
import com.henriquesebastiao.downtify.core.designsystem.component.TagTone
import com.henriquesebastiao.downtify.core.designsystem.theme.DowntifyTheme
import com.henriquesebastiao.downtify.core.designsystem.theme.Spacing
import com.henriquesebastiao.downtify.feature.diagnostics.CrashLogWriter
import com.henriquesebastiao.downtify.feature.update.AboutMessage
import com.henriquesebastiao.downtify.feature.update.UpdateUiState
import com.henriquesebastiao.downtify.ui.common.GroupedList
import com.henriquesebastiao.downtify.ui.common.GroupedRow
import com.henriquesebastiao.downtify.ui.common.RowAction

private const val ISSUES_URL = "https://github.com/henriquesebastiao/downtify-android/issues"
private const val SOURCE_URL = "https://github.com/henriquesebastiao/downtify-android"
private const val BUY_ME_A_COFFEE_URL = "https://www.buymeacoffee.com/henriquesebastiao"
private const val GITHUB_SPONSORS_URL = "https://github.com/sponsors/henriquesebastiao"

@Composable
fun AboutRoute(
    onBack: () -> Unit,
    onOpenLicense: () -> Unit,
    updateState: UpdateUiState,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val versionLabel = stringResource(R.string.about_version_value, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
    val buildId = stringResource(R.string.about_build_value, BuildConfig.GIT_SHA)
    val copiedMessage = stringResource(R.string.about_version_copied)
    val crashWriter = remember { CrashLogWriter.create(context.filesDir) }
    val noCrashLogsMessage = stringResource(R.string.about_crash_logs_empty)
    AboutScreen(
        versionLabel = versionLabel,
        buildId = buildId,
        updateMessage = updateState.aboutMessage,
        actions = AboutActions(
            onBack = onBack,
            onReportBug = { openLink(context, ISSUES_URL) },
            onCopyVersion = { copyToClipboard(context, versionLabel, copiedMessage) },
            onOpenSource = { openLink(context, SOURCE_URL) },
            onOpenLicense = onOpenLicense,
            onOpenBuyMeACoffee = { openLink(context, BUY_ME_A_COFFEE_URL) },
            onOpenGithubSponsors = { openLink(context, GITHUB_SPONSORS_URL) },
            onShareCrashLogs = { shareCrashLogs(context, crashWriter, noCrashLogsMessage) },
            onCheckUpdates = onCheckUpdates,
        ),
        modifier = modifier,
    )
}

data class AboutActions(
    val onBack: () -> Unit = {},
    val onReportBug: () -> Unit = {},
    val onCopyVersion: () -> Unit = {},
    val onOpenSource: () -> Unit = {},
    val onOpenLicense: () -> Unit = {},
    val onOpenBuyMeACoffee: () -> Unit = {},
    val onOpenGithubSponsors: () -> Unit = {},
    val onShareCrashLogs: () -> Unit = {},
    val onCheckUpdates: () -> Unit = {},
)

private enum class AboutSheet { Terms, Donate }

@Composable
private fun AboutMessage.summary(): String = when (this) {
    AboutMessage.Idle -> stringResource(R.string.about_check_updates_summary)
    AboutMessage.Checking -> stringResource(R.string.update_checking_short)
    AboutMessage.UpToDate -> stringResource(R.string.update_up_to_date)
    is AboutMessage.Failed -> stringResource(R.string.update_check_failed)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    versionLabel: String,
    buildId: String,
    updateMessage: AboutMessage,
    actions: AboutActions,
    modifier: Modifier = Modifier,
) {
    var sheet by rememberSaveable { mutableStateOf<AboutSheet?>(null) }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            PageHeader(
                title = stringResource(R.string.about_title),
                onBack = actions.onBack,
                backLabel = stringResource(R.string.action_back),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            AboutHeader(versionLabel)

            GroupedList(
                listOf(
                    GroupedRow(
                        title = stringResource(R.string.about_report_bug),
                        summary = stringResource(R.string.about_report_bug_body),
                        icon = DowntifyIcons.BugReport,
                        action = RowAction.Click(actions.onReportBug, DowntifyIcons.OpenInNew),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_version),
                        summary = versionLabel,
                        summaryValues = listOf(versionLabel),
                        icon = DowntifyIcons.Info,
                        action = RowAction.Click(actions.onCopyVersion, DowntifyIcons.Copy),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_build),
                        summary = buildId,
                        summaryValues = listOf(buildId),
                        icon = DowntifyIcons.Info,
                        action = RowAction.Click({}),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_check_updates),
                        summary = updateMessage.summary(),
                        summaryValues = listOf(updateMessage.summary()),
                        icon = DowntifyIcons.Refresh,
                        action = RowAction.Click(actions.onCheckUpdates, DowntifyIcons.Refresh),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_crash_logs),
                        summary = stringResource(R.string.about_crash_logs_body),
                        icon = DowntifyIcons.Description,
                        action = RowAction.Click(actions.onShareCrashLogs, DowntifyIcons.OpenInNew),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_source),
                        summary = stringResource(R.string.about_source_body),
                        icon = DowntifyIcons.Code,
                        action = RowAction.Click(actions.onOpenSource, DowntifyIcons.OpenInNew),
                    ),
                ),
            )

            Spacer(Modifier.height(Spacing.lg))
            GroupedList(
                listOf(
                    GroupedRow(
                        title = stringResource(R.string.about_license),
                        summary = stringResource(R.string.license_name),
                        icon = DowntifyIcons.License,
                        action = RowAction.Click(actions.onOpenLicense, DowntifyIcons.ChevronRight),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_terms),
                        summary = stringResource(R.string.about_terms_body),
                        icon = DowntifyIcons.Terms,
                        action = RowAction.Click({ sheet = AboutSheet.Terms }),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.about_donate),
                        summary = stringResource(R.string.about_donate_body),
                        icon = DowntifyIcons.Donate,
                        action = RowAction.Click({ sheet = AboutSheet.Donate }),
                    ),
                ),
            )
            Spacer(Modifier.height(Spacing.xl))
        }
    }

    when (sheet) {
        AboutSheet.Terms -> TermsSheet(onDismiss = { sheet = null })

        AboutSheet.Donate -> DonateSheet(
            onBuyMeACoffee = actions.onOpenBuyMeACoffee,
            onGithubSponsors = actions.onOpenGithubSponsors,
            onDismiss = { sheet = null },
        )

        null -> Unit
    }
}

/** The app's mark, its name, the version as a tag, and what it is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AboutHeader(versionLabel: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        DowntifyLogo(size = 80.dp)
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            modifier = Modifier.semantics { heading() },
        )
        Tag(versionLabel, tone = TagTone.Secondary)
        Text(
            stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TermsSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Text(
                stringResource(R.string.terms_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
            TermsSection(R.string.terms_use_title, R.string.terms_use_body)
            TermsSection(R.string.terms_responsibility_title, R.string.terms_responsibility_body)
            TermsSection(R.string.terms_affiliation_title, R.string.terms_affiliation_body)
            TermsSection(R.string.terms_warranty_title, R.string.terms_warranty_body)
            TermsSection(R.string.terms_privacy_title, R.string.terms_privacy_body)
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun TermsSection(title: Int, body: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Where to support the project: one row per service, each opening its page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DonateSheet(onBuyMeACoffee: () -> Unit, onGithubSponsors: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Column(
                Modifier.padding(horizontal = Spacing.screen),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    stringResource(R.string.donate_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    stringResource(R.string.donate_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GroupedList(
                listOf(
                    GroupedRow(
                        title = stringResource(R.string.donate_buy_me_a_coffee),
                        summary = stringResource(R.string.donate_buy_me_a_coffee_body),
                        icon = DowntifyIcons.Coffee,
                        action = RowAction.Click(onBuyMeACoffee, DowntifyIcons.OpenInNew),
                    ),
                    GroupedRow(
                        title = stringResource(R.string.donate_github_sponsors),
                        summary = stringResource(R.string.donate_github_sponsors_body),
                        icon = DowntifyIcons.Favorite,
                        action = RowAction.Click(onGithubSponsors, DowntifyIcons.OpenInNew),
                    ),
                ),
            )
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

private fun openLink(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun copyToClipboard(context: Context, text: String, confirmation: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("version", text))
    // Android 13+ shows its own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, confirmation, Toast.LENGTH_SHORT).show()
    }
}

private fun shareCrashLogs(context: Context, writer: CrashLogWriter, emptyMessage: String) {
    val logs = writer.newest(3)
    if (logs.isEmpty()) {
        Toast.makeText(context, emptyMessage, Toast.LENGTH_SHORT).show()
        return
    }
    val text = logs.joinToString(separator = "\n\n---\n\n") { it.readText() }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.about_crash_logs_share_subject))
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.about_crash_logs_share_chooser)))
    }
}

@PhonePreviews
@Composable
private fun AboutPreview() {
    DowntifyTheme {
        AboutScreen(
            versionLabel = "1.4.0 (14)",
            buildId = "Build a6abf17",
            updateMessage = AboutMessage.UpToDate,
            actions = AboutActions(),
        )
    }
}
