package com.moratv.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Collections

/**
 * Full-screen YouTube trailer preview behind the hero, ported from HomeActivity.
 * Keeps the desktop UA, chromeless iframe params, start-timeout fallback, autoplay
 * nudges and paused-state recovery so trailers actually play without any visible
 * play/control/pause icon.
 */
internal class HomeTrailer(private val activity: MainActivity) {
    private val main = Handler(Looper.getMainLooper())
    var view: WebView? by mutableStateOf(null)
        private set
    var alpha by mutableFloatStateOf(0f)
        private set

    private var token = 0
    var playingKey: String? = null
        private set
    private var keys: List<String> = Collections.emptyList()
    private var keyIndex = -1
    private var pending: Runnable? = null
    private var fadeIn: Runnable? = null
    private var startTimeout: Runnable? = null
    private var active = false

    private val bridge = object {
        @JavascriptInterface
        fun onPlaying(t: Int) {
            main.post {
                Log.d("MoraTVTrailer", "onPlaying t=$t token=$token active=$active")
                if (t != token || !active) return@post
                fadeIn?.let { main.removeCallbacks(it) }
                startTimeout?.let { main.removeCallbacks(it); startTimeout = null }
                // Delay reveal slightly so YouTube's initial play UI settles/clears.
                val show = Runnable {
                    if (t != token || !active) return@Runnable
                    view?.alpha = 1f
                    onPlaying?.invoke()
                    alpha = 1f
                }
                fadeIn = show
                main.postDelayed(show, 700L)
            }
        }

        @JavascriptInterface
        fun onError(t: Int, code: Int) {
            Log.d("MoraTVTrailer", "player error code=$code idx=$keyIndex")
            main.post {
                if (t != token || !active) return@post
                fadeIn?.let { main.removeCallbacks(it) }
                startTimeout?.let { main.removeCallbacks(it); startTimeout = null }
                playNextKey(t)
            }
        }
    }

    var onPlaying: (() -> Unit)? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun ensureView(): WebView {
        val existing = view
        if (existing != null) return existing
        val w = WebView(activity).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.TRANSPARENT)
            isFocusable = false
            isFocusableInTouchMode = false
            isClickable = false
            isLongClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
            setOnTouchListener { _, _ -> true }
        }
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // TV user agent renders YouTube's 10-foot overlay (play/back/forward buttons);
            // desktop Chrome serves the clean, chromeless embed instead.
            userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        }
        w.addJavascriptInterface(bridge, "MoraTrailer")
        w.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                Log.d("MoraTVTrailer", "JS: ${cm.message()}")
                return true
            }
        }
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                // Only fade in once YouTube fires PLAYING (state === 1).
                Log.d("MoraTVTrailer", "page finished: $url")
            }
        }
        view = w
        return w
    }

    fun setActive(v: Boolean) {
        Log.d("MoraTVTrailer", "setActive=$v")
        active = v
        if (!v) cancel()
    }

    fun schedule(it: ContinueWatchlist.Item?) {
        cancel()
        if (U.lowMemoryDevice) return
        val delaySecs = U.prefs(activity).getInt(U.P_TRAILER_DELAY, 5)
        Log.d("MoraTVTrailer", "schedule title=${it?.title} delay=$delaySecs active=$active view=${view != null}")
        if (delaySecs <= 0 || it == null || !active) return
        val t = ++token
        val keyTag = it.key()
        val r = Runnable {
            if (t != token || !active) return@Runnable
            U.IO.execute {
                val found = try { Streaming.tmdbTrailerKeys(activity.applicationContext, it) } catch (_: Throwable) { emptyList() }
                Log.d("MoraTVTrailer", "resolved ${found.size} keys for ${it?.title}")
                if (found.isNotEmpty()) main.post {
                    if (t == token && active) {
                        keys = found
                        keyIndex = -1
                        playingKey = keyTag
                        playNextKey(t)
                    }
                }
            }
        }
        pending = r
        main.postDelayed(r, delaySecs * 1000L)
    }

    private fun playNextKey(t: Int) {
        if (t != token || !active) return
        val maxAttempts = keys.size.coerceAtMost(5)
        while (++keyIndex < maxAttempts) {
            val safe = keys[keyIndex].replace("[^A-Za-z0-9_-]".toRegex(), "")
            if (safe.isNotEmpty()) {
                playKey(safe, t)
                return
            }
        }
        Log.d("MoraTVTrailer", "all candidates failed; keeping hero art")
        cancel()
    }

    private fun playKey(safeKey: String, t: Int) {
        Log.d("MoraTVTrailer", "loading key=$safeKey idx=$keyIndex")
        val w = ensureView()
        w.visibility = View.VISIBLE
        w.alpha = 0f
        w.onResume()
        alpha = 0f
        startTimeout?.let { main.removeCallbacks(it) }
        val timeout = Runnable {
            if (t != token || !active) return@Runnable
            Log.d("MoraTVTrailer", "start timeout idx=$keyIndex key=$safeKey")
            playNextKey(t)
        }
        startTimeout = timeout
        main.postDelayed(timeout, 8000L)
        val html = "<!DOCTYPE html><html><head>" +
            "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<meta name='referrer' content='strict-origin-when-cross-origin'>" +
            "<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;pointer-events:none;}" +
            "#player{position:fixed;top:50%;left:50%;" +
            "width:100vw;height:56.25vw;min-height:100vh;min-width:177.78vh;" +
            "transform:translate(-50%,-50%) scale(1.95);transform-origin:center center;" +
            "border:0;pointer-events:none;}" +
            "#mask{position:fixed;inset:0;z-index:10;background:transparent;pointer-events:auto;}</style></head>" +
            "<body><div id='player'></div><div id='mask'></div>" +
            "<script src='https://www.youtube.com/iframe_api'></script>" +
            "<script>" +
            "var T=$t,p,tries=0;" +
            "function nudge(){if(!p)return;try{p.mute();p.playVideo();}catch(x){} }" +
            "setInterval(function(){try{if(p&&p.getPlayerState&&p.getPlayerState()===2){nudge();}}catch(x){}},1200);" +
            "function onYouTubeIframeAPIReady(){" +
            "p=new YT.Player('player',{host:'https://www.youtube-nocookie.com',videoId:'$safeKey'," +
            "playerVars:{autoplay:1,mute:1,controls:0,autohide:1,showinfo:0,modestbranding:1,rel:0,playsinline:1," +
            "iv_load_policy:3,cc_load_policy:0,fs:0,disablekb:1,enablejsapi:1,origin:'https://moratv.app'}," +
            "events:{" +
            "onReady:function(e){try{e.target.mute();e.target.playVideo();}catch(x){} setTimeout(nudge,700); setTimeout(nudge,1800);}," +
            "onStateChange:function(e){" +
            "try{console.log('state='+e.data);}catch(x){}" +
            "if(e.data===1){try{MoraTrailer.onPlaying(T);}catch(x){}}" +
            "else if(e.data===0){try{e.target.seekTo(0);e.target.playVideo();}catch(x){}}" +
            "else if(e.data===-1){if(tries++<3)setTimeout(nudge,400);}" +
            "else if(e.data===2){try{e.target.mute();e.target.playVideo();}catch(x){} setTimeout(nudge,150); setTimeout(nudge,600);}" +
            "}," +
            "onError:function(e){try{MoraTrailer.onError(T,e.data||0);}catch(x){}}" +
            "}});" +
            "}" +
            "</script></body></html>"
        w.loadDataWithBaseURL("https://moratv.app/", html, "text/html", "UTF-8", null)
    }

    fun cancel() {
        token++
        pending?.let { main.removeCallbacks(it) }
        fadeIn?.let { main.removeCallbacks(it) }
        startTimeout?.let { main.removeCallbacks(it) }
        pending = null
        fadeIn = null
        startTimeout = null
        playingKey = null
        keys = Collections.emptyList()
        keyIndex = -1
        alpha = 0f
        view?.let { w ->
            w.animate().cancel()
            w.alpha = 0f
            w.stopLoading()
            w.loadUrl("about:blank")
            w.onPause()
            w.visibility = View.GONE
        }
        onStopped?.invoke()
    }

    var onStopped: (() -> Unit)? = null

    fun destroy() {
        cancel()
        view?.let { w ->
            try {
                (w.parent as? ViewGroup)?.removeView(w)
                w.stopLoading()
                w.destroy()
            } catch (_: Throwable) {
            }
        }
        view = null
    }

    fun isPlaying(key: String?): Boolean = playingKey != null && playingKey == key
}
