package com.kisisel.autovideo

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        // 1. Arka Plan Fotografi (Iki kisilik foto)
        val bgImageView = ImageView(this).apply {
            setImageResource(R.drawable.arkaplan)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        rootLayout.addView(bgImageView)

        // 2. Ust ve Alt Kisimlari Hafif Karartan Sinematik Golge Katmani
        val gradientOverlay = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(175, 10, 12, 18),
                    Color.argb(65, 10, 12, 18),
                    Color.argb(215, 10, 12, 18)
                )
            )
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        rootLayout.addView(gradientOverlay)

        // 3. Ana Icerik Dizilimi
        val mainContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(56, 110, 56, 64)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Yuvarlak Metalik-Kirmizi Cerceveli Amblem
        val emblemSize = (140 * resources.displayMetrics.density).toInt()
        val emblemView = ImageView(this).apply {
            setImageBitmap(createFramedEmblem(emblemSize))
            layoutParams = LinearLayout.LayoutParams(emblemSize, emblemSize).apply {
                bottomMargin = 24
            }
        }
        mainContainer.addView(emblemView)

        // Baslik: OTO VIDEO
        val titleView = TextView(this).apply {
            text = "OTO VİDEO"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setShadowLayer(8f, 0f, 3f, Color.argb(180, 0, 0, 0))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 6
            }
        }
        mainContainer.addView(titleView)

        // Alt Baslik
        val subTitleView = TextView(this).apply {
            text = "Android Auto Multimedya & Tarayıcı"
            textSize = 14f
            setTextColor(Color.parseColor("#E0E4EC"))
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 2f, Color.argb(200, 0, 0, 0))
        }
        mainContainer.addView(subTitleView)

        // Orta Bosluk (Arka plandaki iki kisiyi acikta birakmak icin)
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        mainContainer.addView(spacer)

        // Kirmizi Buton: YouTube Hesabiyla Oturum Ac
        val ytButtonBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E50914"))
            cornerRadius = 28f
        }
        val loginButton = Button(this).apply {
            text = "▶   YouTube Hesabıyla Oturum Aç"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = ytButtonBg
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (52 * resources.displayMetrics.density).toInt()
            ).apply {
                bottomMargin = 20
            }
            setOnClickListener {
                startActivity(Intent(this@MainActivity, YouTubeLoginActivity::class.java))
            }
        }
        mainContainer.addView(loginButton)

        // Koyu Gri Buton: Web Tarayici
        val browserButtonBg = GradientDrawable().apply {
            setColor(Color.argb(215, 36, 40, 48))
            setStroke(2, Color.argb(120, 255, 255, 255))
            cornerRadius = 28f
        }
        val browserButton = Button(this).apply {
            text = "🌐   Web Tarayıcı"
            textSize = 15f
            isAllCaps = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = browserButtonBg
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (52 * resources.displayMetrics.density).toInt()
            ).apply {
                bottomMargin = 28
            }
            setOnClickListener {
                startActivity(Intent(this@MainActivity, YouTubeLoginActivity::class.java).apply {
                    putExtra("START_URL", "https://www.google.com")
                })
            }
        }
        mainContainer.addView(browserButton)

        // En Alt Bilgi Yazisi
        val footerText = TextView(this).apply {
            text = "Android Auto ile uyumlu • Hareket halinde kesintisiz multimedya"
            textSize = 11.5f
            setTextColor(Color.parseColor("#B8C0CC"))
            gravity = Gravity.CENTER
        }
        mainContainer.addView(footerText)

        rootLayout.addView(mainContainer)
        setContentView(rootLayout)

        CookieManager.getInstance().flush()
    }

    private fun createFramedEmblem(size: Int): Bitmap {
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val cx = size / 2f
        val cy = size / 2f
        val outerRadius = size * 0.46f

        // Metalik dis halka
        val metalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(Color.parseColor("#F2F4F8"), Color.parseColor("#6E7685"), Color.parseColor("#DCE1EA")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, outerRadius, metalPaint)

        // Kirmizi neon ic halka
        val redRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E50914")
            style = Paint.Style.STROKE
            strokeWidth = size * 0.03f
        }
        canvas.drawCircle(cx, cy, outerRadius * 0.87f, redRingPaint)

        // Amblem fotografini yuvarlak kesip merkeze yerlestir
        val rawBitmap = BitmapFactory.decodeResource(resources, R.drawable.amblem)
        if (rawBitmap != null) {
            val innerDiameter = (outerRadius * 1.66f).toInt()
            val minSide = minOf(rawBitmap.width, rawBitmap.height)
            val cropX = (rawBitmap.width - minSide) / 2
            val cropY = (rawBitmap.height - minSide) / 4 // Yuzu ortalamak icin hafif ustten kirp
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

        // Alt ortadaki kucuk YouTube oynat rozeti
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
        val path = android.graphics.Path().apply {
            moveTo(cx - badgeRadius * 0.3f, badgeY - badgeRadius * 0.4f)
            lineTo(cx + badgeRadius * 0.45f, badgeY)
            lineTo(cx - badgeRadius * 0.3f, badgeY + badgeRadius * 0.4f)
            close()
        }
        canvas.drawPath(path, playPaint)

        return output
    }
}
