# TvNotify

A lightweight and stable application for sending notifications from Home Assistant to Android / Android TV devices via the MQTT protocol.

## Screenshot
<img width="1920" height="1080" alt="Screenshot_20261226134226" src="https://github.com/user-attachments/assets/6680baed-ee08-4b73-93b3-92a711c80ef6" />


## Features
- **Lightweight & Stable:** Runs as a Foreground Service with automatic MQTT reconnection.
- **Auto-Start on Boot:** Automatically starts in the background when the TV/Box restarts.
- **Non-Intrusive Overlay:** Displays notifications in the top-right corner without stealing remote/DPAD focus.
- **In-App Configuration:** Easily set MQTT Broker IP/Port, username, password, and topic directly from the app.
- **Flexible Payload:** Supports both JSON (`title`, `message`, `duration`) and plain text messages.

## Installation
1. Download the latest `TvNotify.apk` from the [Releases](https://github.com/tarkankarabas/TvNotify/releases) page and install it on your Android TV / Box.
2. **Grant Overlay Permission:** Many Android TV devices hide the *"Display over other apps"* setting in the UI. If the permission button in the app cannot open the menu, grant it once via ADB:
   ```bash
   adb shell appops set com.ev.tvnotify SYSTEM_ALERT_WINDOW allow
   ```
   *(Optional, recommended to prevent Android from sleeping the app in the background)*:
   ```bash
   adb shell dumpsys deviceidle whitelist +com.ev.tvnotify
   ```
3. Open **TV Bildirim**, enter your MQTT Broker details, and click **Kaydet ve Bağlan** (Save & Connect).

## Home Assistant Usage
You can trigger notifications from any Home Assistant automation using `mqtt.publish`:

```yaml
action: mqtt.publish
data:
  topic: tv/homatics/notify
  payload: '{"title": "Washing Machine", "message": "Cycle finished!", "duration": 8}'
```

*(Make sure **Retain** is set to `false` so old notifications do not reappear when the TV turns on).*
