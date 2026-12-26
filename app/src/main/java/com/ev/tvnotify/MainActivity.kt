package com.ev.tvnotify

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var mqttStatusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(MqttNotifyService.PREFS_NAME, Context.MODE_PRIVATE)

        val scrollView = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 36, 48, 36)
        }

        val headerText = TextView(this).apply {
            text = "TV Bildirim - MQTT Ayarları"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 20)
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 8)
        }

        mqttStatusText = TextView(this).apply {
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 24)
            text = "MQTT Durumu: ${MqttNotifyService.currentStatus}"
        }

        val lblBroker = TextView(this).apply { text = "MQTT Broker IP ve Port (Örn: 192.168.1.100:1883)" }
        val editBroker = EditText(this).apply {
            hint = "192.168.1.100:1883"
            setText(prefs.getString(MqttNotifyService.KEY_BROKER, ""))
            isSingleLine = true
        }

        val lblUser = TextView(this).apply {
            text = "Kullanıcı Adı (Boş bırakılabilir)"
            setPadding(0, 16, 0, 0)
        }
        val editUser = EditText(this).apply {
            hint = "mqtt_kullanici"
            setText(prefs.getString(MqttNotifyService.KEY_USER, ""))
            isSingleLine = true
        }

        val lblPass = TextView(this).apply {
            text = "Şifre (Boş bırakılabilir)"
            setPadding(0, 16, 0, 0)
        }
        val editPass = EditText(this).apply {
            hint = "Şifre"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString(MqttNotifyService.KEY_PASS, ""))
            isSingleLine = true
        }

        val lblTopic = TextView(this).apply {
            text = "MQTT Topic"
            setPadding(0, 16, 0, 0)
        }
        val editTopic = EditText(this).apply {
            hint = MqttNotifyService.DEFAULT_TOPIC
            setText(prefs.getString(MqttNotifyService.KEY_TOPIC, MqttNotifyService.DEFAULT_TOPIC))
            isSingleLine = true
        }

        val btnSave = Button(this).apply {
            text = "Kaydet ve Bağlan"
            setOnClickListener {
                val broker = editBroker.text.toString().trim()
                val user = editUser.text.toString().trim()
                val pass = editPass.text.toString()
                val topic = editTopic.text.toString().trim()
                    .ifEmpty { MqttNotifyService.DEFAULT_TOPIC }

                prefs.edit()
                    .putString(MqttNotifyService.KEY_BROKER, broker)
                    .putString(MqttNotifyService.KEY_USER, user)
                    .putString(MqttNotifyService.KEY_PASS, pass)
                    .putString(MqttNotifyService.KEY_TOPIC, topic)
                    .apply()

                val intent = Intent(this@MainActivity, MqttNotifyService::class.java).apply {
                    action = MqttNotifyService.ACTION_RECONNECT
                }
                ContextCompat.startForegroundService(this@MainActivity, intent)
                Toast.makeText(this@MainActivity, "Ayarlar kaydedildi!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnTest = Button(this).apply {
            text = "Test Bildirimi Göster"
            setOnClickListener {
                val intent = Intent(this@MainActivity, MqttNotifyService::class.java).apply {
                    action = MqttNotifyService.ACTION_TEST
                }
                ContextCompat.startForegroundService(this@MainActivity, intent)
            }
        }

        val btnPerm = Button(this).apply {
            text = "Üzerinde Göster İzni Ayarını Aç"
            setOnClickListener {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                try {
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(
                        this@MainActivity,
                        "TV menüsünde bu ayar gizliyse ADB ile izin verin.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        layout.addView(headerText)
        layout.addView(statusText)
        layout.addView(mqttStatusText)
        layout.addView(lblBroker)
        layout.addView(editBroker)
        layout.addView(lblUser)
        layout.addView(editUser)
        layout.addView(lblPass)
        layout.addView(editPass)
        layout.addView(lblTopic)
        layout.addView(editTopic)
        layout.addView(btnSave)
        layout.addView(btnTest)
        layout.addView(btnPerm)

        scrollView.addView(layout)
        setContentView(scrollView)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 100)
        }

        val serviceIntent = Intent(this, MqttNotifyService::class.java)
        ContextCompat.startForegroundService(this, serviceIntent)
    }

    override fun onResume() {
        super.onResume()
        val hasOverlay = Settings.canDrawOverlays(this)
        statusText.text = if (hasOverlay) {
            "Ekran Üzerinde Göster İzni: TAMAM"
        } else {
            "Ekran Üzerinde Göster İzni: EKSİK! (ADB ile izin verin)"
        }
        mqttStatusText.text = "MQTT Durumu: ${MqttNotifyService.currentStatus}"
        MqttNotifyService.onStatusChanged = { newStatus ->
            mqttStatusText.text = "MQTT Durumu: $newStatus"
        }
    }

    override fun onPause() {
        super.onPause()
        MqttNotifyService.onStatusChanged = null
    }
}