package com.kisisel.autovideo

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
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
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

class MainMenuScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
            .addItem(
                Row.Builder()
                    .setTitle("YouTube")
                    .addText("Oturum acilmis YouTube oynaticisini baslat")
                    .setOnClickListener {
                        screenManager.push(VideoPlayerScreen(carContext, isBrowserMode = false))
                    }
                    .build()
            )
            .addItem(
                Row.Builder()
                    .setTitle("Web Tarayici")
                    .addText("Google arama ve ozel site adresi (URL) girisi")
                    .setOnClickListener {
                        screenManager.push(VideoPlayerScreen(carContext, isBrowserMode = true))
                    }
                    .build()
            )

        return ListTemplate.Builder()
            .setSingleList(listBuilder.build())
            .setTitle("Oto Video - Mod Secin")
            .build()
    }
}

class VideoPlayerScreen(
    carContext: CarContext,
    private val isBrowserMode: Boolean
) : Screen(carContext) {

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: VideoPresentation? = null
    private var currentUrl: String = if (isBrowserMode) "https://www.google.com" else "https://m.youtube.com"
    private var pendingUrl: String? = null
    private var isClosing = false

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            if (isClosing) return
            val surface = surfaceContainer.surface ?: return
            val width = surfaceContainer.width
            val height = surfaceContainer.height
            val dpi = surfaceContainer.dpi

            if (width <= 0 || height <= 0) return

            releaseDisplayAndPresentation()

            val urlToLoad = pendingUrl ?: currentUrl
            pendingUrl = null
            currentUrl = urlToLoad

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
                presentation = VideoPresentation(carContext, display, urlToLoad) { loadedUrl ->
                    currentUrl = loadedUrl
                }
                presentation?.show()
            }
        }

        override fun onClick(x: Float, y: Float) {
            if (!isClosing) {
                presentation?.sendTouch(x, y)
            }
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            if (!isClosing) {
                presentation?.sendScroll(distanceX, distanceY)
            }
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            releaseDisplayAndPresentation()
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isClosing = false
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                closeAndReturnToMenu(popScreen = false)
            }
        })
    }

    private fun releaseDisplayAndPresentation() {
        CookieManager.getInstance().flush()
        presentation?.destroyWebView()
        presentation?.dismiss()
        presentation = null
        virtualDisplay?.release()
        virtualDisplay = null
    }

    private fun closeAndReturnToMenu(popScreen: Boolean) {
        isClosing = true
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        releaseDisplayAndPresentation()
        if (popScreen) {
            screenManager.pop()
        }
    }

    override fun onGetTemplate(): Template {
        val stripBuilder = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Menu")
                    .setOnClickListener {
                        closeAndReturnToMenu(popScreen = true)
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Geri")
                    .setOnClickListener {
                        presentation?.goBack()
                    }
                    .build()
            )

        if (isBrowserMode) {
            stripBuilder
                .addAction(
                    Action.Builder()
                        .setTitle("Git / Ara")
                        .setOnClickListener {
                            screenManager.push(
                                InputSearchScreen(
                                    carContext,
                                    hint = "Site adresi (orn: twitch.tv) veya arama..."
                                ) { input ->
                                    val target = buildBrowserUrl(input)
                                    if (target != null) {
                                        pendingUrl = target
                                        currentUrl = target
                                        presentation?.loadUrlDirect(target)
                                    }
                                }
                            )
                        }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Google")
                        .setOnClickListener {
                            currentUrl = "https://www.google.com"
                            presentation?.loadUrlDirect(currentUrl)
                        }
                        .build()
                )
        } else {
            stripBuilder
                .addAction(
                    Action.Builder()
                        .setTitle("Ara")
                        .setOnClickListener {
                            screenManager.push(
                                InputSearchScreen(
                                    carContext,
                                    hint = "YouTube'da ara..."
                                ) { query ->
                                    if (query.isNotBlank()) {
                                        val target = "https://m.youtube.com/results?search_query=${Uri.encode(query.trim())}"
                                        pendingUrl = target
                                        currentUrl = target
                                        presentation?.loadUrlDirect(target)
                                    }
                                }
                            )
                        }
                        .build()
                )
                .addAction(
                    Action.Builder()
                        .setTitle("Ana Sayfa")
                        .setOnClickListener {
                            currentUrl = "https://m.youtube.com"
                            presentation?.loadUrlDirect(currentUrl)
                        }
                        .build()
                )
        }

        return NavigationTemplate.Builder()
            .setActionStrip(stripBuilder.build())
            .build()
    }

    private fun buildBrowserUrl(rawInput: String): String? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null
        return when {
            input.startsWith("http://") || input.startsWith("https://") -> input
            !input.contains(" ") && input.contains(".") -> "https://$input"
            else -> "https://www.google.com/search?q=${Uri.encode(input)}"
        }
    }

    private class InputSearchScreen(
        carContext: CarContext,
        private val hint: String,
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
                .setSearchHint(hint)
                .setShowKeyboardByDefault(true)
                .build()
        }
    }

    private class VideoPresentation(
        context: Context,
        display: Display,
        private val startUrl: String,
        private val onUrlChanged: (String) -> Unit
    ) : Presentation(context, display) {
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
                setBackgroundColor(Color.BLACK)
                visibility = View.INVISIBLE
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.userAgentString =
                    "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

                cookieManager.setAcceptThirdPartyCookies(this, true)

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        if (customView == null) {
                            view?.visibility = View.INVISIBLE
                        }
                        view?.scrollTo(0, 0)
                        if (url != null && url != "about:blank") {
                            onUrlChanged(url)
                        }
                    }

                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                        super.onPageCommitVisible(view, url)
                        if (customView == null && url != "about:blank") {
                            view?.visibility = View.VISIBLE
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (customView == null && url != "about:blank") {
                            view?.visibility = View.VISIBLE
                        }
                        if (url != null && url != "about:blank") {
                            onUrlChanged(url)
                        }
                    }
                }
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
                loadUrl(startUrl)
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

        fun destroyWebView() {
            exitFullScreen()
            if (::webView.isInitialized) {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.onPause()
                rootContainer.removeView(webView)
                webView.destroy()
            }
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
                webView.visibility = View.INVISIBLE
                webView.stopLoading()
                webView.goBack()
            }
        }

        fun loadUrlDirect(url: String) {
            exitFullScreen()
            if (::webView.isInitialized) {
                webView.visibility = View.INVISIBLE
                webView.stopLoading()
                webView.loadUrl(url)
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
