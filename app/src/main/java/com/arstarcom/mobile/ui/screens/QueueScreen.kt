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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.data.QueueSettings
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard

/**
 * Evergreen publishing queue control. Toggling or changing the cadence performs
 * a real write to `/api/publishing/queue-settings`; the server declares whether
 * autopilot is available for the caller's plan.
 */
@Composable
fun QueueScreen(
    state: NativeUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onSetInterval: (Int) -> Unit,
    onRunQueueNext: () -> Unit,
    onRefresh: () -> Unit
) {
    val settings = state.queueSettings
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("queue_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(title = "Evergreen autopilot") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (settings?.enabled == true) "Enabled" else "Disabled",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "Automatically publishes the next approved item on your cadence.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings?.enabled == true,
                    onCheckedChange = onToggleEnabled,
                    enabled = state.canPublish,
                    modifier = Modifier.testTag("queue_enabled_switch")
                )
            }
            if (settings?.nextRunAtEpochMs != null) {
                Text(
                    "Next run: ${formatSchedule(settings.nextRunAtEpochMs)}",
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cadence", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRefresh, modifier = Modifier.testTag("queue_refresh")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Reload queue settings", modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60, 120, 240).forEach { minutes ->
                    AssistChip(
                        onClick = { onSetInterval(minutes) },
                        label = { Text(intervalLabel(minutes)) },
                        modifier = Modifier.testTag("queue_interval_$minutes"),
                        enabled = state.canPublish
                    )
                }
            }
            if (settings == null) {
                Text(
                    "Queue settings have not been loaded yet. Open this tab with a signed-in session.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionCard(title = "Manual release") {
            Text(
                "Immediately ask the publishing engine to release the next queued item for this brand.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(2.dp))
            Button(
                onClick = onRunQueueNext,
                enabled = state.canPublish,
                modifier = Modifier.testTag("queue_next_button")
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Release next item now")
            }
        }

        RequiredScopeNote(state.canPublish)
    }
}

@Composable
private fun RequiredScopeNote(canPublish: Boolean) {
    if (canPublish) return
    SectionCard {
        Text("Queue control requires the brandmind:publish scope.", style = MaterialTheme.typography.bodySmall)
        Text(
            "Re-authorize from the Create & publish tab to grant it.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun intervalLabel(minutes: Int): String = when {
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes}m"
}

@Suppress("unused")
private fun QueueSettings.displayInterval(): String = intervalLabel(intervalMinutes)
