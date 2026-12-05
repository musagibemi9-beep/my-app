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
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.ui.ErrorInline
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard
import com.example.ui.theme.StatusEmerald

/**
 * Publishing queue control.
 *
 * `queue-settings` and `queue-next` are **session** routes: they authenticate
 * with the Supabase SSR cookie, reject other origins, and enforce workspace
 * role + MFA step-up server-side. The screen therefore reads the real config
 * through the shared cookie session and shows the server's own message when the
 * session is absent, instead of inventing a local queue.
 */
@Composable
fun QueueScreen(
    state: NativeUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenConsole: () -> Unit,
    onLoadDraftIntoComposer: () -> Unit
) {
    val config = state.queueConfig
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("queue_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.queueError != null) {
            SectionCard {
                ErrorInline(state.queueError, onRetry = onRefresh)
                Text(
                    "Queue management runs through your signed-in web session, where workspace role and " +
                        "two-factor requirements are enforced.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onOpenConsole, modifier = Modifier.testTag("queue_open_console")) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Open console to sign in")
                }
            }
        }

        SectionCard(title = "Evergreen autopilot") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            config == null -> "Unavailable"
                            config.evergreenEnabled -> "Enabled"
                            else -> "Disabled"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Re-queues approved posts on a rolling cadence.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("queue_refresh")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload queue settings", modifier = Modifier.size(18.dp))
                }
                Switch(
                    checked = config?.evergreenEnabled == true,
                    onCheckedChange = onToggleEnabled,
                    enabled = config != null,
                    modifier = Modifier.testTag("queue_enabled_switch")
                )
            }
            config?.let { cfg ->
                Text(
                    "Cooldown: ${cfg.evergreenCooldownDays} days · timezone ${cfg.timezone}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Slots: ${cfg.slotTimes.joinToString(", ").ifBlank { "none configured" }}",
                    style = MaterialTheme.typography.labelSmall
                )
                if (cfg.defaultAccountIds.isNotEmpty()) {
                    Text(
                        "${cfg.defaultAccountIds.size} default destination(s) configured",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.size(2.dp))
                Text("Upcoming slots", style = MaterialTheme.typography.labelLarge)
                if (cfg.nextSlots.isEmpty()) {
                    Text("No free slots in the current window.", style = MaterialTheme.typography.bodySmall)
                } else {
                    cfg.nextSlots.take(4).forEach { slot ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Schedule, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(14.dp))
                            Text(slot, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        SectionCard(title = "Queue the saved draft") {
            Text(
                if (state.savedDraftId != null) {
                    "Draft ${state.savedDraftId.take(8)}… with ${state.selectedDestinationIds.size} destination(s) selected."
                } else {
                    "No saved draft. Compose and save one first — the queue needs the server's draft id."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onLoadDraftIntoComposer,
                modifier = Modifier.fillMaxWidth().testTag("queue_open_composer")
            ) { Text(if (state.savedDraftId == null) "Open composer" else "Review draft & destinations") }
        }

        if (state.notices.lastOrNull { it.isError } != null) {
            SectionCard {
                ErrorInline(state.notices.last { it.isError }.message)
            }
        }
    }
}

internal fun intervalLabel(minutes: Int): String = when {
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes}m"
}
