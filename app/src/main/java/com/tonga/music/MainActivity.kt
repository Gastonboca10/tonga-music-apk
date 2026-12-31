package com.tonga.music

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

class MainActivity : Activity() {

    private lateinit var webView: WebView

    private val URL_HOME = "https://gastonboca10.github.io/tonga-music/"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0b0b0f")
        window.navigationBarColor = Color.BLACK
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0b0b0f"))
        }

        webView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1)
            setBackgroundColor(Color.parseColor("#0b0b0f"))

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_DEFAULT
                useWideViewPort = true
                loadWithOverviewMode = true
                allowFileAccess = true
                allowContentAccess = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this@apply, true)
            }

            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            setLayerType(View.LAYER_TYPE_HARDWARE, null)

            addJavascriptInterface(WebAppInterface(this@MainActivity), "AndroidPlayer")
        }

        PlayerService.webCallback = { js ->
            runOnUiThread {
                if (this::webView.isInitialized) {
                    webView.evaluateJavascript(js, null)
                }
            }
        }

        root.addView(webView)
        setContentView(root)

        if (savedInstanceState == null) {
            webView.loadUrl(URL_HOME)
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    inner class WebAppInterface(private val activity: Activity) {

        @JavascriptInterface
        fun setQueue(queueJson: String, index: Int) {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_SET_QUEUE
                putExtra(PlayerService.EXTRA_QUEUE, queueJson)
                putExtra(PlayerService.EXTRA_INDEX, index)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.startForegroundService(intent)
            } else {
                activity.startService(intent)
            }
        }

        @JavascriptInterface
        fun play(url: String, title: String, artist: String, thumb: String) {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PLAY
                putExtra(PlayerService.EXTRA_URL, url)
                putExtra(PlayerService.EXTRA_TITLE, title)
                putExtra(PlayerService.EXTRA_ARTIST, artist)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.startForegroundService(intent)
            } else {
                activity.startService(intent)
            }
        }

        @JavascriptInterface
        fun pause() {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PAUSE
            }
            activity.startService(intent)
        }

        @JavascriptInterface
        fun next() {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_NEXT
            }
            activity.startService(intent)
        }

        @JavascriptInterface
        fun prev() {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PREV
            }
            activity.startService(intent)
        }

        @JavascriptInterface
        fun stop() {
            val intent = Intent(activity, PlayerService::class.java).apply {
                action = PlayerService.ACTION_STOP
            }
            activity.startService(intent)
        }

        @JavascriptInterface
        fun isRunning(): Boolean = PlayerService.isRunning
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (this::webView.isInitialized) {
            webView.saveState(outState)
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (this::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onResume() {
        super.onResume()
        if (this::webView.isInitialized) {
            webView.onResume()
        }
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onDestroy() {
        if (this::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (this::webView.isInitialized) {
                        webView.evaluateJavascript("togglePlay();", null)
                    }
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (this::webView.isInitialized) {
                        webView.evaluateJavascript("nextTrack();", null)
                    }
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (this::webView.isInitialized) {
                        webView.evaluateJavascript("prevTrack();", null)
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
