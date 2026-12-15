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
                padding: 0 6px
