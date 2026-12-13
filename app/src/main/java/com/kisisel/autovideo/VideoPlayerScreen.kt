package com.kisisel.autovideo

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate

class VideoPlayerScreen(carContext: CarContext) : Screen(carContext) {

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: VideoPresentation? = null

    init {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(object : SurfaceCallback {
            override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
                val surface = surfaceContainer.surface ?: return
                val width = surfaceContainer.width
                val height = surfaceContainer.height
                val dpi = surfaceContainer.dpi

                if (width <= 0 || height <= 0) return

                val displayManager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
                virtualDisplay = displayManager.createVirtualDisplay(
                    "AutoVideoDisplay",
                    width,
                    height,
                    dpi,
                    surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                )

                virtualDisplay?.display?.let { display ->
                    presentation = VideoPresentation(carContext, display)
                    presentation?.show()
                }
            }

            override fun onClick(x: Float, y: Float) {
                presentation?.sendTouch(x, y)
            }

            override fun onScroll(distanceX: Float, distanceY: Float) {
                presentation?.sendScroll(distanceX, distanceY)
            }

            override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
                CookieManager.getInstance().flush()
                presentation?.dismiss()
                presentation = null
                virtualDisplay?.release()
                virtualDisplay = null
            }
        })
    }

    override fun onGetTemplate(): Template {
        return NavigationTemplate.Builder()
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setTitle("Geri")
                            .setOnClickListener {
                                presentation?.goBack()
                            }
                            .build()
                    )
                    .addAction(
                        Action.Builder()
                            .setTitle("Ara")
                            .setOnClickListener {
                                screenManager.push(VideoSearchScreen(carContext) { query ->
                                    presentation?.searchYoutube(query)
                                })
                            }
                            .build()
                    )
                    .addAction(
                        Action.Builder()
                            .setTitle("Ana Sayfa")
                            .setOnClickListener {
                                presentation?.loadHome()
                            }
                            .build()
                    )
                    .build()
            )
            .build()
    }

    private class VideoSearchScreen(
        carContext: CarContext,
        private val onQuerySubmitted: (String) -> Unit
    ) : Screen(carContext) {
        override fun onGetTemplate(): Template {
            return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
                override fun onSearchTextChanged(searchText: String) {}

                override fun onSearchSubmitted(searchText: String) {
                    onQuerySubmitted(searchText)
                    screenManager.pop()
                }
            })
                .setHeaderAction(Action.BACK)
                .setSearchHint("YouTube'da ara...")
                .setShowKeyboardByDefault(true)
                .build()
        }
    }

    private class VideoPresentation(context: Context, display: Display) : Presentation(context, display) {
        private lateinit var rootContainer: FrameLayout
        private lateinit var webView: WebView
        private var customView: View? = null
        private var customViewCallback: WebChromeClient.CustomViewCallback? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)

            rootContainer = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)

            webView = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.userAgentString =
                    "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

                cookieManager.setAcceptThirdPartyCookies(this, true)

                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view == null) return
                        if (customView != null) {
                            callback?.onCustomViewHidden()
                            return
                        }
                        customView = view
                        customViewCallback = callback
                        webView.visibility = View.GONE
                        rootContainer.addView(
                            view,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }

                    override fun onHideCustomView() {
                        exitFullScreen()
                    }
                }
                loadUrl("https://m.youtube.com")
            }

            rootContainer.addView(
                webView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            setContentView(rootContainer)
        }

        private fun exitFullScreen(): Boolean {
            val view = customView ?: return false
            rootContainer.removeView(view)
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
            webView.visibility = View.VISIBLE
            return true
        }

        fun goBack() {
            if (exitFullScreen()) return
            if (::webView.isInitialized && webView.canGoBack()) {
                webView.goBack()
            }
        }

        fun loadHome() {
            exitFullScreen()
            if (::webView.isInitialized) {
                webView.loadUrl("https://m.youtube.com")
            }
        }

        fun searchYoutube(query: String) {
            exitFullScreen()
            if (::webView.isInitialized && query.isNotBlank()) {
                val encoded = Uri.encode(query)
                webView.loadUrl("https://m.youtube.com/results?search_query=$encoded")
            }
        }

        fun sendTouch(x: Float, y: Float) {
            val targetView: View = customView ?: if (::webView.isInitialized) webView else return
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, x, y, 0)
            targetView.dispatchTouchEvent(down)
            targetView.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
        }

        fun sendScroll(distanceX: Float, distanceY: Float) {
            if (customView != null) return
            if (::webView.isInitialized) {
                webView.scrollBy(distanceX.toInt(), distanceY.toInt())
            }
        }
    }
}
