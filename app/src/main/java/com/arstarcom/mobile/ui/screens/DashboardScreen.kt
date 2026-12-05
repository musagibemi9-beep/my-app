package com.arstarcom.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.data.SocialAccount
import com.arstarcom.mobile.ui.EmptyState
import com.arstarcom.mobile.ui.ErrorInline
import com.arstarcom.mobile.ui.LoadingRow
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun DashboardScreen(
    state: NativeUiState,
    onSelectBrand: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenQueue: () -> Unit,
    onRefresh: () -> Unit
) {
    if (state.isRefreshing && state.snapshot == null) {
        LoadingRow("Loading your ARSTARCOM workspace…")
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
            .testTag("dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = 24.dp)
    ) {
        state.profile?.let { profile ->
            item {
                SectionCard(title = "Workspace") {
                    Text(
                        profile.workspaces.firstOrNull()?.name?.ifBlank { null } ?: "ARSTARCOM workspace",
                        style = MaterialTheme.typography.titleMedium
                    )
                    val firstWorkspace = profile.workspaces.firstOrNull()
                    val subtitle = listOfNotNull(
                        firstWorkspace?.role?.takeIf { it.isNotBlank() }?.let { "Role: $it" },
                        profile.selectableBrands.size.takeIf { it > 0 }?.let { "$it brand${if (it == 1) "" else "s"}" },
                        profile.brands.size.takeIf { it > profile.selectableBrands.size }
                            ?.let { "${profile.brands.size - profile.selectableBrands.size} archived" }
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (state.brands.size > 1) {
            item {
                Text("Brands", style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.brands, key = { it.id }) { brand ->
                        FilterChip(
                            selected = brand.id == state.selectedBrandId,
                            onClick = { onSelectBrand(brand.id) },
                            label = { Text(brand.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = { Icon(Icons.Filled.Storefront, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("brand_chip_${brand.id}")
                        )
                    }
                }
            }
        }

        item {
            val snapshot = state.snapshot
            if (snapshot != null && "content" !in snapshot.sectionErrors) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile("Scheduled", snapshot.scheduledCount, Icons.Filled.Schedule, StatusAmber, Modifier.weight(1f))
                    MetricTile("Published", snapshot.publishedCount, Icons.Filled.CheckCircle, StatusEmerald, Modifier.weight(1f))
                }
            }
        }

        item {
            val snapshot = state.snapshot
            if (snapshot != null && "content" !in snapshot.sectionErrors) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    MetricTile("Drafts", snapshot.draftCount, Icons.Filled.FolderCopy, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    MetricTile("Failed", snapshot.failedCount, Icons.Filled.ErrorOutline, StatusRose, Modifier.weight(1f))
                }
            }
        }

        item {
            SectionCard(title = "Connected channels") {
                val accounts = state.snapshot?.accounts.orEmpty()
                val error = state.snapshot?.sectionErrors?.get("accounts")
                if (error != null) {
                    ErrorInline(error, onRetry = onRefresh)
                } else if (accounts.isEmpty()) {
                    Text(
                        "No social channels connected for this brand yet. Connect them in the web console → Social Channels.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        accounts.take(8).forEach { account -> ChannelRow(account) }
                    }
                }
            }
        }

        item {
            SectionCard(title = "Next up in the calendar") {
                val entries = state.snapshot?.calendar.orEmpty().filter { it.scheduledAtEpochMs != null }
                val error = state.snapshot?.sectionErrors?.get("calendar")
                if (error != null) {
                    ErrorInline(error, onRetry = onRefresh)
                } else if (entries.isEmpty()) {
                    Text(
                        "Nothing scheduled in the next 30 days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        entries.take(5).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    entry.title.ifBlank { entry.platform.ifBlank { "Scheduled post" } },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    formatSchedule(entry.scheduledAtEpochMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = onOpenLibrary,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.weight(1f).testTag("dashboard_open_library")
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.FolderCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Library", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Surface(
                    onClick = onOpenQueue,
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.weight(1f).testTag("dashboard_open_queue")
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Queue", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        state.snapshot?.sectionErrors?.get("content")?.let { error ->
            item { ErrorInline("Content unavailable: $error", onRetry = onRefresh) }
        }
        state.notices.lastOrNull { it.isError }?.let { notice ->
            item { ErrorInline(notice.message, onRetry = onRefresh) }
        }

        if (state.isEmptyWorkspace) {
            item { EmptyState("This brand has no content yet. Create your first draft in the Create & publish tab.") }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: Int, icon: ImageVector, accent: Color, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Text(value.toString(), style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChannelRow(account: SocialAccount) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (account.isConnected) StatusEmerald else StatusRose)
        )
        Spacer(Modifier.size(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(account.platformDisplay, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            if (account.label.isNotBlank() && account.username.isNotBlank()) {
                Text(
                    "@" + account.username.removePrefix("@"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            if (account.isConnected) "Connected" else "Attention",
            style = MaterialTheme.typography.labelSmall,
            color = if (account.isConnected) StatusEmerald else StatusRose
        )
    }
}

private val scheduleFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.systemDefault())

internal fun formatSchedule(epochMs: Long?): String {
    if (epochMs == null) return "Unscheduled"
    return runCatching { scheduleFormatter.format(Instant.ofEpochMilli(epochMs)) }.getOrDefault("—")
}

internal fun statusColor(status: String): Color = when (status.lowercase()) {
    "published" -> StatusEmerald
    "scheduled", "approved", "processing", "queued" -> StatusAmber
    "failed", "error" -> StatusRose
    else -> Color(0xFF6500D4)
}
