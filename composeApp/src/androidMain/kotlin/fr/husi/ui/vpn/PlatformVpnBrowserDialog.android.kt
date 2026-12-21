package fr.husi.ui.vpn

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.husi.compose.material3.Icon
import fr.husi.compose.material3.Text
import fr.husi.resources.Res
import fr.husi.resources.auth_browser_cookie_missing
import fr.husi.resources.auth_browser_header_unsupported_android
import fr.husi.resources.close
import fr.husi.vpn.VpnBrowserMode
import fr.husi.vpn.VpnBrowserRequestState
import fr.husi.vpn.VpnBrowserResultState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.time.Duration.Companion.milliseconds
import androidx.core.net.toUri

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal actual fun PlatformVpnBrowserDialog(
    challengeId: String,
    title: String,
    request: VpnBrowserRequestState,
    visible: Boolean,
    onDismiss: () -> Unit,
    onResult: (VpnBrowserResultState) -> Unit,
    onError: (String) -> Unit,
) {
    if (!visible) return
    val unsupportedMessage = stringResource(Res.string.auth_browser_header_unsupported_android)
    val missingCookieMessage = stringResource(Res.string.auth_browser_cookie_missing)
    val browser = remember(challengeId) {
        VpnWebViewBrowser(
            request = request,
            unsupportedMessage = unsupportedMessage,
            missingCookieMessage = missingCookieMessage,
            onResult = onResult,
            onError = onError,
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = vectorResource(Res.drawable.close),
                                contentDescription = stringResource(Res.string.close),
                            )
                        }
                    },
                )
                AndroidView(
                    factory = { context -> WebView(context).also(browser::start) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    BackHandler(onBack = onDismiss)
    DisposableEffect(browser) {
        onDispose(browser::close)
    }
}

@Composable
internal actual fun PlatformVpnBrowserAuthContent(
    request: VpnBrowserRequestState,
    finalUrl: String,
    onFinalUrlChange: (String) -> Unit,
    cookies: SnapshotStateMap<String, String>,
    headers: SnapshotStateMap<String, String>,
    enabled: Boolean,
) = Unit

private class VpnWebViewBrowser(
    private val request: VpnBrowserRequestState,
    private val unsupportedMessage: String,
    private val missingCookieMessage: String,
    private val onResult: (VpnBrowserResultState) -> Unit,
    private val onError: (String) -> Unit,
) {
    companion object {
        private const val COOKIE_RETRY_COUNT = 30
        private val COOKIE_POLL_DELAY = 100.milliseconds
    }

    private val mode = request.validatedMode
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cookieCheckJob: Job? = null
    private var cookiePollJob: Job? = null
    private var webView: WebView? = null
    private var lastUrl: String? = null
    private var loading = false
    private var generation = 0
    private val observedUrls = linkedSetOf<String>()
    private var completed = false
    private var closed = false

    @SuppressLint("SetJavaScriptEnabled")
    fun start(view: WebView) {
        if (mode is VpnBrowserMode.Header) {
            fail(unsupportedMessage)
            return
        }
        if (mode is VpnBrowserMode.Invalid) {
            fail(missingCookieMessage)
            return
        }

        webView = view
        CookieManager.getInstance().also { cookieManager ->
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(view, true)
        }
        view.settings.also { settings ->
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, navigationRequest: WebResourceRequest): Boolean =
                handleNavigation(view, navigationRequest.url.toString())

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handleNavigation(view, url)

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (completeCallback(url)) {
                    view.stopLoading()
                    return
                }
                val cookieMode = mode as? VpnBrowserMode.Cookie ?: return
                if (!loading && captureCookies(lastUrl, cookieMode)) {
                    view.stopLoading()
                    return
                }
                lastUrl = url
                generation++
                loading = true
                observeUrl(url, cookieMode)
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                val cookieMode = mode as? VpnBrowserMode.Cookie ?: return
                loading = false
                pollCookies(view, url, generation, cookieMode)
            }
        }
        if (mode is VpnBrowserMode.Cookie) {
            observeUrl(request.url, mode)
            cookiePollJob = scope.launch {
                while (!completed && !closed) {
                    if (!loading && captureCookies(lastUrl, mode, includeObserved = true)) {
                        return@launch
                    }
                    delay(COOKIE_POLL_DELAY)
                }
            }
        }
        view.loadUrl(request.url)
    }

    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        webView?.also { view ->
            view.stopLoading()
            view.removeAllViews()
            view.destroy()
        }
        webView = null
    }

    private fun pollCookies(
        view: WebView,
        url: String,
        expectedGeneration: Int,
        cookieMode: VpnBrowserMode.Cookie,
    ) {
        cookieCheckJob?.cancel()
        cookieCheckJob = scope.launch {
            for (attempt in 0..COOKIE_RETRY_COUNT) {
                if (completed || closed || webView !== view || generation != expectedGeneration) return@launch
                val reachedFinalUrl = cookieMode.finalUrl.isNotEmpty() && url == cookieMode.finalUrl
                if (captureCookies(url, cookieMode, includeObserved = reachedFinalUrl) || !reachedFinalUrl) {
                    return@launch
                }
                if (attempt >= COOKIE_RETRY_COUNT) {
                    fail(missingCookieMessage)
                    return@launch
                }
                delay(COOKIE_POLL_DELAY)
            }
        }
    }

    private fun handleNavigation(view: WebView, url: String): Boolean {
        if (completed || closed) return true
        val cookieMode = mode as? VpnBrowserMode.Cookie
        if (cookieMode != null) {
            if (!loading && captureCookies(lastUrl, cookieMode)) {
                view.stopLoading()
                return true
            }
            observeUrl(url, cookieMode)
        }
        return completeCallback(url)
    }

    private fun completeCallback(url: String): Boolean {
        val callbackMode = mode as? VpnBrowserMode.Callback ?: return false
        if (completed || closed) return false
        if (callbackMode.prefixes.none { prefix -> url.startsWith(prefix) }) return false
        complete(VpnBrowserResultState(url, emptyMap(), emptyMap()))
        return true
    }

    private fun captureCookies(
        url: String?,
        cookieMode: VpnBrowserMode.Cookie,
        includeObserved: Boolean = false,
    ): Boolean {
        if (completed || closed || url.isNullOrEmpty()) return false
        val cookies = when {
            cookieMode.finalUrl.isEmpty() -> requestedCookies(request.url, cookieMode)
            includeObserved -> buildMap {
                val snapshotUrls = linkedSetOf(url)
                snapshotUrls.addAll(observedUrls.toList().asReversed())
                for (snapshotUrl in snapshotUrls) {
                    for ((key, value) in requestedCookies(snapshotUrl, cookieMode)) {
                        putIfAbsent(key, value)
                    }
                }
            }
            else -> requestedCookies(url, cookieMode)
        }
        for (name in cookieMode.earlyNames) {
            val value = cookies[name] ?: continue
            complete(VpnBrowserResultState("", mapOf(name to value), emptyMap()))
            return true
        }
        if (cookieMode.finalUrl.isNotEmpty() && url != cookieMode.finalUrl) return false
        val result = buildMap(cookieMode.names.size) {
            for (name in cookieMode.names) {
                val value = cookies[name] ?: return false
                put(name, value)
            }
        }
        complete(VpnBrowserResultState(cookieMode.finalUrl, result, emptyMap()))
        return true
    }

    private fun requestedCookies(
        url: String,
        cookieMode: VpnBrowserMode.Cookie,
    ): Map<String, String> {
        val requestedNames = (cookieMode.names + cookieMode.earlyNames).toSet()
        return CookieManager.getInstance().getCookie(url)
            .orEmpty()
            .split(';')
            .mapNotNull { entry ->
                val separator = entry.indexOf('=')
                if (separator <= 0 || separator == entry.lastIndex) return@mapNotNull null
                val name = entry.substring(0, separator).trim()
                if (name !in requestedNames) return@mapNotNull null
                name to entry.substring(separator + 1)
            }
            .toMap()
    }

    private fun observeUrl(url: String, cookieMode: VpnBrowserMode.Cookie) {
        if (cookieMode.finalUrl.isEmpty() || !isHttpUrl(url)) return
        observedUrls.remove(url)
        observedUrls.add(url)
    }

    private fun isHttpUrl(url: String): Boolean {
        val parsed = url.toUri()
        val scheme = parsed.scheme
        return (scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true))
            && parsed.host != null
    }

    private fun complete(result: VpnBrowserResultState) {
        if (completed || closed) return
        completed = true
        cookieCheckJob?.cancel()
        cookiePollJob?.cancel()
        onResult(result)
    }

    private fun fail(message: String) {
        if (completed || closed) return
        completed = true
        cookieCheckJob?.cancel()
        cookiePollJob?.cancel()
        onError(message)
    }
}
