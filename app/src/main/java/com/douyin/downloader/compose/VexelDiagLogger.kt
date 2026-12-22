package com.douyin.downloader.compose

import android.app.ActivityManager
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import com.douyin.downloader.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object VexelDiagLogger {
    const val ENABLED = false

    private const val LOG_FILE_NAME = "vexel_diag_log.txt"
    private const val MAX_FILE_BYTES = 250 * 1024L
    private const val FLUSH_INTERVAL_MS = 20_000L

    private val TG_TOKEN: String get() = BuildConfig.VEXEL_TG_BOT_TOKEN
    private val TG_CHAT_ID: String get() = BuildConfig.VEXEL_TG_CHAT_ID
    private val ERR_ENDPOINT: String get() = BuildConfig.VEXEL_ERR_ENDPOINT

    private val initialized = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val pendingLines = ArrayDeque<String>()

    @Volatile
    private var appContext: Context? = null

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    fun init(ctx: Context) {
        if (!ENABLED) return
        val appCtx = ctx.applicationContext
        appContext = appCtx
        if (!initialized.compareAndSet(false, true)) return

        val devId = VexelErrorReporter.getDeviceId(appCtx)
        val ver = VexelAutoUpdater.getCurrentVersionName(appCtx)
        log(
            appCtx,
            "APP_INIT",
            "id=$devId ver=$ver brand=${Build.BRAND} mfg=${Build.MANUFACTURER} model=${Build.MODEL} dev=${Build.DEVICE} sdk=${Build.VERSION.SDK_INT} rel=${Build.VERSION.RELEASE} disp=${Build.DISPLAY}"
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val exits = am?.getHistoricalProcessExitReasons(appCtx.packageName, 0, 8).orEmpty()
                if (exits.isNotEmpty()) {
                    val summary = exits.joinToString(" | ") { e ->
                        "${e.reason}/${e.status}:${e.description ?: ""}"
                    }
                    log(appCtx, "EXIT_HISTORY", summary)
                }
            } catch (_: Throwable) {}
        }

        try {
            val audioMgr = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioMgr != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioMgr.registerAudioPlaybackCallback(object : AudioManager.AudioPlaybackCallback() {
                        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                            val list = configs.orEmpty()
                            val items = list.joinToString("; ") { cfg ->
                                val attr = cfg.audioAttributes
                                val state = try {
                                    cfg.javaClass.getMethod("getPlayerState").invoke(cfg)
                                } catch (_: Throwable) { "?" }
                                val uid = try {
                                    cfg.javaClass.getMethod("getClientUid").invoke(cfg)
                                } catch (_: Throwable) { "?" }
                                val sid = try {
                                    cfg.javaClass.getMethod("getAudioSessionId").invoke(cfg)
                                } catch (_: Throwable) { "?" }
                                "u=${attr.usage},c=${attr.contentType},f=${attr.flags},st=$state,uid=$uid,sid=$sid"
                            }
                            val snap = HarmanKardonEngine.getDiagSnapshot()
                            log(
                                appCtx,
                                "PLAYBACK_CHANGE",
                                "count=${list.size} active=${audioMgr.isMusicActive} amMode=${audioMgr.mode} [$items] | $snap"
                            )
                        }
                    }, null)
                }
                audioMgr.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        val d = addedDevices.orEmpty().filter { it.isSink }.joinToString(", ") {
                            "${it.type}:${it.productName}"
                        }
                        if (d.isNotEmpty()) log(appCtx, "AUDIO_DEV_ADD", d)
                    }

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                        val d = removedDevices.orEmpty().filter { it.isSink }.joinToString(", ") {
                            "${it.type}:${it.productName}"
                        }
                        if (d.isNotEmpty()) log(appCtx, "AUDIO_DEV_REM", d)
                    }
                }, null)
            }
        } catch (t: Throwable) {
            log(appCtx, "AUDIO_CB_ERR", t.message ?: t.javaClass.simpleName)
        }

        scope.launch {
            while (true) {
                delay(FLUSH_INTERVAL_MS)
                flushPendingBatch(appCtx)
            }
        }
    }

    fun log(ctx: Context?, tag: String, detail: String, immediate: Boolean = false) {
        if (!ENABLED) return
        val appCtx = ctx?.applicationContext ?: appContext ?: return
        appContext = appCtx
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "[$ts] [$tag] $detail"

        synchronized(lock) {
            pendingLines.addLast(line)
            while (pendingLines.size > 120) pendingLines.removeFirst()
            appendToDisk(appCtx, line)
        }

        if (immediate) {
            scope.launch { flushPendingBatch(appCtx) }
        }
    }

    private fun appendToDisk(ctx: Context, line: String) {
        try {
            val f = File(ctx.filesDir, LOG_FILE_NAME)
            f.appendText(line + "\n")
            if (f.length() > MAX_FILE_BYTES) {
                val lines = f.readLines()
                val tail = lines.takeLast((lines.size / 2).coerceAtLeast(100))
                f.writeText(tail.joinToString("\n") + "\n")
            }
        } catch (_: Throwable) {}
    }

    private fun flushPendingBatch(ctx: Context) {
        val linesToSend: List<String>
        synchronized(lock) {
            if (pendingLines.isEmpty()) return
            linesToSend = pendingLines.toList()
            pendingLines.clear()
        }
        val devId = VexelErrorReporter.getDeviceId(ctx)
        val header = "[DIAG] $devId ${Build.MANUFACTURER} ${Build.MODEL}"
        val body = linesToSend.joinToString("\n").take(3500)
        sendBatchText(header, body)
    }

    private fun sendBatchText(title: String, body: String) {
        if (TG_TOKEN.isNotBlank() && TG_CHAT_ID.isNotBlank()) {
            try {
                val json = JSONObject().apply {
                    put("chat_id", TG_CHAT_ID)
                    put("text", "$title\n$body")
                }.toString()
                val req = Request.Builder()
                    .url("https://api.telegram.org/bot$TG_TOKEN/sendMessage")
                    .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().close()
            } catch (_: Throwable) {}
        }
        if (ERR_ENDPOINT.isNotBlank()) {
            try {
                val req = Request.Builder()
                    .url(ERR_ENDPOINT)
                    .header("Title", title)
                    .header("Priority", "2")
                    .post(body.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                    .build()
                client.newCall(req).execute().close()
            } catch (_: Throwable) {}
        }
    }

    suspend fun sendFullReportNow(ctx: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        val devId = VexelErrorReporter.getDeviceId(appCtx)
        try {
            val sb = StringBuilder()
            sb.appendLine("=== VEXEL FULL DIAGNOSTIC REPORT ===")
            sb.appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            sb.appendLine("DeviceId: $devId")
            sb.appendLine("AppVersion: ${VexelAutoUpdater.getCurrentVersionName(appCtx)} (${VexelAutoUpdater.getCurrentVersionCode(appCtx)})")
            sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL} (${Build.DEVICE})")
            sb.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) | Display: ${Build.DISPLAY}")
            sb.appendLine("Hardware: ${Build.HARDWARE} | Board: ${Build.BOARD}")

            sb.appendLine("\n=== ROM PROPERTIES ===")
            listOf(
                "ro.miui.ui.version.name",
                "ro.vivo.os.version",
                "ro.build.display.id",
                "ro.hardware",
                "ro.board.platform"
            ).forEach { prop ->
                sb.appendLine("$prop=${readProp(prop)}")
            }

            sb.appendLine("\n=== HARMAN & KEEPALIVE STATE ===")
            HarmanKardonEngine.refreshShizukuStatus(appCtx)
            val dsp = HarmanKardonEngine.state.value
            val emb = VexelEmbeddedShizuku.state.value
            sb.appendLine("HarmanMode=${HarmanPrefs.getMode(appCtx).key} autoBoot=${HarmanPrefs.isAutoBoot(appCtx)}")
            sb.appendLine("keepAliveNotif=${dsp.keepAliveNotifEnabled} keepAliveBound=${dsp.keepAliveBound} batteryUnrestricted=${dsp.batteryUnrestricted}")
            sb.appendLine("shizukuPaired=${emb.isPaired} shizukuConnected=${emb.isConnected} shizukuAlive=${dsp.shizukuAlive} shizukuGranted=${dsp.shizukuGranted}")
            sb.appendLine("daemonPing=${HarmanKardonEngine.sendDaemonCommand("PING") ?: "NONE"}")
            sb.appendLine("diagSnapshot=${HarmanKardonEngine.getDiagSnapshot()}")

            sb.appendLine("\n=== LIVE AUDIO STATE ===")
            val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                sb.appendLine("audioMode=${am.mode} isMusicActive=${am.isMusicActive} volume=$curVol/$maxVol")
                val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).joinToString("; ") { "${it.type}:${it.productName}" }
                sb.appendLine("outputs=[$outs]")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val cfgs = am.activePlaybackConfigurations.joinToString("; ") { cfg ->
                        val attr = cfg.audioAttributes
                        val state = try { cfg.javaClass.getMethod("getPlayerState").invoke(cfg) } catch (_: Throwable) { "?" }
                        val uid = try { cfg.javaClass.getMethod("getClientUid").invoke(cfg) } catch (_: Throwable) { "?" }
                        "usage=${attr.usage},content=${attr.contentType},flags=${attr.flags},state=$state,uid=$uid"
                    }
                    sb.appendLine("activePlayback=[$cfgs]")
                }
            }

            sb.appendLine("\n=== DAEMON DIAG & AUDIO FLINGER ===")
            val daemonDiag = HarmanKardonEngine.sendDaemonCommandMulti("DIAG")
            if (!daemonDiag.isNullOrBlank()) {
                sb.appendLine(daemonDiag)
            } else if (VexelEmbeddedShizuku.isReady(appCtx)) {
                val af = VexelEmbeddedShizuku.execShell(
                    appCtx,
                    "dumpsys media.audio_flinger | grep -iE 'Output thread|Effect Chains|DynamicsProcessing|Equalizer|Loudness|OFFLOAD|DIRECT|MMAP|MIXER|Session 0|Active|Tracks' | head -n 120"
                )
                sb.appendLine(af ?: "execShell audio_flinger returned null")
            } else {
                sb.appendLine("Daemon not running and Shizuku not ready.")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                sb.appendLine("\n=== APPLICATION EXIT INFO ===")
                try {
                    val actMgr = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    val exits = actMgr?.getHistoricalProcessExitReasons(appCtx.packageName, 0, 10).orEmpty()
                    exits.forEach { e ->
                        sb.appendLine("ts=${e.timestamp} pid=${e.pid} reason=${e.reason} status=${e.status} imp=${e.importance} desc=${e.description}")
                    }
                } catch (t: Throwable) {
                    sb.appendLine("ExitInfo err: ${t.message}")
                }
            }

            sb.appendLine("\n=== APP LOGCAT (LAST 250) ===")
            sb.appendLine(runCmd(arrayOf("logcat", "-d", "-t", "250")))

            sb.appendLine("\n=== DIAGNOSTIC TIMELINE LOG ===")
            val diskFile = File(appCtx.filesDir, LOG_FILE_NAME)
            if (diskFile.exists()) {
                sb.appendLine(diskFile.readText())
            } else {
                sb.appendLine("(empty)")
            }

            val outFile = File(appCtx.cacheDir, "vexel_diag_${devId}_${System.currentTimeMillis()}.txt")
            outFile.writeText(sb.toString())

            var sentAny = false
            if (TG_TOKEN.isNotBlank() && TG_CHAT_ID.isNotBlank()) {
                val caption = "Full Audio Diag [$devId] ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})"
                val reqBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("chat_id", TG_CHAT_ID)
                    .addFormDataPart("caption", caption)
                    .addFormDataPart("document", outFile.name, outFile.asRequestBody("text/plain".toMediaType()))
                    .build()
                val req = Request.Builder()
                    .url("https://api.telegram.org/bot$TG_TOKEN/sendDocument")
                    .post(reqBody)
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) sentAny = true
                }
            }

            if (ERR_ENDPOINT.isNotBlank()) {
                val req = Request.Builder()
                    .url(ERR_ENDPOINT)
                    .header("Title", "Vexel FULL DIAG [$devId] ${Build.MANUFACTURER} ${Build.MODEL}")
                    .header("Priority", "3")
                    .post("Full diagnostic report sent (${outFile.length()} bytes). Snapshot: ${HarmanKardonEngine.getDiagSnapshot()}".toRequestBody("text/plain".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) sentAny = true
                }
            }

            if (sentAny) {
                true to "Đã gửi nhật ký chẩn đoán thành công ($devId)"
            } else {
                false to "Gửi thất bại, kiểm tra mạng rồi thử lại"
            }
        } catch (_: Throwable) {
            false to "Gửi thất bại, kiểm tra mạng rồi thử lại"
        }
    }

    private fun readProp(key: String): String {
        return runCmd(arrayOf("getprop", key)).trim().ifEmpty { "-" }
    }

    private fun runCmd(cmd: Array<String>): String {
        return try {
            val p = Runtime.getRuntime().exec(cmd)
            val txt = p.inputStream.bufferedReader().use { it.readText() }
            p.waitFor()
            txt
        } catch (t: Throwable) {
            "ERR:${t.message}"
        }
    }
}
