package com.arstarcom.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arstarcom.mobile.ui.screens.AccountScreen
import com.arstarcom.mobile.ui.screens.DashboardScreen
import com.arstarcom.mobile.ui.screens.LibraryScreen
import com.arstarcom.mobile.ui.screens.PublishScreen
import com.arstarcom.mobile.ui.screens.QueueScreen
import com.arstarcom.mobile.ui.screens.SignInScreen
import com.example.ui.theme.ArstarNavy
import com.example.ui.theme.StatusRose

/**
 * Native ARSTARCOM application shell.
 *
 * Compact 5-destination icon-first navigation (Material 3 adaptive: bottom bar on
 * phones, rail on tablets/foldables), a status dot bound to the live workspace
 * session, and real screens backed by [ArstarcomNativeViewModel]. The WebView
 * console remains reachable for platform-only modules, but nothing on these
 * screens is simulated.
 */
@Composable
fun ArstarcomNativeApp(
    viewModel: ArstarcomNativeViewModel,
    onOpenWebConsole: () -> Unit,
    onLaunchSignIn: (String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.notices.lastOrNull()?.id) {
        state.notices.lastOrNull()?.let { notice -> snackbarHostState.showSnackbar(notice.message) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                NativeTopBar(
                    state = state,
                    onRefresh = viewModel::refreshAll,
                    onOpenWebConsole = onOpenWebConsole
                )
            },
            bottomBar = {
                if (!useRail) {
                    NativeBottomBar(active = state.tab, onSelect = viewModel::selectTab)
                }
            },
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    val latest = state.notices.lastOrNull()
                    Snackbar(
                        containerColor = if (latest?.isError == true) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.inverseSurface
                        },
                        modifier = Modifier.testTag("native_notice")
                    ) {
                        Column {
                            Text(
                                data.visuals.message,
                                color = if (latest?.isError == true) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.inverseOnSurface
                                }
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                latest?.actions?.forEach { action ->
                                    TextButton(
                                        onClick = {
                                            viewModel.dismissNotice(latest.id)
                                            when (action.kind) {
                                                NoticeActionKind.REAUTHORIZE ->
                                                    viewModel.reauthorize(onLaunchSignIn)
                                                NoticeActionKind.SIGN_IN ->
                                                    viewModel.beginSignIn(onLaunchSignIn)
                                                NoticeActionKind.OPEN_CONSOLE -> onOpenWebConsole()
                                                NoticeActionKind.RETRY -> viewModel.refreshAll()
                                                NoticeActionKind.DISMISS -> Unit
                                            }
                                        },
                                        modifier = Modifier.testTag("notice_action_${action.kind.name.lowercase()}")
                                    ) {
                                        Text(action.label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (useRail) {
                    NativeRail(active = state.tab, onSelect = viewModel::selectTab)
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (!state.isSignedIn) {
                        SignInScreen(
                            state = state,
                            onSignIn = { viewModel.beginSignIn(onLaunchSignIn) },
                            onOpenWebConsole = onOpenWebConsole
                        )
                    } else {
                        when (state.tab) {
                            NativeTab.DASHBOARD -> DashboardScreen(
                                state = state,
                                onSelectBrand = viewModel::selectBrand,
                                onOpenLibrary = { viewModel.selectTab(NativeTab.LIBRARY) },
                                onOpenQueue = { viewModel.selectTab(NativeTab.QUEUE) },
                                onRefresh = viewModel::refreshAll
                            )
                            NativeTab.LIBRARY -> LibraryScreen(
                                state = state,
                                onFilter = viewModel::filterContent,
                                onEditDraft = viewModel::loadDraftIntoComposer
                            )
                            NativeTab.PUBLISH -> PublishScreen(
                                state = state,
                                onUpdateTitle = viewModel::updateDraftTitle,
                                onUpdateCaption = viewModel::updateDraftCaption,
                                onUpdateHashtags = viewModel::updateDraftHashtags,
                                onUpdateMediaUrls = viewModel::updateDraftMediaUrls,
                                onToggleDestination = viewModel::toggleDestination,
                                onSaveDraft = viewModel::saveDraft,
                                onPublishNow = viewModel::publishNow,
                                onQueueDraft = viewModel::queueSavedDraft,
                                onReauthorize = { viewModel.reauthorize(onLaunchSignIn) },
                                onOpenConsole = onOpenWebConsole
                            )
                            NativeTab.QUEUE -> QueueScreen(
                                state = state,
                                onToggleEnabled = viewModel::setEvergreenEnabled,
                                onRefresh = viewModel::loadQueueSettings,
                                onOpenConsole = onOpenWebConsole,
                                onLoadDraftIntoComposer = { viewModel.selectTab(NativeTab.PUBLISH) }
                            )
                            NativeTab.ACCOUNT -> AccountScreen(
                                state = state,
                                onSignOut = viewModel::signOut,
                                onReauthorize = { viewModel.reauthorize(onLaunchSignIn) },
                                onOpenWebConsole = onOpenWebConsole
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeTopBar(
    state: NativeUiState,
    onRefresh: () -> Unit,
    onOpenWebConsole: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(ArstarNavy),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ARSTARCOM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = state.selectedBrand?.name ?: state.tab.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.isAuthorizing || state.isRefreshing -> MaterialTheme.colorScheme.tertiary
                                state.isSignedIn -> Color(0xFF10B981)
                                else -> MaterialTheme.colorScheme.outline
                            }
                        )
                        .testTag("native_status_dot")
                )
                IconButton(onClick = onRefresh, enabled = state.isSignedIn, modifier = Modifier.testTag("native_refresh")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh workspace")
                }
                IconButton(onClick = onOpenWebConsole, modifier = Modifier.testTag("native_web_console")) {
                    Icon(Icons.Filled.Language, contentDescription = "Open full web console")
                }
            }
            if (state.isRefreshing || state.isAuthorizing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
    }
}

private val NativeTab.label: String
    get() = when (this) {
        NativeTab.DASHBOARD -> "Workspace"
        NativeTab.LIBRARY -> "Content library"
        NativeTab.PUBLISH -> "Create & publish"
        NativeTab.QUEUE -> "Publishing queue"
        NativeTab.ACCOUNT -> "Account"
    }

private val NativeTab.icon: ImageVector
    get() = when (this) {
        NativeTab.DASHBOARD -> Icons.Filled.Dashboard
        NativeTab.LIBRARY -> Icons.Filled.FolderCopy
        NativeTab.PUBLISH -> Icons.Filled.PlayArrow
        NativeTab.QUEUE -> Icons.Filled.Schedule
        NativeTab.ACCOUNT -> Icons.Filled.AccountCircle
    }

@Composable
private fun NativeBottomBar(active: NativeTab, onSelect: (NativeTab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        NativeTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = active == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label.substringBefore(' '), maxLines = 1) },
                modifier = Modifier.testTag("native_tab_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun NativeRail(active: NativeTab, onSelect: (NativeTab) -> Unit) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        Spacer(Modifier.height(8.dp))
        NativeTab.entries.forEach { tab ->
            NavigationRailItem(
                selected = active == tab,
                onClick = { onSelect(tab) },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label.substringBefore(' ')) },
                modifier = Modifier.testTag("native_rail_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
internal fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            content()
        }
    }
}

@Composable
internal fun ErrorInline(message: String, onRetry: (() -> Unit)? = null) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusRose, modifier = Modifier.size(18.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
    }
}

@Composable
internal fun EmptyState(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun LoadingRow(label: String = "Loading from ARSTARCOM…") {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun PrimaryAction(text: String, enabled: Boolean = true, tag: String, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.testTag(tag)) { Text(text) }
}
