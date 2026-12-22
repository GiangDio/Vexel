package com.douyin.downloader.compose

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * System-managed NotificationListenerService that keeps Harman Kardon DSP alive across
 * app swipe-away and device reboots without requiring Developer Options or Wireless ADB.
 * Never reads, logs, or transmits notification contents.
 */
class VexelAudioKeepAliveService : NotificationListenerService() {
    companion object {
        private val _isBound = MutableStateFlow(false)
        val isBound: StateFlow<Boolean> = _isBound.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastWatchdogMs = 0L

    override fun onListenerConnected() {
        _isBound.value = true
        VexelDiagLogger.init(applicationContext)
        VexelDiagLogger.log(applicationContext, "KEEPALIVE", "onListenerConnected")
        HarmanKardonEngine.ensurePlaybackWatcher(applicationContext)
        ensureDspAlive(applicationContext)
    }

    override fun onListenerDisconnected() {
        _isBound.value = false
        VexelDiagLogger.log(applicationContext, "KEEPALIVE", "onListenerDisconnected", immediate = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                requestRebind(ComponentName(this, VexelAudioKeepAliveService::class.java))
            } catch (_: Throwable) {}
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Privacy guarantee: never inspect, read, log, or transmit sbn.
        val now = SystemClock.elapsedRealtime()
        if (now - lastWatchdogMs >= 30_000L) {
            lastWatchdogMs = now
            ensureDspAlive(applicationContext)
        }
    }

    override fun onDestroy() {
        _isBound.value = false
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureDspAlive(ctx: Context) {
        scope.launch {
            try {
                val saved = HarmanPrefs.getMode(ctx)
                if (saved == HarmanMode.OFF) return@launch
                if (HarmanKardonEngine.sendDaemonCommand("PING")?.startsWith("OK:") == true) return@launch
                if (HarmanKardonEngine.isInProcessAttached()) return@launch
                VexelDiagLogger.log(ctx, "KEEPALIVE", "ensureDspAlive re-attaching mode=${saved.key}")
                HarmanKardonEngine.activateInternal(ctx, saved)
            } catch (_: Throwable) {}
        }
    }
}

object VexelKeepAliveHelper {
    fun isNotificationListenerEnabled(ctx: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
            flat?.contains("${ctx.packageName}/") == true
        } catch (_: Throwable) {
            false
        }
    }

    fun isBatteryUnrestricted(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        } catch (_: Throwable) {
            false
        }
    }

    fun openNotificationListenerSettings(ctx: Context) {
        val targetComponent = ComponentName(ctx, VexelAudioKeepAliveService::class.java).flattenToString()
        val highlightArgs = Bundle().apply {
            putString(":settings:fragment_args_key", targetComponent)
        }
        val intents = listOf(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                putExtra(":settings:fragment_args_key", targetComponent)
                putExtra(":settings:show_fragment_args", highlightArgs)
            },
            Intent(Settings.ACTION_SETTINGS)
        )
        for (itn in intents) {
            try {
                itn.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(itn)
                Toast.makeText(ctx, "Tìm và bật mục Vexel Giữ chỉnh âm Harman", Toast.LENGTH_LONG).show()
                return
            } catch (_: Throwable) {}
        }
    }

    fun requestIgnoreBatteryOptimization(ctx: Context) {
        Toast.makeText(ctx, "Chọn Cho phép hoặc Không hạn chế pin cho Vexel", Toast.LENGTH_LONG).show()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val itn = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${ctx.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                ctx.startActivity(itn)
                return
            } catch (_: Throwable) {}
            try {
                val itn = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    putExtra(":settings:fragment_args_key", ctx.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(itn)
                return
            } catch (_: Throwable) {}
        }
        openAppDetailsSettings(ctx)
    }

    fun openAppDetailsSettings(ctx: Context, showRestrictedHint: Boolean = false) {
        if (showRestrictedHint) {
            Toast.makeText(ctx, "Bấm dấu 3 chấm ở góc trên bên phải, sau đó chọn Cho phép cài đặt bị hạn chế", Toast.LENGTH_LONG).show()
        }
        try {
            val itn = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${ctx.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            ctx.startActivity(itn)
        } catch (_: Throwable) {}
    }

    fun openManufacturerAutostart(ctx: Context) {
        Toast.makeText(ctx, "Tìm Vexel và bật Tự khởi chạy", Toast.LENGTH_LONG).show()
        val candidates = listOf(
            "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
            "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
            "com.oplus.safecenter" to "com.oplus.safecenter.startupapp.StartupAppListActivity",
            "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity"
        )
        for ((pkg, cls) in candidates) {
            try {
                val itn = Intent().apply {
                    component = ComponentName(pkg, cls)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(itn)
                return
            } catch (_: Throwable) {}
        }
        openAppDetailsSettings(ctx)
    }
}
