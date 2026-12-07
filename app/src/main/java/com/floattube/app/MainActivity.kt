package com.floattube.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var etUrlInput: EditText
    private lateinit var btnPlay: Button
    private lateinit var btnOpenYouTube: Button
    private lateinit var btnStop: Button
    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvErrorMessage: TextView
    private lateinit var llHistoryContainer: LinearLayout
    private lateinit var tvNoHistory: TextView
    private lateinit var tvClearHistory: TextView

    private lateinit var historyManager: HistoryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        historyManager = HistoryManager(this)

        etUrlInput = findViewById(R.id.etUrlInput)
        btnPlay = findViewById(R.id.btnPlay)
        btnOpenYouTube = findViewById(R.id.btnOpenYouTube)
        btnStop = findViewById(R.id.btnStop)
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvErrorMessage = findViewById(R.id.tvErrorMessage)
        llHistoryContainer = findViewById(R.id.llHistoryContainer)
        tvNoHistory = findViewById(R.id.tvNoHistory)
        tvClearHistory = findViewById(R.id.tvClearHistory)

        btnPlay.setOnClickListener {
            startFloatingPlayback(etUrlInput.text.toString())
        }

        btnOpenYouTube.setOnClickListener {
            openYouTubeApp()
        }

        btnStop.setOnClickListener {
            val stopIntent = Intent(this, FloatingPlayerService::class.java).apply {
                action = FloatingPlayerService.ACTION_STOP
            }
            startService(stopIntent)
            Toast.makeText(this, "Floating player stopped", Toast.LENGTH_SHORT).show()
        }

        tvClearHistory.setOnClickListener {
            historyManager.clearHistory()
            renderHistory()
        }

        // Check for Notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        // Handle share intent if app was launched via Share menu
        handleShareIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updatePermissionStatus()
        renderHistory()
    }

    private fun updatePermissionStatus() {
        val hasOverlayPermission = Settings.canDrawOverlays(this)
        if (hasOverlayPermission) {
            tvPermissionStatus.text = "Granted ✓"
            tvPermissionStatus.setTextColor(getColor(android.R.color.holo_green_light))
        } else {
            tvPermissionStatus.text = "Denied ✕ (Tap Play to Grant)"
            tvPermissionStatus.setTextColor(getColor(android.R.color.holo_red_light))
        }
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent != null && Intent.ACTION_SEND == intent.action && "text/plain" == intent.type) {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                etUrlInput.setText(sharedText)
                tvErrorMessage.visibility = View.GONE
                startFloatingPlayback(sharedText)
            }
        }
    }

    private fun openYouTubeApp() {
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply {
            setPackage("com.google.android.youtube")
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))

        try {
            if (appIntent.resolveActivity(packageManager) != null) {
                startActivity(appIntent)
            } else if (webIntent.resolveActivity(packageManager) != null) {
                startActivity(webIntent)
            } else {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
            }
        } catch (e: Exception) {
            try {
                startActivity(webIntent)
            } catch (e2: Exception) {
                Toast.makeText(this, "Unable to open YouTube or browser.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startFloatingPlayback(inputUrl: String) {
        tvErrorMessage.visibility = View.GONE

        // 1. Check Overlay Permission
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Please enable 'Display over other apps' and press Play again", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        // 2. Parse input URL or ID
        val parseResult = UrlParser.parse(inputUrl)
        if (!parseResult.isValid) {
            tvErrorMessage.text = parseResult.errorMessage ?: "Invalid YouTube link"
            tvErrorMessage.visibility = View.VISIBLE
            return
        }

        // 3. Save to history
        historyManager.addLink(inputUrl)
        renderHistory()

        // 4. Start Floating Service
        val serviceIntent = Intent(this, FloatingPlayerService::class.java).apply {
            putExtra(FloatingPlayerService.EXTRA_VIDEO_ID, parseResult.videoId)
            putExtra(FloatingPlayerService.EXTRA_PLAYLIST_ID, parseResult.playlistId)
            putExtra(FloatingPlayerService.EXTRA_ORIGINAL_URL, inputUrl)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        // Send app to background so user sees floating overlay window
        moveTaskToBack(true)
    }

    private fun renderHistory() {
        llHistoryContainer.removeAllViews()
        val history = historyManager.getHistory()

        if (history.isEmpty()) {
            tvNoHistory.visibility = View.VISIBLE
            tvClearHistory.visibility = View.GONE
        } else {
            tvNoHistory.visibility = View.GONE
            tvClearHistory.visibility = View.VISIBLE

            for (item in history) {
                val itemView = TextView(this).apply {
                    text = item
                    setPadding(0, 12, 0, 12)
                    setTextColor(getColor(android.R.color.white))
                    textSize = 13f
                    setOnClickListener {
                        etUrlInput.setText(item)
                        startFloatingPlayback(item)
                    }
                }
                llHistoryContainer.addView(itemView)
            }
        }
    }
}
