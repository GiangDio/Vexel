package com.douyin.downloader.compose

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import com.startapp.sdk.adsbase.adlisteners.VideoListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Voluntary Support Ad Manager following official Start.io Android SDK 5.5.2 integration:
 * - Declared `com.startapp.sdk.APPLICATION_ID` = 211547043 & `RETURN_ADS_ENABLED` = false in AndroidManifest.xml.
 * - Uses `initParams(...).setCallback { ... }.init()` + `setUserConsent` before requesting ads.
 * - Instantiates `StartAppAd(activity)` with real Activity context.
 * - 3-tier fill fallback: REWARDED_VIDEO -> VIDEO -> AUTOMATIC (highest fill in VN).
 * - 100% opt-in + daily anti-fraud cap (6 views/day).
 */
object SupportAdManager {
    private const val TAG = "VexelAds"
    private const val STARTIO_APP_ID = "211547043"

    private const val PREF = "vexel_support_ads"
    private const val KEY_TOTAL_CUPS = "total_support_cups"
    private const val KEY_TODAY_DATE = "today_date"
    private const val KEY_TODAY_COUNT = "today_count"
    const val MAX_DAILY_VIEWS = 6

    private val AD_MODES_FALLBACK = listOf(
        StartAppAd.AdMode.REWARDED_VIDEO,
        StartAppAd.AdMode.VIDEO,
        StartAppAd.AdMode.AUTOMATIC
    )

    @Volatile private var initStarted = false
    @Volatile private var sdkReady = false
    @Volatile private var loadingAd = false
    @Volatile private var cachedAd: StartAppAd? = null
    @Volatile private var cachedMode: StartAppAd.AdMode = StartAppAd.AdMode.REWARDED_VIDEO

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun getTotalCups(ctx: Context): Int = prefs(ctx).getInt(KEY_TOTAL_CUPS, 0)

    fun getTodayCount(ctx: Context): Int {
        val p = prefs(ctx)
        return if (p.getString(KEY_TODAY_DATE, "") == todayKey()) p.getInt(KEY_TODAY_COUNT, 0) else 0
    }

    fun canWatchToday(ctx: Context): Boolean = getTodayCount(ctx) < MAX_DAILY_VIEWS

    private fun recordCompletedView(ctx: Context): Int {
        val p = prefs(ctx)
        val today = todayKey()
        val curToday = if (p.getString(KEY_TODAY_DATE, "") == today) p.getInt(KEY_TODAY_COUNT, 0) else 0
        val nextTotal = p.getInt(KEY_TOTAL_CUPS, 0) + 1
        p.edit()
            .putInt(KEY_TOTAL_CUPS, nextTotal)
            .putString(KEY_TODAY_DATE, today)
            .putInt(KEY_TODAY_COUNT, curToday + 1)
            .apply()
        return nextTotal
    }

    fun init(ctx: Context, onReady: (() -> Unit)? = null) {
        if (sdkReady) {
            onReady?.invoke()
            return
        }
        if (initStarted) {
            if (onReady != null) {
                mainHandler.postDelayed({ onReady.invoke() }, 1200L)
            }
            return
        }
        initStarted = true
        try {
            val appCtx = ctx.applicationContext
            StartAppSDK.setUserConsent(appCtx, "pas", System.currentTimeMillis(), true)
            StartAppSDK.initParams(appCtx, STARTIO_APP_ID)
                .setReturnAdsEnabled(false)
                .setCallback {
                    sdkReady = true
                    Log.d(TAG, "Start.io SDK 5.5.2 callback READY (AppID=$STARTIO_APP_ID)")
                    mainHandler.post { onReady?.invoke() }
                }
                .init()
            StartAppAd.disableSplash()
        } catch (t: Throwable) {
            Log.e(TAG, "Start.io init failed", t)
            initStarted = false
        }
    }

    fun preload(ctx: Context) {
        val act = ctx as? Activity ?: return
        init(act) {
            loadCascade(act, modeIndex = 0, onLoaded = null, onFailed = null)
        }
    }

    private fun loadCascade(
        activity: Activity,
        modeIndex: Int,
        onLoaded: ((StartAppAd, StartAppAd.AdMode) -> Unit)?,
        onFailed: ((String) -> Unit)?
    ) {
        val existing = cachedAd
        if (existing != null && existing.isReady) {
            onLoaded?.invoke(existing, cachedMode)
            return
        }
        if (loadingAd && onLoaded == null && modeIndex == 0) return
        if (modeIndex >= AD_MODES_FALLBACK.size) {
            loadingAd = false
            return
        }
        loadingAd = true
        val mode = AD_MODES_FALLBACK[modeIndex]
        try {
            val ad = StartAppAd(activity)
            ad.loadAd(mode, object : AdEventListener {
                override fun onReceiveAd(received: Ad) {
                    Log.d(TAG, "Start.io loaded OK ($mode)")
                    loadingAd = false
                    cachedAd = ad
                    cachedMode = mode
                    mainHandler.post { onLoaded?.invoke(ad, mode) }
                }

                override fun onFailedToReceiveAd(failed: Ad?) {
                    val err = failed?.errorMessage ?: "NO_FILL"
                    Log.w(TAG, "Start.io failed ($mode): $err")
                    if (modeIndex + 1 < AD_MODES_FALLBACK.size) {
                        loadCascade(activity, modeIndex + 1, onLoaded, onFailed)
                    } else {
                        loadingAd = false
                        cachedAd = null
                        val friendly = when {
                            err.contains("UnknownHost", true) || err.contains("Unable to resolve", true) || err.contains("refused", true) ->
                                "Không kết nối được máy chủ QC (kiểm tra mạng hoặc tắt DNS chặn quảng cáo)."
                            else ->
                                "Hiện tạm chưa có quảng cáo khả dụng. Cảm ơn tấm lòng của bạn! ❤️"
                        }
                        mainHandler.post { onFailed?.invoke(friendly) }
                    }
                }
            })
        } catch (t: Throwable) {
            loadingAd = false
            cachedAd = null
            mainHandler.post { onFailed?.invoke("Lỗi tải quảng cáo: ${t.message}") }
        }
    }

    fun showSupportAd(
        activity: Activity?,
        onCompleted: (newTotalCups: Int) -> Unit,
        onUnavailable: (reason: String) -> Unit
    ) {
        if (activity == null) {
            onUnavailable("Không thể mở quảng cáo lúc này.")
            return
        }
        if (!canWatchToday(activity)) {
            onUnavailable("Bạn đã xem đủ $MAX_DAILY_VIEWS lượt hôm nay rồi, cảm ơn tấm lòng của bạn! ❤️")
            return
        }

        val readyAd = cachedAd
        if (readyAd != null && readyAd.isReady) {
            val mode = cachedMode
            cachedAd = null
            displayAd(activity, readyAd, mode, onCompleted, onUnavailable)
            return
        }

        onUnavailable("Đang tải quảng cáo ủng hộ, vui lòng chờ 2–3 giây...")
        init(activity) {
            loadCascade(
                activity = activity,
                modeIndex = 0,
                onLoaded = { loadedAd, mode ->
                    cachedAd = null
                    displayAd(activity, loadedAd, mode, onCompleted, onUnavailable)
                },
                onFailed = { msg -> onUnavailable(msg) }
            )
        }
    }

    private fun displayAd(
        activity: Activity,
        ad: StartAppAd,
        mode: StartAppAd.AdMode,
        onCompleted: (newTotalCups: Int) -> Unit,
        onUnavailable: (reason: String) -> Unit
    ) {
        var rewarded = false
        try {
            if (mode == StartAppAd.AdMode.REWARDED_VIDEO) {
                ad.setVideoListener(object : VideoListener {
                    override fun onVideoCompleted() {
                        rewarded = true
                        val total = recordCompletedView(activity)
                        mainHandler.post { onCompleted(total) }
                    }
                })
            }
            val shown = ad.showAd(object : AdDisplayListener {
                override fun adHidden(p0: Ad?) {
                    preload(activity)
                    if (mode != StartAppAd.AdMode.REWARDED_VIDEO && !rewarded) {
                        rewarded = true
                        val total = recordCompletedView(activity)
                        mainHandler.post { onCompleted(total) }
                    } else if (!rewarded) {
                        mainHandler.post { onUnavailable("Cảm ơn bạn đã ghé ủng hộ Yiang! ❤️") }
                    }
                }

                override fun adDisplayed(p0: Ad?) {
                    Log.d(TAG, "Start.io ad displayed ($mode)")
                }

                override fun adClicked(p0: Ad?) {}

                override fun adNotDisplayed(p0: Ad?) {
                    preload(activity)
                    mainHandler.post {
                        onUnavailable("Không phát được quảng cáo (${p0?.errorMessage ?: "NOT_DISPLAYED"})")
                    }
                }
            })
            if (!shown) {
                preload(activity)
                onUnavailable("Quảng cáo chưa sẵn sàng, thử bấm lại sau vài giây nhé!")
            }
        } catch (t: Throwable) {
            preload(activity)
            onUnavailable("Lỗi phát quảng cáo (${t.message})")
        }
    }
}

