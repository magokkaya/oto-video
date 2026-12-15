package com.kisisel.autovideo

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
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

enum class PlayerMode {
    YOUTUBE,
    BROWSER,
    IPTV
}

class MainMenuScreen(carContext: CarContext) : Screen(carContext) {

    private var virtualDisplay: VirtualDisplay? = null
    private var menuPresentation: MenuPresentation? = null

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
            val surface = surfaceContainer.surface ?: return
            val width = surfaceContainer.width
            val height = surfaceContainer.height
            val dpi = surfaceContainer.dpi
            if (width <= 0 || height <= 0) return

            releaseMenuDisplay()

            val displayManager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            virtualDisplay = displayManager.createVirtualDisplay(
                "AutoMenuDisplay",
                width,
                height,
                dpi,
                surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            )

            virtualDisplay?.display?.let { display ->
                menuPresentation = MenuPresentation(
                    context = carContext,
                    display = display,
                    onSelectYoutube = {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.YOUTUBE))
                    },
                    onSelectTv = {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.IPTV))
                    },
                    onSelectBrowser = {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.BROWSER))
                    }
                )
                menuPresentation?.show()
            }
        }

        override fun onClick(x: Float, y: Float) {
            menuPresentation?.handleTouch(x, y)
        }

        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
            releaseMenuDisplay()
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
            }

            override fun onDestroy(owner: LifecycleOwner) {
                releaseMenuDisplay()
            }
        })
    }

    private fun releaseMenuDisplay() {
        menuPresentation?.dismiss()
        menuPresentation = null
        virtualDisplay?.release()
        virtualDisplay = null
    }

    override fun onGetTemplate(): Template {
        val strip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("YouTube")
                    .setOnClickListener {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.YOUTUBE))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Canli TV")
                    .setOnClickListener {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.IPTV))
                    }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Tarayici")
                    .setOnClickListener {
                        releaseMenuDisplay()
                        screenManager.push(VideoPlayerScreen(carContext, PlayerMode.BROWSER))
                    }
                    .build()
            )
            .build()

        return NavigationTemplate.Builder()
            .setActionStrip(strip)
            .build()
    }

    private class MenuPresentation(
        context: Context,
        display: Display,
        private val onSelectYoutube: () -> Unit,
        private val onSelectTv: () -> Unit,
        private val onSelectBrowser: () -> Unit
    ) : Presentation(context, display) {

        private lateinit var rootLayout: FrameLayout
        private lateinit var ytCard: TextView
        private lateinit var tvCard: TextView
        private lateinit var webCard: TextView

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)

            rootLayout = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
            }

            val bgImage = ImageView(context).apply {
                setImageResource(R.drawable.arkaplan)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            rootLayout.addView(bgImage)

            val overlay = View(context).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(
                        Color.argb(190, 10, 12, 18),
                        Color.argb(95, 10, 12, 18),
                        Color.argb(170, 10, 12, 18)
                    )
                )
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            rootLayout.addView(overlay)

            val contentRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(48, 24, 48, 24)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }

            val leftCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val emblemSize = 145
            val emblemView = ImageView(context).apply {
                setImageBitmap(createCarEmblem(emblemSize))
                layoutParams = LinearLayout.LayoutParams(emblemSize, emblemSize).apply {
                    bottomMargin = 12
                }
            }
            leftCol.addView(emblemView)

            val titleView = TextView(context).apply {
                text = "OTO VİDEO"
                textSize = 26f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                setShadowLayer(6f, 0f, 2f, Color.BLACK)
            }
            leftCol.addView(titleView)

            val subTitle = TextView(context).apply {
                text = "Multimedya, Canlı TV & Web"
                textSize = 13f
                setTextColor(Color.parseColor("#E0E4EC"))
                setShadowLayer(4f, 0f, 2f, Color.BLACK)
            }
            leftCol.addView(subTitle)

            contentRow.addView(leftCol)

            val rightCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(24, 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f)
            }

            val ytBg = GradientDrawable().apply {
                setColor(Color.parseColor("#E50914"))
                cornerRadius = 20f
            }
            ytCard = TextView(context).apply {
                text = "▶   YouTube Aç"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = ytBg
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    74
                ).apply {
                    bottomMargin = 14
                }
                setOnClickListener { onSelectYoutube() }
            }
            rightCol.addView(ytCard)

            val tvBg = GradientDrawable().apply {
                setColor(Color.parseColor("#1D4ED8"))
                setStroke(2, Color.argb(130, 147, 197, 253))
                cornerRadius = 20f
            }
            tvCard = TextView(context).apply {
                text = "📺   Canlı TV"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = tvBg
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    74
                ).apply {
                    bottomMargin = 14
                }
                setOnClickListener { onSelectTv() }
            }
            rightCol.addView(tvCard)

            val webBg = GradientDrawable().apply {
                setColor(Color.argb(225, 32, 36, 44))
                setStroke(2, Color.argb(140, 255, 255, 255))
                cornerRadius = 20f
            }
            webCard = TextView(context).apply {
                text = "🌐   Web Tarayıcı"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                background = webBg
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    74
                )
                setOnClickListener { onSelectBrowser() }
            }
            rightCol.addView(webCard)

            contentRow.addView(rightCol)
            rootLayout.addView(contentRow)
            setContentView(rootLayout)
        }

        fun handleTouch(x: Float, y: Float) {
            val touchX = x.toInt()
            val touchY = y.toInt()

            if (::ytCard.isInitialized) {
                val ytRect = Rect()
                ytCard.getGlobalVisibleRect(ytRect)
                if (ytRect.contains(touchX, touchY)) {
                    onSelectYoutube()
                    return
                }
            }

            if (::tvCard.isInitialized) {
                val tvRect = Rect()
                tvCard.getGlobalVisibleRect(tvRect)
                if (tvRect.contains(touchX, touchY)) {
                    onSelectTv()
                    return
                }
            }

            if (::webCard.isInitialized) {
                val webRect = Rect()
                webCard.getGlobalVisibleRect(webRect)
                if (webRect.contains(touchX, touchY)) {
                    onSelectBrowser()
                    return
                }
            }
        }

        private fun createCarEmblem(size: Int): Bitmap {
            val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val cx = size / 2f
            val cy = size / 2f
            val outerRadius = size * 0.46f

            val metalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, size.toFloat(), size.toFloat(),
                    intArrayOf(Color.parseColor("#F2F4F8"), Color.parseColor("#6E7685"), Color.parseColor("#DCE1EA")),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, outerRadius, metalPaint)

            val redRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E50914")
                style = Paint.Style.STROKE
                strokeWidth = size * 0.03f
            }
            canvas.drawCircle(cx, cy, outerRadius * 0.87f, redRingPaint)

            val rawBitmap = BitmapFactory.decodeResource(context.resources, R.drawable.amblem)
            if (rawBitmap != null) {
                val innerDiameter = (outerRadius * 1.66f).toInt()
                val minSide = minOf(rawBitmap.width, rawBitmap.height)
                val cropX = (rawBitmap.width - minSide) / 2
                val cropY = (rawBitmap.height - minSide) / 4
                val cropped = Bitmap.createBitmap(rawBitmap, cropX, cropY.coerceAtLeast(0), minSide, minSide)
                val scaled = Bitmap.createScaledBitmap(cropped, innerDiameter, innerDiameter, true)

                val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
                canvas.save()
                val offset = cx - innerDiameter / 2f
                canvas.translate(offset, offset)
                canvas.drawCircle(innerDiameter / 2f, innerDiameter / 2f, innerDiameter / 2f, photoPaint)
                canvas.restore()
            }

            val badgeY = cy + outerRadius * 0.86f
            val badgeRadius = size * 0.11f
            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181B22") }
            val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#D0D5DD")
                style = Paint.Style.STROKE
                strokeWidth = size * 0.015f
            }
            canvas.drawCircle(cx, badgeY, badgeRadius, badgeBgPaint)
            canvas.drawCircle(cx, badgeY, badgeRadius, badgeBorderPaint)

            val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E50914") }
            val path = Path().apply {
                moveTo(cx - badgeRadius * 0.3f, badgeY - badgeRadius * 0.4f)
                lineTo(cx + badgeRadius * 0.45f, badgeY)
                lineTo(cx - badgeRadius * 0.3f, badgeY + badgeRadius * 0.4f)
                close()
            }
            canvas.drawPath(path, playPaint)

            return output
        }
    }
}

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
        PlayerMode.IPTV -> "https://tv-trt1.medya.trt.com.tr/"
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

            document.addEventListener('touchstart', function() {
                window.__otoLastTouch = Date.now();
            }, true);
            document.addEventListener('click', function() {
                window.__otoLastTouch = Date.now();
            }, true);

            try {
                Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
            } catch (e) {}

            document.addEventListener('visibilitychange', function(e) {
                e.stopImmediatePropagation();
            }, true);

            var origPause = HTMLMediaElement.prototype.pause;
            HTMLMediaElement.prototype.pause = function() {
                var isManual = (Date.now() - window.__otoLastTouch) < 1200;
                if (isManual) {
                    window.__otoUserPaused = true;
                    return origPause.apply(this, arguments);
                }
                if (!window.__otoUserPaused && !this.ended) {
                    return;
                }
                return origPause.apply(this, arguments);
            };

            var origPlay = HTMLMediaElement.prototype.play;
            HTMLMediaElement.prototype.play = function() {
                window.__otoUserPaused = false;
                return origPlay.apply(this, arguments);
            };
        })();
    """.trimIndent()

    // Sade, tam ekran video + tek dokunusla acilan sade kanal listesi
    private fun buildIptvHtml(): String = """
        <!DOCTYPE html>
        <html lang="tr">
        <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
        <script src="https://cdn.jsdelivr.net/npm/hls.js@1.5.13/dist/hls.min.js"></script>
        <style>
            * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-tap-highlight-color: transparent; }
            html, body { width: 100%; height: 100%; background: #000; color: #fff; font-family: system-ui, -apple-system, sans-serif; overflow: hidden; }
            #vid { position: fixed; inset: 0; width: 100vw; height: 100vh; object-fit: contain; background: #000; }
            #titlePill {
                position: fixed; top: 14px; left: 16px;
                background: rgba(15, 18, 26, 0.72);
                padding: 6px 14px; border-radius: 10px;
                font-size: 14px; font-weight: 700; letter-spacing: 0.3px;
                pointer-events: none; transition: opacity 0.3s;
            }
            #drawer {
                position: fixed; inset: 0;
                background: rgba(8, 10, 16, 0.88);
                display: none; flex-direction: column;
                padding: 58px 20px 16px 20px;
                z-index: 20;
            }
            #drawer.open { display: flex; }
            #grid {
                display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px;
                overflow-y: auto; flex: 1;
            }
            .ch {
                background: #181d2a; color: #f3f4f6;
                border: 1px solid rgba(255,255,255,0.12);
                border-radius: 12px; padding: 14px 10px;
                font-size: 15px; font-weight: 700; text-align: center;
            }
            .ch.active { background: #1d4ed8; border-color: #93c5fd; color: #fff; }
        </style>
        </head>
        <body>
            <video id="vid" autoplay playsinline onclick="toggleDrawer()"></video>
            <div id="titlePill">TRT 1</div>
            <div id="drawer" onclick="toggleDrawer()">
                <div id="grid"></div>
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
                { name: "Habertürk", url: "https://ciner-live.daioncdn.net/haberturktv/haberturktv.m3u8" },
                { name: "Bloomberg HT", url: "https://ciner-live.daioncdn.net/bloomberght/bloomberght.m3u8" },
                { name: "Halk TV", url: "https://halktv-live.daioncdn.net/halktv/halktv.m3u8" },
                { name: "Sözcü TV", url: "https://szctv-live.daioncdn.net/szctv/szctv.m3u8" },
                { name: "CNBC-e", url: "https://cnbce-live.daioncdn.net/cnbce/cnbce.m3u8" }
            ];

            let activeIdx = 0;
            let hls = null;
            let pillTimer = null;
            const video = document.getElementById('vid');
            const drawer = document.getElementById('drawer');
            const titlePill = document.getElementById('titlePill');

            function showPill(text) {
                titlePill.textContent = text;
                titlePill.style.opacity = '1';
                clearTimeout(pillTimer);
                pillTimer = setTimeout(() => { titlePill.style.opacity = '0'; }, 3500);
            }

            function renderGrid() {
                const grid = document.getElementById('grid');
                grid.innerHTML = '';
                channels.forEach((ch, idx) => {
                    const btn = document.createElement('button');
                    btn.className = 'ch' + (idx === activeIdx ? ' active' : '');
                    btn.textContent = ch.name;
                    btn.onclick = (e) => {
                        e.stopPropagation();
                        drawer.classList.remove('open');
                        playChannel(idx);
                    };
                    grid.appendChild(btn);
                });
            }

            window.toggleDrawer = function() {
                drawer.classList.toggle('open');
            };

            function playChannel(idx) {
                activeIdx = idx;
                const ch = channels[idx];
                if (!ch) return;
                showPill(ch.name + ' • Yükleniyor...');
                renderGrid();

                if (hls) {
                    hls.destroy();
                    hls = null;
                }

                // Android WebView yerel HLS destegi varsa dogrudan oynat, yoksa hls.js kullan
                if (video.canPlayType('application/vnd.apple.mpegurl')) {
                    video.src = ch.url;
                    video.onloadedmetadata = () => showPill(ch.name);
                    video.play().catch(() => {});
                } else if (window.Hls && Hls.isSupported()) {
                    hls = new Hls({ maxBufferLength: 12, liveSyncDurationCount: 3 });
                    hls.loadSource(ch.url);
                    hls.attachMedia(video);
                    hls.on(Hls.Events.MANIFEST_PARSED, function() {
                        showPill(ch.name);
                        video.play().catch(() => {});
                    });
                    hls.on(Hls.Events.ERROR, function(event, data) {
                        if (data.fatal) {
                            showPill(ch.name + ' (Yayın şu an kapalı)');
                        }
                    });
                } else {
                    video.src = ch.url;
                    video.play().catch(() => {});
                }
            }

            window.loadExternalM3u = function(m3uUrl) {
                showPill('Liste yükleniyor...');
                fetch(m3uUrl)
                    .then(r => r.text())
                    .then(txt => {
                        const lines = txt.split(/\r?\n/);
                        const res = [];
                        let name = '';
                        for (let line of lines) {
                            line = line.trim();
                            if (line.startsWith('#EXTINF:')) {
                                const comma = line.lastIndexOf(',');
                                name = comma !== -1 ? line.substring(comma + 1).trim() : 'Kanal';
                            } else if (line.startsWith('http') && line.includes('.m3u8')) {
                                res.push({ name: name || ('Kanal ' + (res.length + 1)), url: line });
                                name = '';
                            }
                        }
                        if (res.length > 0) {
                            channels = res;
                            playChannel(0);
                        } else {
                            showPill('Kanal bulunamadı');
                        }
                    })
                    .catch(() => showPill('M3U yüklenemedi'));
            };

            renderGrid();
            playChannel(0);
        </script>
        </body>
        </html>
    """.trimIndent()

    private fun requestPersistentAudioFocus() {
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
                        keepWebViewAlive()
                    }
                }
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                null,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        val audioManager = carContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }

    private fun keepWebViewAlive() {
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
            "AutoVideoBgHold",
            2,
            2,
            160,
            reader.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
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
            settings.loadWithOverviewMode = (mode != PlayerMode.IPTV)
            settings.useWideViewPort = (mode != PlayerMode.IPTV)
            settings.builtInZoomControls = (mode != PlayerMode.IPTV)
            settings.displayZoomControls = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

            cookieManager.setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (presentation?.hasCustomView() != true) {
                        view?.visibility = View.INVISIBLE
                    }
                    view?.scrollTo(0, 0)
                    if (url != null && url != "about:blank") {
                        currentUrl = url
                    }
                    view?.evaluateJavascript(antiPauseJs, null)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (presentation?.hasCustomView() != true && url != "about:blank") {
                        view?.visibility = View.VISIBLE
                    }
                    view?.evaluateJavascript(antiPauseJs, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (presentation?.hasCustomView() != true && url != "about:blank") {
                        view?.visibility = View.VISIBLE
                    }
                    if (url != null && url != "about:blank") {
                        currentUrl = url
                    }
                    view?.evaluateJavascript(antiPauseJs, null)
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
            val dpi = surfaceContainer.dpi

            if (width <= 0 || height <= 0) return

            detachDisplayOnly()
            releaseBackgroundSurface()
            requestPersistentAudioFocus()

            val isFirstInit = (persistentWebView == null)
            val webView = getOrCreateWebView()

            val targetAfterSearch = pendingUrl
            pendingUrl = null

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
                presentation = VideoPresentation(carContext, display, webView)
                presentation?.show()

                if (isFirstInit) {
                    if (mode == PlayerMode.IPTV) {
                        webView.loadDataWithBaseURL(
                            "
