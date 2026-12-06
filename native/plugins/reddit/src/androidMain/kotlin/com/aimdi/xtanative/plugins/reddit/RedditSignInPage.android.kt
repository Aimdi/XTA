package com.aimdi.xtanative.plugins.reddit

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.aimdi.xtanative.networks.reddit.RedditHosts

/**
 * Reddit's sign-in page in Android's web view. The redirect back to the app
 * resolves to no page, so it is caught as navigation, before it loads, and
 * once more as the page it would have started. Once it is caught, the web
 * view forgets the session Reddit's page left: the app's own tokens are the
 * only copy, and the in-app browser is not signed in to reddit.com.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun RedditSignInPage(url: String, modifier: Modifier, onAddress: (String) -> Boolean) {
    val answer by rememberUpdatedState(onAddress)
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        answer(request.url.toString()).also { caught -> if (caught) forgetWebSession() }

                    override fun onPageStarted(view: WebView, started: String?, favicon: Bitmap?) {
                        if (started != null && answer(started)) {
                            view.stopLoading()
                            forgetWebSession()
                        }
                    }
                }
                loadUrl(url)
            }
        },
        onRelease = { it.destroy() },
        modifier = modifier,
    )
}

/** The sites Reddit's sign-in leaves its cookies on. */
private val SITES = listOf(RedditHosts.WWW, RedditHosts.OLD)

private fun siteCookies(site: String): String? = runCatching { CookieManager.getInstance().getCookie(site) }.getOrNull()

/** The names in a `Cookie` header's `name=value; name=value`. */
private fun cookieNames(header: String): Set<String> =
    header.split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.toSet()

/** Expires every cookie Reddit's sign-in left in the web view, as Threads' sign-in does. */
private fun forgetWebSession() {
    runCatching {
        val manager = CookieManager.getInstance()
        SITES.forEach { site ->
            val host = site.substringAfter("://")
            cookieNames(siteCookies(site).orEmpty()).forEach { name ->
                listOf("", "; Domain=$host", "; Domain=.${host.removePrefix("www.")}").forEach { domain ->
                    manager.setCookie(site, "$name=; Max-Age=0; Path=/$domain")
                }
            }
        }
        manager.flush()
    }
}
