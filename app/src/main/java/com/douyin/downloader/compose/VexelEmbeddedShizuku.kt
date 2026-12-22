package com.douyin.downloader.compose

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.quicksettings.TileService
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

data class EmbeddedShizukuState(
    val isPaired: Boolean = false,
    val isConnected: Boolean = false,
    val isPairingServiceRunning: Boolean = false,
    val detectedPairingPort: Int? = null,
    val activeMethod: String = "Chưa bật",
    val connectionType: String = "—",
    val uidLabel: String = "—",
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

        fun resetInstance() {
            synchronized(this) {
                val old = instance
                instance = null
                if (old != null) {
                    runCatching { old.disconnect() }
                    runCatching { old.close() }
                }
            }
        }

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
    private const val KEY_LAST_PORT = "last_connect_port"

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
            "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; " +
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
            activeMethod = if (connected) "Gỡ lỗi không dây" else "Chưa bật",
            connectionType = if (connected) "adb" else "—",
            uidLabel = if (connected) "2000 (shell)" else "—",
            statusText = when {
                connected -> "Dịch vụ Shizuku đang hoạt động"
                paired -> "Đã ghép nối, bấm Bắt đầu để kích hoạt"
                else -> "Chưa ghép nối Gỡ lỗi không dây"
            }
        )
    }

    private fun markPaired(ctx: Context, paired: Boolean) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAIRED, paired).apply()
    }

    private fun saveLastConnectPort(ctx: Context, port: Int) {
        if (port in 1..65535) {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_LAST_PORT, port).apply()
        }
    }

    private fun getLastConnectPort(ctx: Context): Int {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_LAST_PORT, -1)
    }

    /**
     * Direct NsdManager scan for `_adb-tls-connect._tcp.` as a reliable fallback/supplement
     * to AbsAdbConnectionManager.autoConnect (especially after disconnect/restart).
     */
    private suspend fun discoverConnectPortViaNsd(ctx: Context, timeoutMs: Long): Int? {
        val mgr = ctx.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
        val found = java.util.concurrent.atomic.AtomicInteger(-1)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            val p = serviceInfo.port
                            if (p in 1..65535) found.set(p)
                        }
                    })
                } catch (_: Throwable) {}
            }
            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        return try {
            mgr.discoverServices("_adb-tls-connect._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val p = found.get()
                if (p in 1..65535) break
                delay(120L)
            }
            found.get().takeIf { it in 1..65535 }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mgr.stopServiceDiscovery(listener) }
        }
    }

    fun updatePairingServiceState(running: Boolean, port: Int? = _state.value.detectedPairingPort, msg: String? = null) {
        _state.value = _state.value.copy(
            isPairingServiceRunning = running,
            detectedPairingPort = if (running) port else null,
            statusText = msg ?: _state.value.statusText
        )
    }

    private fun isWifiConnected(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.type == ConnectivityManager.TYPE_WIFI
            }
        } catch (_: Throwable) {
            false
        }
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
                    stopPairingService(ctx)
                    VexelDiagLogger.log(ctx, "SHIZUKU_PAIR", "ok port=$port")
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isPairingServiceRunning = false,
                        detectedPairingPort = null,
                        statusText = "Ghép nối thành công! Đang kết nối..."
                    )
                    true to ""
                } else {
                    _state.value = _state.value.copy(statusText = "Ghép nối thất bại. Kiểm tra lại mã 6 số và cổng.")
                    false to "Ghép nối thất bại. Vui lòng kiểm tra lại mã 6 số và cổng."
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
            true to "Ghép nối xong! Hãy tắt/bật lại Gỡ lỗi không dây 1 lần hoặc nhập 5 số cổng kết nối ở dưới."
        }
    }

    private fun readSystemPropInt(key: String, def: Int = -1): Int {
        return try {
            val sp = Class.forName("android.os.SystemProperties")
            val m = sp.getMethod("getInt", String::class.java, Int::class.javaPrimitiveType)
            (m.invoke(null, key, def) as? Int) ?: def
        } catch (_: Throwable) {
            def
        }
    }

    private fun tryEnableWirelessDebuggingSetting(ctx: Context): Boolean {
        return try {
            val wasOn = Settings.Global.getInt(ctx.contentResolver, "adb_wifi_enabled", 0) != 0
            Settings.Global.putInt(ctx.contentResolver, "adb_wifi_enabled", 1)
            !wasOn // true if we just turned it from OFF -> ON
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun tryConnectCandidatePort(mgr: VexelAdbConnectionManager, port: Int): Boolean {
        if (port !in 1..65535) return false
        return runCatching { mgr.connect("127.0.0.1", port) && mgr.isConnected }.getOrDefault(false)
    }

    suspend fun connectAuto(ctx: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        connectMutex.withLock {
            try {
                if (!isWifiConnected(ctx)) {
                    _state.value = _state.value.copy(
                        isConnected = false,
                        activeMethod = "Chưa bật",
                        connectionType = "—",
                        uidLabel = "—",
                        statusText = "Chưa bật Wi-Fi. Hãy bật Wi-Fi và Gỡ lỗi không dây rồi thử lại."
                    )
                    return@withLock false to "Hãy bật Wi-Fi và Gỡ lỗi không dây trước khi bấm Bắt đầu."
                }
                val justTurnedOnWifiDebug = tryEnableWirelessDebuggingSetting(ctx)
                _state.value = _state.value.copy(statusText = "Đang tự dò cổng Gỡ lỗi không dây...")
                if (justTurnedOnWifiDebug) {
                    delay(850L)
                }

                val mgr = VexelAdbConnectionManager.getInstance(ctx)
                if (mgr.isConnected) {
                    markPaired(ctx, true)
                    applyBackgroundWhitelistViaShell(ctx)
                    HarmanKardonEngine.ensureDaemonStandby(ctx)
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        activeMethod = "Gỡ lỗi không dây",
                        connectionType = "adb",
                        uidLabel = "2000 (shell)",
                        statusText = "Dịch vụ Shizuku đang hoạt động"
                    )
                    return@withLock true to "Shizuku tích hợp đã sẵn sàng!"
                }

                var ok = false
                var connectedPort = -1

                // Step 1: Fast-path try saved last working port + system property ports
                val fastCandidates = listOf(
                    readSystemPropInt("service.adb.tls.port", -1),
                    getLastConnectPort(ctx),
                    readSystemPropInt("service.adb.tcp.port", -1)
                ).filter { it in 1..65535 }.distinct()

                for (p in fastCandidates) {
                    if (tryConnectCandidatePort(mgr, p)) {
                        ok = true
                        connectedPort = p
                        break
                    }
                }

                // Step 2: Direct NsdManager scan for _adb-tls-connect._tcp.
                if (!ok) {
                    val nsdPort = discoverConnectPortViaNsd(ctx, 3200L)
                    if (nsdPort != null && tryConnectCandidatePort(mgr, nsdPort)) {
                        ok = true
                        connectedPort = nsdPort
                    }
                }

                // Step 3: AbsAdbConnectionManager built-in autoConnect
                if (!ok) {
                    ok = runCatching { mgr.autoConnect(ctx.applicationContext, 4500L) && mgr.isConnected }.getOrDefault(false)
                }

                // Step 4: If still not found and we hold WRITE_SECURE_SETTINGS, nudge adb_wifi_enabled 0 -> 1 to force fresh mDNS broadcast
                if (!ok && hasWriteSecureSettings(ctx)) {
                    _state.value = _state.value.copy(statusText = "Đang làm mới Gỡ lỗi không dây...")
                    runCatching { Settings.Global.putInt(ctx.contentResolver, "adb_wifi_enabled", 0) }
                    delay(450L)
                    runCatching { Settings.Global.putInt(ctx.contentResolver, "adb_wifi_enabled", 1) }
                    delay(900L)
                    val nsdPort2 = discoverConnectPortViaNsd(ctx, 3500L)
                    if (nsdPort2 != null && tryConnectCandidatePort(mgr, nsdPort2)) {
                        ok = true
                        connectedPort = nsdPort2
                    } else {
                        ok = runCatching { mgr.autoConnect(ctx.applicationContext, 4000L) && mgr.isConnected }.getOrDefault(false)
                    }
                }

                if (ok && mgr.isConnected) {
                    if (connectedPort in 1..65535) saveLastConnectPort(ctx, connectedPort)
                    markPaired(ctx, true)
                    applyBackgroundWhitelistViaShell(ctx)
                    HarmanKardonEngine.ensureDaemonStandby(ctx)
                    VexelDiagLogger.log(ctx, "SHIZUKU_AUTO_CONN", "ok port=$connectedPort")
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        activeMethod = "Gỡ lỗi không dây",
                        connectionType = "adb",
                        uidLabel = "2000 (shell)",
                        statusText = "Dịch vụ Shizuku đang hoạt động"
                    )
                    true to "Đã kích hoạt Shizuku thành công!"
                } else {
                    _state.value = _state.value.copy(
                        isConnected = false,
                        activeMethod = "Chưa bật",
                        connectionType = "—",
                        uidLabel = "—",
                        statusText = "Không tự tìm thấy cổng. Bật Gỡ lỗi không dây hoặc nhập cổng 5 số."
                    )
                    false to "Không tự tìm thấy cổng. Hãy mở Gỡ lỗi không dây hoặc nhập cổng 5 số."
                }
            } catch (t: Throwable) {
                VexelAdbConnectionManager.resetInstance()
                _state.value = _state.value.copy(
                    isConnected = false,
                    activeMethod = "Chưa bật",
                    connectionType = "—",
                    uidLabel = "—",
                    statusText = "Chưa kết nối được (${t.message ?: "kiểm tra Gỡ lỗi không dây"})"
                )
                false to "Lỗi kết nối: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    private val redactedSwitchCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun hasWriteSecureSettings(ctx: Context): Boolean {
        return try {
            ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    private fun isRedactedOnSdk37(key: String): Boolean {
        return Build.VERSION.SDK_INT >= 37 && key in setOf(
            "development_settings_enabled",
            Settings.Global.ADB_ENABLED,
            "adb_wifi_enabled"
        )
    }

    fun readDebugSwitch(ctx: Context, key: String): Boolean {
        if (isRedactedOnSdk37(key)) {
            redactedSwitchCache[key]?.let { return it }
            val shVal = if (isReady(ctx)) {
                runCatching { execShell(ctx, "settings get global $key")?.trim() }.getOrNull()
            } else null
            if (shVal == "1") return true
            if (shVal == "0") return false
            return true
        }
        return try {
            Settings.Global.getInt(ctx.contentResolver, key, 0) != 0
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Exact Shizuku-Next LabSwitch toggle:
     * 1) Writes Settings.Global directly via WRITE_SECURE_SETTINGS (works even with Shizuku/ADB stopped!).
     * 2) Falls back to shell `settings put global` (+ auto-grants WRITE_SECURE_SETTINGS for future offline toggles).
     * Returns Triple(writtenOk, newState, needsSettingsFallback).
     */
    suspend fun toggleDebugSwitch(ctx: Context, key: String, targetOn: Boolean): Triple<Boolean, Boolean, Boolean> =
        withContext(Dispatchers.IO) {
            val intVal = if (targetOn) 1 else 0
            val directOk = runCatching {
                Settings.Global.putInt(ctx.contentResolver, key, intVal)
            }.isSuccess

            if (directOk) {
                if (isRedactedOnSdk37(key)) {
                    redactedSwitchCache[key] = targetOn
                    return@withContext Triple(true, targetOn, false)
                }
                val verified = runCatching {
                    Settings.Global.getInt(ctx.contentResolver, key, 0) != 0
                }.getOrDefault(targetOn)
                return@withContext Triple(true, verified, false)
            }

            if (isReady(ctx)) {
                val pkg = ctx.packageName
                val shellOut = execShell(
                    ctx,
                    "settings put global $key $intVal; pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; settings get global $key"
                )
                if (shellOut != null) {
                    val trimmed = shellOut.lines().lastOrNull { it.trim() == "0" || it.trim() == "1" }?.trim()
                    val finalState = when (trimmed) {
                        "1" -> true
                        "0" -> false
                        else -> targetOn
                    }
                    if (isRedactedOnSdk37(key)) redactedSwitchCache[key] = finalState
                    return@withContext Triple(true, finalState, false)
                }
            }

            Triple(false, readDebugSwitch(ctx, key), true)
        }

    suspend fun disconnect(ctx: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        connectMutex.withLock {
            try {
                stopPairingService(ctx)
                val wasRoot = rootModeActive
                rootModeActive = false
                // Stop HarmanDaemonMain cleanly via socket STOP command (and pkill fallback if still alive)
                runCatching { HarmanKardonEngine.sendDaemonCommand("STOP") }
                if (wasRoot) {
                    runCatching { execSuCommand("pkill -f HarmanDaemonMain") }
                } else if (VexelAdbConnectionManager.peekInstance()?.isConnected == true) {
                    runCatching { execShell(ctx, "pkill -f HarmanDaemonMain") }
                }
                VexelAdbConnectionManager.resetInstance()
                _state.value = _state.value.copy(
                    isConnected = false,
                    isPairingServiceRunning = false,
                    detectedPairingPort = null,
                    activeMethod = "Chưa bật",
                    connectionType = "—",
                    uidLabel = "—",
                    statusText = "Đã dừng dịch vụ Shizuku"
                )
                runCatching { HarmanKardonEngine.refreshShizukuStatus(ctx) }
                true to "Đã dừng dịch vụ Shizuku"
            } catch (t: Throwable) {
                false to "Không dừng được: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    suspend fun restart(ctx: Context): Pair<Boolean, String> {
        val wasRoot = rootModeActive
        disconnect(ctx)
        delay(350L)
        val res = if (wasRoot) startWithRoot(ctx) else connectAuto(ctx)
        if (res.first) {
            runCatching { HarmanKardonEngine.refreshShizukuStatus(ctx) }
        }
        return res
    }

    @Volatile
    private var rootModeActive: Boolean = false
    private val shellExecPool = Executors.newCachedThreadPool()

    fun isRootActive(): Boolean = rootModeActive

    fun markRootRunningFromDaemon() {
        rootModeActive = true
        val cur = _state.value
        if (!cur.isConnected || cur.activeMethod != "Root") {
            _state.value = cur.copy(
                isPaired = true,
                isConnected = true,
                activeMethod = "Root",
                connectionType = "root",
                uidLabel = "0 (root)",
                statusText = "Đang chạy quyền Root"
            )
        }
    }

    fun execSuCommand(command: String, timeoutMs: Long = 4500L): String? {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", command))
            val outFuture = shellExecPool.submit<String> {
                runCatching { proc.inputStream.bufferedReader().use { it.readText() } }.getOrDefault("")
            }
            val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) {
                runCatching { proc.destroyForcibly() }
                outFuture.cancel(true)
                return null
            }
            val out = runCatching { outFuture.get(500L, TimeUnit.MILLISECONDS) }.getOrDefault("")
            if (proc.exitValue() == 0) out else out.ifBlank { null }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun startWithRoot(ctx: Context): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            val idOut = execSuCommand("id", 5000L)
            if (idOut != null && idOut.contains("uid=0")) {
                val pkg = ctx.packageName
                val setupCmd = "dumpsys deviceidle whitelist +$pkg >/dev/null 2>&1; " +
                    "cmd appops set $pkg RUN_IN_BACKGROUND allow >/dev/null 2>&1; " +
                    "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1; " +
                    "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1; true"
                runCatching { execSuCommand(setupCmd, 4500L) }
                rootModeActive = true
                markPaired(ctx, true)
                val targetMode = HarmanPrefs.getMode(ctx)
                val daemonOk = HarmanKardonEngine.startIndependentDaemonViaRoot(ctx, targetMode)
                if (daemonOk) {
                    stopPairingService(ctx)
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        isPairingServiceRunning = false,
                        detectedPairingPort = null,
                        activeMethod = "Root",
                        connectionType = "root",
                        uidLabel = "0 (root)",
                        statusText = "Đang chạy trực tiếp qua Root (uid=0)"
                    )
                    runCatching { HarmanKardonEngine.refreshShizukuStatus(ctx) }
                    return@withContext true to "Đã kích hoạt trực tiếp qua Root!"
                }
                rootModeActive = false
                return@withContext false to "Máy có Root nhưng không khởi chạy được bộ xử lý âm thanh."
            }
            false to "Thiết bị chưa có quyền Root hoặc bạn đã từ chối."
        } catch (_: Throwable) {
            false to "Thiết bị chưa Root."
        }
    }

    suspend fun connectDirect(ctx: Context, host: String = "127.0.0.1", port: Int): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (port !in 1..65535) {
            return@withContext false to "Cổng kết nối không hợp lệ (1-65535)."
        }
        connectMutex.withLock {
            try {
                _state.value = _state.value.copy(statusText = "Đang kết nối trực tiếp cổng $port...")
                val mgr = VexelAdbConnectionManager.getInstance(ctx)
                val ok = mgr.connect(host, port)
                if (ok && mgr.isConnected) {
                    saveLastConnectPort(ctx, port)
                    markPaired(ctx, true)
                    applyBackgroundWhitelistViaShell(ctx)
                    HarmanKardonEngine.ensureDaemonStandby(ctx)
                    stopPairingService(ctx)
                    VexelDiagLogger.log(ctx, "SHIZUKU_DIRECT_CONN", "ok port=$port")
                    _state.value = _state.value.copy(
                        isPaired = true,
                        isConnected = true,
                        isPairingServiceRunning = false,
                        detectedPairingPort = null,
                        activeMethod = "Gỡ lỗi không dây",
                        connectionType = "adb",
                        uidLabel = "2000 (shell)",
                        statusText = "Dịch vụ Shizuku đang hoạt động (cổng $port)"
                    )
                    true to "Đã kết nối trực tiếp cổng $port thành công!"
                } else {
                    _state.value = _state.value.copy(
                        isConnected = false,
                        statusText = "Không kết nối được cổng $port"
                    )
                    false to "Không kết nối được cổng $port. Vui lòng kiểm tra lại 5 số cổng trên màn hình Gỡ lỗi không dây."
                }
            } catch (t: Throwable) {
                VexelErrorReporter.reportError(ctx, "SHIZUKU_CONN_ERR", "Direct connect port=$port failed: ${t.message}", t)
                _state.value = _state.value.copy(
                    isConnected = false,
                    statusText = "Lỗi kết nối cổng $port: ${t.message ?: t.javaClass.simpleName}"
                )
                false to "Lỗi kết nối cổng $port: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    fun isReady(ctx: Context): Boolean {
        if (rootModeActive) return true
        return try {
            VexelAdbConnectionManager.peekInstance()?.isConnected == true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Execute a shell command via Root (if active) or embedded Wireless ADB (uid=2000) with a hard timeout
     * so a stale/half-open AdbStream can NEVER deadlock execLock or modeMutex.
     */
    fun execShell(ctx: Context, command: String): String? {
        if (rootModeActive) {
            return execSuCommand(command, 4500L)
        }
        synchronized(execLock) {
            val streamHolder = arrayOfNulls<io.github.muntashirakon.adb.AdbStream>(1)
            val future = shellExecPool.submit<String?> {
                try {
                    val mgr = VexelAdbConnectionManager.getInstance(ctx)
                    if (!mgr.isConnected) {
                        val reconnected = try {
                            mgr.autoConnect(ctx.applicationContext, 2500L)
                        } catch (_: Throwable) {
                            false
                        }
                        if (!reconnected || !mgr.isConnected) {
                            _state.value = _state.value.copy(isConnected = false)
                            return@submit null
                        }
                        _state.value = _state.value.copy(
                            isConnected = true,
                            statusText = "Shizuku tích hợp đang chạy (Shell đa luồng)"
                        )
                    }
                    val stream = mgr.openStream("shell:$command")
                    streamHolder[0] = stream
                    val out = stream.openInputStream().bufferedReader().use { it.readText() }
                    try { stream.close() } catch (_: Throwable) {}
                    out
                } catch (_: Throwable) {
                    null
                }
            }
            return try {
                future.get(4500L, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                future.cancel(true)
                runCatching { streamHolder[0]?.close() }
                runCatching { VexelAdbConnectionManager.resetInstance() }
                _state.value = _state.value.copy(isConnected = false)
                null
            } catch (_: Throwable) {
                future.cancel(true)
                runCatching { streamHolder[0]?.close() }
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

    /** Opens Developer Options scrolled & highlighted straight to USB Debugging (Shizuku-Next pattern). */
    fun openUsbDebuggingSettings(ctx: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", "enable_adb")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (_: Throwable) {
            openDeveloperSettings(ctx)
        }
    }

    /** Opens Wireless Debugging screen directly via QS Tile preference intent, falling back to highlighted toggle (Shizuku-Next pattern). */
    fun openWirelessDebuggingSettings(ctx: Context) {
        val brand = Build.BRAND.lowercase(Locale.US)
        val isXiaomi = brand in setOf("xiaomi", "redmi", "poco")
        val highlightIntent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", "toggle_adb_wireless")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val tileIntent = Intent(TileService.ACTION_QS_TILE_PREFERENCES).apply {
            setPackage("com.android.settings")
            putExtra(
                Intent.EXTRA_COMPONENT_NAME,
                ComponentName(
                    "com.android.settings",
                    "com.android.settings.development.qstile.DevelopmentTiles\$WirelessDebugging"
                )
            )
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val ordered = if (isXiaomi) listOf(tileIntent, highlightIntent) else listOf(tileIntent, highlightIntent)
        for (itn in ordered) {
            try {
                ctx.startActivity(itn)
                return
            } catch (_: Throwable) {}
        }
        openDeveloperSettings(ctx)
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
                    "Vexel Shizuku - Đang tìm dịch vụ ghép nối",
                    "Mở Gỡ lỗi không dây, sau đó chọn Ghép nối thiết bị bằng mã ghép nối"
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
                                    msg = "Đã tìm thấy cổng ghép nối $p. Nhập mã ghép nối 6 số trên thông báo."
                                )
                                updateNotif(buildPairingInputNotification(p, "Đã tìm thấy cổng $p. Nhập mã ghép nối 6 số"))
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
