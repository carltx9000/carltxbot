package com.tvcast.tv

import android.app.Activity
import android.graphics.Color
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface

/** Receptor do TV Cast: mostra em tela cheia o que o celular manda. */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var info: TextView
    private var socket: DatagramSocket? = null
    @Volatile private var alive = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)

        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.userAgentString = web.settings.userAgentString + " TvCastTV"
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onReceivedError(view: WebView?, errorCode: Int, description: String?, failingUrl: String?) {
                showWaiting("Perdi a conexão com o celular.\nAbra o app TV Cast no celular.")
            }
        }
        web.visibility = View.GONE

        info = TextView(this)
        info.gravity = Gravity.CENTER
        info.setTextColor(Color.WHITE)
        info.textSize = 28f
        info.setBackgroundColor(Color.parseColor("#12102A"))

        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        root.addView(web, lp)
        root.addView(info, lp)
        setContentView(root)
        showWaiting(null)
        Thread { listen() }.apply { isDaemon = true; start() }
    }

    private fun myIp(): String {
        val list = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        return list.filter { it.isUp && !it.isLoopback }
            .flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>() }
            .firstOrNull()?.hostAddress ?: "?"
    }

    private fun showWaiting(extra: String?) {
        runOnUiThread {
            web.visibility = View.GONE
            info.visibility = View.VISIBLE
            info.text = "TV Cast\n\n" + (extra ?: "Aguardando o celular…") +
                "\n\nAbra o app TV Cast no celular, no mesmo Wi-Fi.\nIP desta TV: " + myIp()
        }
    }

    private fun listen() {
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("tvcast").apply { setReferenceCounted(false); acquire() }
        try {
            val s = DatagramSocket(null)
            s.reuseAddress = true
            s.broadcast = true
            s.bind(InetSocketAddress(45678))
            socket = s
            val buf = ByteArray(1024)
            while (alive) {
                val p = DatagramPacket(buf, buf.size)
                try { s.receive(p) } catch (e: Exception) { if (!alive) break else continue }
                val msg = String(p.data, 0, p.length)
                when {
                    msg.startsWith("TVCAST_DISCOVER") -> {
                        val r = ("TVCAST_HERE|" + Build.MODEL).toByteArray()
                        runCatching { s.send(DatagramPacket(r, r.size, p.address, p.port)) }
                    }
                    msg.startsWith("TVCAST_CONNECT|") -> {
                        val url = msg.substringAfter('|').trim()
                        runOnUiThread {
                            info.visibility = View.GONE
                            web.visibility = View.VISIBLE
                            web.requestFocus()
                            web.loadUrl(url)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { lock.release() }
        }
    }

    override fun onDestroy() {
        alive = false
        runCatching { socket?.close() }
        runCatching { web.destroy() }
        super.onDestroy()
    }
}
