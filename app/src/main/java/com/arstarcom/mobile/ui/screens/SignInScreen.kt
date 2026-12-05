package com.arstarcom.mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arstarcom.mobile.ui.NativeUiState
import com.example.ui.theme.ArstarNavy

/**
 * Real sign-in: launches the production OAuth 2.1 + PKCE consent screen in Chrome
 * Custom Tabs and returns through the `arstarcom://oauth/callback` deep link.
 * There is no fake login form and no local account store.
 */
@Composable
fun SignInScreen(
    state: NativeUiState,
    onSignIn: () -> Unit,
    onOpenWebConsole: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(ArstarNavy),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("ARSTARCOM", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Text(
            "All-in-One Social Studio",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))

        Text(
            "Sign in with your ARSTARCOM account to manage brands, content and publishing from this device.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = onSignIn,
            enabled = !state.isAuthorizing,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("native_sign_in_button")
        ) {
            if (state.isAuthorizing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Sign in securely")
            }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onOpenWebConsole,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("native_web_console_button")
        ) {
            Icon(Icons.Filled.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Browse arstarcom.vercel.app")
        }

        Spacer(Modifier.height(24.dp))
        SecurityNote()

        state.notices.lastOrNull { it.isError }?.let { notice ->
            Spacer(Modifier.height(16.dp))
            Text(
                text = notice.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("native_sign_in_error")
            )
        }
    }
}

@Composable
private fun SecurityNote() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(
            "OAuth 2.1 authorization code flow with PKCE (S256)",
            "Tokens sealed with the Android Keystore",
            "No passwords are ever stored on this device"
        ).forEach { line ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("•", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(6.dp))
                Text(
                    line,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
