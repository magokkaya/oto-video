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
                moveTo(cx - badgeRadius * 0.3f, badgeY - badgeRadius * 0.
