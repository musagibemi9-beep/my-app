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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.ui.NativeUiState
import com.arstarcom.mobile.ui.SectionCard
import com.example.ui.theme.StatusEmerald

@Composable
fun AccountScreen(
    state: NativeUiState,
    onSignOut: () -> Unit,
    onReauthorize: () -> Unit,
    onOpenWebConsole: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp)
            .testTag("account_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(title = "Session") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CloudDone, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Column {
                    Text(
                        state.profile?.workspaces?.firstOrNull()?.name ?: "ARSTARCOM workspace",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Signed in with an ARSTARCOM OAuth grant",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (state.sessionExpiresAtEpochMs != null) {
                Text(
                    "Access token valid until ${formatSchedule(state.sessionExpiresAtEpochMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Base URL: ${state.baseUrl}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(title = "Granted scopes") {
            if (state.grantedScopes.isEmpty()) {
                Text("No scopes reported by the token.", style = MaterialTheme.typography.bodySmall)
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.grantedScopes.forEach { scope ->
                        AssistChip(
                            onClick = {},
                            label = { Text(scope.removePrefix("brandmind:")) },
                            leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            modifier = Modifier.testTag("scope_chip_$scope")
                        )
                    }
                }
                if (!state.canPublish) {
                    Text(
                        "Publishing scope not granted. Re-authorize to enable publish, retry and queue controls.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedButton(
                onClick = onReauthorize,
                modifier = Modifier.testTag("account_reauthorize")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Re-authorize")
            }
        }

        SectionCard(title = "Brands") {
            if (state.brands.isEmpty()) {
                Text("No brands returned for this account.", style = MaterialTheme.typography.bodySmall)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.brands.forEach { brand ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Badge, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(8.dp))
                            Column {
                                Text(brand.name, style = MaterialTheme.typography.bodySmall)
                                val meta = listOfNotNull(
                                    brand.status.takeIf { it.isNotBlank() && !it.equals("active", true) },
                                    brand.role.takeIf { it.isNotBlank() },
                                    brand.websiteUrl.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionCard(title = "Platform modules") {
            Text(
                "Design Studio, Brand Brain, CRM, Analytics and Integrations run in the ARSTARCOM web console.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onOpenWebConsole,
                modifier = Modifier.testTag("account_open_web_console")
            ) {
                Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Open web console")
            }
        }

        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().testTag("account_sign_out")
        ) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.size(6.dp))
            Text("Sign out")
        }
    }
}
