package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.ArstarcomShellApp
import com.example.ui.ArstarcomShellViewModel
import com.example.ui.theme.ArstarcomTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ArstarcomShellViewModel by viewModels {
        ArstarcomShellViewModel.factory()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            ArstarcomTheme {
                ArstarcomShellApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val targetUrl = intent.data?.toString()
                if (!targetUrl.isNullOrBlank()) {
                    viewModel.openVerifiedAppLink(targetUrl)
                }
            }

            Intent.ACTION_SEND -> {
                val mime = intent.type.orEmpty()
                when {
                    mime == "text/plain" -> {
                        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                        if (!sharedText.isNullOrBlank()) {
                            viewModel.loadExternalSharedText(sharedText)
                        }
                    }

                    mime.startsWith("image/") || mime.startsWith("video/") -> {
                        val uri = extractSingleStreamUri(intent)
                        if (uri != null) {
                            viewModel.stageSharedMedia(listOf(uri))
                        }
                    }
                }
            }

            Intent.ACTION_SEND_MULTIPLE -> {
                val mime = intent.type.orEmpty()
                if (mime.startsWith("image/") || mime.startsWith("video/")) {
                    val uris = extractMultipleStreamUris(intent)
                    if (uris.isNotEmpty()) {
                        viewModel.stageSharedMedia(uris)
                    }
                }
            }
        }
    }

    private fun extractSingleStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun extractMultipleStreamUris(intent: Intent): List<Uri> {
        val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        return list.orEmpty()
    }
}
