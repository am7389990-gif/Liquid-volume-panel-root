package com.custom.liquidvolume

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.*
import androidx.savedstate.*

class VolumeKeyService : AccessibilityService(), LifecycleOwner, SavedStateRegistryOwner {
    private lateinit var windowManager: WindowManager
    private var overlayView: ComposeView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { removeOverlay() }

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            val step = if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP) 0.07f else -0.07f
            val currentMedia = RootAudioHelper.getStreamVolume(this, AudioManager.STREAM_MUSIC)
            RootAudioHelper.setStreamVolume(this, AudioManager.STREAM_MUSIC, (currentMedia + step).coerceIn(0f, 1f))

            showVolumePanel()
            resetAutoHideTimer()
            return true
        }
        return super.onKeyEvent(event)
    }

    private fun resetAutoHideTimer() {
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, 4000)
    }

    private fun showVolumePanel() {
        if (overlayView != null) return
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 20
        }

        overlayView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@VolumeKeyService)
            setViewTreeSavedStateRegistryOwner(this@VolumeKeyService)
            setContent {
                FullLiquidVolumePanel(
                    context = this@VolumeKeyService,
                    onInteract = { resetAutoHideTimer() },
                    onDismiss = { removeOverlay() }
                )
            }
        }
        windowManager.addView(overlayView, params)
    }

    private fun removeOverlay() {
        overlayView?.let {
            windowManager.removeView(it)
            overlayView = null
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
@Composable
fun FullLiquidVolumePanel(
    context: Context,
    onInteract: () -> Unit,
    onDismiss: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }
    var ringerMode by remember { mutableIntStateOf(RootAudioHelper.getRingerMode(context)) }
    var mediaVol by remember { mutableFloatStateOf(RootAudioHelper.getStreamVolume(context, AudioManager.STREAM_MUSIC)) }
    var ringVol by remember { mutableFloatStateOf(RootAudioHelper.getStreamVolume(context, AudioManager.STREAM_RING)) }
    var notifVol by remember { mutableFloatStateOf(RootAudioHelper.getStreamVolume(context, AudioManager.STREAM_NOTIFICATION)) }
    var alarmVol by remember { mutableFloatStateOf(RootAudioHelper.getStreamVolume(context, AudioManager.STREAM_ALARM)) }
    val activeApps = remember { RootAudioHelper.getActiveAudioApps(context) }

    val liquidBg = Brush.verticalGradient(
        colors = listOf(Color(0xEE181A20), Color(0xF5101116))
    )

    Column(
        modifier = Modifier
            .width(if (isExpanded) 275.dp else 72.dp)
            .heightIn(max = 540.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(liquidBg)
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp))
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val ringerLabel = when (ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> "🔔"
            AudioManager.RINGER_MODE_VIBRATE -> "📳"
            else -> "🔕"
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color(0x26FFFFFF))
                .clickable {
                    onInteract()
                    ringerMode = RootAudioHelper.cycleRingerMode(context)
                },
            contentAlignment = Alignment.Center
        ) {
            Text(text = ringerLabel, fontSize = 18.sp)
        }

        if (!isExpanded) {
            Text(
                text = "${(mediaVol * 100).toInt()}%",
                color = Color(0xFF70A5FF),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Slider(
                value = mediaVol,
                onValueChange = {
                    onInteract()
                    mediaVol = it
                    RootAudioHelper.setStreamVolume(context, AudioManager.STREAM_MUSIC, it)
                },
                modifier = Modifier.width(44.dp).height(140.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF70A5FF),
                    activeTrackColor = Color(0xFF70A5FF),
                    inactiveTrackColor = Color(0x33FFFFFF)
                )
            )
        } else {
            VolumeRowSlider("🎵 Media", mediaVol) {
                onInteract()
                mediaVol = it
                RootAudioHelper.setStreamVolume(context, AudioManager.STREAM_MUSIC, it)
            }
            VolumeRowSlider("📞 Ring", ringVol) {
                onInteract()
                ringVol = it
                RootAudioHelper.setStreamVolume(context, AudioManager.STREAM_RING, it)
            }
            VolumeRowSlider("🔔 Notification", notifVol) {
                onInteract()
                notifVol = it
                RootAudioHelper.setStreamVolume(context, AudioManager.STREAM_NOTIFICATION, it)
            }
            VolumeRowSlider("⏰ Alarm", alarmVol) {
                onInteract()
                alarmVol = it
                RootAudioHelper.setStreamVolume(context, AudioManager.STREAM_ALARM, it)
            }

            HorizontalDivider(color = Color(0x26FFFFFF), thickness = 1.dp)
            Text(
                text = "Per-App Volume Control",
                color = Color(0xFF70A5FF),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Start)
            )

            if (activeApps.isEmpty()) {
                Text(
                    text = "No active audio apps playing",
                    color = Color(0x99FFFFFF),
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.Start)
                )
            } else {
                activeApps.forEach { app ->
                    var appVol by remember { mutableFloatStateOf(app.volume) }
                    var lastVolBeforeMute by remember { mutableFloatStateOf(1.0f) }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (app.iconBitmap != null) {
                                    Image(
                                        bitmap = app.iconBitmap.asImageBitmap(),
                                        contentDescription = app.appName,
                                        modifier = Modifier.size(18.dp).clip(CircleShape)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = app.appName,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = if (appVol == 0f) "Muted" else "${(appVol * 100).toInt()}%",
                                color = if (appVol == 0f) Color(0xFFFF6B6B) else Color(0xFF70A5FF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        onInteract()
                                        if (appVol > 0f) {
                                            lastVolBeforeMute = appVol
                                            appVol = 0f
                                        } else {
                                            appVol = lastVolBeforeMute
                                        }
                                        RootAudioHelper.setAppVolume(app, appVol)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Slider(
                            value = appVol,
                            onValueChange = {
                                onInteract()
                                appVol = it
                                RootAudioHelper.setAppVolume(app, it)
                            },
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFF70A5FF),
                                activeTrackColor = Color(0xFF70A5FF),
                                inactiveTrackColor = Color(0x33FFFFFF)
                            )
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0x26FFFFFF))
                    .clickable {
                        onInteract()
                        isExpanded = !isExpanded
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isExpanded) "◀" else "•••",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isExpanded) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0x26FF5252))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "✕", color = Color(0xFFFF6B6B), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun VolumeRowSlider(label: String, value: Float, onValueChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, color = Color(0xFFE0E0E0), fontSize = 12.sp)
            Text(text = "${(value * 100).toInt()}%", color = Color(0xFF70A5FF), fontSize = 11.sp)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.height(26.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color(0xFF70A5FF),
                activeTrackColor = Color(0xFF70A5FF),
              inactiveTrackColor = Color(0x33FFFFFF)
)
)
}
}
                                      
