package com.example.ui.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.config.ArstarcomConfig
import com.example.config.UrlHandlingDecision
import com.example.ui.WebViewCommand
import com.example.web.ExportSecurity
import com.example.web.ExportValidationResult
import com.example.web.ValidatedExportPayload
import org.json.JSONObject

private const val EXPORT_BRIDGE_NAME = "ArstarcomExportBridge"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArstarcomWebView(
    initialUrl: String,
    baseUrl: String,
    pendingCommand: WebViewCommand?,
    onCommandConsumed: (Long) -> Unit,
    onUrlChanged: (url: String, canGoBack: Boolean) -> Unit,
    onTitleChanged: (String?) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageFinished: (url: String, canGoBack: Boolean) -> Unit,
    onWebError: (String) -> Unit,
    onSystemBrowserAuthOpened: (providerLabel: String) -> Unit,
    onConsumeApprovedSharedMedia: () -> List<Uri>?,
    onScrollTopChanged: (Boolean) -> Unit,
    onSnackbarMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var activePopupWebView by remember { mutableStateOf<WebView?>(null) }
    var popupHostLabel by remember { mutableStateOf("") }
    var pendingLegacyExport by remember { mutableStateOf<ValidatedExportPayload?>(null) }

    // Zero-permission Android Photo Picker for image/video uploads (Google Play compliant)
    val multipleVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        filePathCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        filePathCallback = null
    }

    val singleVisualMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        filePathCallback?.onReceiveValue(uri?.let { arrayOf(it) })
        filePathCallback = null
    }

    // Zero-permission SAF document picker for PDFs / mixed assets (Design Studio, uploads)
    val openDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        filePathCallback = null
    }

    // Zero-permission SAF CreateDocument fallback for blob:/data: exports on Android 7–9 (API 24–28)
    val legacyExportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destinationUri ->
        val payload = pendingLegacyExport
        pendingLegacyExport = null
        if (destinationUri == null || payload == null) {
            if (payload != null) onSnackbarMessage("Export canceled.")
            return@rememberLauncherForActivityResult
        }
        runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                out.write(payload.bytes)
                out.flush()
            } ?: error("Could not write to selected location.")
        }.onSuccess {
            onSnackbarMessage("Saved ${payload.filename}")
        }.onFailure { err ->
            onSnackbarMessage("Export failed: ${err.message ?: "Unable to write file."}")
        }
    }

    val dismissPopup: () -> Unit = {
        activePopupWebView?.let { popup ->
            runCatching { popup.destroy() }
        }
        activePopupWebView = null
        popupHostLabel = ""
    }

    val saveValidatedExport: (ValidatedExportPayload) -> Unit = { payload ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ExportSecurity.saveToDownloadsApi29Plus(context, payload)
                .onSuccess { savedName -> onSnackbarMessage("Saved $savedName to Downloads") }
                .onFailure { err -> onSnackbarMessage("Export failed: ${err.message ?: "Storage error"}") }
        } else {
            pendingLegacyExport = payload
            legacyExportDocumentLauncher.launch(payload.filename)
        }
    }

    LaunchedEffect(pendingCommand, webViewRef) {
        val cmd = pendingCommand ?: return@LaunchedEffect
        val view = webViewRef ?: return@LaunchedEffect
        when (cmd) {
            is WebViewCommand.LoadUrl -> view.loadUrl(cmd.url)
            is WebViewCommand.Reload -> view.reload()
            is WebViewCommand.GoBack -> if (view.canGoBack()) view.goBack()
        }
        onCommandConsumed(cmd.id)
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> {
                    webViewRef?.onPause()
                    CookieManager.getInstance().flush()
                }
                Lifecycle.Event.ON_STOP -> CookieManager.getInstance().flush()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            CookieManager.getInstance().flush()
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            dismissPopup()
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    allowFileAccess = false
                    allowContentAccess = true
                    mediaPlaybackRequiresUserGesture = false
                    javaScriptCanOpenWindowsAutomatically = true
                    setSupportMultipleWindows(true)
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT
                }

                // Exact-origin, main-frame-only export bridge (NEVER attached to popup WebViews)
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun saveExport(
                            filename: String?,
                            mimeType: String?,
                            base64Data: String?,
                            isMainFrame: Boolean
                        ) {
                            mainHandler.post {
                                val currentUrl = this@apply.url
                                when (
                                    val result = ExportSecurity.validateExportRequest(
                                        pageUrl = currentUrl,
                                        isMainFrame = isMainFrame,
                                        configuredBaseUrl = baseUrl,
                                        rawFilename = filename,
                                        rawMimeType = mimeType,
                                        rawBase64 = base64Data
                                    )
                                ) {
                                    is ExportValidationResult.Valid -> saveValidatedExport(result.payload)
                                    is ExportValidationResult.Rejected -> onSnackbarMessage(result.reason)
                                }
                            }
                        }

                        @JavascriptInterface
                        fun notifyError(message: String?) {
                            mainHandler.post {
                                onSnackbarMessage(message?.take(160).orEmpty().ifBlank { "Export failed." })
                            }
                        }
                    },
                    EXPORT_BRIDGE_NAME
                )

                setOnScrollChangeListener { _, _, scrollY, _, _ ->
                    onScrollTopChanged(scrollY == 0)
                }

                setDownloadListener(
                    DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        val lowerUrl = url.trim().lowercase()
                        when {
                            lowerUrl.startsWith("blob:") || lowerUrl.startsWith("data:") -> {
                                val currentPage = this.url
                                if (!ArstarcomConfig.isExactTrustedAppOrigin(currentPage, baseUrl)) {
                                    onSnackbarMessage("Export blocked: untrusted origin.")
                                    return@DownloadListener
                                }
                                val suggestedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                evaluateJavascript(
                                    buildBlobExportScript(
                                        url = url,
                                        suggestedFilename = suggestedName,
                                        fallbackMime = mimeType.orEmpty(),
                                        expectedOrigin = baseUrl.trimEnd('/'),
                                        maxBytes = ExportSecurity.MAX_EXPORT_BYTES
                                    ),
                                    null
                                )
                            }

                            lowerUrl.startsWith("https://") -> {
                                enqueueAuthenticatedDownload(ctx, url, userAgent, contentDisposition, mimeType)
                                onSnackbarMessage("Download started…")
                            }

                            else -> onSnackbarMessage("Blocked unsupported download scheme.")
                        }
                    }
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val targetUrl = request.url?.toString().orEmpty()
                        return handleUrlRouting(
                            context = ctx,
                            targetUrl = targetUrl,
                            baseUrl = baseUrl,
                            onSystemBrowserAuthOpened = onSystemBrowserAuthOpened
                        )
                    }

                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        if (!url.isNullOrBlank()) {
                            onUrlChanged(url, view.canGoBack())
                        }
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        if (!url.isNullOrBlank()) {
                            onUrlChanged(url, view.canGoBack())
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        CookieManager.getInstance().flush()
                        onScrollTopChanged(view.scrollY == 0)
                        if (!url.isNullOrBlank()) {
                            onPageFinished(url, view.canGoBack())
                        }
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request.isForMainFrame) {
                            onWebError(error.description?.toString().orEmpty())
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        onTitleChanged(title)
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        callback: ValueCallback<Array<Uri>>?,
                        params: FileChooserParams?
                    ): Boolean {
                        filePathCallback?.onReceiveValue(null)
                        filePathCallback = callback

                        // Only supply staged shared media if the user explicitly tapped "Approve Next Upload"
                        val approvedUris = onConsumeApprovedSharedMedia()
                        if (!approvedUris.isNullOrEmpty()) {
                            filePathCallback?.onReceiveValue(approvedUris.toTypedArray())
                            filePathCallback = null
                            onSnackbarMessage("Attached ${approvedUris.size} approved shared file(s).")
                            return true
                        }

                        val acceptTypes = params?.acceptTypes
                            ?.filter { it.isNotBlank() }
                            .orEmpty()
                        val allowMultiple = params?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                        val isVisualMediaOnly = acceptTypes.isNotEmpty() && acceptTypes.all { type ->
                            type.startsWith("image/") || type.startsWith("video/")
                        }

                        runCatching {
                            if (isVisualMediaOnly) {
                                val mediaType = when {
                                    acceptTypes.all { it.startsWith("image/") } ->
                                        ActivityResultContracts.PickVisualMedia.ImageOnly
                                    acceptTypes.all { it.startsWith("video/") } ->
                                        ActivityResultContracts.PickVisualMedia.VideoOnly
                                    else ->
                                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                                }
                                if (allowMultiple) {
                                    multipleVisualMediaLauncher.launch(PickVisualMediaRequest(mediaType))
                                } else {
                                    singleVisualMediaLauncher.launch(PickVisualMediaRequest(mediaType))
                                }
                            } else {
                                val mimeTypes = acceptTypes.ifEmpty { listOf("*/*") }.toTypedArray()
                                openDocumentsLauncher.launch(mimeTypes)
                            }
                        }.onFailure {
                            filePathCallback?.onReceiveValue(null)
                            filePathCallback = null
                        }
                        return true
                    }

                    override fun onCreateWindow(
                        view: WebView,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?
                    ): Boolean {
                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                        dismissPopup()

                        // Real child WebView preserving window.opener for trusted connector popups ONLY.
                        // Zero native @JavascriptInterface bridges are attached to popup WebViews.
                        val popupWebView = WebView(ctx).apply {
                            val popupCookies = CookieManager.getInstance()
                            popupCookies.setAcceptCookie(true)
                            popupCookies.setAcceptThirdPartyCookies(this, true)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                setSupportMultipleWindows(false)
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView,
                                    request: WebResourceRequest
                                ): Boolean {
                                    val popupUrl = request.url?.toString().orEmpty()
                                    val decision = ArstarcomConfig.classifyUrl(popupUrl, baseUrl)
                                    return when (decision) {
                                        is UrlHandlingDecision.OpenSystemBrowserAuth -> {
                                            openInCustomTab(ctx, decision.url)
                                            onSystemBrowserAuthOpened(decision.providerLabel)
                                            dismissPopup()
                                            true
                                        }
                                        is UrlHandlingDecision.OpenCustomTab -> {
                                            openInCustomTab(ctx, decision.url)
                                            dismissPopup()
                                            true
                                        }
                                        is UrlHandlingDecision.OpenSystemIntent -> {
                                            openSystemIntent(ctx, decision.url)
                                            dismissPopup()
                                            true
                                        }
                                        is UrlHandlingDecision.Block -> {
                                            dismissPopup()
                                            true
                                        }
                                        is UrlHandlingDecision.LoadInWebView -> {
                                            if (ArstarcomConfig.isTrustedPopupOrigin(popupUrl, baseUrl)) {
                                                popupHostLabel = Uri.parse(popupUrl).host.orEmpty()
                                                false
                                            } else {
                                                openInCustomTab(ctx, popupUrl)
                                                dismissPopup()
                                                true
                                            }
                                        }
                                    }
                                }

                                override fun onPageStarted(popupView: WebView, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(popupView, url, favicon)
                                    if (!url.isNullOrBlank()) {
                                        if (url != "about:blank" && !ArstarcomConfig.isTrustedPopupOrigin(url, baseUrl)) {
                                            when (val decision = ArstarcomConfig.classifyUrl(url, baseUrl)) {
                                                is UrlHandlingDecision.OpenSystemBrowserAuth -> {
                                                    openInCustomTab(ctx, decision.url)
                                                    onSystemBrowserAuthOpened(decision.providerLabel)
                                                }
                                                is UrlHandlingDecision.OpenCustomTab -> openInCustomTab(ctx, decision.url)
                                                is UrlHandlingDecision.OpenSystemIntent -> openSystemIntent(ctx, decision.url)
                                                else -> Unit
                                            }
                                            dismissPopup()
                                        } else if (url != "about:blank") {
                                            popupHostLabel = Uri.parse(url).host.orEmpty()
                                        }
                                    }
                                }

                                override fun onPageFinished(popupView: WebView, url: String?) {
                                    super.onPageFinished(popupView, url)
                                    CookieManager.getInstance().flush()
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onCloseWindow(window: WebView?) {
                                    CookieManager.getInstance().flush()
                                    dismissPopup()
                                }
                            }
                        }

                        activePopupWebView = popupWebView
                        transport.webView = popupWebView
                        resultMsg.sendToTarget()
                        return true
                    }
                }

                webViewRef = this
                loadUrl(initialUrl)
            }
        }
    )

    activePopupWebView?.let { popup ->
        Dialog(
            onDismissRequest = dismissPopup,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
                    .testTag("trusted_popup_dialog"),
                shape = MaterialTheme.shapes.medium,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.popup_dialog_title),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1
                            )
                            if (popupHostLabel.isNotBlank()) {
                                Text(
                                    text = popupHostLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = dismissPopup,
                            modifier = Modifier.testTag("popup_close_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close connector window")
                        }
                    }
                    HorizontalDivider()
                    AndroidView(
                        factory = { popup },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

private fun buildBlobExportScript(
    url: String,
    suggestedFilename: String,
    fallbackMime: String,
    expectedOrigin: String,
    maxBytes: Int
): String {
    val urlJson = JSONObject.quote(url)
    val fileJson = JSONObject.quote(suggestedFilename)
    val mimeJson = JSONObject.quote(fallbackMime)
    val originJson = JSONObject.quote(expectedOrigin)
    return """
        (async function() {
          try {
            var isMain = (window === window.top);
            if (!isMain || window.location.origin !== $originJson) {
              window.$EXPORT_BRIDGE_NAME.notifyError("Export blocked outside trusted main origin.");
              return;
            }
            var response = await fetch($urlJson);
            var blob = await response.blob();
            if (!blob || blob.size === 0) {
              window.$EXPORT_BRIDGE_NAME.notifyError("Export file is empty.");
              return;
            }
            if (blob.size > $maxBytes) {
              window.$EXPORT_BRIDGE_NAME.notifyError("Export exceeds 20 MB safety limit.");
              return;
            }
            var mime = blob.type || $mimeJson;
            var reader = new FileReader();
            reader.onloadend = function() {
              var result = typeof reader.result === "string" ? reader.result : "";
              window.$EXPORT_BRIDGE_NAME.saveExport($fileJson, mime, result, isMain);
            };
            reader.onerror = function() {
              window.$EXPORT_BRIDGE_NAME.notifyError("Failed to read exported file.");
            };
            reader.readAsDataURL(blob);
          } catch (e) {
            window.$EXPORT_BRIDGE_NAME.notifyError("Export failed: " + (e && e.message ? e.message : "unknown error"));
          }
        })();
    """.trimIndent()
}

private fun handleUrlRouting(
    context: Context,
    targetUrl: String,
    baseUrl: String,
    onSystemBrowserAuthOpened: (String) -> Unit
): Boolean {
    return when (val decision = ArstarcomConfig.classifyUrl(targetUrl, baseUrl)) {
        is UrlHandlingDecision.LoadInWebView -> false
        is UrlHandlingDecision.OpenSystemBrowserAuth -> {
            openInCustomTab(context, decision.url)
            onSystemBrowserAuthOpened(decision.providerLabel)
            true
        }
        is UrlHandlingDecision.OpenCustomTab -> {
            openInCustomTab(context, decision.url)
            true
        }
        is UrlHandlingDecision.OpenSystemIntent -> {
            openSystemIntent(context, decision.url)
            true
        }
        is UrlHandlingDecision.Block -> true
    }
}

fun openInCustomTab(context: Context, url: String) {
    runCatching {
        val customTabsIntent = CustomTabsIntent.Builder()
            .setShowTitle(true)
            .build()
        customTabsIntent.launchUrl(context, Uri.parse(url))
    }.onFailure {
        openSystemIntent(context, url)
    }
}

private fun openSystemIntent(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

private fun enqueueAuthenticatedDownload(
    context: Context,
    url: String,
    userAgent: String?,
    contentDisposition: String?,
    mimeType: String?
) {
    runCatching {
        val uri = Uri.parse(url)
        val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
        val request = DownloadManager.Request(uri).apply {
            setMimeType(mimeType)
            setTitle(fileName)
            setDescription("Downloading from ARSTARCOM")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            CookieManager.getInstance().getCookie(url)?.let { cookie ->
                addRequestHeader("Cookie", cookie)
            }
            if (!userAgent.isNullOrBlank()) {
                addRequestHeader("User-Agent", userAgent)
            }
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        manager?.enqueue(request)
    }
}
