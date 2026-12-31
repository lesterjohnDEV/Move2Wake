package com.move2wake.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.move2wake.app.data.AlarmSettings
import com.move2wake.app.data.AppDatabase
import com.move2wake.app.data.ItemType
import com.move2wake.app.reminders.ReminderScheduler
import com.move2wake.app.ui.ClassScheduleScreen
import com.move2wake.app.ui.PlannerScreen
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private var triggerAlarmState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableShowWhenLocked()
        checkAlarmIntent(intent)

        setContent {
            val darkColors = darkColorScheme(
                primary = Color(0xFF00E5A0),
                onPrimary = Color(0xFF003824),
                background = Color(0xFF0B0F17),
                surface = Color(0xFF151C28),
                onBackground = Color(0xFFF1F5F9),
                onSurface = Color(0xFFF1F5F9),
                error = Color(0xFFFF4D4D)
            )
            MaterialTheme(colorScheme = darkColors) {
                Move2WakeApp(
                    isAlarmRinging = triggerAlarmState.value || AlarmService.isRinging,
                    onAlarmDismissed = { triggerAlarmState.value = false }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        checkAlarmIntent(intent)
    }

    private fun checkAlarmIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("ALARM_RINGING", false) == true || AlarmService.isRinging) {
            triggerAlarmState.value = true
        }
    }

    private fun enableShowWhenLocked() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
    }
}

private const val TARGET_REPS = 10

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Move2WakeApp(
    isAlarmRinging: Boolean,
    onAlarmDismissed: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val savedAlarm = remember { db.getAlarm() }

    var alarmHour by remember { mutableIntStateOf(savedAlarm.hour) }
    var alarmMinute by remember { mutableIntStateOf(savedAlarm.minute) }
    var isAlarmEnabled by remember { mutableStateOf(savedAlarm.enabled) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // Each time the app comes to the front: reload the alarm and re-arm reminders
    // (Android removes them if the app was force-stopped).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAlarmEnabled = db.getAlarm().enabled
                ReminderScheduler.rescheduleAll(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun setAlarm(hour: Int, minute: Int) {
        alarmHour = hour
        alarmMinute = minute
        isAlarmEnabled = true
        db.saveAlarm(AlarmSettings(hour, minute, true))
        val triggerAt = AlarmScheduler.schedule(context, hour, minute)
        val formatted = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(triggerAt))
        Toast.makeText(context, "Alarm set for $formatted", Toast.LENGTH_SHORT).show()
    }

    var currentScreen by remember {
        mutableStateOf(if (isAlarmRinging) "challenge" else "home")
    }
    var completedReps by remember { mutableIntStateOf(0) }

    // Automatically jump to the challenge screen whenever the alarm fires
    LaunchedEffect(isAlarmRinging) {
        if (isAlarmRinging) {
            completedReps = 0
            currentScreen = "challenge"
        }
    }

    // Request notification + camera permissions upfront on Android 13+
    val multiPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        val needed = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        multiPermissionLauncher.launch(needed.toTypedArray())
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        when (currentScreen) {
            "home" -> Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar {
                        listOf("⏰" to "Alarm", "📚" to "Classes", "✅" to "Tasks", "📅" to "Events")
                            .forEachIndexed { index, (icon, label) ->
                                NavigationBarItem(
                                    selected = selectedTab == index,
                                    onClick = { selectedTab = index },
                                    icon = { Text(icon, fontSize = 20.sp) },
                                    label = { Text(label) }
                                )
                            }
                    }
                }
            ) { innerPadding ->
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    when (selectedTab) {
                        0 -> EnhancedHomeScreen(
                            alarmHour = alarmHour,
                            alarmMinute = alarmMinute,
                            isAlarmEnabled = isAlarmEnabled,
                            onTimeSelected = { hour, minute -> setAlarm(hour, minute) },
                            onToggleAlarm = { enabled ->
                                if (enabled) {
                                    setAlarm(alarmHour, alarmMinute)
                                } else {
                                    isAlarmEnabled = false
                                    db.saveAlarm(AlarmSettings(alarmHour, alarmMinute, false))
                                    AlarmScheduler.cancel(context)
                                    Toast.makeText(context, "Alarm turned off", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onTestAlarmNow = {
                                Toast.makeText(context, "Alarm will ring in 5 seconds!", Toast.LENGTH_SHORT).show()
                                AlarmScheduler.scheduleTest(context, 5)
                            },
                            onPracticeChallenge = {
                                completedReps = 0
                                currentScreen = "challenge"
                            }
                        )
                        1 -> ClassScheduleScreen()
                        2 -> PlannerScreen(ItemType.TASK)
                        else -> PlannerScreen(ItemType.EVENT)
                    }
                }
            }

            "challenge" -> {
                val ringingNow = isAlarmRinging || AlarmService.isRinging
                // Prevent pressing Back button if the alarm is actively ringing!
                BackHandler(enabled = ringingNow) {
                    Toast.makeText(
                        context,
                        "Complete 10 Jumping Jacks to silence the alarm!",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                JumpingJackCameraScreen(
                    completedReps = completedReps,
                    targetReps = TARGET_REPS,
                    isAlarmRinging = ringingNow,
                    onRepCompleted = {
                        completedReps++
                        if (completedReps >= TARGET_REPS) {
                            AlarmService.stopAlarm(context)
                            isAlarmEnabled = db.getAlarm().enabled
                            onAlarmDismissed()
                            currentScreen = "success"
                        }
                    },
                    onCancelPractice = {
                        if (!ringingNow) {
                            completedReps = 0
                            currentScreen = "home"
                        }
                    }
                )
            }

            "success" -> SuccessScreen(
                onHome = {
                    completedReps = 0
                    currentScreen = "home"
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnhancedHomeScreen(
    alarmHour: Int,
    alarmMinute: Int,
    isAlarmEnabled: Boolean,
    onTimeSelected: (Int, Int) -> Unit,
    onToggleAlarm: (Boolean) -> Unit,
    onTestAlarmNow: () -> Unit,
    onPracticeChallenge: () -> Unit
) {
    var currentTimeText by remember { mutableStateOf("") }
    var currentDateText by remember { mutableStateOf("") }
    var showTimePicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val now = Date()
            currentTimeText = SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(now)
            currentDateText = SimpleDateFormat("EEEE, MMM d", Locale.getDefault()).format(now)
            delay(1000L)
        }
    }

    val formattedAlarmTime = remember(alarmHour, alarmMinute) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarmHour)
            set(Calendar.MINUTE, alarmMinute)
        }
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0B0F17), Color(0xFF131B2E))
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(32.dp)
    ) {
        // Header + Live Clock
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "MOVE2WAKE",
                fontSize = 14.sp,
                letterSpacing = 4.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = currentTimeText,
                fontSize = 36.sp,
                fontWeight = FontWeight.Light,
                color = Color.White
            )
            Text(
                text = currentDateText,
                fontSize = 14.sp,
                color = Color(0xFF94A3B8)
            )
        }

        // Main Alarm Card (Tap time to edit)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showTimePicker = true },
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF161F30))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "WAKE-UP ALARM",
                        fontSize = 12.sp,
                        letterSpacing = 1.5.sp,
                        color = Color(0xFF94A3B8),
                        fontWeight = FontWeight.SemiBold
                    )
                    Switch(
                        checked = isAlarmEnabled,
                        onCheckedChange = onToggleAlarm
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = formattedAlarmTime,
                    fontSize = 52.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isAlarmEnabled) MaterialTheme.colorScheme.primary else Color(0xFF64748B)
                )

                Text(
                    text = "Tap time to change • Dismissal: 10 Jumping Jacks",
                    fontSize = 13.sp,
                    color = Color(0xFF94A3B8)
                )
            }
        }

        // Action Buttons
        Column(modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onTestAlarmNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFF4D4D),
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "🔔 Test Real Alarm (Rings in 5s)",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(12.dp))

            OutlinedButton(
                onClick = onPracticeChallenge,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = "Practice 10 Jumping Jacks (No Sound)",
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = alarmHour,
            initialMinute = alarmMinute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    onTimeSelected(timePickerState.hour, timePickerState.minute)
                    showTimePicker = false
                }) {
                    Text("Set Alarm", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            },
            title = { Text("Select Wake-Up Time") },
            text = { TimePicker(state = timePickerState) }
        )
    }
}

@Composable
fun JumpingJackCameraScreen(
    completedReps: Int,
    targetReps: Int,
    isAlarmRinging: Boolean,
    onRepCompleted: () -> Unit,
    onCancelPractice: () -> Unit
) {
    val context = LocalContext.current
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var statusText by remember { mutableStateOf("Step back so your full body is visible") }
    var isUpState by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (isAlarmRinging) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFF4D4D))
                    .padding(vertical = 10.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🚨 ALARM ACTIVE — DO 10 JUMPING JACKS TO STOP!",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Jumping Jacks",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "$completedReps / $targetReps",
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        LinearProgressIndicator(
            progress = { completedReps.toFloat() / targetReps },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .padding(vertical = 2.dp)
                .clip(CircleShape)
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = statusText,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (isUpState) MaterialTheme.colorScheme.primary else Color(0xFFE2E8F0)
        )

        Spacer(Modifier.height(10.dp))

        if (hasCameraPermission) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .border(
                        width = 3.dp,
                        color = if (isUpState) MaterialTheme.colorScheme.primary else Color(0xFF334155),
                        shape = RoundedCornerShape(20.dp)
                    )
            ) {
                PoseCameraPreview(
                    onPoseDetected = { handsUp, feetWide, handsDown, feetTogether ->
                        if (!isUpState && handsUp && feetWide) {
                            isUpState = true
                            statusText = "UP detected! Jump back down!"
                        } else if (isUpState && handsDown && feetTogether) {
                            isUpState = false
                            statusText = "Rep counted! Jump out again!"
                            onRepCompleted()
                        }
                    },
                    onBodyMissing = {
                        statusText = "Body not matched — step back into camera frame!"
                    }
                )
            }
        } else {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Allow Camera Permission")
                }
            }
        }

        if (!isAlarmRinging) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onCancelPractice) {
                Text("Exit Practice Mode")
            }
        }
    }
}

@Composable
fun PoseCameraPreview(
    onPoseDetected: (handsUp: Boolean, feetWide: Boolean, handsDown: Boolean, feetTogether: Boolean) -> Unit,
    onBodyMissing: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    val poseLandmarker = remember {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("pose_landmarker_lite.task")
            .build()
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        PoseLandmarker.createFromOptions(context, options)
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraExecutor.shutdown()
            poseLandmarker.close()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val imageAnalyzer = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            analyzeJumpingJackFrame(
                                imageProxy = imageProxy,
                                poseLandmarker = poseLandmarker,
                                onPoseDetected = onPoseDetected,
                                onBodyMissing = onBodyMissing
                            )
                        }
                    }

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
                        preview,
                        imageAnalyzer
                    )
                } catch (e: Exception) {
                    Log.e("Move2Wake", "Camera binding failed", e)
                }
            }, ContextCompat.getMainExecutor(ctx))

            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

private fun analyzeJumpingJackFrame(
    imageProxy: ImageProxy,
    poseLandmarker: PoseLandmarker,
    onPoseDetected: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onBodyMissing: () -> Unit
) {
    try {
        val bitmap = imageProxy.toBitmap()
        val matrix = Matrix().apply {
            postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
            postScale(-1f, 1f, bitmap.width / 2f, bitmap.height / 2f)
        }
        val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        val mpImage = BitmapImageBuilder(rotatedBitmap).build()
        val result = poseLandmarker.detect(mpImage)

        val landmarks = result.landmarks().firstOrNull()
        if (landmarks == null || landmarks.size < 29) {
            onBodyMissing()
            return
        }

        val leftShoulder = landmarks[11]
        val rightShoulder = landmarks[12]
        val leftWrist = landmarks[15]
        val rightWrist = landmarks[16]
        val leftHip = landmarks[23]
        val rightHip = landmarks[24]
        val leftAnkle = landmarks[27]
        val rightAnkle = landmarks[28]

        val handsUp = leftWrist.y() < leftShoulder.y() && rightWrist.y() < rightShoulder.y()
        val handsDown = leftWrist.y() > leftHip.y() && rightWrist.y() > rightHip.y()

        val shoulderWidth = abs(leftShoulder.x() - rightShoulder.x())
        val ankleWidth = abs(leftAnkle.x() - rightAnkle.x())

        val feetWide = ankleWidth > shoulderWidth * 1.35f
        val feetTogether = ankleWidth < shoulderWidth * 1.15f

        onPoseDetected(handsUp, feetWide, handsDown, feetTogether)
    } catch (e: Exception) {
        Log.e("Move2Wake", "Pose detection error", e)
    } finally {
        imageProxy.close()
    }
}

@Composable
fun SuccessScreen(onHome: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("☀️", fontSize = 84.sp)
        Spacer(Modifier.height(16.dp))
        Text("Good Morning!", fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "10 Jumping Jacks completed — Alarm silenced!",
            color = MaterialTheme.colorScheme.primary,
            fontSize = 16.sp
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = onHome,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Back to Alarm Clock", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}
