package com.douyin.downloader.compose

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.douyin.downloader.R
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.content.pm.ServiceInfo
import org.conscrypt.Conscrypt
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Security
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class EmbeddedShizukuState(
    val isPaired: Boolean = false,
    val isConnected: Boolean = false,
    val isPairingServiceRunning: Boolean = false,
    val detectedPairingPort: Int? = null,
    val statusText: String = "Chưa kích hoạt"
)

class VexelAdbConnectionManager private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private val privKey: PrivateKey
    private val cert: Certificate

    init {
        api = Build.VERSION.SDK_INT
        val appCtx = ctx.applicationContext
        val keyFile = File(appCtx.filesDir, "vexel_adb_key.der")
        val certFile = File(appCtx.filesDir, "vexel_adb_cert.der")

        val loaded = loadExisting(keyFile, certFile)
        if (loaded != null) {
            privKey = loaded.first
            cert = loaded.second
        } else {
            val generated = generateAndSave(keyFile, certFile)
            privKey = generated.first
            cert = generated.second
        }
    }

    override fun getPrivateKey(): PrivateKey = privKey
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "VexelBuiltInShizuku"

    private fun loadExisting(keyFile: File, certFile: File): Pair<PrivateKey, Certificate>? {
        return try {
            if (!keyFile.exists() || !certFile.exists()) return null
            val keySpec = PKCS8EncodedKeySpec(keyFile.readBytes())
            val pk = KeyFactory.getInstance("RSA").generatePrivate(keySpec)
            val cf = CertificateFactory.getInstance("X.509")
            val c = cf.generateCertificate(ByteArrayInputStream(certFile.readBytes()))
            pk to c
        } catch (_: Throwable) {
            null
        }
    }

    private fun generateAndSave(keyFile: File, certFile: File): Pair<PrivateKey, Certificate> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()

        val certDer = buildSelfSignedX509Der(kp.public.encoded, kp.private, "VexelBuiltInShizuku")
        val x509 = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer))

        keyFile.writeBytes(kp.private.encoded)
        certFile.writeBytes(x509.encoded)
        return kp.private to x509
    }

    /**
     * Pure-Kotlin RFC 5280 ASN.1 DER X.509v3 self-signed certificate builder.
     * Zero BouncyCastle dependency — avoids Android bootclasspath OperatorHelper conflicts completely.
     */
    private fun buildSelfSignedX509Der(subjectPublicKeyInfoDer: ByteArray, privateKey: PrivateKey, cn: String): ByteArray {
        fun derLen(len: Int): ByteArray = when {
            len < 0x80 -> byteArrayOf(len.toByte())
            len < 0x100 -> byteArrayOf(0x81.toByte(), len.toByte())
            len < 0x10000 -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), (len and 0xFF).toByte())
            else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), ((len shr 8) and 0xFF).toByte(), (len and 0xFF).toByte())
        }
        fun derTag(tag: Int, content: ByteArray): ByteArray {
            val l = derLen(content.size)
            return ByteArray(1 + l.size + content.size).also { out ->
                out[0] = tag.toByte()
                System.arraycopy(l, 0, out, 1, l.size)
                System.arraycopy(content, 0, out, 1 + l.size, content.size)
            }
        }
        fun derConcat(vararg parts: ByteArray): ByteArray {
            val bos = ByteArrayOutputStream()
            for (p in parts) bos.write(p)
            return bos.toByteArray()
        }
        fun derSeq(vararg parts: ByteArray) = derTag(0x30, derConcat(*parts))
        fun derSet(vararg parts: ByteArray) = derTag(0x31, derConcat(*parts))
        fun derInt(v: BigInteger) = derTag(0x02, v.toByteArray())
        fun derNull() = byteArrayOf(0x05, 0x00)
        fun derBitString(bytes: ByteArray): ByteArray {
            val padded = ByteArray(bytes.size + 1)
            padded[0] = 0
            System.arraycopy(bytes, 0, padded, 1, bytes.size)
            return derTag(0x03, padded)
        }
        fun derUtcTime(d: Date): ByteArray {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derTag(0x17, fmt.format(d).toByteArray(Charsets.US_ASCII))
        }

        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption)
        val oidSha256WithRsa = byteArrayOf(
            0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B
        )
        val algId = derSeq(oidSha256WithRsa, derNull())

        // OID 2.5.4.3 (commonName)
        val oidCn = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03)
        val name = derSeq(derSet(derSeq(oidCn, derTag(0x0C, cn.toByteArray(Charsets.UTF_8)))))

        val now = System.currentTimeMillis()
        val version = derTag(0xA0, derInt(BigInteger.valueOf(2))) // v3
        val serial = derInt(BigInteger.valueOf(now and 0x7FFFFFFFFFFFFFFFL))
        val validity = derSeq(
            derUtcTime(Date(now - 86_400_000L)),
            derUtcTime(Date(now + 10L * 365L * 86_400_000L))
        )

        val tbsCert = derSeq(version, serial, algId, name, validity, name, subjectPublicKeyInfoDer)

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(privateKey)
        sig.update(tbsCert)
        val sigBytes = sig.sign()

        return derSeq(tbsCert, algId, derBitString(sigBytes))
    }

    companion object {
        @Volatile
        private var instance: VexelAdbConnectionManager? = null

        fun peekInstance(): VexelAdbConnectionManager? = instance

        fun getInstance(ctx: Context): VexelAdbConnectionManager {
            return instance ?: synchronized(this) {
                instance ?: run {
                    // NEVER insert Conscrypt at JCA position 1 (that hijacks AndroidOpenSSL and breaks OkHttp 4 HTTPS downloads!).
                    // Android 10+ already provides native TLSv1.3 via AndroidOpenSSL.
                    VexelAdbConnectionManager(ctx.applicationContext).also { instance = it }
                }
            }
        }
    }
}

object VexelEmbeddedShizuku {
    private const val PREF = "vexel_embedded_shizuku"
    private const val KEY_PAIRED = "is_paired"

    private val _state = MutableStateFlow(EmbeddedShizukuState())
    val state: StateFlow<EmbeddedShizukuState> = _state.asStateFlow()

    private val execLock = Any()
    private val connectMutex = Mutex()
    @Volatile
    private var whitelistApplied = false

    /**
     * Once built-in Shizuku (uid=2000) connects, grant Vexel permanent background,
     * battery whitelist, and autostart privileges so OriginOS/Android never kills
     * HarmanDspService when swiping Vexel from Recents or after reboot.
     */
    private fun applyBackgroundWhitelistViaShell(ctx: Context) {
        if (whitelistApplied) return
        val pkg = ctx.packageName
        val cmd = "dumpsys deviceidle whitelist +$pkg; " +
            "cmd appops set $pkg RUN_IN_BACKGROUND allow; " +
            "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow; " +
            "cmd appops set $pkg BOOT_COMPLETED allow; " +
            "cmd appops set $pkg START_FOREGROUND allow; " +
            "am set-standby-bucket $pkg active"
        val out = execShell(ctx, cmd)
        if (out != null) {
            whitelistApplied = true
        }
    }

    fun isPaired(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_PAIRED, false)

    fun initState(ctx: Context) {
        val paired = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_PAIRED, false)
        // Never trigger blocking RSA/Conscrypt init on the UI thread; only inspect if already initialized
        val connected = try {
            VexelAdbConnectionManager.peekInstance()?.isConnected == true
        } catch (_: Throwable) {
            false
        }
        _state.value = _state.value.copy(
            isPaired = paired,
            isConnected = connected,
            statusText = when {
                connected -> "Shizuku tích hợp đang chạy (Shell đa luồng)"
                paired -> "Đã ghép nối · Bấm Bắt đầu để kích hoạt"
                else -> "Chưa ghép nối Gỡ lỗi không dây"
            }
        )
    }

    private fun markPaired(ctx: Context, paired: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAIRED, paired).apply()
    }

    fun updatePairingServiceState(running: Boolean, port: Int? = _state.value.detectedPairingPort, msg: String? = null) {
        _state.value = _state.value.copy(
            isPairingServiceRunning = running,
            detectedPairingPort = if (running) port else null,
            statusText = msg ?: _state.value.statusText
        )
    }

    suspend fun pairAndConnect(ctx: Context, host: String, port: Int, pairingCode: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanCode = pairingCode.filter { it.isDigit() }
        if (port !in 1..65535 || cleanCode.length < 6) {
            return@withContext false to "Cổng hoặc mã ghép nối 6 số không hợp lệ."
        }
        val pairedOk = connectMutex.withLock {
            try {
                _state.value = _state.value.copy(statusText = "Đang ghép nối cổng $port...")
                val mgr = VexelAdbConnectionManager.getInstance(ctx)
                val ok = mgr.pair(host, port, cleanCode)
                if (ok) {
                    markPaired(ctx, true)
                    _state.value = _state.value.copy(isPaired = true, statusText = "Ghép nối thành công! Đang kết nối Shell...")
                    true to ""
                } else {
                    _state.value = _state.value.copy(statusText = "Ghép nối thất bại — kiểm tra lại mã 6 số & cổng.")
                    false to "Ghép nối thất bại — mã 6 số hoặc cổng chưa đúng."
                }
            } catch (t: Throwable) {
                val msg = t.message ?: t.javaClass.simpleName
                _state.value = _state.value.copy(statusText = "Lỗi ghép nối: $msg")
                false to "Lỗi ghép nối: $msg"
            }
        }
        if (!pairedOk.first) return@withContext pairedOk
        val connRes = connectAuto(ctx)
        if (connRes.first) {
            true to "Đã ghép nối và kích hoạt Shizuku tích hợp thành công!"
        } else {
            true to "Ghép nối xong! Hãy bật Gỡ lỗi không dây rồi bấm Bắt đầu."
        }
    }

    suspend fun connectAuto(ctx: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        connectMutex.withLock {
            try {
                _state.value = _state.value.copy(statusText = "Đang tự dò cổng Gỡ lỗi không dây...")
                val mgr = VexelAdbConnectionManager.getInstance(ctx)
                if (mgr.isConnected) {
                    markPaired(ctx, true)
                    HarmanKardonEngine.ensureDaemonStandby(ctx)
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        statusText = "Shizuku tích hợp đang chạy (Shell đa luồng)"
                    )
                    return@withLock true to "Shizuku tích hợp đã sẵn sàng!"
                }
                val ok = mgr.autoConnect(ctx.applicationContext, 6000L)
                if (ok && mgr.isConnected) {
                    markPaired(ctx, true)
                    applyBackgroundWhitelistViaShell(ctx)
                    HarmanKardonEngine.ensureDaemonStandby(ctx)
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        statusText = "Hỗ trợ nâng cao đang bật"
                    )
                    true to "Đã kích hoạt hỗ trợ nâng cao thành công!"
                } else {
                    _state.value = _state.value.copy(
                        isConnected = false,
                        statusText = "Không tìm thấy Gỡ lỗi không dây — hãy bật trong Tùy chọn nhà phát triển"
                    )
                    false to "Chưa bật Gỡ lỗi không dây hoặc chưa ghép nối."
                }
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    isConnected = false,
                    statusText = "Chưa kết nối được (${t.message ?: "kiểm tra Gỡ lỗi không dây"})"
                )
                false to "Lỗi kết nối: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun isReady(ctx: Context): Boolean {
        return try {
            VexelAdbConnectionManager.peekInstance()?.isConnected == true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Execute a shell command via the embedded Wireless ADB connection (uid=2000).
     * Runs synchronously; call from background thread.
     */
    fun execShell(ctx: Context, command: String): String? {
        synchronized(execLock) {
            return try {
                val mgr = VexelAdbConnectionManager.getInstance(ctx)
                if (!mgr.isConnected) {
                    val reconnected = try {
                        mgr.autoConnect(ctx.applicationContext, 2500L)
                    } catch (_: Throwable) {
                        false
                    }
                    if (!reconnected || !mgr.isConnected) {
                        _state.value = _state.value.copy(isConnected = false)
                        return null
                    }
                    _state.value = _state.value.copy(
                        isConnected = true,
                        statusText = "Shizuku tích hợp đang chạy (Shell đa luồng)"
                    )
                }
                val stream = mgr.openStream("shell:$command")
                val out = stream.openInputStream().bufferedReader().use { it.readText() }
                try { stream.close() } catch (_: Throwable) {}
                out
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun openDeveloperSettings(ctx: Context) {
        val intents = listOf(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (itn in intents) {
            try {
                itn.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(itn)
                return
            } catch (_: Throwable) {}
        }
    }

    fun startPairingService(ctx: Context) {
        val itn = Intent(ctx, VexelPairingService::class.java).apply {
            action = VexelPairingService.ACTION_START
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(itn)
            } else {
                ctx.startService(itn)
            }
        } catch (_: Throwable) {}
    }

    fun stopPairingService(ctx: Context) {
        try {
            ctx.stopService(Intent(ctx, VexelPairingService::class.java))
        } catch (_: Throwable) {}
    }
}

/**
 * Foreground Service providing the exact same mDNS auto-discovery + notification RemoteInput
 * 6-digit pairing code flow as the standalone Shizuku app, built right inside Vexel.
 */
class VexelPairingService : Service() {
    companion object {
        const val CHANNEL_ID = "vexel_shizuku_pairing"
        const val NOTIF_ID = 16201
        const val ACTION_START = "com.vexel.shizuku.PAIR_START"
        const val ACTION_STOP = "com.vexel.shizuku.PAIR_STOP"
        const val ACTION_PAIR_REPLY = "com.vexel.shizuku.PAIR_REPLY"
        const val KEY_REPLY_CODE = "key_pairing_code"
        const val EXTRA_PORT = "extra_port"
        private const val SERVICE_TYPE_PAIRING = "_adb-tls-pairing._tcp."
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoStopJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile
    private var currentPort: Int = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAIR_REPLY -> {
                val input = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_REPLY_CODE)?.toString().orEmpty()
                val port = intent.getIntExtra(EXTRA_PORT, currentPort)
                if (port > 0 && input.isNotBlank()) {
                    updateNotif(buildInfoNotification("Đang ghép nối cổng $port...", "Vui lòng đợi trong giây lát"))
                    scope.launch {
                        val (ok, msg) = VexelEmbeddedShizuku.pairAndConnect(applicationContext, "127.0.0.1", port, input)
                        if (ok) {
                            HarmanKardonEngine.refreshShizukuStatus(applicationContext)
                            val curMode = HarmanKardonEngine.state.value.mode
                            if (curMode != HarmanMode.OFF) {
                                HarmanKardonEngine.applyMode(applicationContext, curMode)
                            }
                            updateNotif(buildInfoNotification("Đã kích hoạt Shizuku tích hợp!", msg))
                            VexelEmbeddedShizuku.updatePairingServiceState(false, null, msg)
                            stopDiscovery()
                            stopForeground(STOP_FOREGROUND_DETACH)
                            stopSelf()
                        } else {
                            updateNotif(buildPairingInputNotification(port, "Thử lại: $msg"))
                        }
                    }
                }
                return START_NOT_STICKY
            }
            else -> {
                val n = buildInfoNotification(
                    "Vexel Shizuku · Đang dò dịch vụ ghép nối",
                    "Vào Gỡ lỗi không dây -> chọn \"Ghép nối thiết bị bằng mã ghép nối\""
                )
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    } else {
                        startForeground(NOTIF_ID, n)
                    }
                } catch (_: Throwable) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                VexelEmbeddedShizuku.updatePairingServiceState(
                    running = true,
                    port = null,
                    msg = "Đang dò cổng ghép nối không dây..."
                )
                startDiscovery()
                // Auto-stop after 15 minutes so Android 15-17 never hits the 6-hour dataSync FGS timeout crash!
                autoStopJob?.cancel()
                autoStopJob = scope.launch {
                    delay(15L * 60L * 1000L)
                    stopDiscovery()
                    VexelEmbeddedShizuku.updatePairingServiceState(false, null, "Hết thời gian chờ ghép nối.")
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                        } else {
                            @Suppress("DEPRECATION")
                            stopForeground(true)
                        }
                    } catch (_: Throwable) {}
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
    }

    private fun startDiscovery() {
        stopDiscovery()
        val mgr = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = mgr
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            val p = serviceInfo.port
                            if (p > 0) {
                                currentPort = p
                                VexelEmbeddedShizuku.updatePairingServiceState(
                                    running = true,
                                    port = p,
                                    msg = "Đã tìm thấy cổng ghép nối $p — nhập mã 6 số trên thông báo!"
                                )
                                updateNotif(buildPairingInputNotification(p, "Đã tìm thấy cổng $p · Nhập mã ghép nối 6 số"))
                            }
                        }
                    })
                } catch (_: Throwable) {}
            }
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        try {
            mgr.discoverServices(SERVICE_TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {}
    }

    private fun stopDiscovery() {
        val l = discoveryListener
        discoveryListener = null
        if (l != null) {
            try { nsdManager?.stopServiceDiscovery(l) } catch (_: Throwable) {}
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Vexel Shizuku tích hợp", NotificationManager.IMPORTANCE_HIGH)
                )
            }
        }
    }

    private fun updateNotif(n: Notification) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, n)
    }

    private fun buildInfoNotification(title: String, text: String): Notification {
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, VexelPairingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vexel)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .addAction(0, "Dừng", stopIntent)
            .build()
    }

    private fun buildPairingInputNotification(port: Int, subtitle: String): Notification {
        val remoteInput = RemoteInput.Builder(KEY_REPLY_CODE)
            .setLabel("Nhập mã ghép nối 6 số")
            .build()
        val replyIntent = Intent(this, VexelPairingService::class.java).apply {
            action = ACTION_PAIR_REPLY
            putExtra(EXTRA_PORT, port)
        }
        val mutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val replyPending = PendingIntent.getService(
            this, 2, replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutFlag
        )
        val replyAction = NotificationCompat.Action.Builder(0, "Nhập mã ghép nối", replyPending)
            .addRemoteInput(remoteInput)
            .build()
        val stopIntent = PendingIntent.getService(
            this, 3,
            Intent(this, VexelPairingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vexel)
            .setContentTitle("Đã tìm thấy dịch vụ ghép nối (Cổng $port)")
            .setContentText(subtitle)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addAction(replyAction)
            .addAction(0, "Hủy", stopIntent)
            .build()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        autoStopJob?.cancel()
        stopDiscovery()
        VexelEmbeddedShizuku.updatePairingServiceState(false, null)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {}
        stopSelf()
    }

    override fun onDestroy() {
        autoStopJob?.cancel()
        stopDiscovery()
        VexelEmbeddedShizuku.updatePairingServiceState(false, null)
        super.onDestroy()
    }
}
