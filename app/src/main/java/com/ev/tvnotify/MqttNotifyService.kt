package com.ev.tvnotify

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.util.concurrent.Executors

class MqttNotifyService : Service() {

    companion object {
        const val PREFS_NAME = "tv_notify_prefs"
        const val KEY_BROKER = "mqtt_broker"
        const val KEY_USER = "mqtt_user"
        const val KEY_PASS = "mqtt_pass"
        const val KEY_TOPIC = "mqtt_topic"
        const val DEFAULT_TOPIC = "tv/homatics/notify"

        const val ACTION_RECONNECT = "ACTION_RECONNECT"
        const val ACTION_TEST = "TEST_NOTIFY"
        private const val CHANNEL_ID = "tv_notify_channel"

        @Volatile
        var currentStatus: String = "Başlatılıyor..."
        var onStatusChanged: ((String) -> Unit)? = null
    }

    private var mqttClient: MqttAsyncClient? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var currentOverlay: View? = null
    private var hideRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundNotification()
        connectMqtt()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TEST -> {
                showOverlay("Test Bildirimi", "Bildirim ekranı sorunsuz çalışıyor!", 5)
            }
            ACTION_RECONNECT -> {
                connectMqtt()
            }
        }
        return START_STICKY
    }

    private fun updateStatus(status: String) {
        currentStatus = status
        mainHandler.post {
            onStatusChanged?.invoke(status)
        }
    }

    private fun startForegroundNotification() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "TV Bildirim Servisi",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("TV Bildirim Aktif")
            .setContentText("MQTT mesajları dinleniyor...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()

        startForeground(1, notification)
    }

    private fun connectMqtt() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var rawBroker = prefs.getString(KEY_BROKER, "")?.trim() ?: ""
        val user = prefs.getString(KEY_USER, "")?.trim() ?: ""
        val pass = prefs.getString(KEY_PASS, "") ?: ""
        val topic = prefs.getString(KEY_TOPIC, DEFAULT_TOPIC)?.trim()
            .takeIf { !it.isNullOrEmpty() } ?: DEFAULT_TOPIC

        if (rawBroker.isEmpty()) {
            updateStatus("Ayar bekleniyor (Broker IP girilmedi)")
            return
        }

        if (!rawBroker.startsWith("tcp://") && !rawBroker.startsWith("ssl://")) {
            rawBroker = "tcp://$rawBroker"
        }
        if (!rawBroker.substringAfter("://").contains(":")) {
            rawBroker = "$rawBroker:1883"
        }

        val finalBroker = rawBroker

        executor.execute {
            try {
                // Önceki bağlantıyı temizle
                try {
                    if (mqttClient?.isConnected == true) {
                        mqttClient?.disconnect()
                    }
                    mqttClient?.close()
                } catch (_: Exception) {}

                updateStatus("Bağlanıyor: $finalBroker")

                val clientId = "TvNotify_${System.currentTimeMillis()}"
                mqttClient = MqttAsyncClient(finalBroker, clientId, MemoryPersistence())

                val options = MqttConnectOptions().apply {
                    if (user.isNotEmpty()) {
                        userName = user
                        password = pass.toCharArray()
                    }
                    isAutomaticReconnect = true
                    isCleanSession = true
                    keepAliveInterval = 30
                    connectionTimeout = 10
                }

                mqttClient?.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                        Log.d("TvNotify", "MQTT Bağlandı (Reconnect: $reconnect)")
                        mqttClient?.subscribe(topic, 1)
                        updateStatus("Bağlandı ($topic)")
                    }

                    override fun connectionLost(cause: Throwable?) {
                        Log.w("TvNotify", "MQTT Bağlantı koptu: ${cause?.message}")
                        updateStatus("Bağlantı koptu, yeniden deneniyor...")
                    }

                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        val payload = message?.toString() ?: return
                        parseAndShow(payload)
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                })

                mqttClient?.connect(options, null, object : IMqttActionListener {
                    override fun onSuccess(asyncActionToken: IMqttToken?) {}
                    override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                        updateStatus("Bağlantı hatası: ${exception?.message ?: "Bilinmeyen hata"}")
                    }
                })
            } catch (e: Exception) {
                Log.e("TvNotify", "MQTT Hatası: ${e.message}")
                updateStatus("Hata: ${e.message}")
            }
        }
    }

    private fun parseAndShow(payload: String) {
        var title = "Home Assistant"
        var body = payload
        var duration = 6

        if (payload.trim().startsWith("{")) {
            try {
                val json = JSONObject(payload)
                title = json.optString("title", "Home Assistant")
                body = json.optString("message", payload)
                duration = json.optInt("duration", 6)
            } catch (_: Exception) {}
        }

        mainHandler.post {
            showOverlay(title, body, duration)
        }
    }

    private fun showOverlay(title: String, message: String, durationSeconds: Int) {
        if (!Settings.canDrawOverlays(this)) {
            Log.e("TvNotify", "Üzerinde gösterme (Overlay) izni yok!")
            return
        }

        removeCurrentOverlay()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 32, 44, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61A1D24"))
                cornerRadius = 24f
                setStroke(2, Color.parseColor("#40FFFFFF"))
            }
        }

        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#4FC3F7"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }

        val messageView = TextView(this).apply {
            text = message
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(0, 8, 0, 0)
        }

        container.addView(titleView)
        container.addView(messageView)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 48
            y = 48
        }

        try {
            windowManager?.addView(container, params)
            currentOverlay = container

            hideRunnable = Runnable { removeCurrentOverlay() }
            mainHandler.postDelayed(hideRunnable!!, durationSeconds * 1000L)
        } catch (e: Exception) {
            Log.e("TvNotify", "Overlay eklenemedi: ${e.message}")
        }
    }

    private fun removeCurrentOverlay() {
        hideRunnable?.let { mainHandler.removeCallbacks(it) }
        currentOverlay?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {}
        }
        currentOverlay = null
    }

    override fun onDestroy() {
        removeCurrentOverlay()
        try {
            mqttClient?.disconnect()
            mqttClient?.close()
        } catch (_: Exception) {}
        executor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}