package com.arstarcom.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.data.ContentItem
import com.arstarcom.mobile.ui.ErrorInline
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard
import com.example.ui.theme.StatusAmber

/**
 * Composer + publishing surface.
 *
 * Saving a draft POSTs to the live drafts API. "Publish now" calls the real
 * `/api/publishing/publish-now` route and renders the server's acknowledgement;
 * when the token lacks `brandmind:publish` the action is disabled with an
 * explicit re-authorization path instead of pretending to publish.
 */
@Composable
fun PublishScreen(
    state: NativeUiState,
    onUpdateTitle: (String) -> Unit,
    onUpdateCaption: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onPublishNow: (String) -> Unit,
    onRetry: (String) -> Unit,
    onReauthorize: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("publish_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!state.canPublish) {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Publishing is scope-gated", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Your authorization grants: ${state.grantedScopes.joinToString(", ").ifBlank { "read only" }}. " +
                                "Publishing requires brandmind:publish.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(
                    onClick = onReauthorize,
                    modifier = Modifier.testTag("publish_reauthorize")
                ) {
                    Text("Re-authorize with publishing scope")
                }
            }
        }

        SectionCard(title = "New draft") {
            Text(
                "Brand: ${state.selectedBrand?.name ?: "—"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.draftTitle,
                onValueChange = onUpdateTitle,
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("draft_title")
            )
            OutlinedTextField(
                value = state.draftCaption,
                onValueChange = onUpdateCaption,
                label = { Text("Caption") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("draft_caption")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSaveDraft,
                    enabled = !state.isSavingDraft && state.draftTitle.isNotBlank() && state.draftCaption.isNotBlank(),
                    modifier = Modifier.testTag("draft_save")
                ) {
                    if (state.isSavingDraft) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Save draft")
                    }
                }
            }
        }

        SectionCard(title = "Ready to publish") {
            val publishable = state.content.filter { it.status in setOf("draft", "approved", "scheduled", "failed") }
            if (publishable.isEmpty()) {
                Text(
                    "No drafts or approved items are waiting for publishing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    publishable.take(10).forEach { item ->
                        PublishRow(
                            item = item,
                            state = state,
                            onPublishNow = onPublishNow,
                            onRetry = onRetry
                        )
                    }
                }
            }
        }

        state.lastPublish?.let { outcome ->
            SectionCard(title = "Last publishing response") {
                Text(outcome.message, style = MaterialTheme.typography.bodySmall)
                Text(
                    "HTTP ${outcome.statusCode} · queued ${outcome.queuedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.notices.lastOrNull { it.isError }?.let { notice ->
            ErrorInline(notice.message)
        }
    }
}

@Composable
private fun PublishRow(
    item: ContentItem,
    state: NativeUiState,
    onPublishNow: (String) -> Unit,
    onRetry: (String) -> Unit
) {
    val isBusy = state.pendingPublishId == item.id
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title.ifBlank { item.caption.take(50) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
                Text(
                    item.statusLabel + if (item.scheduledForEpochMs != null) " · ${formatSchedule(item.scheduledForEpochMs)}" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { onPublishNow(item.id) },
                enabled = state.canPublish && !isBusy,
                modifier = Modifier.testTag("publish_now_${item.id}")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Publish now")
            }
            if (item.isFailed) {
                TextButton(
                    onClick = { onRetry(item.id) },
                    enabled = state.canPublish && !isBusy,
                    modifier = Modifier.testTag("publish_retry_${item.id}")
                ) {
                    Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Retry")
                }
            }
        }
    }
}
