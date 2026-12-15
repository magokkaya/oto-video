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
                text = "📺   Canlı TV (IPTV)"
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
        PlayerMode.IPTV -> "https://iptv.local/"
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

    private fun buildIptvHtml(): String = """
        <!DOCTYPE html>
        <html lang="tr">
        <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
        <script src="https://cdn.jsdelivr.net/npm/hls.js@1.5.13/dist/hls.min.js"></script>
        <style>
            * { box-sizing: border-box; margin: 0; padding: 0; user-select: none; -webkit-tap-highlight-color: transparent; }
            body { background: #090b10; color: #fff; font-family: system-ui, -apple-system, sans-serif; display: flex; height: 100vh; overflow: hidden; }
            #playerWrap { flex: 1; position: relative; background: #000; display: flex; align-items: center; justify-content: center; }
            video { width: 100%; height: 100%; object-fit: contain; background: #000; }
            #hud { position: absolute; top: 14px; left: 16px; right: 16px; display: flex; justify-content: space-between; align-items: center; pointer-events: none; }
            #nowTitle { background: rgba(12, 15, 22, 0.82); border: 1px solid rgba(255,255,255,0.18); padding: 8px 16px; border-radius: 12px; font-size: 16px; font-weight: 700; }
            #fsHint { background: rgba(29, 78, 216, 0.85); padding: 8px 14px; border-radius: 12px; font-size: 13px; font-weight: 600; }
            #sidebar { width: 290px; background: #11151f; border-left: 1px solid rgba(255,255,255,0.12); display: flex; flex-direction: column; }
            body.fullscreen #sidebar { display: none; }
            #sideHeader { padding: 14px 16px; font-size: 15px; font-weight: 700; background: #171c29; border-bottom: 1px solid rgba(255,255,255,0.1); display: flex; justify-content: space-between; align-items: center; }
            #list { flex: 1; overflow-y: auto; padding: 10px; }
            .ch { width: 100%; text-align: left; background: #1a2030; color: #f3f4f6; border: 1px solid rgba(255,255,255,0.08); border-radius: 14px; padding: 16px 14px; margin-bottom: 10px; font-size: 17px; font-weight: 700; display: flex; align-items: center; justify-content: space-between; }
            .ch.active { background: #1d4ed8; border-color: #93c5fd; color: #fff; }
            .badge { font-size: 11px; background: rgba(0,0,0,0.35); padding: 3px 8px; border-radius: 8px; }
        </style>
        </head>
        <body>
            <div id="playerWrap" onclick="toggleFull()">
                <video id="vid" autoplay playsinline></video>
                <div id="hud">
                    <div id="nowTitle">TRT 1 HD</div>
                    <div id="fsHint">Tam Ekran İçin Videoya Dokun</div>
                </div>
            </div>
            <div id="sidebar">
                <div id="sideHeader">
                    <span>📺 Canlı Kanallar</span>
                    <span id="countBadge">12</span>
                </div>
                <div id="list"></div>
            </div>
        <script>
            const defaultChannels = [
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

            let channels = [...defaultChannels];
            let activeIdx = 0;
            let hls = null;
            const video = document.getElementById('vid');

            function renderList() {
                const list = document.getElementById('list');
                document.getElementById('countBadge').textContent = channels.length;
                list.innerHTML = '';
                channels.forEach((ch, idx) => {
                    const btn = document.createElement('button');
                    btn.className = 'ch' + (idx === activeIdx ? ' active' : '');
                    btn.innerHTML = '<span>' + ch.name + '</span><span class="badge">CANLI</span>';
                    btn.onclick = (e) => {
                        e.stopPropagation();
                        playChannel(idx);
                    };
                    list.appendChild(btn);
                });
            }

            function playChannel(idx) {
                activeIdx = idx;
                const ch = channels[idx];
                if (!ch) return;
                document.getElementById('nowTitle').textContent = ch.name;
                renderList();

                if (hls) {
                    hls.destroy();
                    hls = null;
                }

                if (window.Hls && Hls.isSupported()) {
                    hls = new Hls({ maxBufferLength: 15, liveSyncDurationCount: 3 });
                    hls.loadSource(ch.url);
                    hls.attachMedia(video);
                    hls.on(Hls.Events.MANIFEST_PARSED, function() {
                        video.play().catch(() => {});
                    });
                } else {
                    video.src = ch.url;
                    video.play().catch(() => {});
                }
            }

            function toggleFull() {
                document.body.classList.toggle('fullscreen');
                const isFs = document.body.classList.contains('fullscreen');
                document.getElementById('fsHint').textContent = isFs ? 'Kanal Listesi İçin Dokun' : 'Tam Ekran İçin Videoya Dokun';
            }

            window.loadExternalM3u = function(m3uUrl) {
                document.getElementById('nowTitle').textContent = 'Liste yükleniyor...';
                fetch(m3uUrl)
                    .then(r => r.text())
                    .then(txt => {
                        const parsed = parseM3u(txt);
                        if (parsed.length > 0) {
                            channels = parsed;
                            playChannel(0);
                        } else {
                            document.getElementById('nowTitle').textContent = 'Kanal bulunamadı';
                        }
                    })
                    .catch(() => {
                        document.getElementById('nowTitle').textContent = 'M3U yüklenemedi';
                    });
            };

            function parseM3u(text) {
                const lines = text.split(/\r?\n/);
                const res = [];
                let pendingName = '';
                for (let line of lines) {
                    line = line.trim();
                    if (line.startsWith('#EXTINF:')) {
                        const comma = line.lastIndexOf(',');
                        pendingName = comma !== -1 ? line.substring(comma + 1).trim() : 'Kanal';
                    } else if (line.startsWith('http') && line.includes('.m3u8')) {
                        res.push({ name: pendingName || ('Kanal ' + (res.length + 1)), url: line });
                        pendingName = '';
                    }
                }
                return res;
            }

            renderList();
            playChannel(0);

            // Arka planda acik kaynakli Turkiye M3U listesinden ek calisan kanallari cek
            fetch('https://iptv-org.github.io/iptv/countries/tr.m3u')
                .then(r => r.text())
                .then(txt => {
                    const extra = parseM3u(txt);
                    const existingUrls = new Set(channels.map(c => c.url));
                    for (const item of extra) {
                        if (!existingUrls.has(item.url) && channels.length < 45) {
                            existingUrls.add(item.url);
                            channels.push(item);
                        }
                    }
                    renderList();
                })
                .catch(() => {});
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
                            "https://iptv.local/",
                            buildIptvHtml(),
                            "text/html",
                            "UTF-8",
                            null
                        )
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
                    keepWebViewAlive()
                }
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
            if (!isClosing && persistentWebView != null) {
                attachToBackgroundSurface()
            }
            detachDisplayOnly()
            if (!isClosing) {
                keepWebViewAlive()
                mainHandler.postDelayed({ if (!isClosing) keepWebViewAlive() }, 100)
                mainHandler.postDelayed({ if (!isClosing) keepWebViewAlive() }, 350)
            }
        }
    }

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                isClosing = false
                requestPersistentAudioFocus()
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
        abandonAudioFocus()
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        releaseBackgroundSurface()
        detachDisplayOnly()
        destroyPersistentWebView()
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
                        if (presentation?.exitFullScreen() == true) return@setOnClickListener
                        persistentWebView?.let { wv ->
                            if (wv.canGoBack()) {
                                wv.visibility = View.INVISIBLE
                                wv.stopLoading()
                                wv.goBack()
                            }
                        }
                    }
                    .build()
            )

        when (mode) {
            PlayerMode.BROWSER -> {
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
                                            presentation?.exitFullScreen()
                                            persistentWebView?.let { wv ->
                                                wv.visibility = View.INVISIBLE
                                                wv.stopLoading()
                                                wv.loadUrl(target)
                                            }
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
                                presentation?.exitFullScreen()
                                persistentWebView?.let { wv ->
                                    wv.visibility = View.INVISIBLE
                                    wv.stopLoading()
                                    wv.loadUrl(currentUrl)
                                }
                            }
                            .build()
                    )
            }
            PlayerMode.YOUTUBE -> {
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
                                            presentation?.exitFullScreen()
                                            persistentWebView?.let { wv ->
                                                wv.visibility = View.INVISIBLE
                                                wv.stopLoading()
                                                wv.loadUrl(target)
                                            }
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
                                presentation?.exitFullScreen()
                                persistentWebView?.let { wv ->
                                    wv.visibility = View.INVISIBLE
                                    wv.stopLoading()
                                    wv.loadUrl(currentUrl)
                                }
                            }
                            .build()
                    )
            }
            PlayerMode.IPTV -> {
                stripBuilder
                    .addAction(
                        Action.Builder()
                            .setTitle("M3U Link")
                            .setOnClickListener {
                                screenManager.push(
                                    InputSearchScreen(
                                        carContext,
                                        hint = "Ozel M3U linki yapistirin..."
                                    ) { urlInput ->
                                        val clean = urlInput.trim()
                                        if (clean.startsWith("http")) {
                                            pendingUrl = clean
                                            val escaped = clean.replace("'", "\\'")
                                            persistentWebView?.evaluateJavascript(
                                                "window.loadExternalM3u && window.loadExternalM3u('$escaped');",
                                                null
                                            )
                                        }
                                    }
                                )
                            }
                            .build()
                    )
                    .addAction(
                        Action.Builder()
                            .setTitle("Yenile")
                            .setOnClickListener {
                                persistentWebView?.loadDataWithBaseURL(
                                    "https://iptv.local/",
                                    buildIptvHtml(),
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            }
                            .build()
                    )
            }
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
        private val webView: WebView
    ) : Presentation(context, display) {
        private lateinit var rootContainer: FrameLayout
        private var customView: View? = null
        private var customViewCallback: WebChromeClient.CustomViewCallback? = null

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)

            rootContainer = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
            }

            (webView.parent as? ViewGroup)?.removeView(webView)
            rootContainer.addView(
                webView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            setContentView(rootContainer)
        }

        fun hasCustomView(): Boolean = customView != null

        fun showCustomView(view: View, callback: WebChromeClient.CustomViewCallback?) {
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

        fun detachWebView() {
            exitFullScreen()
            if (::rootContainer.isInitialized) {
                rootContainer.removeView(webView)
            }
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
