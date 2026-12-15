package com.kisisel.autovideo

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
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
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

class VideoPlayerScreen(
    carContext: CarContext,
    private val mode: PlayerMode
) : Screen(carContext) {

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: VideoPresentation? = null

    private var bgImageReader: ImageReader? = null
    private var bgVirtualDisplay: VirtualDisplay? = null
    private var bgPresentation: VideoPresentation? = null

    private var persistentWebView: WebView? = null
    private var currentUrl: String = when (mode) {
        PlayerMode.BROWSER -> "https://www.google.com"
        PlayerMode.YOUTUBE -> "https://m.youtube.com"
        PlayerMode.IPTV -> "https://localhost/"
    }
    private var pendingUrl: String? = null
    private var isClosing = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null

    private val antiPauseJs = """
        (function() {
            if (window.__otoAntiPauseInstalled) return;
            window.__otoAntiPauseInstalled = true;
            window.__otoUserPaused = false;
            window.__otoLastTouch = 0;

            document.addEventListener('touchstart', function() { window.__otoLastTouch = Date.now(); }, true);
            document.addEventListener('click', function() { window.__otoLastTouch = Date.now(); }, true);

            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
            } catch (e) {}

            document.addEventListener('visibilitychange', function(e) { e.stopImmediatePropagation(); }, true);

            var origPause = HTMLMediaElement.prototype.pause;
            HTMLMediaElement.prototype.pause = function() {
                if ((Date.now() - window.__otoLastTouch) < 1200) {
                    window.__otoUserPaused = true;
                    return origPause.apply(this, arguments);
                }
                if (!window.__otoUserPaused && !this.ended) return;
                return origPause.apply(this, arguments);
            };

            var origPlay = HTMLMediaElement.prototype.play;
            HTMLMediaElement.prototype.play = function() {
                window.__otoUserPaused = false;
                return origPlay.apply(this, arguments);
            };
        })();
    """.trimIndent()

    private val fitViewportJs = """
        (function() {
            var meta = document.querySelector('meta[name="viewport"]');
            if (!meta) {
                meta = document.createElement('meta');
                meta.name = 'viewport';
                document.head.appendChild(meta);
            }
            meta.content = 'width=1024, initial-scale=0.78, maximum-scale=2.0, user-scalable=yes';
            document.documentElement.style.overflowX = 'hidden';
            if (document.body) {
                document.body.style.margin = '0';
                document.body.style.overflowX = 'hidden';
            }
        })();
    """.trimIndent()

    private fun buildIptvHtml(): String = """
        <!DOCTYPE html>
        <html lang="tr">
        <head>
        <meta charset="UTF-8">
        <meta name="referrer" content="no-referrer">
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
        <script src="https://cdn.jsdelivr.net/npm/hls.js@1.5.13/dist/hls.min.js"></script>
        <style>
            * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-tap-highlight-color: transparent; }
            html, body { width: 100%; height: 100%; background: #000; color: #fff; font-family: system-ui, -apple-system, sans-serif; overflow: hidden; }
            #vid { position: fixed; inset: 0; width: 100vw; height: 100vh; object-fit: contain; background: #000; }
            #titlePill {
                position: fixed; top: 14px; right: 16px;
                background: rgba(15, 18, 26, 0.82);
                border: 1px solid rgba(255,255,255,0.16);
                padding: 7px 14px; border-radius: 10px;
                font-size: 13px; font-weight: 700;
                pointer-events: none; transition: opacity 0.3s; z-index: 15;
            }
            #leftDrawer {
                position: fixed; top: 0; left: 0; bottom: 0; width: 255px;
                background: rgba(11, 14, 22, 0.94);
                border-right: 1px solid rgba(255,255,255,0.14);
                display: flex; flex-direction: column;
                padding: 54px 10px 12px 10px;
                z-index: 25;
                transition: transform 0.2s ease;
            }
            #leftDrawer.closed { transform: translateX(-100%); }
            #drawerHeader {
                font-size: 12px; font-weight: 700; color: #9ca3af;
                padding: 0 6px 8px 6px; border-bottom: 1px solid rgba(255,255,255,0.1);
                margin-bottom: 8px; display: flex; justify-content: space-between;
            }
            #channelList {
                flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 6px;
                padding-right: 2px;
            }
            .row {
                width: 100%; text-align: left;
                background: #171c28; color: #f3f4f6;
                border: 1px solid rgba(255,255,255,0.08);
                border-radius: 10px; padding: 11px 12px;
                font-size: 14px; font-weight: 600;
                display: flex; align-items: center; justify-content: space-between;
                flex-shrink: 0;
            }
            .row.active { background: #1d4ed8; border-color: #93c5fd; color: #fff; font-weight: 700; }
            .num { color: #9ca3af; font-size: 12px; margin-right: 8px; }
            .row.active .num { color: #dbeafe; }
        </style>
        </head>
        <body>
            <video id="vid" autoplay playsinline onclick="toggleDrawer()"></video>
            <div id="titlePill">TRT 1</div>
            <div id="leftDrawer">
                <div id="drawerHeader"><span>KANAL LİSTESİ</span><span id="chCount">22</span></div>
                <div id="channelList"></div>
            </div>
        <script>
            let channels = [
                { name: "TRT 1", url: "https://tv-trt1.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Haber", url: "https://tv-trthaber.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Spor", url: "https://tv-trtspor1.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Spor Yıldız", url: "https://tv-trtspor2.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Belgesel", url: "https://tv-trtbelgesel.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Çocuk", url: "https://tv-trtcocuk.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Müzik", url: "https://tv-trtmuzik.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Türk", url: "https://tv-trtturk.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Avaz", url: "https://tv-trtavaz.medya.trt.com.tr/master.m3u8" },
                { name: "TRT Kurdi", url: "https://tv-trtkurdi.medya.trt.com.tr/master.m3u8" },
                { name: "Show TV", url: "https://ciner-live.daioncdn.net/showtv/showtv.m3u8" },
                { name: "Habertürk", url: "https://ciner-live.daioncdn.net/haberturktv/haberturktv.m3u8" },
                { name: "Bloomberg HT", url: "https://ciner-live.daioncdn.net/bloomberght/bloomberght.m3u8" },
                { name: "Show Max", url: "https://ciner-live.daioncdn.net/showmax/showmax.m3u8" },
                { name: "TV8", url: "https://tv8-live.daioncdn.net/tv8/tv8.m3u8" },
                { name: "TV8.5", url: "https://tv8-live.daioncdn.net/tv8bucuk/tv8bucuk.m3u8" },
                { name: "NTV", url: "https://dogus-live.daioncdn.net/ntv/ntv.m3u8" },
                { name: "Star TV", url: "https://dogus-live.daioncdn.net/startv/startv.m3u8" },
                { name: "Kral Pop TV", url: "https://dogus-live.daioncdn.net/kralpop/kralpop.m3u8" },
                { name: "Halk TV", url: "https://halktv-live.daioncdn.net/halktv/halktv.m3u8" },
                { name: "Sözcü TV", url: "https://szctv-live.daioncdn.net/szctv/szctv.m3u8" },
                { name: "CNBC-e", url: "https://cnbce-live.daioncdn.net/cnbce/cnbce.m3u8" }
            ];
            let activeIdx = 0, hls = null, pillTimer = null;
            const video = document.getElementById('vid');
            const drawer = document.getElementById('leftDrawer');
            const listEl = document.getElementById('channelList');
            const titlePill = document.getElementById('titlePill');

            function showPill(text) {
                titlePill.textContent = text;
                titlePill.style.opacity = '1';
                clearTimeout(pillTimer);
                pillTimer = setTimeout(() => { titlePill.style.opacity = '0'; }, 4000);
            }

            function renderList() {
                document.getElementById('chCount').textContent = channels.length;
                listEl.innerHTML = '';
                channels.forEach((ch, idx) => {
                    const btn = document.createElement('button');
                    btn.className = 'row' + (idx === activeIdx ? ' active' : '');
                    btn.innerHTML = '<span><span class="num">' + (idx + 1) + '.</span>' + ch.name + '</span>';
                    btn.onclick = (e) => {
                        e.stopPropagation();
                        playChannel(idx);
                        drawer.classList.add('closed');
                    };
                    listEl.appendChild(btn);
                });
            }

            window.toggleDrawer = function() { drawer.classList.toggle('closed'); };
            window.scrollChannelList = function(dy) {
                if (!drawer.classList.contains('closed')) listEl.scrollTop += dy;
            };

            function playNativeFallback(ch) {
                video.src = ch.url;
                video.onloadedmetadata = () => showPill(ch.name);
                video.onerror = () => showPill(ch.name + ' (Yayın şu an kapalı)');
                video.play().catch(() => {});
            }

            function playChannel(idx) {
                activeIdx = idx;
                const ch = channels[idx];
                if (!ch) return;
                showPill(ch.name + ' • Bağlanıyor...');
                renderList();
                if (hls) { hls.destroy(); hls = null; }
                video.removeAttribute('src');
                video.load();

                if (window.Hls && Hls.isSupported()) {
                    hls = new Hls({ maxBufferLength: 15, liveSyncDurationCount: 3, enableWorker: true });
                    hls.loadSource(ch.url);
                    hls.attachMedia(video);
                    hls.on(Hls.Events.MANIFEST_PARSED, function() { showPill(ch.name); video.play().catch(() => {}); });
                    hls.on(Hls.Events.ERROR, function(e, d) {
                        if (d.fatal) { hls.destroy(); hls = null; playNativeFallback(ch); }
                    });
                } else {
                    playNativeFallback(ch);
                }
            }

            function parseM3uText(txt) {
                const res = [];
                let name = '';
                for (let line of txt.split(/\r?\n/)) {
                    line = line.trim();
                    if (line.startsWith('#EXTINF:')) {
                        const comma = line.lastIndexOf(',');
                        name = comma !== -1 ? line.substring(comma + 1).trim() : 'Kanal';
                    } else if (line.startsWith('http') && line.includes('.m3u8')) {
                        res.push({ name: name || ('Kanal ' + (res.length + 1)), url: line });
                        name = '';
                    }
                }
                return res;
            }

            window.loadExternalM3u = function(m3uUrl) {
                showPill('Liste yükleniyor...');
                drawer.classList.remove('closed');
                fetch(m3uUrl).then(r => r.text()).then(txt => {
                    const res = parseM3uText(txt);
                    if (res.length > 0) { channels = res; playChannel(0); } else { showPill('Kanal bulunamadı'); }
                }).catch(() => showPill('M3U yüklenemedi'));
            };

            fetch('https://iptv-org.github.io/iptv/countries/tr.m3u')
                .then(r => r.text())
                .then(txt => {
                    const extra = parseM3uText(txt);
                    const existingNames = new Set(channels.map(c => c.name.toLowerCase()));
                    for (const item of extra) {
                        const key = item.name.toLowerCase();
                        if (!existingNames.has(key) && channels.length < 55) {
                            existingNames.add(key);
                            channels.push(item);
                        }
                    }
                    renderList();
                })
                .catch(() => {});

            renderList();
            playChannel(0);
        </script>
        </body>
        </html>
    """.trimIndent()

    private fun acquireCarAudioFocus() {
        val audioManager = carContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(false)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener { focusChange ->
                    if (focusChange == AudioManager.AUDIOFOCUS_GAIN ||
                        focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                    ) {
                        ensureWebViewPlaying()
                    }
                }
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun releaseCarAudioFocus() {
        val audioManager = carContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }

    private fun ensureWebViewPlaying() {
        val wv = persistentWebView ?: return
        wv.onResume()
        wv.resumeTimers()
        wv.evaluateJavascript(antiPauseJs, null)
        wv.evaluateJavascript(
            "(function(){var v=document.querySelector('video');if(v&&v.paused&&!window.__otoUserPaused&&!v.ended){v.play().catch(function(){});}})();",
            null
        )
    }

    private fun attachToBackgroundSurface() {
        val wv = persistentWebView ?: return
        if (isClosing) return
        releaseBackgroundSurface()

        val reader = ImageReader.newInstance(2, 2, PixelFormat.RGBA_8888, 2)
        bgImageReader = reader
        val displayManager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        bgVirtualDisplay = displayManager.createVirtualDisplay(
            "AutoVideoBgHold", 2, 2, 160, reader.surface, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
        )
        bgVirtualDisplay?.display?.let { display ->
            bgPresentation = VideoPresentation(carContext, display, wv)
            bgPresentation?.show()
        }
    }

    private fun releaseBackgroundSurface() {
        bgPresentation?.detachWebView()
        bgPresentation?.dismiss()
        bgPresentation = null
        bgVirtualDisplay?.release()
        bgVirtualDisplay = null
        bgImageReader?.close()
        bgImageReader = null
    }

    private fun getOrCreateWebView(): WebView {
        persistentWebView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)

        val newWebView = object : WebView(carContext.applicationContext) {
            override fun onWindowVisibilityChanged(visibility: Int) {
                super.onWindowVisibilityChanged(View.VISIBLE)
            }
        }.apply {
            setBackgroundColor(Color.BLACK)
            visibility = View.INVISIBLE
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

            if (mode == PlayerMode.IPTV) {
                settings.loadWithOverviewMode = false
                settings.useWideViewPort = false
                settings.builtInZoomControls = false
                settings.textZoom = 100
                setInitialScale(100)
            } else {
                // Masaustu tablet genisligi (1024px) ve %50 metin/eleman olcegi ile ekrana tam sigdir
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.textZoom = 52
                setInitialScale(78)
            }

            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 13; Pixel Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

            cookieManager.setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (presentation?.hasCustomView() != true) view?.visibility = View.INVISIBLE
                    view?.scrollTo(0, 0)
                    if (url != null && url != "about:blank") currentUrl = url
                    view?.evaluateJavascript(antiPauseJs, null)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (presentation?.hasCustomView() != true && url != "about:blank") view?.visibility = View.VISIBLE
                    view?.evaluateJavascript(antiPauseJs, null)
                    if (mode != PlayerMode.IPTV) view?.evaluateJavascript(fitViewportJs, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (presentation?.hasCustomView() != true && url != "about:blank") view?.visibility = View.VISIBLE
                    if (url != null && url != "about:blank") currentUrl = url
                    view?.evaluateJavascript(antiPauseJs, null)
                    if (mode != PlayerMode.IPTV) view?.evaluateJavascript(fitViewportJs, null)
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    if (view == null) return
                    presentation?.showCustomView(view, callback) ?: callback?.onCustomViewHidden()
                }

                override fun onHideCustomView() {
                    presentation?.exitFullScreen()
                }
            }
        }

        persistentWebView = newWebView
        return newWebView
    }

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            if (isClosing) return
            val surface = surfaceContainer.surface ?: return
            val width = surfaceContainer.width
            val height = surfaceContainer.height
            if (width <= 0 || height <= 0) return

            detachDisplayOnly()
            releaseBackgroundSurface()
            acquireCarAudioFocus()

            val isFirstInit = (persistentWebView == null)
            val webView = getOrCreateWebView()
            val targetAfterSearch = pendingUrl
            pendingUrl = null

            val displayManager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            virtualDisplay = displayManager.createVirtualDisplay(
                "AutoVideoDisplay",
                width,
                height,
                DisplayMetrics.DENSITY_LOW,
                surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            )

            virtualDisplay?.display?.let { display ->
                presentation = VideoPresentation(carContext, display, webView)
                presentation?.show()

                if (isFirstInit) {
                    if (mode == PlayerMode.IPTV) {
                        webView.loadDataWithBaseURL("https://localhost/", buildIptvHtml(), "text/html", "UTF-8", null)
                    } else {
                        val initial = targetAfterSearch ?: currentUrl
                        currentUrl = initial
                        webView.loadUrl(initial)
                    }
                } else if (targetAfterSearch != null) {
                    if (mode == PlayerMode.IPTV) {
                        val escaped = targetAfterSearch.replace("'", "\\'")
                        webView.evaluateJavascript("window.loadExternalM3u && window.loadExternalM3u('$escaped');", null)
                    } else {
                        currentUrl = targetAfterSearch
                        webView.visibility = View.INVISIBLE
                        webView.loadUrl(targetAfterSearch)
                    }
                } else {
                    webView.visibility = View.VISIBLE
                    ensureWebViewPlaying()
                }
            }
        }

        override fun onClick(x: Float, y: Float) {
            if (!isClosing) presentation?.sendTouch(x, y)
        }

        override fun onScroll(distanceX: Float, distanceY: Float) {
            if (isClosing) return
            if (mode == PlayerMode.IPTV) {
                persistentWebView?.evaluateJavascript("window.scrollChannelList && window.scrollChannelList(${distanceY.toInt()});", null)
            } else {
                presentation?.sendScroll(distanceX, distanceY)
            }
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            if (!isClosing && persistentWebView != null) attachToBackgroundSurface()
            detachDisplayOnly()
            if (!isClosing) {
                ensureWebViewPlaying()
                mainHandler.postDelayed({ if (!isClosing) ensureWebViewPlaying() }, 100)
                mainHandler.postDelayed({ if (!isClosing) ensureWebViewPlaying() }, 350)
            }
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isClosing = false
                acquireCarAudioFocus()
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                closeAndReturnToMenu(popScreen = false)
            }
        })
    }

    private fun detachDisplayOnly() {
        CookieManager.getInstance().flush()
        presentation?.detachWebView()
        presentation?.dismiss()
        presentation = null
        virtualDisplay?.release()
        virtualDisplay = null
        if (!isClosing) {
            persistentWebView?.onResume()
            persistentWebView?.resumeTimers()
        }
    }

    private fun destroyPersistentWebView() {
        mainHandler.removeCallbacksAndMessages(null)
        CookieManager.getInstance().flush()
        persistentWebView?.let { wv ->
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.onPause()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.destroy()
        }
        persistentWebView = null
    }

    private fun closeAndReturnToMenu(popScreen: Boolean) {
        isClosing = true
        releaseCarAudioFocus()
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        releaseBackgroundSurface()
        detachDisplayOnly()
        destroyPersistentWebView()
        if (popScreen) screenManager.pop()
    }

    override fun onGetTemplate(): Template {
        val stripBuilder = ActionStrip.Builder()
            .addAction(Action.Builder().setTitle("Menu").setOnClickListener { closeAndReturnToMenu(popScreen = true) }.build())

        when (mode) {
            PlayerMode.BROWSER -> {
                stripBuilder
                    .addAction(Action.Builder().setTitle("Geri").setOnClickListener {
                        if (presentation?.exitFullScreen() == true) return@setOnClickListener
                        persistentWebView?.let { wv ->
                            if (wv.canGoBack()) { wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.goBack() }
                        }
                    }.build())
                    .addAction(Action.Builder().setTitle("Git / Ara").setOnClickListener {
                        screenManager.push(InputSearchScreen(carContext, "Site adresi (orn: twitch.tv) veya arama...") { input ->
                            val target = buildBrowserUrl(input)
                            if (target != null) {
                                pendingUrl = target
                                currentUrl = target
                                presentation?.exitFullScreen()
                                persistentWebView?.let { wv -> wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.loadUrl(target) }
                            }
                        })
                    }.build())
                    .addAction(Action.Builder().setTitle("Google").setOnClickListener {
                        currentUrl = "https://www.google.com"
                        presentation?.exitFullScreen()
                        persistentWebView?.let { wv -> wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.loadUrl(currentUrl) }
                    }.build())
            }
            PlayerMode.YOUTUBE -> {
                stripBuilder
                    .addAction(Action.Builder().setTitle("Geri").setOnClickListener {
                        if (presentation?.exitFullScreen() == true) return@setOnClickListener
                        persistentWebView?.let { wv ->
                            if (wv.canGoBack()) { wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.goBack() }
                        }
                    }.build())
                    .addAction(Action.Builder().setTitle("Ara").setOnClickListener {
                        screenManager.push(InputSearchScreen(carContext, "YouTube'da ara...") { query ->
                            if (query.isNotBlank()) {
                                val target = "https://m.youtube.com/results?search_query=${Uri.encode(query.trim())}"
                                pendingUrl = target
                                currentUrl = target
                                presentation?.exitFullScreen()
                                persistentWebView?.let { wv -> wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.loadUrl(target) }
                            }
                        })
                    }.build())
                    .addAction(Action.Builder().setTitle("Ana Sayfa").setOnClickListener {
                        currentUrl = "https://m.youtube.com"
                        presentation?.exitFullScreen()
                        persistentWebView?.let { wv -> wv.visibility = View.INVISIBLE; wv.stopLoading(); wv.loadUrl(currentUrl) }
                    }.build())
            }
            PlayerMode.IPTV -> {
                stripBuilder
                    .addAction(Action.Builder().setTitle("Kanallar").setOnClickListener {
                        persistentWebView?.evaluateJavascript("window.toggleDrawer && window.toggleDrawer();", null)
                    }.build())
                    .addAction(Action.Builder().setTitle("M3U Ekle").setOnClickListener {
                        screenManager.push(InputSearchScreen(carContext, "Ozel M3U linki yapistirin...") { urlInput ->
                            val clean = urlInput.trim()
                            if (clean.startsWith("http")) {
                                pendingUrl = clean
                                val escaped = clean.replace("'", "\\'")
                                persistentWebView?.evaluateJavascript("window.loadExternalM3u && window.loadExternalM3u('$escaped');", null)
                            }
                        })
                    }.build())
            }
        }

        return NavigationTemplate.Builder().setActionStrip(stripBuilder.build()).build()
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
        private val webView: WebView
    ) : Presentation(context, display) {
        private lateinit var rootContainer: FrameLayout
        private var customView: View? = null
        private var customViewCallback: WebChromeClient.CustomViewCallback? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.setDecorFitsSystemWindows(false)
            rootContainer = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                setPadding(0, 0, 0, 0)
            }
            (webView.parent as? ViewGroup)?.removeView(webView)
            rootContainer.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setContentView(rootContainer)
        }

        fun hasCustomView(): Boolean = customView != null

        fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback?) {
            if (customView != null) { callback?.onCustomViewHidden(); return }
            customView = view
            customViewCallback = callback
            webView.visibility = View.GONE
            rootContainer.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        fun detachWebView() {
            exitFullScreen()
            if (::rootContainer.isInitialized) rootContainer.removeView(webView)
        }

        fun exitFullScreen(): Boolean {
            val view = customView ?: return false
            rootContainer.removeView(view)
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
            webView.visibility = View.VISIBLE
            return true
        }

        fun sendTouch(x: Float, y: Float) {
            val targetView: View = customView ?: webView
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
            webView.scrollBy(distanceX.toInt(), distanceY.toInt())
        }
    }
}
