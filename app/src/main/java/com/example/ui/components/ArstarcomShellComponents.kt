package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.config.ArstarcomConfig
import com.example.config.ArstarcomDestination
import com.example.network.BackendSnapshotState
import com.example.network.LiveProductionSnapshot
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose

fun ArstarcomDestination.icon(): ImageVector = when (this) {
    ArstarcomDestination.HOME -> Icons.Filled.Dashboard
    ArstarcomDestination.CREATE -> Icons.Filled.AutoAwesome
    ArstarcomDestination.CALENDAR -> Icons.Filled.CalendarMonth
    ArstarcomDestination.BRANDS -> Icons.Filled.Storefront
    ArstarcomDestination.CONTENT -> Icons.Filled.FolderCopy
    ArstarcomDestination.DESIGN_STUDIO -> Icons.Filled.Brush
    ArstarcomDestination.IDEAS -> Icons.Filled.Lightbulb
    ArstarcomDestination.SOCIAL_ACCOUNTS -> Icons.Filled.Share
    ArstarcomDestination.CRM -> Icons.Filled.Group
    ArstarcomDestination.ANALYTICS -> Icons.AutoMirrored.Filled.TrendingUp
    ArstarcomDestination.INTEGRATIONS -> Icons.Filled.Hub
    ArstarcomDestination.SETTINGS -> Icons.Filled.Settings
    ArstarcomDestination.ADMIN -> Icons.Filled.AdminPanelSettings
    ArstarcomDestination.LOGIN -> Icons.AutoMirrored.Filled.Login
    ArstarcomDestination.PHONE_AUTH -> Icons.Filled.PhoneAndroid
}

@Composable
fun ArstarcomCompactTopBar(
    pageTitle: String,
    canGoBack: Boolean,
    isLoading: Boolean,
    loadingProgress: Int,
    backendSnapshot: BackendSnapshotState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenInBrowser: () -> Unit
) {
    val statusDotColor = when (backendSnapshot) {
        is BackendSnapshotState.Ready -> when (backendSnapshot.snapshot.health.status.lowercase()) {
            "ok", "healthy" -> StatusEmerald
            "degraded" -> StatusAmber
            else -> StatusRose
        }
        is BackendSnapshotState.Error -> StatusRose
        BackendSnapshotState.Loading, BackendSnapshotState.Idle -> MaterialTheme.colorScheme.outline
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canGoBack) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("top_bar_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_go_back)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(6.dp))
                }

                Image(
                    painter = painterResource(id = R.drawable.arstarcom_logo),
                    contentDescription = stringResource(R.string.cd_brand_logo),
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                )

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ARSTARCOM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onOpenStatus,
                    modifier = Modifier.testTag("top_bar_status_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Hub,
                            contentDescription = stringResource(R.string.cd_system_status),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                    }
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("top_bar_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.cd_refresh_page),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onOpenInBrowser,
                    modifier = Modifier.testTag("top_bar_open_browser_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.cd_open_in_browser),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isLoading && loadingProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadingProgress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
fun ArstarcomBottomNavigationBar(
    activeDestination: ArstarcomDestination,
    onSelectDestination: (ArstarcomDestination) -> Unit,
    onOpenModules: () -> Unit
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        ArstarcomConfig.primaryTabs.forEach { tab ->
            val selected = activeDestination == tab
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectDestination(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label) },
                label = {
                    Text(
                        text = tab.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("nav_tab_${tab.id}")
            )
        }
        val isDrawerModuleActive = !activeDestination.isPrimaryTab
        NavigationBarItem(
            selected = isDrawerModuleActive,
            onClick = onOpenModules,
            icon = { Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.nav_more)) },
            label = { Text(stringResource(R.string.nav_more), maxLines = 1) },
            modifier = Modifier.testTag("nav_tab_more")
        )
    }
}

@Composable
fun ArstarcomNavigationRail(
    activeDestination: ArstarcomDestination,
    onSelectDestination: (ArstarcomDestination) -> Unit,
    onOpenModules: () -> Unit
) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Spacer(modifier = Modifier.height(8.dp))
        ArstarcomConfig.primaryTabs.forEach { tab ->
            NavigationRailItem(
                selected = activeDestination == tab,
                onClick = { onSelectDestination(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label) },
                label = { Text(tab.shortLabel, maxLines = 1) },
                modifier = Modifier.testTag("rail_tab_${tab.id}")
            )
        }
        NavigationRailItem(
            selected = !activeDestination.isPrimaryTab,
            onClick = onOpenModules,
            icon = { Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.nav_more)) },
            label = { Text(stringResource(R.string.nav_more), maxLines = 1) },
            modifier = Modifier.testTag("rail_tab_more")
        )
    }
}

@Composable
fun GoogleOAuthNoticeBanner(
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("google_oauth_notice_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.google_oauth_banner),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss notice",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun OfflineRecoveryOverlay(
    errorMessage: String,
    currentUrl: String,
    onRetry: () -> Unit,
    onOpenInBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.testTag("offline_recovery_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.arstarcom_logo),
                contentDescription = stringResource(R.string.cd_brand_logo),
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.height(16.dp))
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = StatusRose,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.offline_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.offline_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "$errorMessage ($currentUrl)",
                style = MaterialTheme.typography.labelSmall,
                color = StatusRose,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.testTag("offline_retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_retry))
                }
                OutlinedButton(
                    onClick = onOpenInBrowser,
                    modifier = Modifier.testTag("offline_browser_button")
                ) {
                    Text(stringResource(R.string.action_open_browser))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModulesLauncherSheet(
    activeDestination: ArstarcomDestination,
    onSelectDestination: (ArstarcomDestination) -> Unit,
    onOpenStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("modules_launcher_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ARSTARCOM Modules", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = {
                        onDismiss()
                        onOpenStatus()
                    },
                    modifier = Modifier.testTag("modules_open_status_button")
                ) {
                    Text("Live Status")
                }
            }
            Text(
                text = "All routes connect directly to live production (${ArstarcomConfig.baseUrl})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                modifier = Modifier
                    .height(340.dp)
                    .testTag("modules_grid")
            ) {
                items(ArstarcomConfig.drawerModules, key = { it.id }) { dest ->
                    val selected = activeDestination == dest
                    Card(
                        onClick = { onSelectDestination(dest) },
                        shape = MaterialTheme.shapes.small,
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("module_tile_${dest.id}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = dest.icon(),
                                contentDescription = dest.label,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = dest.shortLabel,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductionStatusSheet(
    state: BackendSnapshotState,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("production_status_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live Production Health", style = MaterialTheme.typography.titleMedium)
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("status_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh status")
                }
            }

            when (state) {
                BackendSnapshotState.Idle, BackendSnapshotState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                is BackendSnapshotState.Error -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusRose)
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                is BackendSnapshotState.Ready -> {
                    SnapshotDetails(snapshot = state.snapshot)
                }
            }
        }
    }
}

@Composable
private fun SnapshotDetails(snapshot: LiveProductionSnapshot) {
    val health = snapshot.health
    val overallColor = when (health.status.lowercase()) {
        "ok", "healthy" -> StatusEmerald
        "degraded" -> StatusAmber
        else -> StatusRose
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, overallColor.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${health.service.uppercase()} (${health.environment})",
                            style = MaterialTheme.typography.titleSmall
                        )
                        StatusPill(text = health.status.uppercase(), color = overallColor)
                    }
                    Text(
                        text = "Endpoint: ${snapshot.baseUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (health.commit.isNotBlank()) {
                        Text(
                            text = "Commit: ${health.commit.take(10)} · Latency: ${health.responseTimeMs ?: 0}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "Open incidents: ${health.incidents.open} (critical ${health.incidents.critical}, error ${health.incidents.error}, warn ${health.incidents.warning})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Text("Core Platform Checks", style = MaterialTheme.typography.labelLarge)
        }

        item {
            Card(shape = MaterialTheme.shapes.small) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    health.checks.asNamedList().forEach { (name, ok) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(name, style = MaterialTheme.typography.bodySmall)
                            Icon(
                                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                contentDescription = if (ok) "OK" else "Failing",
                                tint = if (ok) StatusEmerald else StatusRose,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        if (health.workers.isNotEmpty()) {
            item {
                Text("Background Automation Workers", style = MaterialTheme.typography.labelLarge)
            }
            item {
                Card(shape = MaterialTheme.shapes.small) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        health.workers.forEach { worker ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(worker.key, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    val durationLabel = worker.lastDurationMs?.let { "${it}ms" } ?: "—"
                                    Text(
                                        text = "Last run duration: $durationLabel",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = worker.status.uppercase(),
                                    color = if (worker.ok) StatusEmerald else StatusRose
                                )
                            }
                        }
                    }
                }
            }
        }

        snapshot.mcp?.let { mcp ->
            item {
                Card(shape = MaterialTheme.shapes.small) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("MCP Server (${mcp.endpoint})", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Protocol ${mcp.protocol} · ${mcp.transport}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = mcp.status.uppercase(),
                            color = if (mcp.status.equals("ready", true)) StatusEmerald else StatusAmber
                        )
                    }
                }
            }
        }

        snapshot.oauth?.let { oauth ->
            item {
                Card(shape = MaterialTheme.shapes.small) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("OAuth 2.0 / PKCE Discovery", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Issuer: ${oauth.issuer}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Scopes: ${oauth.scopesSupported.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
