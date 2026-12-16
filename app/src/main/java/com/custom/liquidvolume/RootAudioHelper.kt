package com.custom.liquidvolume

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import com.topjohnwu.superuser.Shell

data class AppAudioItem(
    val packageName: String,
    val appName: String,
    val iconBitmap: Bitmap?,
    val config: AudioPlaybackConfiguration,
    var volume: Float = 1.0f
)

object RootAudioHelper {
    private val savedVolumes = mutableMapOf<String, Float>()

    fun hasRootAccess(): Boolean = Shell.getShell().isRoot

    fun getStreamVolume(context: Context, streamType: Int): Float {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val current = am.getStreamVolume(streamType).toFloat()
        val max = am.getStreamMaxVolume(streamType).toFloat()
        return if (max > 0) current / max else 0f
    }

    fun setStreamVolume(context: Context, streamType: Int, progress: Float) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(streamType)
        val target = (progress * max).toInt().coerceIn(0, max)
        am.setStreamVolume(streamType, target, 0)
    }

    fun getRingerMode(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.ringerMode
    }

    fun cycleRingerMode(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nextMode = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        try {
            am.ringerMode = nextMode
        } catch (e: Exception) {
            Shell.cmd("cmd audio set-ringer-mode $nextMode").submit()
        }
        return nextMode
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        val width = drawable.intrinsicWidth.coerceAtLeast(48)
        val height = drawable.intrinsicHeight.coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun getActiveAudioApps(context: Context): List<AppAudioItem> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val pm = context.packageManager
        val configs = am.activePlaybackConfigurations
        val result = mutableListOf<AppAudioItem>()

        for (config in configs) {
            try {
                val getUidMethod = AudioPlaybackConfiguration::class.java.getMethod("getClientUid")
                val uid = getUidMethod.invoke(config) as Int
                val packages = pm.getPackagesForUid(uid) ?: continue
                val pkg = packages.firstOrNull() ?: continue

                if (result.none { it.packageName == pkg }) {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    val label = pm.getApplicationLabel(appInfo).toString()
                    val iconBmp = drawableToBitmap(pm.getApplicationIcon(appInfo))
                    val currentVol = savedVolumes[pkg] ?: 1.0f
                    result.add(AppAudioItem(pkg, label, iconBmp, config, currentVol))
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return result
    }

    fun setAppVolume(item: AppAudioItem, volume: Float) {
        savedVolumes[item.packageName] = volume
        try {
            val getPlayerProxy = AudioPlaybackConfiguration::class.java.getMethod("getPlayerProxy")
            val proxy = getPlayerProxy.invoke(item.config)
            val setVolumeMethod = proxy.javaClass.getMethod("setVolume", Float::class.javaPrimitiveType)
            setVolumeMethod.invoke(proxy, volume)
        } catch (e: Exception) {
            Shell.cmd("cmd audio set-app-volume ${item.packageName} $volume").submit()
        }
    }
}

