package com.aimdi.xtanative

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Choreographer
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color as ComposeColor
import com.aimdi.xtanative.store.settings.GeneralPrefs
import com.aimdi.xtanative.store.settings.ThemePrefs
import com.aimdi.xtanative.ui.StartSteps
import com.aimdi.xtanative.ui.XtaNativeContent
import com.aimdi.xtanative.ui.chrome.AppLockSession
import com.aimdi.xtanative.ui.chrome.StatusBarFrame
import com.aimdi.xtanative.ui.speech.VoiceCheck
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {
    private var lastNight = Configuration.UI_MODE_NIGHT_UNDEFINED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StartMarks.mark("activity")
        lastNight = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        enableEdgeToEdge()
        // CI's voice check (tool/voice_screens.sh), which only a -PvoiceServer build answers.
        if (BuildConfig.VOICE_SERVER.isNotEmpty() && intent?.getBooleanExtra(VOICE_CHECK, false) == true) VoiceCheck.ask()
        val app = application as XtaNativeApp
        val graph = app.graph
        // Settings › General › Lock the app: decided before the first frame, so a locked app draws no screen.
        arriveAtLock()
        StartMarks.mark("settings read")
        // The first frame drawn ends the start's marks (native/PERF.md).
        StartSteps.listener = StartMarks::mark
        // Measured and laid out (with all that is composed meanwhile), then drawing: the two halves of the first frame.
        val laidOut = ViewTreeObserver.OnPreDrawListener {
            StartMarks.mark("laid out")
            true
        }
        val drawing = ViewTreeObserver.OnDrawListener { StartMarks.mark("drawing") }
        window.decorView.viewTreeObserver.addOnPreDrawListener(laidOut)
        window.decorView.viewTreeObserver.addOnDrawListener(drawing)
        Choreographer.getInstance().postFrameCallback {
            StartMarks.mark("frame begins")
            window.decorView.post {
                StartMarks.firstFrame()
                StartSteps.listener = null
                // Asked for again: the observer the listeners were added to was merged into the attached window's.
                window.decorView.viewTreeObserver.run {
                    removeOnPreDrawListener(laidOut)
                    removeOnDrawListener(drawing)
                }
            }
        }
        setContent {
            // The first composition is done when its effects run (native/PERF.md).
            SideEffect { StartMarks.mark("composed") }
            // Settings › General › Disable screenshots: Android's FLAG_SECURE on the window, as XTA's AndroidSecureWindow.
            // A locked app is kept out of screenshots the same way, until it is unlocked.
            val noScreenshots by graph.settings.observe(GeneralPrefs.disableScreenshots).collectAsState(initial = false)
            val locks by graph.settings.observe(GeneralPrefs.appLock).collectAsState(initial = false)
            // Before Android 13 the recent apps' picture cannot be turned off by itself, and it is taken as the app is
            // left, still unlocked: an app that locks is kept out of screenshots altogether there.
            val secure = noScreenshots || AppLockSession.locked || (locks && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU)
            LaunchedEffect(secure) {
                if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            // An app that locks shows nothing of itself among the recent apps (Android 13 and later).
            LaunchedEffect(locks) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!locks)
            }
            // The screens are first made once the app is unlocked, then stay as they are behind a later lock,
            // under a blank page until the lock page is over them.
            var opened by remember { mutableStateOf(!AppLockSession.locked) }
            LaunchedEffect(AppLockSession.locked) { if (!AppLockSession.locked) opened = true }
            if (opened) {
                // The first download asks whether its notification may show (Android 13 and later).
                LaunchedEffect(Unit) {
                    graph.downloads.state.first { state -> state.entries.any { it.active } }
                    askToNotify()
                }
                // Settings › Theme › Hide the status bar.
                val statusHidden by graph.settings.observe(ThemePrefs.hideStatusBar).collectAsState(initial = false)
                Box {
                    StatusBarFrame(window, statusHidden) { XtaNativeContent(graph, app.plugins) }
                    if (AppLockSession.locked) Box(Modifier.fillMaxSize().background(if (isSystemInDarkTheme()) ComposeColor.Black else ComposeColor.White))
                }
            }
        }
        StartMarks.mark("content set")
        // After the first frame: the launcher is told the shortcuts in the language the app now speaks.
        window.decorView.post { IconShortcuts.publish(this) }
    }

    /**
     * An intent that arrives while the app is locked becomes the activity's
     * own: screens first made after the unlock read it from there, as they
     * read the one the app was started with. Screens already made hear it
     * themselves.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (AppLockSession.locked) setIntent(intent)
    }

    /**
     * Dark mode switched while the app is open (the manifest keeps the
     * activity through it): the screens follow as they draw, and the system
     * bars' icons and the window behind the screens follow here, as a new
     * activity would set them from the theme.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val night = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (night == lastNight) return
        lastNight = night
        enableEdgeToEdge()
        window.setBackgroundDrawable(ColorDrawable(if (night == Configuration.UI_MODE_NIGHT_YES) Color.BLACK else Color.WHITE))
    }

    /**
     * Asks once whether notifications may show, which Android 13 keeps back
     * until the reader allows them. A reader who said no is not asked again:
     * the downloads go on either way, and the phone's settings can allow them.
     */
    private fun askToNotify() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val asked = getSharedPreferences(ASKED_PREFS, Context.MODE_PRIVATE)
        if (asked.getBoolean(ASKED_NOTIFICATIONS, false)) return
        asked.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), NOTIFICATIONS_REQUEST)
    }

    /** Coming into sight: the app locks now when it is time to. */
    override fun onStart() {
        super.onStart()
        arriveAtLock()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppLockSession.leave(SystemClock.elapsedRealtime())
    }

    /** Whether the app is locked as its screens come into sight (Settings › General › Lock the app). */
    private fun arriveAtLock(): Boolean {
        val graph = (application as XtaNativeApp).graph
        // Settings that cannot be read lock nothing: the start's own failure page says what went wrong.
        val enabled = runCatching { (graph.settings.state.value ?: runBlocking { graph.settings.load() })[GeneralPrefs.appLock] }.getOrDefault(false)
        val secure = enabled && getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
        return AppLockSession.arrive(enabled, secure, SystemClock.elapsedRealtime())
    }

    /**
     * In front while locked: the lock page goes over the screens. Here
     * rather than as they come into sight, as a link or the launcher brings
     * this activity forward by clearing a lock page that stood over it.
     */
    override fun onResume() {
        super.onResume()
        if (AppLockSession.locked) {
            startActivity(Intent(this, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
        preferFastestRefreshRate()
    }
}

/** The extra CI starts the activity with to run the voice check. */
private const val VOICE_CHECK = "xta.voice_check"

/** What the activity has asked the reader for already, kept apart from the settings a backup carries. */
private const val ASKED_PREFS = "asked"
private const val ASKED_NOTIFICATIONS = "notifications"
private const val NOTIFICATIONS_REQUEST = 4_202
