package com.floattube.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.net.URLEncoder

class FloatingPlayerService : Service() {

    companion object {
        const val CHANNEL_ID = "floattube_media_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_STOP = "com.floattube.app.ACTION_STOP"
        const val EXTRA_VIDEO_ID = "extra_video_id"
        const val EXTRA_PLAYLIST_ID = "extra_playlist_id"
        const val EXTRA_ORIGINAL_URL = "extra_original_url"

        private const val PREFS_NAME = "floattube_window_prefs"
        private const val KEY_WIDTH = "window_width"
        private const val KEY_X = "window_x"
        private const val KEY_Y = "window_y"
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var windowParams: WindowManager.LayoutParams

    private lateinit var llPlayerContainer: LinearLayout
    private lateinit var llControlBar: LinearLayout
    private lateinit var tvDragHandle: TextView
    private lateinit var btnMinimize: TextView
    private lateinit var btnShrink: TextView
    private lateinit var btnEnlarge: TextView
    private lateinit var btnGhost: TextView
    private lateinit var btnClose: TextView
    private lateinit var flWebViewContainer: FrameLayout
    private lateinit var wvPlayer: WebView
    private lateinit var tvPlayerOverlayMessage: TextView
    private lateinit var llBubbleView: LinearLayout

    private lateinit var prefs: SharedPreferences

    private var currentWidthDp = 300
    private var isGhostMode = false
    private var currentAlphaIndex = 0
    private val alphaSteps = floatArrayOf(1.0f, 0.6f, 0.3f)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)

        createNotificationChannel()
        startForegroundServiceNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null && ACTION_STOP == intent.action) {
            stopSelf()
            return START_NOT_STICKY
        }

        val videoId = intent?.getStringExtra(EXTRA_VIDEO_ID)
        val playlistId = intent?.getStringExtra(EXTRA_PLAYLIST_ID)

        if (overlayView == null) {
            initOverlayView()
        }

        if (checkIsOffline()) {
            showOverlayMessage("No connection\nPlease check your internet connection.")
        } else {
            hideOverlayMessage()
            loadYouTubePlayer(videoId, playlistId)
        }

        return START_STICKY
    }

    private fun initOverlayView() {
        val inflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        overlayView = inflater.inflate(R.layout.overlay_player, null)

        llPlayerContainer = overlayView!!.findViewById(R.id.llPlayerContainer)
        llControlBar = overlayView!!.findViewById(R.id.llControlBar)
        tvDragHandle = overlayView!!.findViewById(R.id.tvDragHandle)
        btnMinimize = overlayView!!.findViewById(R.id.btnMinimize)
        btnShrink = overlayView!!.findViewById(R.id.btnShrink)
        btnEnlarge = overlayView!!.findViewById(R.id.btnEnlarge)
        btnGhost = overlayView!!.findViewById(R.id.btnGhost)
        btnClose = overlayView!!.findViewById(R.id.btnClose)
        flWebViewContainer = overlayView!!.findViewById(R.id.flWebViewContainer)
        wvPlayer = overlayView!!.findViewById(R.id.wvPlayer)
        tvPlayerOverlayMessage = overlayView!!.findViewById(R.id.tvPlayerOverlayMessage)
        llBubbleView = overlayView!!.findViewById(R.id.llBubbleView)

        setupWindowLayoutParams()
        setupDragAndResizeListeners()
        setupWebView()

        windowManager.addView(overlayView, windowParams)
    }

    private fun setupWindowLayoutParams() {
        val density = resources.displayMetrics.density
        currentWidthDp = prefs.getInt(KEY_WIDTH, 300)
        val savedX = prefs.getInt(KEY_X, 100)
        val savedY = prefs.getInt(KEY_Y, 200)

        val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = (currentWidthDp * density).toInt()
        val videoHeightPx = (widthPx * 9) / 16
        val controlBarHeightPx = (32 * density).toInt()
        val totalHeightPx = videoHeightPx + controlBarHeightPx + (4 * density).toInt()

        windowParams = WindowManager.LayoutParams(
            widthPx,
            totalHeightPx,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = savedX
            y = savedY
        }

        updateContainerDimensions(widthPx, videoHeightPx)
    }

    private fun updateContainerDimensions(widthPx: Int, videoHeightPx: Int) {
        val density = resources.displayMetrics.density
        val controlBarHeightPx = (32 * density).toInt()

        val webViewParams = flWebViewContainer.layoutParams
        webViewParams.width = widthPx
        webViewParams.height = videoHeightPx
        flWebViewContainer.layoutParams = webViewParams

        windowParams.width = widthPx
        windowParams.height = videoHeightPx + controlBarHeightPx + (4 * density).toInt()

        if (overlayView != null && overlayView!!.isAttachedToWindow) {
            windowManager.updateViewLayout(overlayView, windowParams)
        }

        prefs.edit().putInt(KEY_WIDTH, currentWidthDp).apply()
    }

    private fun setupDragAndResizeListeners() {
        // Drag window handle listener
        llControlBar.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = windowParams.x
                        initialY = windowParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        windowParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        windowParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(overlayView, windowParams)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit().putInt(KEY_X, windowParams.x).putInt(KEY_Y, windowParams.y).apply()
                        return true
                    }
                }
                return false
            }
        })

        // Minimize into floating bubble
        btnMinimize.setOnClickListener {
            llPlayerContainer.visibility = View.GONE
            llBubbleView.visibility = View.VISIBLE

            val density = resources.displayMetrics.density
            val bubbleSizePx = (60 * density).toInt()
            windowParams.width = bubbleSizePx
            windowParams.height = bubbleSizePx
            windowManager.updateViewLayout(overlayView, windowParams)
        }

        // Restore from bubble
        llBubbleView.setOnClickListener {
            llBubbleView.visibility = View.GONE
            llPlayerContainer.visibility = View.VISIBLE

            val density = resources.displayMetrics.density
            val widthPx = (currentWidthDp * density).toInt()
            val videoHeightPx = (widthPx * 9) / 16
            updateContainerDimensions(widthPx, videoHeightPx)
        }

        // Shrink button
        btnShrink.setOnClickListener {
            if (currentWidthDp > 180) {
                currentWidthDp -= 40
                if (currentWidthDp < 180) currentWidthDp = 180
                val density = resources.displayMetrics.density
                val widthPx = (currentWidthDp * density).toInt()
                val videoHeightPx = (widthPx * 9) / 16
                updateContainerDimensions(widthPx, videoHeightPx)
            }
        }

        // Enlarge button
        btnEnlarge.setOnClickListener {
            if (currentWidthDp < 520) {
                currentWidthDp += 40
                if (currentWidthDp > 520) currentWidthDp = 520
                val density = resources.displayMetrics.density
                val widthPx = (currentWidthDp * density).toInt()
                val videoHeightPx = (widthPx * 9) / 16
                updateContainerDimensions(widthPx, videoHeightPx)
            }
        }

        // Ghost mode button (100% -> 60% -> 30% -> 100%)
        btnGhost.setOnClickListener {
            currentAlphaIndex = (currentAlphaIndex + 1) % alphaSteps.size
            val targetAlpha = alphaSteps[currentAlphaIndex]
            overlayView?.alpha = targetAlpha
        }

        // Close button
        btnClose.setOnClickListener {
            stopSelf()
        }
    }

    private fun setupWebView() {
        val settings = wvPlayer.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.userAgentString = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/116.0.0.0 Mobile Safari/537.36"

        wvPlayer.setBackgroundColor(Color.BLACK)
        wvPlayer.webChromeClient = android.webkit.WebChromeClient()
        wvPlayer.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                return false
            }
        }
        wvPlayer.addJavascriptInterface(WebAppInterface(), "AndroidBridge")
    }

    private fun loadYouTubePlayer(videoId: String?, playlistId: String?) {
        val htmlContent = buildPlayerHtml(videoId, playlistId)
        wvPlayer.loadDataWithBaseURL(
            "https://com.floattube.app",
            htmlContent,
            "text/html",
            "UTF-8",
            null
        )
    }

    private fun buildPlayerHtml(videoId: String?, playlistId: String?): String {
        val safeVideoId = videoId ?: ""
        val safePlaylistId = playlistId ?: ""

        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                <style>
                    * { margin: 0; padding: 0; box-sizing: border-box; }
                    html, body { width: 100%; height: 100%; background-color: #000; overflow: hidden; }
                    #player { width: 100%; height: 100%; position: absolute; top: 0; left: 0; }
                </style>
            </head>
            <body>
                <div id="player"></div>
                <script>
                    var tag = document.createElement('script');
                    tag.src = "https://www.youtube.com/iframe_api";
                    var firstScriptTag = document.getElementsByTagName('script')[0];
                    firstScriptTag.parentNode.insertBefore(tag, firstScriptTag);

                    var player;
                    function onYouTubeIframeAPIReady() {
                        var playerConfig = {
                            height: '100%',
                            width: '100%',
                            playerVars: {
                                'autoplay': 1,
                                'playsinline': 1,
                                'rel': 0,
                                'modestbranding': 1,
                                'enablejsapi': 1,
                                'origin': 'https://com.floattube.app'
                            },
                            events: {
                                'onReady': onPlayerReady,
                                'onError': onPlayerError
                            }
                        };

                        if ('$safePlaylistId' !== '') {
                            playerConfig.playerVars.listType = 'playlist';
                            playerConfig.playerVars.list = '$safePlaylistId';
                            if ('$safeVideoId' !== '') {
                                playerConfig.videoId = '$safeVideoId';
                            }
                        } else if ('$safeVideoId' !== '') {
                            playerConfig.videoId = '$safeVideoId';
                        }

                        player = new YT.Player('player', playerConfig);
                    }

                    function onPlayerReady(event) {
                        event.target.playVideo();
                    }

                    function onPlayerError(event) {
                        if (window.AndroidBridge) {
                            window.AndroidBridge.onPlayerError(event.data);
                        }
                    }
                </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun showOverlayMessage(message: String) {
        tvPlayerOverlayMessage.text = message
        tvPlayerOverlayMessage.visibility = View.VISIBLE
    }

    private fun hideOverlayMessage() {
        tvPlayerOverlayMessage.visibility = View.GONE
    }

    private fun checkIsOffline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return true
        val capabilities = cm.getNetworkCapabilities(network) ?: return true
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private inner class WebAppInterface {
        @JavascriptInterface
        fun onPlayerError(errorCode: Int) {
            // Error codes 101, 150, 153 indicate video cannot be embedded
            if (errorCode == 101 || errorCode == 150 || errorCode == 153) {
                tvPlayerOverlayMessage.post {
                    showOverlayMessage("This video can't be played in an embedded player.")
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FloatTube Player Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "FloatTube floating video playback notification"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun startForegroundServiceNotification() {
        val stopIntent = Intent(this, FloatingPlayerService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStopIntent = PendingIntent.getService(
            this,
            0,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mainIntent = Intent(this, MainActivity::class.java)
        val pendingMainIntent = PendingIntent.getActivity(
            this,
            0,
            mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificationBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = notificationBuilder
            .setContentTitle("FloatTube is playing")
            .setContentText("Tap to open app or Stop to close window")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pendingMainIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", pendingStopIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (overlayView != null) {
            try {
                wvPlayer.loadUrl("about:blank")
                wvPlayer.destroy()
                windowManager.removeView(overlayView)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            overlayView = null
        }
    }
}
