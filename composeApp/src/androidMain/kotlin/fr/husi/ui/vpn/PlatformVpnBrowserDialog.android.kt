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
        private val COOKIE_RETRY_DELAY = 100.milliseconds
    }

    private val mode = request.validatedMode
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cookieCheckJob: Job? = null
    private var webView: WebView? = null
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
                if (completeCallback(url)) view.stopLoading()
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                val cookieMode = mode as? VpnBrowserMode.Cookie ?: return
                completeWhenCookiesAvailable(view, url, cookieMode)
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

    private fun completeWhenCookiesAvailable(
        view: WebView,
        url: String,
        cookieMode: VpnBrowserMode.Cookie,
    ) {
        cookieCheckJob?.cancel()
        cookieCheckJob = scope.launch {
            for (attempt in 0..COOKIE_RETRY_COUNT) {
                if (completed || closed || webView !== view) return@launch
                val cookies = requestedCookies(url, cookieMode)
                if (completeEarlyCookie(cookies, cookieMode)) return@launch
                if (url != cookieMode.finalUrl) return@launch
                val finalCookies = cookies.filterKeys {
                    it in cookieMode.names && cookies[it].orEmpty().isNotEmpty()
                }
                if (finalCookies.isNotEmpty()) {
                    completed = true
                    onResult(VpnBrowserResultState(url, finalCookies, emptyMap()))
                    return@launch
                }
                if (attempt >= COOKIE_RETRY_COUNT) {
                    fail(missingCookieMessage)
                    return@launch
                }
                delay(COOKIE_RETRY_DELAY)
            }
        }
    }

    private fun handleNavigation(view: WebView, url: String): Boolean {
        val cookieMode = mode as? VpnBrowserMode.Cookie
        if (
            cookieMode != null &&
            completeEarlyCookie(requestedCookies(view.url.orEmpty(), cookieMode), cookieMode)
        ) {
            view.stopLoading()
            return true
        }
        return completeCallback(url)
    }

    private fun completeCallback(url: String): Boolean {
        val callbackMode = mode as? VpnBrowserMode.Callback ?: return false
        if (completed || closed) return false
        if (callbackMode.prefixes.none { prefix -> url.startsWith(prefix) }) return false
        completed = true
        onResult(VpnBrowserResultState(url, emptyMap(), emptyMap()))
        return true
    }

    private fun completeEarlyCookie(
        cookies: Map<String, String>,
        cookieMode: VpnBrowserMode.Cookie,
    ): Boolean {
        for (name in cookieMode.earlyNames) {
            val value = cookies[name].orEmpty()
            if (value.isEmpty()) continue
            completed = true
            onResult(VpnBrowserResultState("", mapOf(name to value), emptyMap()))
            return true
        }
        return false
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
                if (separator <= 0) return@mapNotNull null
                val name = entry.substring(0, separator).trim()
                if (name !in requestedNames) return@mapNotNull null
                name to entry.substring(separator + 1)
            }
            .toMap()
    }

    private fun fail(message: String) {
        if (completed || closed) return
        completed = true
        onError(message)
    }
}
