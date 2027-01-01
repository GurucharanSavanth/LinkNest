package com.linknest.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.linknest.core.designsystem.component.rememberFullyExpandedSheetState
import com.linknest.core.model.DashboardCategory
import com.linknest.core.model.WebsiteListItem

@Composable
internal fun WebsiteActionsSheet(
    website: WebsiteListItem,
    categories: List<DashboardCategory>,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onCopyLink: () -> Unit,
    onReorderInCategory: () -> Unit,
    onRelocate: (Long) -> Unit,
    onPinToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val targets = categories.filter { it.id != website.categoryId }
    ActionSheet(title = website.title, onDismiss = onDismiss) {
        SheetActionButton(stringResource(R.string.dashboard_edit_website), Icons.Rounded.Edit, onEdit)
        SheetActionButton(stringResource(R.string.dashboard_share_link), Icons.Rounded.Share, onShare)
        SheetActionButton(stringResource(R.string.dashboard_copy_link), Icons.Rounded.ContentCopy, onCopyLink)
        SheetActionButton(stringResource(if (website.isPinned) R.string.dashboard_unpin_website else R.string.dashboard_pin_website), Icons.Rounded.PushPin, onPinToggle)
        SheetActionButton(stringResource(R.string.dashboard_reorder_inside_category), Icons.Rounded.DragIndicator, onReorderInCategory)
        SheetActionButton(stringResource(R.string.dashboard_delete_website), Icons.Rounded.Delete, onDelete, destructive = true)
        if (targets.isNotEmpty()) {
            Text(stringResource(R.string.dashboard_move_to_another_category), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                targets.forEach { category ->
                    AssistChip(onClick = { onRelocate(category.id) }, label = { Text(category.name) })
                }
            }
        }
    }
}

@Composable
internal fun CategoryActionsSheet(
    category: DashboardCategory,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onReorder: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    ActionSheet(title = category.name, onDismiss = onDismiss) {
        SheetActionButton(stringResource(R.string.dashboard_rename_or_recolor), Icons.Rounded.Edit, onEdit)
        SheetActionButton(stringResource(R.string.dashboard_reorder_category), Icons.Rounded.DragIndicator, onReorder)
        SheetActionButton(stringResource(R.string.dashboard_archive_category), Icons.Rounded.Archive, onArchive)
        SheetActionButton(stringResource(R.string.dashboard_delete_category), Icons.Rounded.Delete, onDelete, destructive = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReorderSheet(
    title: String,
    subtitle: String?,
    entries: List<Pair<Long, String>>,
    selectedId: Long,
    onDismiss: () -> Unit,
    onMoveToIndex: (Int) -> Unit,
) {
    val selectedIndex = entries.indexOfFirst { it.first == selectedId }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullyExpandedSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // A page title can be very long; the positions below need the room.
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                state = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceAtLeast(0)),
            ) {
                itemsIndexed(entries, key = { _, entry -> entry.first }) { index, (id, name) ->
                    TextButton(
                        onClick = { onMoveToIndex(index) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = id != selectedId,
                    ) {
                        Text(
                            stringResource(R.string.dashboard_position_name, index + 1, name),
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ConfirmDeleteDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { Button(onClick = onConfirm) { Text(stringResource(R.string.dashboard_delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dashboard_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullyExpandedSheetState(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            content()
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SheetActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, tint = color)
        Spacer(modifier = Modifier.width(12.dp))
        Text(text, modifier = Modifier.weight(1f), color = color)
    }
}
