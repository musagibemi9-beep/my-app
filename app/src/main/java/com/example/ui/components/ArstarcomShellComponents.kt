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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.filled.HelpCenter
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.ReplyAll
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.example.network.CheckIndicatorState
import com.example.network.LiveProductionSnapshot
import com.example.ui.theme.ArstarBlack
import com.example.ui.theme.ArstarGold
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusRose

fun ArstarcomDestination.icon(): ImageVector = when (this) {
    ArstarcomDestination.HOME -> Icons.Filled.Dashboard
    ArstarcomDestination.CREATE -> Icons.Filled.AutoAwesome
    ArstarcomDestination.PUBLISH -> Icons.Filled.CalendarMonth
    ArstarcomDestination.ENGAGE -> Icons.Filled.Inbox
    ArstarcomDestination.CHANNELS -> Icons.Filled.Share
    ArstarcomDestination.ANALYZE -> Icons.AutoMirrored.Filled.TrendingUp
    ArstarcomDestination.ALL_TOOLS -> Icons.Filled.Build
    ArstarcomDestination.LINKEDIN_PAGES -> Icons.Filled.Business
    ArstarcomDestination.CONTENT_STUDIO -> Icons.Filled.EditNote
    ArstarcomDestination.PLAN_STUDIO -> Icons.Filled.Explore
    ArstarcomDestination.DESIGN_STUDIO -> Icons.Filled.Brush
    ArstarcomDestination.CONTENT_LIBRARY -> Icons.Filled.FolderCopy
    ArstarcomDestination.IDEA_BANK -> Icons.Filled.Lightbulb
    ArstarcomDestination.BRANDS -> Icons.Filled.Storefront
    ArstarcomDestination.BRAND_INTELLIGENCE -> Icons.Filled.Psychology
    ArstarcomDestination.CRM -> Icons.Filled.Group
    ArstarcomDestination.CRM_INSTAGRAM -> Icons.Filled.CameraAlt
    ArstarcomDestination.CRM_MESSENGER -> Icons.Filled.Forum
    ArstarcomDestination.CRM_WHATSAPP -> Icons.AutoMirrored.Filled.Chat
    ArstarcomDestination.CRM_WHATSAPP_INBOX -> Icons.Filled.MarkChatUnread
    ArstarcomDestination.COMMUNITY -> Icons.Filled.Groups
    ArstarcomDestination.SOCIAL_HISTORY -> Icons.Filled.History
    ArstarcomDestination.PUBLISHING_RECOVERY -> Icons.Filled.Shield
    ArstarcomDestination.PUBLISHING_VISIBILITY -> Icons.Filled.Visibility
    ArstarcomDestination.PUBLISHING_CERTIFICATION -> Icons.Filled.Verified
    ArstarcomDestination.YOUTUBE_ANALYTICS -> Icons.Filled.PlayCircle
    ArstarcomDestination.GROWTH -> Icons.Filled.RocketLaunch
    ArstarcomDestination.AI_AGENTS -> Icons.Filled.SmartToy
    ArstarcomDestination.PLANS -> Icons.Filled.CreditCard
    ArstarcomDestination.INTEGRATIONS -> Icons.Filled.Hub
    ArstarcomDestination.SETTINGS -> Icons.Filled.Settings
    ArstarcomDestination.AUTO_REPLIES -> Icons.AutoMirrored.Filled.ReplyAll
    ArstarcomDestination.DEVELOPER_SETTINGS -> Icons.Filled.Code
    ArstarcomDestination.ADMIN -> Icons.Filled.AdminPanelSettings
    ArstarcomDestination.ONBOARDING -> Icons.AutoMirrored.Filled.FactCheck
    ArstarcomDestination.PILOT_DEMOS -> Icons.Filled.Science
    ArstarcomDestination.LOGIN -> Icons.AutoMirrored.Filled.Login
    ArstarcomDestination.SIGNUP -> Icons.Filled.PersonAdd
    ArstarcomDestination.PHONE_AUTH -> Icons.Filled.PhoneAndroid
    ArstarcomDestination.MFA_VERIFY -> Icons.Filled.Security
    ArstarcomDestination.PUBLIC_INTEGRATIONS -> Icons.Filled.AccountTree
    ArstarcomDestination.FEATURES -> Icons.Filled.AutoFixHigh
    ArstarcomDestination.WORKFLOWS -> Icons.Filled.Description
    ArstarcomDestination.PUBLIC_IDEAS -> Icons.Filled.Lightbulb
    ArstarcomDestination.SUPPORT -> Icons.AutoMirrored.Filled.HelpCenter
    ArstarcomDestination.PRIVACY_POLICY -> Icons.Filled.Policy
    ArstarcomDestination.TERMS -> Icons.Filled.Gavel
}

@Composable
fun ArstarcomCompactTopBar(
    pageTitle: String,
    canGoBack: Boolean,
    showDirectoryShortcut: Boolean,
    isLoading: Boolean,
    loadingProgress: Int,
    backendSnapshot: BackendSnapshotState,
    onBack: () -> Unit,
    onOpenDirectory: () -> Unit,
    onRefresh: () -> Unit,
    onOpenStatus: () -> Unit,
    onOpenInBrowser: () -> Unit
) {
    val statusDotColor = when (backendSnapshot) {
        is BackendSnapshotState.Ready -> when {
            backendSnapshot.snapshot.health.isHealthy -> StatusEmerald
            backendSnapshot.snapshot.health.isDegraded -> StatusAmber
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
                            contentDescription = stringResource(R.string.cd_go_back),
                            tint = MaterialTheme.colorScheme.primary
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
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    Text(
                        text = pageTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showDirectoryShortcut) {
                    IconButton(
                        onClick = onOpenDirectory,
                        modifier = Modifier.testTag("top_bar_directory_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Apps,
                            contentDescription = stringResource(R.string.cd_open_directory),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = ArstarGold.copy(alpha = 0.25f)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(ArstarGold)
                )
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
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = ArstarBlack,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = ArstarGold,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.testTag("workspace_bottom_nav")
    ) {
        ArstarcomConfig.primaryTabs.forEach { tab ->
            NavigationBarItem(
                selected = activeDestination == tab,
                onClick = { onSelectDestination(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label) },
                label = {
                    Text(
                        text = tab.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                colors = itemColors,
                modifier = Modifier.testTag("nav_tab_${tab.id}")
            )
        }
        NavigationBarItem(
            selected = !activeDestination.isPrimaryTab,
            onClick = onOpenModules,
            icon = { Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.nav_more)) },
            label = { Text(stringResource(R.string.nav_more), maxLines = 1) },
            colors = itemColors,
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
    val railColors = NavigationRailItemDefaults.colors(
        selectedIconColor = ArstarBlack,
        selectedTextColor = MaterialTheme.colorScheme.primary,
        indicatorColor = ArstarGold,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    )

    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("workspace_nav_rail")
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        ArstarcomConfig.primaryTabs.forEach { tab ->
            NavigationRailItem(
                selected = activeDestination == tab,
                onClick = { onSelectDestination(tab) },
                icon = { Icon(tab.icon(), contentDescription = tab.label) },
                label = { Text(tab.shortLabel, maxLines = 1) },
                colors = railColors,
                modifier = Modifier.testTag("rail_tab_${tab.id}")
            )
        }
        NavigationRailItem(
            selected = !activeDestination.isPrimaryTab,
            onClick = onOpenModules,
            icon = { Icon(Icons.Filled.Apps, contentDescription = stringResource(R.string.nav_more)) },
            label = { Text(stringResource(R.string.nav_more), maxLines = 1) },
            colors = railColors,
            modifier = Modifier.testTag("rail_tab_more")
        )
    }
}

@Composable
fun SystemBrowserAuthBanner(
    providerLabel: String,
    onDismiss: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("system_browser_auth_banner")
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
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.system_browser_auth_banner, providerLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("dismiss_system_browser_banner")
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
fun SharedMediaConsentBanner(
    count: Int,
    consentGranted: Boolean,
    onApprove: () -> Unit,
    onDiscard: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_media_consent_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AttachFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shared_media_consent_title, count),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (consentGranted) {
                            stringResource(R.string.shared_media_consent_approved)
                        } else {
                            stringResource(R.string.shared_media_consent_pending)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!consentGranted) {
                    Button(
                        onClick = onApprove,
                        modifier = Modifier.testTag("approve_shared_media_button")
                    ) {
                        Text(stringResource(R.string.action_approve_attach))
                    }
                }
                OutlinedButton(
                    onClick = onDiscard,
                    modifier = Modifier.testTag("discard_shared_media_button")
                ) {
                    Text(stringResource(R.string.action_discard))
                }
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
    searchQuery: String,
    onSearchQueryChanged: (String) -> Unit,
    onSelectDestination: (ArstarcomDestination) -> Unit,
    onOpenStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sections = remember(searchQuery) {
        ArstarcomConfig.groupedDirectoryModules(searchQuery)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("modules_launcher_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ARSTARCOM Directory",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Synced routes (${ArstarcomConfig.GITHUB_SYNC_COMMIT.take(10)}) · ${ArstarcomConfig.SYNCED_GITHUB_PAGE_COUNT} pages",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChanged,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.modules_search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(
                            onClick = { onSearchQueryChanged("") },
                            modifier = Modifier.testTag("modules_search_clear")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("modules_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            if (sections.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.modules_empty_state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 100.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .testTag("modules_grid")
                ) {
                    sections.forEach { section ->
                        item(
                            key = "header_${section.category.name}",
                            span = { GridItemSpan(maxLineSpan) }
                        ) {
                            Text(
                                text = section.category.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                            )
                        }

                        items(section.items, key = { it.id }) { dest ->
                            val selected = activeDestination == dest
                            Card(
                                onClick = { onSelectDestination(dest) },
                                shape = MaterialTheme.shapes.small,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (selected) ArstarGold else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("module_tile_${dest.id}")
                            ) {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(68.dp)
                                            .background(if (selected) ArstarGold else MaterialTheme.colorScheme.primary)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 6.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = dest.icon(),
                                            contentDescription = dest.label,
                                            tint = if (selected) ArstarBlack else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(21.dp)
                                        )
                                        Text(
                                            text = dest.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) ArstarBlack else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold,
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
                Column {
                    Text(
                        text = "Live Production Health",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Route map baseline: ${ArstarcomConfig.GITHUB_SYNC_COMMIT.take(10)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("status_refresh_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh status")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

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
    val overallColor = when {
        health.isHealthy -> StatusEmerald
        health.isDegraded -> StatusAmber
        else -> StatusRose
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!health.isHealthy) {
            item {
                Card(
                    shape = MaterialTheme.shapes.small,
                    colors = CardDefaults.cardColors(
                        containerColor = overallColor.copy(alpha = 0.14f)
                    ),
                    border = BorderStroke(1.dp, overallColor.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("health_degraded_warning_card")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = "Degraded health warning",
                            tint = overallColor
                        )
                        Text(
                            text = if (health.isDegraded) {
                                stringResource(R.string.health_degraded_warning)
                            } else {
                                "Production reported status: ${health.status.uppercase()}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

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
                        val latencyText = health.responseTimeMs?.let { " · Latency: ${it}ms" }.orEmpty()
                        Text(
                            text = "Live Commit: ${health.commit.take(10)}$latencyText",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!health.checkedAt.isNullOrBlank()) {
                        Text(
                            text = "Checked at: ${health.checkedAt}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    health.incidents?.let { inc ->
                        Text(
                            text = "Open incidents: ${inc.open} (critical ${inc.critical}, error ${inc.error}, warn ${inc.warning})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Text("Subsystem Diagnostics", style = MaterialTheme.typography.labelLarge)
        }

        val checks = health.checks
        if (checks == null) {
            item {
                Card(
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("health_diagnostics_unavailable_card")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Unavailable diagnostics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.health_unavailable_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                Card(shape = MaterialTheme.shapes.small) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        checks.asThreeStateList().forEach { (name, indicator) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, style = MaterialTheme.typography.bodySmall)
                                when (indicator) {
                                    CheckIndicatorState.PASSING -> Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Passing",
                                        tint = StatusEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    CheckIndicatorState.FAILING -> Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = "Failing",
                                        tint = StatusRose,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    CheckIndicatorState.UNAVAILABLE -> StatusPill(
                                        text = "UNAVAILABLE",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val workers = health.workers
        if (!workers.isNullOrEmpty()) {
            item {
                Text("Background Automation Workers", style = MaterialTheme.typography.labelLarge)
            }
            item {
                Card(shape = MaterialTheme.shapes.small) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        workers.forEach { worker ->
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
                                    color = when (worker.ok) {
                                        true -> StatusEmerald
                                        false -> StatusRose
                                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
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
