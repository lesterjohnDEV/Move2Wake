# Move2Wake#

**Move2Wake** is an Android alarm clock application built with Kotlin, Jetpack Compose, CameraX, and Google MediaPipe Pose Landmarker. Unlike standard alarms that can be snoozed or dismissed from bed, Move2Wake keeps ringing loudly until you get up and complete **10 physical jumping jacks** in front of your phone's camera.

---

## ✨ Features

* **Exact Wake-Up Scheduling:** Uses Android `AlarmManager` (`setAlarmClock`) to wake the device over the lock screen at your exact scheduled time.
* **Un-Dismissible Foreground Alarm Service:** Loops your device's default alarm tone on the `STREAM_ALARM` audio channel (ringing even in Silent/Vibrate mode) alongside continuous vibration.
* **Real-Time AI Pose Tracking:** Powered by **CameraX** and **MediaPipe Pose Landmarker**, detecting full-body skeletal landmarks offline on-device.
* **10 Jumping Jacks Verification:** Tracks both **UP** (wrists above shoulders + ankles wider than shoulders) and **DOWN** (wrists below hips + ankles together) transitions before silencing the alarm.
* **Quick Test & Practice Modes:** Includes a 5-second test alarm trigger and a silent camera practice mode.

* **Class Schedule:** Weekly classes with subject, room and instructor, with a notification 15 minutes before each one.
* **Tasks & Events:** One-time tasks (with a done checkbox) and events, with the same 15-minute reminder.
* **Local Database:** SQLite (`move2wake.db`) stores the alarm, classes, tasks and events on the phone.
* **Survives Reboots:** The alarm and reminders are restored after a restart, app update or clock change.

---

## 🛠️ Tech Stack

* **Language:** Kotlin
* **UI Framework:** Jetpack Compose (Material 3 Dark Theme)
* **Camera Pipeline:** AndroidX CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`)
* **Computer Vision:** Google MediaPipe Tasks Vision (`0.10.14` — `pose_landmarker_lite.task`)
* **Background & Audio:** Android `AlarmManager`, `BroadcastReceiver`, `ForegroundService`, `MediaPlayer`, and `Vibrator`

---

## 🚀 Step-by-Step Setup & Installation

### 1. Prerequisites
* **JDK 17+** and **Android SDK / Build Tools** installed
* **VS Code** (with Kotlin/Java extensions) or **Android Studio**
* An **Android physical device** (Android 8.0 / API 26 or higher) with **USB Debugging** enabled

### 2. Clone the Repository
```bash
git clone [https://github.com/lesterjohnDEV/Move2Wake.git](https://github.com/lesterjohnDEV/Move2Wake.git)
cd Move2Wake

## 3. Verify the MediaPipe Pose Model Asset
Ensure the MediaPipe Pose Landmarker Lite model exists at:

##### Plaintext
app/src/main/assets/pose_landmarker_lite.task
If the file is missing, download it directly into app/src/main/assets/:

mkdir -p app/src/main/assets
curl -L "[https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task](https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task)" -o app/src/main/assets/pose_landmarker_lite.task

4. Build and Install on Your Android Device
Connect your Android phone via USB (verify with adb devices), then build and install the debug APK:

Windows (CMD / PowerShell):

DOS
gradlew.bat installDebug
macOS / Linux:

Bash
./gradlew installDebug
####📱 Step-by-Step Usage Guide
###Grant Permissions: Open Move2Wake on your phone and allow Camera and Notifications permissions when prompted.

###Set Your Alarm: Tap the alarm time card on the home screen, pick your wake-up time, and toggle the switch ON.

Test Immediately (Optional): Tap 🔔 Test Real Alarm (Rings in 5s) to trigger the alarm right away.

###Silence the Alarm:

When the alarm rings, prop your phone upright 5–7 feet away so the front camera captures your full body from head to ankles.

Perform 10 full jumping jacks (hands overhead with feet apart, then hands down with feet together).

Once the counter reaches 10 / 10, the alarm sound and vibration automatically stop.

###Proofs that runs to my phone

https://drive.google.com/drive/folders/1YFYsOmEDC7TQpX9s2QsG_cbN2rgI73ou?usp=drive_link

