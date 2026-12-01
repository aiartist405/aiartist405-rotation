package com.rotation.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast

/**
 * Rotation as a full-screen app. It shows the Rotation web app (hosted on Netlify) and adds what a
 * browser tab can't: its own icon in the app list, YouTube links handed to Brave, a file picker for
 * music on the phone, and a media notification with previous / play-pause / next that keeps
 * offline music playing with the screen locked.
 */
class MainActivity : Activity() {

    companion object {
        const val HOME = "https://beautiful-malasada-782f21.netlify.app/"
        private const val REQ_FILES = 41
        private const val REQ_NOTIFY = 42

        /** The running screen, so the notification buttons can reach the web app. */
        @Volatile
        var instance: MainActivity? = null
    }

    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val homeHost: String = Uri.parse(HOME).host ?: ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this

        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        root.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // Keep the page clear of the status bar and the navigation bar.
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportMultipleWindows(false)
            userAgentString = "$userAgentString RotationApp/1.0"
        }
        web.addJavascriptInterface(Bridge(), "RotationApp")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.host == homeHost) return false
                openOutside(url)
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: WebChromeClient.FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val pick = Intent(Intent.ACTION_GET_CONTENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE)
                return try {
                    startActivityForResult(Intent.createChooser(pick, "Add music"), REQ_FILES)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    toast("No file app found")
                    false
                }
            }
        }

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(HOME)
    }

    /** YouTube and other outside links open in Brave (ad-free), or the default browser if Brave isn't installed. */
    private fun openOutside(url: Uri) {
        val brave = Intent(Intent.ACTION_VIEW, url).setPackage("com.brave.browser").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(brave)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e2: ActivityNotFoundException) {
                toast("No browser found to open that")
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQ_FILES) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        val cb = fileCallback ?: return
        fileCallback = null
        if (resultCode != RESULT_OK || data == null) {
            cb.onReceiveValue(null)
            return
        }
        val uris = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
        } else {
            data.data?.let { uris.add(it) }
        }
        cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // The web app keeps its own screen history and asks "Leave Rotation?" at the start.
        if (web.canGoBack()) web.goBack() else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    // Note: we deliberately don't pause the WebView in onPause, so music keeps playing in the background.

    override fun onDestroy() {
        if (instance === this) instance = null
        PlaybackService.stop(this)
        web.destroy()
        super.onDestroy()
    }

    /** Sends a notification / lock-screen button press to the web app. */
    fun sendCommand(cmd: String) {
        runOnUiThread {
            web.evaluateJavascript("window.__rotationCmd && window.__rotationCmd('$cmd')", null)
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFY)
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    /** Called from the web app's JavaScript as window.RotationApp. */
    inner class Bridge {
        @JavascriptInterface
        fun media(json: String) {
            runOnUiThread {
                askNotificationPermission()
                PlaybackService.update(this@MainActivity, json)
            }
        }

        @JavascriptInterface
        fun mediaStop() {
            runOnUiThread { PlaybackService.stop(this@MainActivity) }
        }

        @JavascriptInterface
        fun exit() {
            runOnUiThread {
                PlaybackService.stop(this@MainActivity)
                finishAndRemoveTask()
            }
        }

        @JavascriptInterface
        fun isApp(): Boolean = true
    }
}
