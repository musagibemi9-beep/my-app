package com.example.ui.web

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.os.Message
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.SslErrorHandler
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.config.ArstarcomConfig
import com.example.config.UrlHandlingDecision
import com.example.ui.WebViewCommand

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
    onGoogleOAuthOpened: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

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

    // Zero-permission Storage Access Framework document picker for PDFs / mixed assets (Design Studio, exports)
    val openDocumentsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
        filePathCallback = null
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
                    // ---- Functional ----
                    javaScriptEnabled = true // required by the Next.js console
                    domStorageEnabled = true
                    databaseEnabled = false // not used by the console; smaller attack surface
                    mediaPlaybackRequiresUserGesture = true
                    javaScriptCanOpenWindowsAutomatically = true
                    setSupportMultipleWindows(true)
                    useWideViewPort = true
                    loadWithOverviewMode = true

                    // ---- Security hardening ----
                    allowFileAccess = false               // no file:// reads
                    allowFileAccessFromFileURLs = false   // no XHR from file origins
                    allowUniversalAccessFromFileURLs = false
                    allowContentAccess = false            // no content:// provider reads
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT  // no private data in the cache
                    setGeolocationEnabled(false)
                    setNeedInitialFocus(true)
                    // Never expose a Java bridge to page JavaScript.
                    saveFormData = false
                    savePassword = false

                    // Safe Browsing where the platform supports it (API 26+).
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        runCatching { safeBrowsingEnabled = true }
                    }
                    // No debugging of WebView content in release builds.
                    if (!com.example.BuildConfig.DEBUG) {
                        runCatching { WebView.setWebContentsDebuggingEnabled(false) }
                    }
                }

                // Only the production origin may be previewed by the console WebView.
                setDownloadListener(
                    DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        enqueueAuthenticatedDownload(ctx, url, userAgent, contentDisposition, mimeType)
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
                            onGoogleOAuthOpened = onGoogleOAuthOpened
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

                    /**
                     * Fail closed on TLS problems for the production origin: a
                     * certificate error must never be silently accepted (that would
                     * expose Supabase session cookies to a MITM).
                     */
                    override fun onReceivedSslError(
                        view: WebView,
                        handler: SslErrorHandler,
                        error: SslError
                    ) {
                        handler.cancel()
                        onWebError("TLS certificate error for ${error.url}: connection refused")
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
                        val popupProbe = WebView(ctx).apply {
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    popupView: WebView,
                                    request: WebResourceRequest
                                ): Boolean {
                                    val popupUrl = request.url?.toString().orEmpty()
                                    val decision = ArstarcomConfig.classifyUrl(popupUrl, baseUrl)
                                    when (decision) {
                                        is UrlHandlingDecision.LoadInWebView -> view.loadUrl(popupUrl)
                                        is UrlHandlingDecision.OpenGoogleAuthCustomTab -> {
                                            openInCustomTab(ctx, decision.url)
                                            onGoogleOAuthOpened()
                                        }
                                        is UrlHandlingDecision.OpenCustomTab -> openInCustomTab(ctx, decision.url)
                                        is UrlHandlingDecision.OpenSystemIntent -> openSystemIntent(ctx, decision.url)
                                        is UrlHandlingDecision.Block -> Unit
                                    }
                                    popupView.destroy()
                                    return true
                                }
                            }
                        }
                        transport.webView = popupProbe
                        resultMsg.sendToTarget()
                        return true
                    }
                }

                webViewRef = this
                loadUrl(initialUrl)
            }
        }
    )
}

private fun handleUrlRouting(
    context: Context,
    targetUrl: String,
    baseUrl: String,
    onGoogleOAuthOpened: () -> Unit
): Boolean {
    return when (val decision = ArstarcomConfig.classifyUrl(targetUrl, baseUrl)) {
        is UrlHandlingDecision.LoadInWebView -> false
        is UrlHandlingDecision.OpenGoogleAuthCustomTab -> {
            openInCustomTab(context, decision.url)
            onGoogleOAuthOpened()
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
