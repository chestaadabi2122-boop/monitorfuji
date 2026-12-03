package com.example.fujimonitor

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var imageView: ImageView
    private lateinit var logView: TextView
    private var client: FujiClient? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val logLines = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        setContentView(buildUi())
        log("Turn on camera Wi-Fi, join its network, then tap Connect.")
    }

    // ---------- UI ----------

    private fun hideSystemBars() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    private fun buildUi(): FrameLayout {
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        // Live view image (fills the screen, keeps aspect ratio)
        imageView = ImageView(this)
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        root.addView(imageView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Debug log (top-left)
        logView = TextView(this)
        logView.setTextColor(Color.GREEN)
        logView.textSize = 11f
        logView.setBackgroundColor(0x88000000.toInt())
        logView.setPadding(12, 8, 12, 8)
        root.addView(
            logView,
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START)
        )

        // Buttons (right edge)
        val buttons = LinearLayout(this)
        buttons.orientation = LinearLayout.VERTICAL
        buttons.gravity = Gravity.CENTER
        buttons.addView(makeButton("Connect") { connect() })
        buttons.addView(makeButton("Shutter") { client?.shutter() })
        buttons.addView(makeButton("Log") { toggleLog() })
        root.addView(
            buttons,
            FrameLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT, Gravity.END)
        )
        return root
    }

    private fun makeButton(label: String, onClick: () -> Unit): Button {
        val button = Button(this)
        button.text = label
        button.setOnClickListener { onClick() }
        return button
    }

    private fun toggleLog() {
        logView.visibility = if (logView.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    private fun log(message: String) {
        mainHandler.post {
            logLines.addLast(message)
            while (logLines.size > 12) logLines.removeFirst()
            logView.text = logLines.joinToString("\n")
        }
    }

    // ---------- Connection ----------

    private fun connect() {
        client?.stop()

        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        networkCallback?.let {
            try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Force traffic over the camera Wi-Fi even though it has no internet.
                cm.bindProcessToNetwork(network)
                log("Wi-Fi bound")
                startClient()
            }

            override fun onUnavailable() {
                log("No Wi-Fi network available")
            }
        }
        networkCallback = callback
        cm.requestNetwork(request, callback, 10000)
    }

    private fun startClient() {
        val newClient = FujiClient(::log) { frame: Bitmap ->
            mainHandler.post { imageView.setImageBitmap(frame) }
        }
        client = newClient
        newClient.start()
    }

    override fun onDestroy() {
        client?.stop()
        super.onDestroy()
    }
}
