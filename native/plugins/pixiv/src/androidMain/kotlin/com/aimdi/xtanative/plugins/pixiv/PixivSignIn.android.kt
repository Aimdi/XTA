package com.aimdi.xtanative.plugins.pixiv

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

internal actual val webSignIn: Boolean = true

/**
 * Android's WebView on Pixiv's page; the redirect carrying the code (or
 * Pixiv's own scheme) never loads. Once it is caught, the web view forgets
 * the session Pixiv's page left: the app's own tokens are the only copy, and
 * the in-app browser is not signed in to pixiv.net.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal actual fun PixivLoginPage(url: String, onAddress: (String) -> Boolean, modifier: Modifier) {
    val handle by rememberUpdatedState(onAddress)
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                        handle(request.url.toString()).also { caught -> if (caught) forgetWebSession() }

                    override fun onPageStarted(view: WebView, started: String?, favicon: android.graphics.Bitmap?) {
                        if (started != null && handle(started)) {
                            view.stopLoading()
                            forgetWebSession()
                        }
                    }
                }
                loadUrl(url)
            }
        },
        onRelease = { view ->
            view.stopLoading()
            view.destroy()
        },
        modifier = modifier,
    )
}

/** The sites Pixiv's sign-in leaves its cookies on: www.pixiv.net's stand for all of pixiv.net. */
private val SITES = listOf("https://www.pixiv.net", "https://accounts.pixiv.net", "https://app-api.pixiv.net")

private fun siteCookies(site: String): String? = runCatching { CookieManager.getInstance().getCookie(site) }.getOrNull()

/** The names in a `Cookie` header's `name=value; name=value`. */
private fun cookieNames(header: String): Set<String> =
    header.split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.toSet()

/** Expires every cookie Pixiv's sign-in left in the web view, as Threads' sign-in does. */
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
