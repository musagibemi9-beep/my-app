package com.arstarcom.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.data.ContentItem
import com.arstarcom.mobile.ui.EmptyState
import com.arstarcom.mobile.ui.ErrorInline
import com.arstarcom.mobile.ui.LoadingRow
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard

private val LIBRARY_FILTERS = listOf<Pair<String, String?>>(
    "All" to null,
    "Drafts" to "draft",
    "Scheduled" to "scheduled",
    "Published" to "published",
    "Failed" to "failed"
)

/**
 * Real content library: rows come from `/api/content` (or the integrations API)
 * for the selected brand. Editing opens the compose surface pre-filled, so
 * nothing is duplicated or invented client-side.
 */
@Composable
fun LibraryScreen(
    state: NativeUiState,
    onFilter: (String?) -> Unit,
    onEditDraft: (String, String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().testTag("library_screen")) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LIBRARY_FILTERS) { (label, status) ->
                FilterChip(
                    selected = state.contentFilter == status,
                    onClick = { onFilter(status) },
                    label = { Text(label) },
                    modifier = Modifier.testTag("library_filter_${label.lowercase()}")
                )
            }
        }

        val visible = state.content
        if (state.isRefreshing && visible.isEmpty()) {
            LoadingRow("Loading content…")
            return
        }

        if (visible.isEmpty()) {
            EmptyState(
                if (state.contentFilter == null) {
                    "No content in this brand yet."
                } else {
                    "No ${state.contentFilter} content for this brand."
                }
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(visible, key = { it.id }) { item ->
                ContentRow(item = item, onEdit = onEditDraft)
            }
            state.notices.lastOrNull { it.isError }?.let { notice ->
                item { ErrorInline(notice.message) }
            }
        }
    }
}

@Composable
private fun ContentRow(item: ContentItem, onEdit: (String, String) -> Unit) {
    SectionCard(modifier = Modifier.testTag("content_row_${item.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    item.title.ifBlank { item.caption.take(60).ifBlank { "Untitled content" } },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.caption.isNotBlank() && item.title.isNotBlank()) {
                    Text(
                        item.caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = statusColor(item.status).copy(alpha = 0.14f)
                    ) {
                        Text(
                            item.statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor(item.status),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (item.scheduledForEpochMs != null) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(12.dp))
                        Text(
                            formatSchedule(item.scheduledForEpochMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                item.failureReason?.takeIf { it.isNotBlank() }?.let { reason ->
                    Text(reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                }
            }
            TextButton(
                onClick = { onEdit(item.title, item.caption) },
                modifier = Modifier.testTag("content_edit_${item.id}")
            ) {
                Icon(Icons.Filled.Edit, contentDescription = "Reuse in composer", modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Reuse")
            }
        }
    }
}
