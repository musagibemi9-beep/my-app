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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.data.PublishOutcome
import com.arstarcom.mobile.data.SocialAccount
import com.arstarcom.mobile.ui.ErrorInline
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose

/**
 * Composer + real publishing.
 *
 * Mirrors the backend contract exactly:
 *  - draft: `POST /api/integrations/v1/drafts` → server-generated id, kept for later use;
 *  - publish: `POST /api/publishing/publish-now` with brandId, title, caption,
 *    hashtags, mediaUrls and one or more **connected** `socialAccountIds`;
 *  - queue: `POST /api/publishing/queue-next` with the saved draft id + destinations
 *    (session route; MFA and role checks are enforced by the server).
 */
@Composable
fun PublishScreen(
    state: NativeUiState,
    onUpdateTitle: (String) -> Unit,
    onUpdateCaption: (String) -> Unit,
    onUpdateHashtags: (String) -> Unit,
    onUpdateMediaUrls: (String) -> Unit,
    onToggleDestination: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onPublishNow: () -> Unit,
    onQueueDraft: () -> Unit,
    onReauthorize: () -> Unit,
    onOpenConsole: () -> Unit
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
                        Text("Publishing is permission-gated", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Granted: ${state.grantedScopes.joinToString(", ").ifBlank { "read only" }}. " +
                                "Publishing requires brandmind:publish (or brandmind:write).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                OutlinedButton(onClick = onReauthorize, modifier = Modifier.testTag("publish_reauthorize")) {
                    Text("Re-authorize with publishing permission")
                }
            }
        }

        SectionCard(title = "Compose") {
            Text(
                "Brand: ${state.selectedBrand?.name ?: "—"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.draftTitle,
                onValueChange = onUpdateTitle,
                label = { Text("Title (required)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("draft_title")
            )
            OutlinedTextField(
                value = state.draftCaption,
                onValueChange = onUpdateCaption,
                label = { Text("Caption (required)") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("draft_caption")
            )
            OutlinedTextField(
                value = state.draftHashtags,
                onValueChange = onUpdateHashtags,
                label = { Text("Hashtags (space separated, max 30)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("draft_hashtags")
            )
            OutlinedTextField(
                value = state.draftMediaUrls,
                onValueChange = onUpdateMediaUrls,
                label = { Text("Media URLs (one https:// link per line, max 8)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("draft_media")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onSaveDraft,
                    enabled = !state.isSavingDraft && state.canDraft &&
                        state.draftTitle.isNotBlank() && state.draftCaption.isNotBlank(),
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
                if (state.savedDraftId != null) {
                    Text(
                        "Saved · ${state.savedDraftId.take(8)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusEmerald
                    )
                }
            }
            if (!state.canDraft) {
                Text(
                    "Draft creation needs brandmind:drafts (or brandmind:write).",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusAmber
                )
            }
        }

        SectionCard(title = "Destinations") {
            val accounts = state.accounts
            if (accounts.isEmpty()) {
                Text(
                    "No social accounts are connected for this brand. Connect them in the console → Social Channels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Select every destination for this post (publishing requires at least one).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                accounts.forEach { account ->
                    DestinationRow(
                        account = account,
                        selected = state.selectedDestinationIds.contains(account.id),
                        enabled = account.isConnected && !state.isPublishing,
                        onClick = { onToggleDestination(account.id) }
                    )
                }
            }
        }

        SectionCard(title = "Publish") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onPublishNow,
                    enabled = state.canSubmitPublish,
                    modifier = Modifier.testTag("publish_now_button")
                ) {
                    if (state.isPublishing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Publish now")
                    }
                }
                OutlinedButton(
                    onClick = onQueueDraft,
                    enabled = state.savedDraftId != null && state.destinationsSelected && !state.isQueuing,
                    modifier = Modifier.testTag("queue_draft_button")
                ) {
                    Icon(Icons.Filled.Queue, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Add to queue")
                }
            }
            if (!state.destinationsSelected) {
                Text(
                    "Select at least one destination to enable publishing.",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusAmber
                )
            }
            if (state.savedDraftId == null) {
                Text(
                    "Saving the draft first is required for queueing (the queue needs the server's draft id).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.lastPublish?.let { outcome -> PublishResultCard(outcome) }

        state.notices.lastOrNull { it.isError }?.let { notice ->
            ErrorInline(notice.message, onRetry = onOpenConsole)
        }
    }
}

@Composable
private fun DestinationRow(
    account: SocialAccount,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Column {
                Text("${account.platformDisplay} · ${account.label}", maxLines = 1)
                if (!account.isConnected) {
                    Text(
                        "Reconnect required (${account.status})",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusRose
                    )
                }
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("destination_${account.id}")
    )
}

@Composable
private fun PublishResultCard(outcome: PublishOutcome) {
    SectionCard(title = "Publishing result") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(
                Icons.Filled.CloudUpload,
                contentDescription = null,
                tint = if (outcome.anyDelivered) StatusEmerald else if (outcome.uncertain > 0) StatusAmber else StatusRose,
                modifier = Modifier.size(16.dp)
            )
            Text(outcome.summary, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text("HTTP ${outcome.httpStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        outcome.results.forEach { result ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    result.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (result.isPublished) StatusEmerald else if (result.isUncertain) StatusAmber else StatusRose,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${result.platform.ifBlank { result.accountName }} · ${result.accountName.ifBlank { result.accountId.take(8) }}",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            result.error?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            result.providerPostId?.let {
                Text("post id: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        outcome.libraryStatusError?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = StatusAmber)
        }
    }
}
