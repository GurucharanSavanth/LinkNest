package com.linknest.feature.settings

import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linknest.core.designsystem.component.GlassPanel
import com.linknest.core.designsystem.component.LinkNestGradientBackground
import com.linknest.core.designsystem.healthStatusColor
import com.linknest.core.designsystem.labelResource
import com.linknest.core.model.LibraryHealth
import com.linknest.core.model.WebsiteListItem
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

private val PanelShape = RoundedCornerShape(22.dp)

@Composable
fun HealthReportRoute(
    onBack: () -> Unit,
    onOpenIssue: (LibraryIssue) -> Unit,
    onEditWebsite: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HealthReportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.userMessage) {
        uiState.userMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.onMessageConsumed()
        }
    }

    HealthReportScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        modifier = modifier,
        onBack = onBack,
        onRunHealthCheck = viewModel::runHealthCheck,
        onOpenIssue = onOpenIssue,
        onEditWebsite = onEditWebsite,
    )
}

@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthReportScreen(
    uiState: HealthReportUiState,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onRunHealthCheck: () -> Unit,
    onOpenIssue: (LibraryIssue) -> Unit,
    onEditWebsite: (Long) -> Unit,
) {
    LinkNestGradientBackground(modifier = modifier) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_library_health)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.settings_go_back))
                        }
                    },
                )
            },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item { SummaryPanel(uiState = uiState, onRunHealthCheck = onRunHealthCheck) }

                if (uiState.isLoading) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                uiState.health?.let { health ->
                    item { IssueTiles(health = health, onOpenIssue = onOpenIssue) }
                    if (health.checkedLinks.isEmpty()) {
                        item {
                            GlassPanel {
                                Text(
                                    text = stringResource(
                                        if (health.websiteCount == 0) R.string.settings_health_no_links else R.string.settings_health_not_checked,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else if (health.uncheckedCount > 0) {
                        item {
                            Text(
                                text = pluralStringResource(R.plurals.settings_unchecked_links, health.uncheckedCount, health.uncheckedCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(health.checkedLinks, key = WebsiteListItem::id) { item ->
                        CheckedLinkRow(item = item, onEdit = { onEditWebsite(item.id) })
                    }
                    item {
                        val context = LocalContext.current
                        Text(
                            text = stringResource(
                                R.string.settings_storage_used,
                                Formatter.formatShortFileSize(context, health.databaseBytes),
                                Formatter.formatShortFileSize(context, health.iconBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryPanel(
    uiState: HealthReportUiState,
    onRunHealthCheck: () -> Unit,
) {
    GlassPanel {
        uiState.health?.lastCheckedAt?.let { checkedAt ->
            Text(stringResource(R.string.settings_last_health_check, checkedAt.formatTimestamp()))
            Spacer(modifier = Modifier.height(12.dp))
        }
        OutlinedButton(
            onClick = onRunHealthCheck,
            // An empty library has nothing to check; while it loads, a check may already start.
            enabled = !uiState.isRunning && uiState.health?.websiteCount != 0,
        ) {
            if (uiState.isRunning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    uiState.progress?.let { (completed, total) ->
                        stringResource(R.string.settings_checking_progress, completed, total)
                    } ?: stringResource(R.string.settings_checking),
                )
            } else {
                Text(stringResource(R.string.settings_run_health_check))
            }
        }
        uiState.summary?.let { summary ->
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(
                    R.string.settings_health_result,
                    pluralStringResource(R.plurals.settings_checked_links, summary.checkedCount, summary.checkedCount),
                    summary.okCount,
                    summary.cautionCount,
                    summary.failedCount,
                ),
                // A run can take minutes, so TalkBack announces its result.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (summary.checkedCount == 0 && uiState.health?.websiteCount != 0) {
                Text(
                    text = stringResource(R.string.settings_health_nothing_due),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Two tiles to a row, or one where a large font needs the width. */
@Composable
private fun IssueTiles(
    health: LibraryHealth,
    onOpenIssue: (LibraryIssue) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = 2,
    ) {
        IssueTile(R.string.settings_broken, R.plurals.settings_broken_links, health.brokenCount, Modifier.weight(1f)) {
            onOpenIssue(LibraryIssue.BROKEN)
        }
        IssueTile(R.string.settings_needs_attention, R.plurals.settings_attention_links, health.needsAttentionCount, Modifier.weight(1f)) {
            onOpenIssue(LibraryIssue.NEEDS_ATTENTION)
        }
        IssueTile(R.string.settings_duplicates, R.plurals.settings_duplicate_links, health.duplicateCount, Modifier.weight(1f)) {
            onOpenIssue(LibraryIssue.DUPLICATES)
        }
        IssueTile(R.string.settings_unsorted, R.plurals.settings_unsorted_links, health.unsortedCount, Modifier.weight(1f)) {
            onOpenIssue(LibraryIssue.UNSORTED)
        }
    }
}

@Composable
private fun IssueTile(
    @StringRes label: Int,
    @PluralsRes spokenCount: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val numberFormat = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val description = pluralStringResource(spokenCount, count, count)
    GlassPanel(
        modifier = modifier
            .clip(PanelShape)
            .clickable(
                enabled = count > 0,
                onClickLabel = stringResource(R.string.settings_show_links),
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = numberFormat.format(count),
            style = MaterialTheme.typography.headlineSmall,
            color = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CheckedLinkRow(
    item: WebsiteListItem,
    onEdit: () -> Unit,
) {
    GlassPanel(
        modifier = Modifier
            .clip(PanelShape)
            .clickable(
                onClickLabel = stringResource(R.string.settings_edit_link),
                role = Role.Button,
                onClick = onEdit,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.title, fontWeight = FontWeight.SemiBold)
                Text(
                    text = item.normalizedUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = stringResource(item.healthStatus.labelResource),
                color = healthStatusColor(item.healthStatus),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
internal fun Long.formatTimestamp(): String {
    val locale = LocalConfiguration.current.locales[0]
    val use24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val zone = TimeZone.getDefault()
    val formatter = remember(locale, use24Hour, zone) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (use24Hour) "yMMMdHm" else "yMMMdhm")
        SimpleDateFormat(pattern, locale).apply { timeZone = zone }
    }
    return formatter.format(Date(this))
}
