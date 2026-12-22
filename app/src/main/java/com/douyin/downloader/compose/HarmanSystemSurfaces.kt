package com.douyin.downloader.compose

import android.app.PendingIntent
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.douyin.downloader.R

/**
 * Synchronizes Android Quick Settings Tile + Home Screen AppWidget whenever Harman mode changes,
 * and offers 1-tap system requests to pin them directly from inside Vexel.
 */
object HarmanSystemSurfaces {
    fun refreshAll(ctx: Context) {
        val appCtx = ctx.applicationContext
        try {
            TileService.requestListeningState(
                appCtx,
                ComponentName(appCtx, HarmanQuickTileService::class.java)
            )
        } catch (_: Throwable) {}
        try {
            HarmanWidgetProvider.updateAllWidgets(appCtx)
        } catch (_: Throwable) {}
    }

    fun requestAddQuickTile(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val sbm = ctx.getSystemService(StatusBarManager::class.java)
                if (sbm != null) {
                    sbm.requestAddTileService(
                        ComponentName(ctx, HarmanQuickTileService::class.java),
                        "Harman Kardon",
                        Icon.createWithResource(ctx, R.drawable.ic_qs_harman),
                        ctx.mainExecutor
                    ) { result ->
                        val msg = when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                "Đã thêm ô Harman Kardon lên thanh thông báo"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                "Ô Harman Kardon đã có sẵn trên thanh thông báo"
                            else -> null
                        }
                        if (msg != null) {
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                    return
                }
            } catch (_: Throwable) {}
        }
        Toast.makeText(
            ctx,
            "Kéo thanh thông báo xuống, bấm Sửa ô nhanh rồi kéo ô Harman Kardon lên",
            Toast.LENGTH_LONG
        ).show()
    }

    fun requestPinHomeWidget(ctx: Context) {
        try {
            val awm = AppWidgetManager.getInstance(ctx)
            val provider = ComponentName(ctx, HarmanWidgetProvider::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && awm.isRequestPinAppWidgetSupported) {
                awm.requestPinAppWidget(provider, null, null)
                return
            }
        } catch (_: Throwable) {}
        Toast.makeText(
            ctx,
            "Nhấn giữ màn hình chính, chọn Tiện ích (Widget) rồi tìm Vexel Harman Kardon",
            Toast.LENGTH_LONG
        ).show()
    }
}

class HarmanQuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val current = HarmanPrefs.getMode(applicationContext)
        val next = when (current) {
            HarmanMode.OFF -> HarmanMode.STRONG_BASS
            HarmanMode.STRONG_BASS -> HarmanMode.STRONG_BASS_BETA
            HarmanMode.STRONG_BASS_BETA -> HarmanMode.SMOOTH
            HarmanMode.SMOOTH -> HarmanMode.MI10S_HARMAN
            HarmanMode.MI10S_HARMAN -> HarmanMode.OFF
        }
        HarmanKardonEngine.applyMode(applicationContext, next)
        updateTileState(next)
    }

    private fun syncTileUi() {
        val saved = HarmanPrefs.getMode(applicationContext)
        updateTileState(saved)
    }

    private fun updateTileState(mode: HarmanMode) {
        val tile = qsTile ?: return
        tile.label = "Harman Kardon"
        tile.state = if (mode == HarmanMode.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (mode == HarmanMode.OFF) "Đang tắt" else mode.title
        }
        try {
            tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_harman)
        } catch (_: Throwable) {}
        try {
            tile.updateTile()
        } catch (_: Throwable) {}
    }
}

class HarmanWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION_SET_MODE = "com.vexel.harman.WIDGET_SET_MODE"
        const val EXTRA_MODE = "mode"

        fun updateAllWidgets(ctx: Context) {
            val awm = AppWidgetManager.getInstance(ctx)
            val ids = awm.getAppWidgetIds(ComponentName(ctx, HarmanWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val mode = HarmanPrefs.getMode(ctx)
            for (id in ids) {
                awm.updateAppWidget(id, buildRemoteViews(ctx, mode))
            }
        }

        private fun buildRemoteViews(ctx: Context, mode: HarmanMode): RemoteViews {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_harman_control)
            rv.setTextViewText(
                R.id.widget_status,
                if (mode == HarmanMode.OFF) "Âm gốc" else mode.title
            )

            // Header tap opens Vexel directly to Harman Kardon tab
            val openIntent = Intent(ctx, VexelComposeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("open_harman", true)
            }
            val openPi = PendingIntent.getActivity(
                ctx,
                9500,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_header, openPi)

            val idleTextColor = ContextCompat.getColor(ctx, R.color.widget_text_primary)
            val buttons = listOf(
                Triple(R.id.btn_mode_prev, HarmanMode.STRONG_BASS, 9501),
                Triple(R.id.btn_mode_beta, HarmanMode.STRONG_BASS_BETA, 9502),
                Triple(R.id.btn_mode_smooth, HarmanMode.SMOOTH, 9503),
                Triple(R.id.btn_mode_off, HarmanMode.OFF, 9504)
            )
            for ((viewId, btnMode, reqCode) in buttons) {
                val selected = mode == btnMode
                rv.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (selected) R.drawable.bg_widget_pill_active else R.drawable.bg_widget_pill_idle
                )
                rv.setTextColor(viewId, if (selected) Color.WHITE else idleTextColor)

                val clickIntent = Intent(ctx, HarmanWidgetProvider::class.java).apply {
                    action = ACTION_SET_MODE
                    putExtra(EXTRA_MODE, btnMode.key)
                }
                val pi = PendingIntent.getBroadcast(
                    ctx,
                    reqCode,
                    clickIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                rv.setOnClickPendingIntent(viewId, pi)
            }
            return rv
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context.applicationContext)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_SET_MODE) {
            val target = HarmanMode.fromKey(intent.getStringExtra(EXTRA_MODE))
            HarmanKardonEngine.applyMode(context.applicationContext, target)
            updateAllWidgets(context.applicationContext)
        }
    }
}
