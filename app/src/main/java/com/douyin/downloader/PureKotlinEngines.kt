package com.douyin.downloader

import android.content.Context
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * 100% PURE KOTLIN + OKHTTP 4 BACKEND ENGINES for Vexel Beta 2 (com.vexelbeta2.downloader).
 * Zero Java source files in the entire project!
 */

object AppearanceManager {
    private const val PREF_NAME = "vexel_beta2_appearance"
    const val THEME_SYSTEM = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2
    const val DEFAULT_RADIUS_DP = 16
    const val DEFAULT_BORDER_STEP = 0

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getThemeMode(ctx: Context) = p(ctx).getInt("theme_mode", THEME_SYSTEM)
    fun setThemeMode(ctx: Context, mode: Int) = p(ctx).edit().putInt("theme_mode", mode).apply()

    fun getRawAccentColor(ctx: Context) = p(ctx).getInt("accent_color", 0xFF0A84FF.toInt())
    fun setAccentColor(ctx: Context, argb: Int) = p(ctx).edit().putInt("accent_color", argb).apply()

    fun getCornerRadiusDp(ctx: Context) = p(ctx).getInt("corner_radius_dp", DEFAULT_RADIUS_DP)
    fun setCornerRadiusDp(ctx: Context, dp: Int) = p(ctx).edit().putInt("corner_radius_dp", dp.coerceIn(0, 24)).apply()

    fun getBorderStep(ctx: Context) = p(ctx).getInt("border_width_step", DEFAULT_BORDER_STEP)
    fun setBorderStep(ctx: Context, step: Int) = p(ctx).edit().putInt("border_width_step", step.coerceIn(0, 6)).apply()

    fun isShowCaptionTab(ctx: Context) = p(ctx).getBoolean("show_caption_tab", false)
    fun setShowCaptionTab(ctx: Context, show: Boolean) = p(ctx).edit().putBoolean("show_caption_tab", show).apply()
}

object LiquidGlassManager {
    private const val PREF = "vexel_beta2_liquid_glass"
    const val BTN_DOCK = "lg_btn_dock"
    const val BTN_DOWNLOAD = "lg_btn_download"
    const val BTN_PASTE = "lg_btn_paste"
    const val BTN_CLEAR = "lg_btn_clear"
    const val BTN_CAPTCHA = "lg_btn_captcha"
    const val BTN_HISTORY = "lg_btn_history"
    const val NAV_DOCK = 0
    const val NAV_SIDEBAR = 1
    const val TINT_WHITE = 0
    const val TINT_BLACK = 1
    const val TINT_GRADIENT = 2

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun isEnabled(ctx: Context) = p(ctx).getBoolean("lg_enabled", true)
    fun setEnabled(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("lg_enabled", v).apply()

    fun getRefract(ctx: Context) = p(ctx).getInt("lg_refract", 23)
    fun setRefract(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_refract", v.coerceIn(0, 60)).apply()

    fun getChroma(ctx: Context) = p(ctx).getInt("lg_chroma", 2)
    fun setChroma(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_chroma", v.coerceIn(0, 14)).apply()

    fun getBlur(ctx: Context) = p(ctx).getInt("lg_blur", 0)
    fun setBlur(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_blur", v.coerceIn(0, 32)).apply()

    fun getAlpha(ctx: Context) = p(ctx).getInt("lg_alpha", 30)
    fun setAlpha(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_alpha", v.coerceIn(0, 90)).apply()

    fun getSpecular(ctx: Context) = p(ctx).getInt("lg_specular", 50)
    fun setSpecular(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_specular", v.coerceIn(0, 100)).apply()

    fun getTintLum(ctx: Context) = p(ctx).getInt("lg_tint_lum", 96)
    fun setTintLum(ctx: Context, v: Int) = p(ctx).edit().putInt("lg_tint_lum", v.coerceIn(0, 100)).apply()

    fun getTintMode(ctx: Context) = p(ctx).getInt("lg_tint_mode", TINT_BLACK)
    fun setTintMode(ctx: Context, m: Int) = p(ctx).edit().putInt("lg_tint_mode", m.coerceIn(0, 2)).apply()

    fun getGradIndex(ctx: Context) = p(ctx).getInt("lg_grad_index", 0)
    fun setGradIndex(ctx: Context, i: Int) = p(ctx).edit().putInt("lg_grad_index", i.coerceIn(0, 5)).apply()

    fun isButtonGlass(ctx: Context, key: String): Boolean {
        if (!isEnabled(ctx)) return false
        return p(ctx).getBoolean(key, key == BTN_DOCK)
    }

    fun setButtonGlass(ctx: Context, key: String, on: Boolean) = p(ctx).edit().putBoolean(key, on).apply()

    fun getNavMode(ctx: Context) = p(ctx).getInt("vexel_nav_mode", NAV_DOCK)
    fun setNavMode(ctx: Context, mode: Int) = p(ctx).edit().putInt("vexel_nav_mode", if (mode == NAV_SIDEBAR) NAV_SIDEBAR else NAV_DOCK).apply()

    fun resetDefaults(ctx: Context) {
        p(ctx).edit()
            .putBoolean("lg_enabled", true)
            .putInt("lg_refract", 23)
            .putInt("lg_chroma", 2)
            .putInt("lg_blur", 0)
            .putInt("lg_alpha", 30)
            .putInt("lg_specular", 50)
            .putInt("lg_tint_lum", 96)
            .putInt("lg_tint_mode", TINT_BLACK)
            .putInt("lg_grad_index", 0)
            .putBoolean(BTN_DOCK, true)
            .putBoolean(BTN_DOWNLOAD, false)
            .putBoolean(BTN_PASTE, false)
            .putBoolean(BTN_CLEAR, false)
            .putBoolean(BTN_CAPTCHA, false)
            .putBoolean(BTN_HISTORY, false)
            .apply()
    }
}

object DouyinResolver {
    private const val UA_MOBILE = "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1"

    @Volatile private var cachedTtwid: String = ""
    @Volatile private var cachedTtwidTs: Long = 0L

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val probeClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    data class ResolvedVideo(val itemId: String, val canonicalUrl: String)

    data class DirectMediaResult(
        val itemId: String?,
        val title: String?,
        val masterVideoUrl: String?,
        val fast1080pUrl: String?,
        val fast720pUrl: String?,
        val photoUrls: List<String> = emptyList(),
        val liveClipUrls: List<String> = emptyList(),
        val musicTitle: String = "",
        val coverUrl: String = "",
        val masterFileSize: Long = 0L,
        val fast1080pFileSize: Long = 0L,
        val fast720pFileSize: Long = 0L,
        val audioUrl: String? = null,
        val audioFileSize: Long = 0L,
        val needsAudioMux: Boolean = false
    )

    fun extractUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val m = Pattern.compile("https?://[\\w\\-._~:/?#\\[\\]@!$&'()*+,;=%]+").matcher(text)
        return if (m.find()) m.group() else null
    }

    fun isTikTokUrl(url: String) = url.contains("tiktok.com", ignoreCase = true)
    fun isBilibiliUrl(url: String) = url.contains("bilibili.com", ignoreCase = true) || url.contains("b23.tv", ignoreCase = true)
    fun isFacebookUrl(url: String) = url.contains("facebook.com", ignoreCase = true) || url.contains("fb.watch", ignoreCase = true) || url.contains("fb.com", ignoreCase = true)
    fun isYouTubeUrl(url: String) = url.contains("youtube.com", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true)
    fun isInstagramUrl(url: String) = url.contains("instagram.com", ignoreCase = true) || url.contains("instagr.am", ignoreCase = true)
    fun isXiaohongshuUrl(url: String) = url.contains("xiaohongshu.com", ignoreCase = true) || url.contains("xhslink.com", ignoreCase = true) || url.contains("rednote.com", ignoreCase = true)
    fun isThreadsUrl(url: String) = url.contains("threads.net", ignoreCase = true) || url.contains("threads.com", ignoreCase = true)

    fun sanitizeFileName(name: String): String =
        name.replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "").trim().ifEmpty { "Vexel_Video" }

    fun resolveShortUrl(rawUrl: String): ResolvedVideo? {
        val directId = extractItemId(rawUrl)
        if (directId != null) return ResolvedVideo(directId, rawUrl)
        return try {
            var current = rawUrl
            repeat(5) {
                val req = Request.Builder().url(current).header("User-Agent", UA_MOBILE).build()
                noRedirectClient.newCall(req).execute().use { resp ->
                    val loc = resp.header("Location") ?: return@repeat
                    current = if (loc.startsWith("http")) loc else current
                    val id = extractItemId(current)
                    if (id != null) return ResolvedVideo(id, current)
                }
            }
            extractItemId(current)?.let { ResolvedVideo(it, current) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractItemId(url: String): String? {
        val m = Pattern.compile("(?:video|note|slides)/(\\d{15,22})").matcher(url)
        if (m.find()) return m.group(1)
        val m2 = Pattern.compile("modal_id=(\\d{15,22})").matcher(url)
        return if (m2.find()) m2.group(1) else null
    }

    private fun fetchTtwidCookie(): String {
        return try {
            val payload = """{"region":"cn","aid":1768,"needFid":false,"service":"www.ixigua.com","migrate_info":{"ticket":"","src_unionid":""}}"""
            val body = payload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
            val req = Request.Builder()
                .url("https://ttwid.bytedance.com/ttwid/union/register/")
                .post(body)
                .header("User-Agent", UA_MOBILE)
                .build()
            probeClient.newCall(req).execute().use { resp ->
                resp.headers("Set-Cookie").firstOrNull { it.contains("ttwid=") }?.substringBefore(";") ?: ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun getOrFetchCookie(existingCookie: String?): String {
        var cookie = existingCookie?.trim() ?: ""
        if (!cookie.contains("ttwid=")) {
            val now = System.currentTimeMillis()
            var ttwid = cachedTtwid
            if (ttwid.isEmpty() || (now - cachedTtwidTs) > 30L * 60L * 1000L) {
                ttwid = fetchTtwidCookie()
                if (ttwid.isNotEmpty()) {
                    cachedTtwid = ttwid
                    cachedTtwidTs = now
                }
            }
            if (ttwid.isNotEmpty()) {
                cookie = if (cookie.isNotEmpty()) "$cookie; $ttwid" else ttwid
            }
        }
        return cookie
    }

    private fun fetchSlidesInfoItem(itemId: String, cookie: String): JSONObject? {
        return try {
            val apiUrl = "https://www.iesdouyin.com/web/api/v2/aweme/slidesinfo/?aweme_ids=%5B$itemId%5D&aid=6383"
            val req = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", UA_MOBILE)
                .header("Referer", "https://www.iesdouyin.com/share/slides/$itemId/")
                .apply { if (cookie.isNotEmpty()) header("Cookie", cookie) }
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val details = JSONObject(raw).optJSONArray("aweme_details")
                if (details != null && details.length() > 0) details.optJSONObject(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun cleanNoWatermarkUrl(playUrl: String?): String? {
        if (playUrl.isNullOrEmpty()) return null
        if (playUrl.contains("aweme.snssdk.com") || playUrl.contains("douyinvod.com") || playUrl.contains("zjcdn.com") || playUrl.contains("byteoversea.com")) {
            val m = Pattern.compile("video_id=([a-zA-Z0-9]+)").matcher(playUrl)
            if (m.find()) {
                val vid = m.group(1)
                return when {
                    playUrl.contains("ratio=1080p") -> "https://aweme.snssdk.com/aweme/v1/play/?video_id=$vid&ratio=1080p"
                    playUrl.contains("ratio=720p") && !playUrl.contains("logo_name") -> "https://aweme.snssdk.com/aweme/v1/play/?video_id=$vid&ratio=720p"
                    else -> "https://aweme.snssdk.com/aweme/v1/play/?video_id=$vid&ratio=default&improve_bitrate=1"
                }
            }
        }
        return playUrl.replace("playwm", "play")
            .replace(Regex("[?&]logo_name=[^&]+"), "")
            .replace(Regex("[?&]line=\\d+"), "")
            .replace(Regex("[?&]watermark=\\d+"), "")
            .replace("?&", "?").replace("&&", "&").trimEnd('?', '&')
    }

    /**
     * Probes the exact file size in bytes using GET + Range: bytes=0-1 (parses Content-Range),
     * matching Douyin/TikTok/Bilibili CDN redirectors where HEAD often fails or returns -1.
     */
    fun probeExactSize(urlStr: String?, cookie: String = ""): Long {
        if (urlStr.isNullOrBlank()) return 0L
        val isYt = urlStr.contains("googlevideo.com", true) || urlStr.contains("youtube.com", true)
        val isIg = urlStr.contains("cdninstagram", true) || urlStr.contains("downloadgram", true) || urlStr.contains("instagram", true)
        val isFb = urlStr.contains("fbcdn.net", true) || urlStr.contains("facebook.com", true)
        val isBili = urlStr.contains("bilibili", true) || urlStr.contains("bilivideo", true) || urlStr.contains("akamaized", true) || urlStr.contains("upos-", true)
        val isTk = urlStr.contains("tiktok", true) || urlStr.contains("tikwm", true)
        val ua = when {
            isYt && urlStr.contains("c=ANDROID_VR", true) -> YT_VR_UA
            isYt -> YT_IOS_UA
            isIg || isFb || isBili -> UA_DESKTOP
            else -> UA_MOBILE
        }
        val ref = when {
            isYt -> ""
            isBili -> "https://www.bilibili.com/"
            isFb -> "https://www.facebook.com/"
            isTk -> "https://www.tiktok.com/"
            urlStr.contains("downloadgram", true) -> "https://downloadgram.org/"
            urlStr.contains("xhscdn", true) || urlStr.contains("xiaohongshu", true) || urlStr.contains("rednotecdn", true) || urlStr.contains("rednote", true) -> "https://www.rednote.com/"
            urlStr.contains("threads", true) -> "https://www.threads.net/"
            isIg -> "https://www.instagram.com/"
            else -> "https://www.douyin.com/"
        }
        val sendCookie = cookie.isNotEmpty() && !isYt && !isIg && !isFb && !isBili && !isTk
        return try {
            val req = Request.Builder()
                .url(urlStr)
                .header("User-Agent", ua)
                .apply { if (ref.isNotEmpty()) header("Referer", ref) }
                .header("Range", "bytes=0-1")
                .apply { if (sendCookie) header("Cookie", cookie) }
                .build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.code == 206) {
                    val cr = resp.header("Content-Range")
                    val total = cr?.substringAfterLast("/")?.trim()?.toLongOrNull() ?: 0L
                    if (total > 0L) return total
                }
                val cl = resp.header("Content-Length")?.toLongOrNull() ?: resp.body?.contentLength() ?: 0L
                if (cl > 2L) cl else 0L
            }
        } catch (_: Throwable) {
            0L
        }
    }

    fun fetchDirectMedia(itemId: String, existingCookie: String?): DirectMediaResult? {
        if (itemId.isBlank()) return null
        return try {
            val cookie = getOrFetchCookie(existingCookie)
            var item: JSONObject? = null

            val req = Request.Builder()
                .url("https://www.iesdouyin.com/share/video/$itemId/")
                .header("User-Agent", UA_MOBILE)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .apply { if (cookie.isNotEmpty()) header("Cookie", cookie) }
                .build()
            val html = try { client.newCall(req).execute().use { it.body?.string() ?: "" } } catch (_: Throwable) { "" }

            val routerIdx = html.indexOf("_ROUTER_DATA")
            if (routerIdx != -1) {
                val endIdx = html.indexOf("</script>", routerIdx)
                if (endIdx != -1) {
                    val scriptText = html.substring(routerIdx, endIdx)
                    val eqIdx = scriptText.indexOf('=')
                    if (eqIdx != -1) {
                        val jsonStr = scriptText.substring(eqIdx + 1).trim().trimEnd(';')
                        try {
                            val loader = JSONObject(jsonStr).optJSONObject("loaderData")
                            val keys = loader?.keys()
                            while (keys != null && keys.hasNext()) {
                                val pageObj = loader.optJSONObject(keys.next()) ?: continue
                                val fromRes = pageObj.optJSONObject("videoInfoRes")?.optJSONArray("item_list")?.optJSONObject(0)
                                    ?: pageObj.optJSONObject("noteInfoRes")?.optJSONArray("item_list")?.optJSONObject(0)
                                    ?: pageObj.optJSONObject("aweme_detail")
                                if (fromRes != null) {
                                    item = fromRes
                                    break
                                }
                            }
                        } catch (_: Throwable) {}
                    }
                }
            }

            // Fallback to slidesinfo API (aid=6383) if SSR page didn't contain item
            if (item == null) {
                item = fetchSlidesInfoItem(itemId, cookie)
            }
            val resolvedItem = item ?: return null

            var title = resolvedItem.optString("desc", "Douyin_$itemId").ifBlank { "Douyin_$itemId" }
            val musicObj = resolvedItem.optJSONObject("music")
            val musicTitle = musicObj?.optString("title", "") ?: ""
            val audioUrl = musicObj?.optJSONObject("play_url")?.optJSONArray("url_list")?.optString(0)?.takeIf { it.startsWith("http") }

            // 1. Photo Gallery & 4K Live Photo (ALWAYS upgrade via slidesinfo aid=6383 to get Live Photo video clips!)
            var imagesArr = resolvedItem.optJSONArray("images")
            if (imagesArr != null && imagesArr.length() > 0) {
                val slidesItem = fetchSlidesInfoItem(itemId, cookie)
                val slidesImages = slidesItem?.optJSONArray("images")
                if (slidesImages != null && slidesImages.length() > 0) {
                    imagesArr = slidesImages
                    val sDesc = slidesItem.optString("desc", "")
                    if (sDesc.isNotBlank()) title = sDesc
                }

                val photoUrls = mutableListOf<String>()
                val liveClipUrls = mutableListOf<String>()
                for (i in 0 until imagesArr.length()) {
                    val imgObj = imagesArr.optJSONObject(i) ?: continue
                    val urlList = imgObj.optJSONArray("url_list")
                    if (urlList != null && urlList.length() > 0) {
                        var bestPhoto = urlList.optString(0)
                        for (j in 0 until urlList.length()) {
                            val cand = urlList.optString(j)
                            if (cand.contains(".jpeg", ignoreCase = true) || cand.contains(".jpg", ignoreCase = true)) {
                                bestPhoto = cand
                                break
                            }
                        }
                        if (bestPhoto.startsWith("http")) {
                            photoUrls.add(bestPhoto)
                            var liveUrl = ""
                            val liveVid = imgObj.optJSONObject("video")
                            if (liveVid != null) {
                                val livePlay = liveVid.optJSONObject("play_addr")
                                val liveUri = livePlay?.optString("uri", "") ?: ""
                                liveUrl = if (liveUri.isNotEmpty()) {
                                    "https://aweme.snssdk.com/aweme/v1/play/?video_id=$liveUri&ratio=default&improve_bitrate=1"
                                } else {
                                    cleanNoWatermarkUrl(livePlay?.optJSONArray("url_list")?.optString(0)) ?: ""
                                }
                            }
                            liveClipUrls.add(liveUrl)
                        }
                    }
                }
                if (photoUrls.isNotEmpty()) {
                    return DirectMediaResult(
                        itemId = itemId,
                        title = title,
                        masterVideoUrl = null,
                        fast1080pUrl = null,
                        fast720pUrl = null,
                        photoUrls = photoUrls,
                        liveClipUrls = liveClipUrls,
                        musicTitle = musicTitle,
                        coverUrl = photoUrls.first()
                    )
                }
            }

            // 2. Standard Video (4K / 1080p / 720p zero-watermark)
            val videoObj = resolvedItem.optJSONObject("video")
            if (videoObj != null) {
                val playAddr = videoObj.optJSONObject("play_addr")
                val uri = playAddr?.optString("uri", "") ?: ""
                val coverUrl = videoObj.optJSONObject("origin_cover")?.optJSONArray("url_list")?.optString(0)
                    ?: videoObj.optJSONObject("cover")?.optJSONArray("url_list")?.optString(0) ?: ""

                var masterUrl: String? = null
                var url1080: String? = null
                var url720: String? = null

                if (uri.isNotEmpty()) {
                    masterUrl = "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=default&improve_bitrate=1"
                    url1080 = "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=1080p"
                    url720 = "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=720p"
                } else {
                    masterUrl = cleanNoWatermarkUrl(playAddr?.optJSONArray("url_list")?.optString(0))
                    url1080 = masterUrl
                    url720 = masterUrl
                }
                if (!masterUrl.isNullOrEmpty()) {
                    return DirectMediaResult(
                        itemId = itemId,
                        title = title,
                        masterVideoUrl = masterUrl,
                        fast1080pUrl = url1080 ?: masterUrl,
                        fast720pUrl = url720 ?: masterUrl,
                        musicTitle = musicTitle,
                        coverUrl = coverUrl,
                        // Leave 0L so Quality Choice sheet probes exact bytes for each stream via Range: bytes=0-1!
                        masterFileSize = 0L,
                        fast1080pFileSize = 0L,
                        fast720pFileSize = 0L,
                        audioUrl = audioUrl
                    )
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    fun resolveTikTok(rawUrl: String): DirectMediaResult? {
        return try {
            val api = "https://www.tikwm.com/api/?url=${URLEncoder.encode(rawUrl, "UTF-8")}&hd=1"
            val req = Request.Builder().url(api).header("User-Agent", UA_MOBILE).build()
            val body = client.newCall(req).execute().use { it.body?.string() ?: return null }
            val data = JSONObject(body).optJSONObject("data") ?: return null
            val hd = data.optString("hdplay").takeIf { it.isNotEmpty() }
            val sd = data.optString("play").takeIf { it.isNotEmpty() }
            val cover = data.optString("cover").takeIf { it.isNotEmpty() }
            val musicUrl = data.optString("music").takeIf { it.startsWith("http") }
            val musicTitle = data.optJSONObject("music_info")?.optString("title", "") ?: ""

            // TikTok Photo Mode / Slideshow (/photo/<id>): TikWM puts image URLs in data.images
            // and puts the MP3 track in data.play — must return masterVideoUrl = null so Vexel opens the Photo Picker!
            val imagesArr = data.optJSONArray("images")
            val photoList = mutableListOf<String>()
            if (imagesArr != null && imagesArr.length() > 0) {
                for (i in 0 until imagesArr.length()) {
                    val imgUrl = imagesArr.optString(i).trim()
                    if (imgUrl.startsWith("http")) photoList.add(imgUrl)
                }
            }
            if (photoList.isNotEmpty()) {
                return DirectMediaResult(
                    itemId = data.optString("id"),
                    title = data.optString("title", "TikTok_Photo").ifBlank { "TikTok_Photo_${data.optString("id")}" },
                    masterVideoUrl = null,
                    fast1080pUrl = null,
                    fast720pUrl = null,
                    photoUrls = photoList,
                    coverUrl = cover ?: photoList.first(),
                    audioUrl = musicUrl,
                    musicTitle = musicTitle
                )
            }

            val hdSize = data.optLong("hd_size", 0L)
            val sdSize = data.optLong("size", 0L)
            // Some TikTok videos have a larger original stream in `play` than `hdplay` (e.g. 118MB vs 27MB) -> always put larger stream first!
            val (bestTk, lightTk) = if (hd != null && sd != null && sd != hd) {
                if (sdSize > hdSize && sdSize > 0L) (sd to hd) else (hd to sd)
            } else {
                (hd ?: sd) to null
            }
            DirectMediaResult(
                itemId = data.optString("id"),
                title = data.optString("title", "TikTok_Video"),
                masterVideoUrl = bestTk,
                fast1080pUrl = null,
                fast720pUrl = lightTk,
                photoUrls = listOfNotNull(cover),
                coverUrl = cover ?: "",
                // Always probe exact real CDN bytes so displayed sizes match the actual downloaded file 100%
                masterFileSize = 0L,
                fast1080pFileSize = 0L,
                fast720pFileSize = 0L,
                audioUrl = musicUrl,
                musicTitle = musicTitle
            )
        } catch (_: Throwable) {
            null
        }
    }

    private const val UA_DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
    @Volatile private var cachedBiliCookie: String = ""
    @Volatile private var cachedBiliCookieTs: Long = 0L

    private fun getOrFetchBiliCookie(): String {
        val now = System.currentTimeMillis()
        if (cachedBiliCookie.isNotEmpty() && (now - cachedBiliCookieTs) < 30L * 60L * 1000L) {
            return cachedBiliCookie
        }
        return try {
            val req = Request.Builder()
                .url("https://api.bilibili.com/x/frontend/finger/spi")
                .header("User-Agent", UA_DESKTOP)
                .header("Referer", "https://www.bilibili.com/")
                .build()
            val body = client.newCall(req).execute().use { it.body?.string() ?: "" }
            val d = JSONObject(body).optJSONObject("data")
            val b3 = d?.optString("b_3", "") ?: ""
            val b4 = d?.optString("b_4", "") ?: ""
            if (b3.isNotEmpty()) {
                val ck = "buvid3=$b3; buvid4=$b4; CURRENT_FNVAL=4048"
                cachedBiliCookie = ck
                cachedBiliCookieTs = now
                ck
            } else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun resolveBilibili(rawUrl: String): DirectMediaResult? {
        return try {
            val biliCookie = getOrFetchBiliCookie()
            var targetUrl = rawUrl
            val bvRegex = Pattern.compile("(BV[0-9A-Za-z]{10})", Pattern.CASE_INSENSITIVE)
            if (!bvRegex.matcher(targetUrl).find()) {
                // Resolve b23.tv short links first
                try {
                    val req = Request.Builder()
                        .url(rawUrl)
                        .header("User-Agent", UA_DESKTOP)
                        .header("Referer", "https://www.bilibili.com/")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        targetUrl = resp.request.url.toString()
                    }
                } catch (_: Throwable) {}
            }
            val m = bvRegex.matcher(targetUrl)
            val bvid = if (m.find()) m.group(1) else return null

            val viewUrl = "https://api.bilibili.com/x/web-interface/view?bvid=$bvid"
            val viewReq = Request.Builder()
                .url(viewUrl)
                .header("User-Agent", UA_DESKTOP)
                .header("Referer", "https://www.bilibili.com/")
                .apply { if (biliCookie.isNotEmpty()) header("Cookie", biliCookie) }
                .build()
            val viewJson = client.newCall(viewReq).execute().use { it.body?.string() ?: return null }
            val data = JSONObject(viewJson).optJSONObject("data") ?: return null
            val cid = data.optLong("cid")
            val title = data.optString("title", bvid)
            val cover = data.optString("pic", "").replace("http://", "https://")

            fun fetchDurl(qn: Int): Pair<String?, Long> {
                val playApi = "https://api.bilibili.com/x/player/playurl?bvid=$bvid&cid=$cid&qn=$qn&fnval=1&platform=html5&high_quality=1"
                val playReq = Request.Builder()
                    .url(playApi)
                    .header("User-Agent", UA_DESKTOP)
                    .header("Referer", "https://www.bilibili.com/")
                    .apply { if (biliCookie.isNotEmpty()) header("Cookie", biliCookie) }
                    .build()
                val playJson = client.newCall(playReq).execute().use { it.body?.string() ?: return null to 0L }
                val d0 = JSONObject(playJson).optJSONObject("data")?.optJSONArray("durl")?.optJSONObject(0) ?: return null to 0L
                return d0.optString("url").takeIf { it.startsWith("http") } to d0.optLong("size", 0L)
            }

            val (hdUrl, hdSize) = fetchDurl(80)
            val (sdUrl, sdSize) = if (hdUrl != null) fetchDurl(32) else (null to 0L)
            val bestUrl = hdUrl ?: sdUrl ?: return null
            val distinctSd = sdUrl?.takeIf { it != bestUrl }
            DirectMediaResult(
                itemId = bvid,
                title = title,
                masterVideoUrl = bestUrl,
                fast1080pUrl = null,
                fast720pUrl = distinctSd,
                coverUrl = cover,
                masterFileSize = hdSize,
                fast1080pFileSize = 0L,
                fast720pFileSize = if (distinctSd != null) sdSize else 0L
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves Facebook public/group/reel/share videos (HD & SD native MP4 streams).
     */
    fun resolveFacebook(rawUrl: String): DirectMediaResult? {
        return try {
            val req = Request.Builder()
                .url(rawUrl)
                .header("User-Agent", UA_DESKTOP)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "none")
                .header("Sec-Fetch-Dest", "document")
                .build()
            val html = client.newCall(req).execute().use { it.body?.string() ?: return null }

            fun unescapeFb(s: String?): String? {
                if (s.isNullOrBlank()) return null
                return s.replace("\\/", "/")
                    .replace("\\u0025", "%")
                    .replace("\\u0026", "&")
                    .replace("&amp;", "&")
                    .takeIf { it.startsWith("http") }
            }

            fun findFirst(regex: String): String? {
                val m = Pattern.compile(regex).matcher(html)
                return if (m.find()) unescapeFb(m.group(1)) else null
            }

            val hdUrl = findFirst("\"browser_native_hd_url\"\\s*:\\s*\"([^\"]+)\"")
                ?: findFirst("\"playable_url_quality_hd\"\\s*:\\s*\"([^\"]+)\"")
            val sdUrl = findFirst("\"browser_native_sd_url\"\\s*:\\s*\"([^\"]+)\"")
                ?: findFirst("\"playable_url\"\\s*:\\s*\"([^\"]+)\"")
            val bestUrl = hdUrl ?: sdUrl ?: return null

            val titleM = Pattern.compile("<title>([^<]+)</title>").matcher(html)
            val title = if (titleM.find()) {
                titleM.group(1)?.replace("&#x", "")?.replace(" | Facebook", "")?.trim()?.ifBlank { "Facebook_Video" } ?: "Facebook_Video"
            } else "Facebook_Video"
            val cover = findFirst("property=\"og:image\"\\s+content=\"([^\"]+)\"")
                ?: findFirst("\"preferred_thumbnail\"[^\\{]*\\{[^\\}]*\"uri\"\\s*:\\s*\"([^\"]+)\"") ?: ""

            DirectMediaResult(
                itemId = "fb_${System.currentTimeMillis() % 100000}",
                title = title,
                masterVideoUrl = bestUrl,
                fast1080pUrl = null,
                fast720pUrl = sdUrl?.takeIf { it != bestUrl },
                coverUrl = cover
            )
        } catch (_: Throwable) {
            null
        }
    }

    const val YT_IOS_UA = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
    const val YT_VR_UA = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

    /**
     * Resolves YouTube videos (up to 2160p 4K / 1080p / 720p + M4A audio).
     * Tries ANDROID_VR first (no PO Token required, works on music/4K/Shorts) with automatic probe & IOS fallback.
     */
    fun resolveYouTube(rawUrl: String): DirectMediaResult? {
        return try {
            val idMatch = Pattern.compile("(?:youtu\\.be/|v=|/shorts/|/embed/|/live/)([A-Za-z0-9_\\-]{11})").matcher(rawUrl)
            val vid = if (idMatch.find()) idMatch.group(1) else return null

            data class ClientSpec(val name: String, val version: String, val idHeader: String, val ua: String, val extra: Map<String, Any>)
            val clients = listOf(
                ClientSpec(
                    name = "ANDROID_VR",
                    version = "1.65.10",
                    idHeader = "28",
                    ua = YT_VR_UA,
                    extra = mapOf(
                        "deviceMake" to "Oculus",
                        "deviceModel" to "Quest 3",
                        "osName" to "Android",
                        "osVersion" to "12L",
                        "androidSdkVersion" to 32
                    )
                ),
                ClientSpec(
                    name = "IOS",
                    version = "20.10.4",
                    idHeader = "5",
                    ua = YT_IOS_UA,
                    extra = mapOf(
                        "deviceMake" to "Apple",
                        "deviceModel" to "iPhone16,2",
                        "osName" to "iPhone",
                        "osVersion" to "18.3.2.22D82"
                    )
                )
            )

            data class YtFmt(val url: String, val height: Int, val size: Long, val bitrate: Long)

            for (spec in clients) {
                try {
                    val clientObj = JSONObject().apply {
                        put("clientName", spec.name)
                        put("clientVersion", spec.version)
                        put("hl", "en")
                        put("gl", "US")
                        spec.extra.forEach { (k, v) -> put(k, v) }
                    }

                    val vPayload = JSONObject().put("context", JSONObject().put("client", clientObj)).toString()
                    val vReq = Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                        .post(vPayload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        .header("User-Agent", spec.ua)
                        .header("X-YouTube-Client-Name", spec.idHeader)
                        .header("X-YouTube-Client-Version", spec.version)
                        .build()
                    val vd = try {
                        client.newCall(vReq).execute().use { resp ->
                            JSONObject(resp.body?.string() ?: "{}").optJSONObject("responseContext")?.optString("visitorData", "") ?: ""
                        }
                    } catch (_: Throwable) { "" }
                    if (vd.isNotEmpty()) clientObj.put("visitorData", vd)

                    val pPayload = JSONObject().apply {
                        put("videoId", vid)
                        put("context", JSONObject().put("client", clientObj))
                        put("contentCheckOk", true)
                        put("racyCheckOk", true)
                    }.toString()
                    val pReq = Request.Builder()
                        .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                        .post(pPayload.toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
                        .header("User-Agent", spec.ua)
                        .header("X-YouTube-Client-Name", spec.idHeader)
                        .header("X-YouTube-Client-Version", spec.version)
                        .apply { if (vd.isNotEmpty()) header("X-Goog-Visitor-Id", vd) }
                        .build()
                    val root = client.newCall(pReq).execute().use { resp ->
                        JSONObject(resp.body?.string() ?: "{}")
                    }
                    val details = root.optJSONObject("videoDetails")
                    val title = details?.optString("title", "YouTube_$vid")?.ifBlank { "YouTube_$vid" } ?: "YouTube_$vid"
                    val cover = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")?.let { arr ->
                        if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("url", "") else ""
                    } ?: "https://i.ytimg.com/vi/$vid/hqdefault.jpg"

                    val sd = root.optJSONObject("streamingData") ?: continue
                    val adaptive = sd.optJSONArray("adaptiveFormats")
                    val muxed = sd.optJSONArray("formats")

                    val mp4Vids = mutableListOf<YtFmt>()
                    val mp4Auds = mutableListOf<YtFmt>()
                    if (adaptive != null) {
                        for (i in 0 until adaptive.length()) {
                            val f = adaptive.optJSONObject(i) ?: continue
                            val u = f.optString("url", "")
                            if (!u.startsWith("http")) continue
                            val mime = f.optString("mimeType", "")
                            val cl = f.optString("contentLength", "0").toLongOrNull() ?: 0L
                            val br = f.optLong("bitrate", 0L)
                            if (mime.contains("video/mp4", true)) {
                                mp4Vids.add(YtFmt(u, f.optInt("height", 0), cl, br))
                            } else if (mime.contains("audio/mp4", true)) {
                                mp4Auds.add(YtFmt(u, 0, cl, br))
                            }
                        }
                    }

                    if (mp4Vids.isNotEmpty()) {
                        mp4Vids.sortWith(compareByDescending<YtFmt> { it.height }.thenByDescending { it.bitrate })
                        mp4Auds.sortByDescending { it.bitrate }

                        val bestVid = mp4Vids.first()
                        // Verify stream is actually downloadable (200/206, not 403) before returning
                        val probeOk = try {
                            val pr = Request.Builder()
                                .url(bestVid.url)
                                .header("User-Agent", spec.ua)
                                .header("Range", "bytes=0-1023")
                                .build()
                            client.newCall(pr).execute().use { it.code == 206 || it.code == 200 }
                        } catch (_: Throwable) { false }
                        if (!probeOk) continue

                        val f1080 = mp4Vids.firstOrNull { it.height in 900..1150 } ?: bestVid
                        val f720 = mp4Vids.firstOrNull { it.height in 600..800 } ?: mp4Vids.last()
                        val bestAud = mp4Auds.firstOrNull()
                        val audSize = bestAud?.size ?: 0L

                        return DirectMediaResult(
                            itemId = vid,
                            title = title,
                            masterVideoUrl = bestVid.url,
                            fast1080pUrl = f1080.url,
                            fast720pUrl = f720.url,
                            coverUrl = cover,
                            masterFileSize = if (bestVid.size > 0L) bestVid.size + audSize else 0L,
                            fast1080pFileSize = if (f1080.size > 0L) f1080.size + audSize else 0L,
                            fast720pFileSize = if (f720.size > 0L) f720.size + audSize else 0L,
                            audioUrl = bestAud?.url,
                            audioFileSize = audSize,
                            needsAudioMux = bestAud != null
                        )
                    } else if (muxed != null && muxed.length() > 0) {
                        val f0 = muxed.optJSONObject(0)
                        val u0 = f0?.optString("url", "") ?: ""
                        if (u0.startsWith("http")) {
                            return DirectMediaResult(
                                itemId = vid,
                                title = title,
                                masterVideoUrl = u0,
                                fast1080pUrl = u0,
                                fast720pUrl = u0,
                                coverUrl = cover,
                                needsAudioMux = false
                            )
                        }
                    }
                } catch (_: Throwable) {}
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves Instagram Reels / Posts / TV videos & photos without login.
     * Uses DownloadGram media API + JWT direct CDN extraction + Instagram oEmbed for title/author.
     */
    fun resolveInstagram(rawUrl: String): DirectMediaResult? {
        return try {
            val scMatch = Pattern.compile("/(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)").matcher(rawUrl)
            val shortcode = if (scMatch.find()) scMatch.group(1) ?: "ig_${System.currentTimeMillis() % 100000}" else "ig_${System.currentTimeMillis() % 100000}"
            val cleanUrl = rawUrl.substringBefore("?").ifBlank { rawUrl }

            // 1. Optional fast oEmbed lookup for real caption + author + thumbnail
            var title = "Instagram_$shortcode"
            var cover = ""
            try {
                val oeReq = Request.Builder()
                    .url("https://i.instagram.com/api/v1/oembed/?url=${URLEncoder.encode(cleanUrl, "UTF-8")}")
                    .header("User-Agent", "Instagram 275.0.0.27.98 Android")
                    .build()
                probeClient.newCall(oeReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val j = JSONObject(resp.body?.string() ?: "{}")
                        val t = j.optString("title", "").trim()
                        val author = j.optString("author_name", "").trim()
                        if (t.isNotEmpty()) title = t else if (author.isNotEmpty()) title = "Instagram_$author"
                        val thumb = j.optString("thumbnail_url", "")
                        if (thumb.startsWith("http")) cover = thumb
                    }
                }
            } catch (_: Throwable) {}

            // 2. Fetch media links via api.downloadgram.org/media
            val formBody = "url=${URLEncoder.encode(rawUrl, "UTF-8")}&v=3&lang=en"
                .toRequestBody("application/x-www-form-urlencoded".toMediaTypeOrNull())
            val req = Request.Builder()
                .url("https://api.downloadgram.org/media")
                .post(formBody)
                .header("User-Agent", UA_DESKTOP)
                .header("Origin", "https://downloadgram.org")
                .header("Referer", "https://downloadgram.org/")
                .build()
            val rawBody = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string() ?: return null
            }

            val decoded = rawBody
                .replace("\\x20", " ")
                .replace("\\x22", "\"")
                .replace("\\x27", "'")
                .replace("\\/", "/")

            fun extractDirectFromJwt(proxyUrl: String): Pair<String, Boolean> {
                try {
                    val token = proxyUrl.substringAfter("token=", "").substringBefore("&")
                    val parts = token.split(".")
                    if (parts.size >= 2) {
                        val payloadJson = String(android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING), Charsets.UTF_8)
                        val obj = JSONObject(payloadJson)
                        val innerUrl = obj.optString("url", "")
                        val fname = obj.optString("filename", "")
                        val isVideo = fname.endsWith(".mp4", true) || innerUrl.contains(".mp4", true)
                        if (innerUrl.startsWith("http")) return innerUrl to isVideo
                    }
                } catch (_: Throwable) {}
                return proxyUrl to true
            }

            val posterM = Pattern.compile("poster=\"(https://[^\"]+)\"").matcher(decoded)
            if (cover.isEmpty() && posterM.find()) {
                val pUrl = posterM.group(1) ?: ""
                cover = extractDirectFromJwt(pUrl).first.ifEmpty { pUrl }
            }

            val srcM = Pattern.compile("<source[^>]+src=\"(https://[^\"]+)\"").matcher(decoded)
            val videoProxy = if (srcM.find()) srcM.group(1) else null

            val hrefUrls = mutableListOf<String>()
            val hrefM = Pattern.compile("href=\"(https://cdn\\.downloadgram\\.org/[^\"]+)\"").matcher(decoded)
            while (hrefM.find()) {
                hrefM.group(1)?.let { hrefUrls.add(it) }
            }

            val chosenProxy = videoProxy ?: hrefUrls.firstOrNull() ?: return null
            val (directUrl, isVideo) = extractDirectFromJwt(chosenProxy)

            // Prefer direct Instagram CDN URL when reachable (supports HTTP 206 multi-thread turbo download), else proxy URL
            val finalVideoUrl = if (isVideo) {
                if (directUrl != chosenProxy && probeExactSize(directUrl) > 0L) directUrl else chosenProxy
            } else null

            if (finalVideoUrl != null) {
                val sz = probeExactSize(finalVideoUrl)
                DirectMediaResult(
                    itemId = shortcode,
                    title = title,
                    masterVideoUrl = finalVideoUrl,
                    fast1080pUrl = finalVideoUrl,
                    fast720pUrl = finalVideoUrl,
                    coverUrl = cover,
                    masterFileSize = sz,
                    fast1080pFileSize = sz,
                    fast720pFileSize = sz
                )
            } else {
                // Photo / carousel post
                val photos = hrefUrls.map { extractDirectFromJwt(it).first }.distinct()
                if (photos.isEmpty()) return null
                DirectMediaResult(
                    itemId = shortcode,
                    title = title,
                    masterVideoUrl = null,
                    fast1080pUrl = null,
                    fast720pUrl = null,
                    photoUrls = photos,
                    coverUrl = cover.ifEmpty { photos.first() }
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves Xiaohongshu / RedNote (Tiểu Hồng Thư) Video, Photo Carousel, and Live Photo posts without login.
     * Supports xhslink.com, xiaohongshu.com, and rednote.com using Mobile UA first to bypass overseas login walls.
     */
    fun resolveXiaohongshu(rawUrl: String): DirectMediaResult? {
        return try {
            fun fetchHtml(ua: String): Pair<String, String> {
                val req = Request.Builder()
                    .url(rawUrl)
                    .header("User-Agent", ua)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()
                return client.newCall(req).execute().use { resp ->
                    resp.request.url.toString() to (resp.body?.string() ?: "")
                }
            }

            // Mobile UA bypasses rednote.com/login redirect! Fallback to desktop if needed.
            var (finalUrl, html) = fetchHtml(UA_MOBILE)
            if (html.isBlank() || finalUrl.contains("/login", ignoreCase = true)) {
                val desktopRes = fetchHtml(UA_DESKTOP)
                if (desktopRes.second.isNotBlank() && !desktopRes.first.contains("/login", ignoreCase = true)) {
                    finalUrl = desktopRes.first
                    html = desktopRes.second
                }
            }
            if (html.isBlank()) return null

            val noteIdMatch = Pattern.compile("/(?:explore|discovery/item)/([a-zA-Z0-9]{16,32})").matcher(finalUrl)
            val fallbackId = if (noteIdMatch.find()) noteIdMatch.group(1) ?: "xhs_${System.currentTimeMillis() % 100000}" else "xhs_${System.currentTimeMillis() % 100000}"

            val marker = "window.__INITIAL_STATE__="
            val idx = html.indexOf(marker)
            if (idx >= 0) {
                val endIdx = html.indexOf("</script>", idx)
                if (endIdx > idx) {
                    val rawJson = html.substring(idx + marker.length, endIdx)
                        .trim()
                        .removeSuffix(";")
                        .replace(Regex("\\bundefined\\b"), "null")
                    val root = JSONObject(rawJson)

                    // Mobile RedNote/XHS puts note inside noteData.data.noteData; Desktop puts it in note.noteDetailMap[k].note
                    var noteObj: JSONObject? = root.optJSONObject("noteData")
                        ?.optJSONObject("data")
                        ?.optJSONObject("noteData")
                        ?.takeIf { it.optJSONArray("imageList") != null || it.optJSONObject("video") != null }

                    if (noteObj == null) {
                        val noteMap = root.optJSONObject("note")?.optJSONObject("noteDetailMap")
                        if (noteMap != null) {
                            val keys = noteMap.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                val candidate = noteMap.optJSONObject(k)?.optJSONObject("note")
                                if (candidate != null && (candidate.optJSONArray("imageList") != null || candidate.optJSONObject("video") != null)) {
                                    noteObj = candidate
                                    break
                                }
                            }
                        }
                    }

                    if (noteObj != null) {
                        val noteId = noteObj.optString("noteId", fallbackId).ifBlank { fallbackId }
                        val rawTitle = noteObj.optString("title", "").ifBlank { noteObj.optString("desc", "") }
                            .replace("[话题]#", "")
                            .trim()
                        val title = rawTitle.ifBlank { "Xiaohongshu_$noteId" }
                        val noteType = noteObj.optString("type", "")
                        val imageList = noteObj.optJSONArray("imageList")

                        fun extractImageUrl(im: JSONObject?): String {
                            if (im == null) return ""
                            val direct = im.optString("urlDefault")
                                .ifBlank { im.optString("url") }
                                .ifBlank { im.optString("urlPre") }
                                .ifBlank {
                                    im.optJSONArray("infoList")?.optJSONObject(0)?.optString("url", "") ?: ""
                                }
                            return direct.replace("http://", "https://").trim()
                        }

                        val firstCover = extractImageUrl(imageList?.optJSONObject(0))
                            .ifBlank { noteObj.optJSONObject("cover")?.optString("url", "")?.replace("http://", "https://") ?: "" }

                        val videoObj = noteObj.optJSONObject("video")
                        if (noteType.equals("video", true) || videoObj != null) {
                            val stream = videoObj?.optJSONObject("media")?.optJSONObject("stream")
                            data class XhsStream(val url: String, val size: Long, val minDim: Int)
                            val streamCandidates = mutableListOf<XhsStream>()
                            listOf("h264", "h265", "av1").forEach { codec ->
                                val arr = stream?.optJSONArray(codec) ?: return@forEach
                                for (i in 0 until arr.length()) {
                                    val s = arr.optJSONObject(i) ?: continue
                                    val u = s.optString("masterUrl", "").ifBlank {
                                        s.optJSONArray("backupUrls")?.optString(0, "") ?: ""
                                    }.replace("http://", "https://").trim()
                                    if (u.startsWith("http")) {
                                        val w = s.optInt("width", 0)
                                        val h = s.optInt("height", 0)
                                        val minD = if (w > 0 && h > 0) minOf(w, h) else maxOf(w, h)
                                        streamCandidates.add(XhsStream(u, s.optLong("size", 0L), minD))
                                    }
                                }
                            }
                            val stream1080 = streamCandidates.filter { it.minDim >= 1000 }.maxByOrNull { it.size }
                            val stream720 = streamCandidates.minByOrNull { if (it.size > 0L) it.size else Long.MAX_VALUE }
                            val bestStream = streamCandidates.maxByOrNull { it.size } ?: streamCandidates.firstOrNull()

                            // ALWAYS prioritize consumer.originVideoKey (true uncompressed 4K/1080p master)
                            var masterUrl: String? = null
                            var masterSize = 0L
                            val originKey = videoObj?.optJSONObject("consumer")?.optString("originVideoKey", "")?.trim()?.trimStart('/') ?: ""
                            if (originKey.isNotBlank()) {
                                val originHosts = listOf(
                                    "https://sns-video-qc.xhscdn.com/",
                                    "https://sns-video-hw.xhscdn.com/",
                                    "https://sns-video-al.xhscdn.com/",
                                    "https://sns-video-bd.xhscdn.com/"
                                )
                                for (host in originHosts) {
                                    val cand = "$host$originKey"
                                    val sz = probeExactSize(cand)
                                    if (sz > 0L) {
                                        masterUrl = cand
                                        masterSize = sz
                                        break
                                    }
                                }
                            }

                            if (masterUrl.isNullOrBlank() && bestStream != null) {
                                masterUrl = bestStream.url
                                masterSize = if (bestStream.size > 0L) bestStream.size else probeExactSize(bestStream.url)
                            }

                            if (!masterUrl.isNullOrBlank()) {
                                val url1080 = stream1080?.url
                                val size1080 = stream1080?.size ?: 0L
                                val url720 = stream720?.url ?: masterUrl
                                val size720 = stream720?.size?.takeIf { it > 0L } ?: masterSize
                                return DirectMediaResult(
                                    itemId = noteId,
                                    title = title,
                                    masterVideoUrl = masterUrl,
                                    fast1080pUrl = url1080,
                                    fast720pUrl = url720,
                                    coverUrl = firstCover,
                                    masterFileSize = masterSize,
                                    fast1080pFileSize = size1080,
                                    fast720pFileSize = size720
                                )
                            }
                        }

                        if (imageList != null && imageList.length() > 0) {
                            val photos = mutableListOf<String>()
                            val liveClips = mutableListOf<String>()
                            for (i in 0 until imageList.length()) {
                                val im = imageList.optJSONObject(i) ?: continue
                                val imgUrl = extractImageUrl(im)
                                if (!imgUrl.startsWith("http")) continue
                                photos.add(imgUrl)
                                var liveUrl = ""
                                if (im.optBoolean("livePhoto", false)) {
                                    val lStream = im.optJSONObject("stream")
                                    liveUrl = lStream?.optJSONArray("h264")?.optJSONObject(0)?.optString("masterUrl", "")
                                        ?.ifBlank { lStream.optJSONArray("av1")?.optJSONObject(0)?.optString("masterUrl", "") ?: "" }
                                        ?: ""
                                    liveUrl = liveUrl.replace("http://", "https://")
                                }
                                liveClips.add(liveUrl)
                            }
                            if (photos.isNotEmpty()) {
                                return DirectMediaResult(
                                    itemId = noteId,
                                    title = title,
                                    masterVideoUrl = null,
                                    fast1080pUrl = null,
                                    fast720pUrl = null,
                                    photoUrls = photos,
                                    liveClipUrls = if (liveClips.any { it.isNotBlank() }) liveClips else emptyList(),
                                    coverUrl = firstCover.ifBlank { photos.first() }
                                )
                            }
                        }
                    }
                }
            }

            val ogTitle = Pattern.compile("<meta[^>]+(?:name|property)=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html).let {
                if (it.find()) it.group(1)?.replace("&amp;", "&")?.trim() else null
            } ?: "Xiaohongshu_$fallbackId"
            val ogVideo = Pattern.compile("<meta[^>]+(?:name|property)=[\"']og:video[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html).let {
                if (it.find()) it.group(1)?.replace("&amp;", "&")?.replace("http://", "https://") else null
            }
            val ogImages = mutableListOf<String>()
            val imgM = Pattern.compile("<meta[^>]+(?:name|property)=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html)
            while (imgM.find()) {
                val u = imgM.group(1)?.replace("&amp;", "&")?.replace("http://", "https://") ?: continue
                if (u.startsWith("http") && u !in ogImages) ogImages.add(u)
            }
            if (!ogVideo.isNullOrBlank() && ogVideo.startsWith("http")) {
                DirectMediaResult(
                    itemId = fallbackId,
                    title = ogTitle,
                    masterVideoUrl = ogVideo,
                    fast1080pUrl = ogVideo,
                    fast720pUrl = ogVideo,
                    coverUrl = ogImages.firstOrNull() ?: ""
                )
            } else if (ogImages.isNotEmpty()) {
                DirectMediaResult(
                    itemId = fallbackId,
                    title = ogTitle,
                    masterVideoUrl = null,
                    fast1080pUrl = null,
                    fast720pUrl = null,
                    photoUrls = ogImages,
                    coverUrl = ogImages.first()
                )
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Resolves Threads (threads.net / threads.com) Videos, Photos, and Multi-Photo Carousels without login.
     */
    fun resolveThreads(rawUrl: String): DirectMediaResult? {
        return try {
            val cleanUrl = rawUrl.replace("threads.com", "threads.net", ignoreCase = true)
            val codeMatch = Pattern.compile("/post/([A-Za-z0-9_-]+)").matcher(cleanUrl)
            val postCode = if (codeMatch.find()) codeMatch.group(1) ?: "threads_${System.currentTimeMillis() % 100000}" else "threads_${System.currentTimeMillis() % 100000}"

            val req = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", UA_DESKTOP)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9,vi;q=0.8")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "none")
                .build()
            val html = client.newCall(req).execute().use { it.body?.string() ?: "" }
            if (html.isBlank()) return null

            fun unescapeJsonUrl(raw: String): String =
                raw.replace("\\/", "/").replace("\\u0026", "&").replace("&amp;", "&").trim()

            val ogDesc = Pattern.compile("<meta[^>]+property=[\"']og:description[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html).let {
                if (it.find()) it.group(1)?.replace("&amp;", "&")?.replace("&#x27;", "'")?.trim() else null
            }
            val title = ogDesc?.take(90)?.ifBlank { "Threads_$postCode" } ?: "Threads_$postCode"

            val videoUrls = mutableListOf<String>()
            val vidM = Pattern.compile("\"video_versions\"\\s*:\\s*\\[\\s*\\{[^\\]]*?\"url\"\\s*:\\s*\"(https?:\\\\?/\\\\?/[^\"]+)\"").matcher(html)
            while (vidM.find()) {
                val u = unescapeJsonUrl(vidM.group(1) ?: continue)
                if (u.startsWith("http") && u !in videoUrls) videoUrls.add(u)
            }
            if (videoUrls.isEmpty()) {
                val ogVid = Pattern.compile("<meta[^>]+property=[\"']og:video[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html)
                if (ogVid.find()) {
                    val u = unescapeJsonUrl(ogVid.group(1) ?: "")
                    if (u.startsWith("http")) videoUrls.add(u)
                }
            }

            val photoUrls = mutableListOf<String>()
            val imgM = Pattern.compile("\"image_versions2\"\\s*:\\s*\\{\\s*\"candidates\"\\s*:\\s*\\[\\s*\\{[^\\]]*?\"url\"\\s*:\\s*\"(https?:\\\\?/\\\\?/[^\"]+)\"").matcher(html)
            while (imgM.find()) {
                val u = unescapeJsonUrl(imgM.group(1) ?: continue)
                if (u.startsWith("http") && !u.contains("s150x150") && !u.contains("profile_pic") && u !in photoUrls) {
                    photoUrls.add(u)
                }
            }
            if (photoUrls.isEmpty()) {
                val ogImg = Pattern.compile("<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE).matcher(html)
                if (ogImg.find()) {
                    val u = unescapeJsonUrl(ogImg.group(1) ?: "")
                    if (u.startsWith("http")) photoUrls.add(u)
                }
            }

            if (videoUrls.isNotEmpty()) {
                val bestVid = videoUrls.first()
                val sz = probeExactSize(bestVid)
                DirectMediaResult(
                    itemId = postCode,
                    title = title,
                    masterVideoUrl = bestVid,
                    fast1080pUrl = bestVid,
                    fast720pUrl = bestVid,
                    coverUrl = photoUrls.firstOrNull() ?: "",
                    masterFileSize = sz,
                    fast1080pFileSize = sz,
                    fast720pFileSize = sz
                )
            } else if (photoUrls.isNotEmpty()) {
                DirectMediaResult(
                    itemId = postCode,
                    title = title,
                    masterVideoUrl = null,
                    fast1080pUrl = null,
                    fast720pUrl = null,
                    photoUrls = photoUrls.take(20),
                    coverUrl = photoUrls.first()
                )
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Unified single-link resolver across all supported Vexel platforms.
     */
    fun resolveAnyUrl(rawUrl: String, cookie: String = ""): DirectMediaResult? {
        val url = extractUrl(rawUrl) ?: rawUrl.trim()
        if (url.isBlank()) return null
        return when {
            isTikTokUrl(url) -> resolveTikTok(url)
            isBilibiliUrl(url) -> resolveBilibili(url)
            isFacebookUrl(url) -> resolveFacebook(url)
            isYouTubeUrl(url) -> resolveYouTube(url)
            isInstagramUrl(url) -> resolveInstagram(url)
            isXiaohongshuUrl(url) -> resolveXiaohongshu(url)
            isThreadsUrl(url) -> resolveThreads(url)
            else -> {
                val id = resolveShortUrl(url)?.itemId
                if (id.isNullOrEmpty()) null else fetchDirectMedia(id, cookie)
            }
        }
    }
}

object DouyinProfileFetcher {
    private const val UA_MOBILE = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private val noRedirectClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    data class ProfilePost(
        val awemeId: String = "",
        val title: String? = null,
        val coverUrl: String? = null,
        val videoUrl: String? = null,
        val videoUrlMaster: String? = null,
        val mediaType: String = "video", // "video", "photo", "live_photo"
        val imageCount: Int = 0,
        val durationMs: Long = 0L,
        val postUrl: String = ""
    )

    data class ProfileResult(
        var authorName: String? = "Trang cá nhân",
        val posts: MutableList<ProfilePost> = mutableListOf()
    )

    fun extractSecUid(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val m = Pattern.compile("/(?:share/)?user/([A-Za-z0-9_\\-]+)").matcher(url)
        if (m.find()) return m.group(1)
        val m2 = Pattern.compile("sec_uid=([A-Za-z0-9_\\-%]+)").matcher(url)
        return if (m2.find()) m2.group(1) else null
    }

    fun parseAwemeListJson(jsonStr: String?, out: ProfileResult): Int {
        if (jsonStr.isNullOrBlank()) return 0
        var added = 0
        try {
            val root = JSONObject(jsonStr)
            val list = root.optJSONArray("aweme_list") ?: return 0
            val existing = out.posts.map { it.awemeId }.toMutableSet()
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val awemeId = item.optString("aweme_id")
                if (awemeId.isBlank() || !existing.add(awemeId)) continue
                val nick = item.optJSONObject("author")?.optString("nickname")
                if (!nick.isNullOrBlank()) out.authorName = nick
                val desc = item.optString("desc", "Douyin_$awemeId").ifBlank { "Douyin_$awemeId" }
                val images = item.optJSONArray("images")
                var mediaType = "video"
                var imageCount = 0
                var durationMs = 0L
                val cover = if (images != null && images.length() > 0) {
                    imageCount = images.length()
                    var hasLive = item.optInt("aweme_type", 0) == 150
                    if (!hasLive) {
                        for (j in 0 until images.length()) {
                            val im = images.optJSONObject(j) ?: continue
                            val ct = im.optInt("clip_type", 0)
                            if (im.optJSONObject("video") != null || ct == 2 || ct == 3) {
                                hasLive = true
                                break
                            }
                        }
                    }
                    mediaType = if (hasLive) "live_photo" else "photo"
                    images.optJSONObject(0)?.optJSONArray("url_list")?.optString(0)
                } else {
                    durationMs = item.optJSONObject("video")?.optLong("duration", 0L) ?: 0L
                    item.optJSONObject("video")?.optJSONObject("cover")?.optJSONArray("url_list")?.optString(0)
                        ?: item.optJSONObject("video")?.optJSONObject("origin_cover")?.optJSONArray("url_list")?.optString(0)
                }
                val playAddr = item.optJSONObject("video")?.optJSONObject("play_addr")
                val uri = playAddr?.optString("uri")
                val master = if (!uri.isNullOrBlank()) "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=default&improve_bitrate=1" else null
                val rawPlay = playAddr?.optJSONArray("url_list")?.optString(0)?.replace("playwm", "play")
                out.posts.add(
                    ProfilePost(
                        awemeId = awemeId,
                        title = desc,
                        coverUrl = cover,
                        videoUrl = rawPlay,
                        videoUrlMaster = master ?: rawPlay,
                        mediaType = mediaType,
                        imageCount = imageCount,
                        durationMs = durationMs
                    )
                )
                added++
            }
        } catch (_: Throwable) {}
        return added
    }

    fun isTikTokProfileUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val u = url.lowercase(Locale.ROOT)
        return u.contains("tiktok.com/@") && !u.contains("/video/") && !u.contains("/photo/")
    }

    fun extractTikTokUsername(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val m = Pattern.compile("tiktok\\.com/@([A-Za-z0-9._-]+)", Pattern.CASE_INSENSITIVE).matcher(url)
        return if (m.find()) m.group(1) else null
    }

    fun isProfileUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.contains("/user/", ignoreCase = true) ||
            url.contains("/share/user/", ignoreCase = true) ||
            isTikTokProfileUrl(url)
    }

    fun parseTikTokItemListJson(rawJson: String?, out: ProfileResult, fallbackUsername: String = ""): Int {
        if (rawJson.isNullOrBlank()) return 0
        var added = 0
        try {
            val root = JSONObject(rawJson)
            // Case 1: TikTok native /api/post/item_list/ -> "itemList"
            val itemList = root.optJSONArray("itemList")
            if (itemList != null) {
                for (i in 0 until itemList.length()) {
                    val item = itemList.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    if (id.isBlank()) continue
                    val desc = item.optString("desc", "TikTok_$id").ifBlank { "TikTok_$id" }
                    val authorObj = item.optJSONObject("author")
                    val nick = authorObj?.optString("nickname").orEmpty()
                    val uname = authorObj?.optString("uniqueId").orEmpty().ifBlank { fallbackUsername }
                    if (nick.isNotBlank()) out.authorName = "$nick (@$uname)"
                    val vid = item.optJSONObject("video")
                    val cover = vid?.optString("cover")?.takeIf { it.startsWith("http") }
                        ?: vid?.optString("originCover")?.takeIf { it.startsWith("http") } ?: ""
                    val durMs = (vid?.optLong("duration", 0L) ?: 0L) * 1000L
                    val imgPost = item.optJSONObject("imagePost")?.optJSONArray("images")
                    val isPhoto = imgPost != null && imgPost.length() > 0
                    val imgCount = imgPost?.length() ?: 0
                    val pUrl = if (uname.isNotBlank()) "https://www.tiktok.com/@$uname/video/$id" else "https://www.tiktok.com/t/$id/"
                    out.posts.add(
                        ProfilePost(
                            awemeId = id,
                            title = desc,
                            coverUrl = cover,
                            mediaType = if (isPhoto) "photo" else "video",
                            imageCount = imgCount,
                            durationMs = durMs,
                            postUrl = pUrl
                        )
                    )
                    added++
                }
                return added
            }
            // Case 2: TikWM /api/user/posts -> "data.videos"
            val dataVids = root.optJSONObject("data")?.optJSONArray("videos")
            if (dataVids != null) {
                for (i in 0 until dataVids.length()) {
                    val v = dataVids.optJSONObject(i) ?: continue
                    val id = v.optString("video_id").ifBlank { v.optString("aweme_id") }
                    if (id.isBlank()) continue
                    val authorObj = v.optJSONObject("author")
                    val nick = authorObj?.optString("nickname").orEmpty()
                    val uname = authorObj?.optString("unique_id").orEmpty().ifBlank { fallbackUsername }
                    if (nick.isNotBlank()) out.authorName = "$nick (@$uname)"
                    val title = v.optString("title", "TikTok_$id").ifBlank { "TikTok_$id" }
                    val cover = v.optString("cover", "").ifBlank { v.optString("origin_cover", "") }
                    val durMs = v.optLong("duration", 0L) * 1000L
                    val imgs = v.optJSONArray("images")
                    val isPhoto = imgs != null && imgs.length() > 0
                    val pUrl = if (uname.isNotBlank()) "https://www.tiktok.com/@$uname/video/$id" else "https://www.tiktok.com/t/$id/"
                    out.posts.add(
                        ProfilePost(
                            awemeId = id,
                            title = title,
                            coverUrl = cover,
                            videoUrl = v.optString("play").takeIf { it.startsWith("http") },
                            videoUrlMaster = v.optString("hdplay").takeIf { it.startsWith("http") } ?: v.optString("play").takeIf { it.startsWith("http") },
                            mediaType = if (isPhoto) "photo" else "video",
                            imageCount = imgs?.length() ?: 0,
                            durationMs = durMs,
                            postUrl = pUrl
                        )
                    )
                    added++
                }
            }
        } catch (_: Throwable) {}
        return added
    }

    fun resolveFinalUrl(rawUrl: String?): String {
        val safeUrl = rawUrl?.takeIf { it.isNotBlank() } ?: return ""
        if (isProfileUrl(safeUrl)) return safeUrl
        return try {
            var current: String = safeUrl
            repeat(4) {
                val req = Request.Builder().url(current).header("User-Agent", UA_MOBILE).build()
                noRedirectClient.newCall(req).execute().use { resp ->
                    val loc = resp.header("Location")
                    if (loc.isNullOrBlank()) return current
                    current = if (loc.startsWith("http")) loc else current
                    if (isProfileUrl(current)) return current
                }
            }
            current
        } catch (_: Throwable) {
            safeUrl
        }
    }

    fun fetchCreatorPosts(profileUrl: String, cookie: String?): ProfileResult {
        if (isTikTokProfileUrl(profileUrl)) {
            val uname = extractTikTokUsername(profileUrl) ?: ""
            val out = ProfileResult(authorName = if (uname.isNotBlank()) "@$uname" else "Trang cá nhân TikTok")
            if (uname.isBlank()) return out
            return try {
                val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
                val form = "unique_id=${URLEncoder.encode(uname, "UTF-8")}&count=20&cursor=0"
                    .toRequestBody("application/x-www-form-urlencoded".toMediaTypeOrNull())
                val req = Request.Builder()
                    .url("https://www.tikwm.com/api/user/posts")
                    .post(form)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36")
                    .header("Origin", "https://www.tikwm.com")
                    .header("Referer", "https://www.tikwm.com/")
                    .build()
                val body = client.newCall(req).execute().use { it.body?.string() ?: "" }
                parseTikTokItemListJson(body, out, uname)
                out
            } catch (_: Throwable) {
                out
            }
        }
        val out = ProfileResult(authorName = "Trang cá nhân Douyin")
        val resolved = resolveFinalUrl(profileUrl)
        val secUid = extractSecUid(resolved) ?: return out
        return try {
            val apiUrl = "https://www.iesdouyin.com/web/api/v2/aweme/post/?sec_uid=$secUid&count=24&max_cursor=0"
            val client = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS).build()
            val req = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", UA_MOBILE)
                .header("Referer", "https://www.iesdouyin.com/share/user/$secUid")
                .apply { if (!cookie.isNullOrBlank()) header("Cookie", cookie) }
                .build()
            val body = client.newCall(req).execute().use { it.body?.string() ?: "" }
            parseAwemeListJson(body, out)
            out
        } catch (_: Throwable) {
            out
        }
    }
}

object AffiliateCopyGenerator {
    private const val PREF = "vexel_beta2_caption"
    private const val DEFAULT_TPL = "Ốp lưng {models} {brand_tag} {model_tags} #phonecase #premiumphonecase"

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    fun getActiveTemplate(ctx: Context) = p(ctx).getString("active_tpl", DEFAULT_TPL) ?: DEFAULT_TPL
    fun setActiveTemplate(ctx: Context, tpl: String) = p(ctx).edit().putString("active_tpl", tpl).apply()
    fun isAutoExpandSeries(ctx: Context) = p(ctx).getBoolean("auto_expand", true)
    fun setAutoExpandSeries(ctx: Context, expand: Boolean) = p(ctx).edit().putBoolean("auto_expand", expand).apply()

    fun renderCustomTemplate(rawInput: String, templatePattern: String, autoExpandSeries: Boolean): String {
        val lower = rawInput.lowercase(Locale.ROOT)
        val brand = when {
            lower.contains("iphone") -> "iPhone"
            lower.contains("samsung") || lower.contains("s24") || lower.contains("s25") -> "Samsung"
            lower.contains("vivo") || lower.contains("x200") -> "Vivo"
            lower.contains("xiaomi") || lower.contains("redmi") -> "Xiaomi"
            else -> "Smartphone"
        }
        val models = if (autoExpandSeries && lower.contains("17")) {
            "iPhone 17 / 17 Air / 17 Pro / 17 Pro Max"
        } else if (autoExpandSeries && lower.contains("16")) {
            "iPhone 16 / 16 Plus / 16 Pro / 16 Pro Max"
        } else {
            rawInput.trim()
        }
        val brandTag = "#${brand.lowercase(Locale.ROOT)}"
        val modelTags = models.split("/").map { "#${it.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")}" }.filter { it.length > 2 }.joinToString(" ")
        return templatePattern
            .replace("{brand}", brand)
            .replace("{models}", models)
            .replace("{brand_tag}", brandTag)
            .replace("{model_tags}", modelTags)
            .replace("{raw}", rawInput.trim())
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

object DouyinTranslator {
    private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()

    fun translateToVietnamese(text: String?, geminiApiKey: String? = null): String {
        if (text.isNullOrBlank()) return ""
        return try {
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=vi&dt=t&q=${URLEncoder.encode(text, "UTF-8")}"
            val body = client.newCall(Request.Builder().url(url).build()).execute().use { it.body?.string() ?: return text }
            val arr = JSONArray(body).optJSONArray(0) ?: return text
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                sb.append(arr.optJSONArray(i)?.optString(0) ?: "")
            }
            sb.toString().ifBlank { text }
        } catch (_: Throwable) {
            text
        }
    }
}

object DownloadHistoryStore {
    private const val PREF = "vexel_beta2_history"
    data class Entry(
        val itemId: String?,
        val sourceUrl: String?,
        val title: String?,
        val author: String?,
        val coverUrl: String?,
        val mediaType: String?,
        val savedUri: String?,
        val timestampMs: Long,
        val isFavorite: Boolean = false
    ) {
        fun formattedTime(): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(timestampMs))
    }

    fun getAll(ctx: Context): List<Entry> {
        val raw = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("entries", "[]") ?: "[]"
        val arr = JSONArray(raw)
        val out = mutableListOf<Entry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Entry(
                    itemId = o.optString("id"),
                    sourceUrl = o.optString("url"),
                    title = o.optString("title"),
                    author = o.optString("author"),
                    coverUrl = o.optString("cover"),
                    mediaType = o.optString("type"),
                    savedUri = o.optString("uri"),
                    timestampMs = o.optLong("ts"),
                    isFavorite = o.optBoolean("fav", false)
                )
            )
        }
        return out
    }

    fun record(ctx: Context, id: String, url: String, title: String, author: String, cover: String, type: String, uri: String) {
        val list = getAll(ctx).toMutableList()
        list.add(0, Entry(id, url, title, author, cover, type, uri, System.currentTimeMillis(), false))
        saveAll(ctx, list.take(150))
    }

    fun hasDownloaded(ctx: Context, sourceUrl: String?, itemId: String? = null): Boolean {
        val cleanUrl = sourceUrl?.substringBefore("?")?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val cleanId = itemId?.trim()?.takeIf { it.length >= 5 }
        if (cleanUrl == null && cleanId == null) return false
        return getAll(ctx).any { e ->
            if (e.mediaType == "caption") return@any false
            val eId = e.itemId?.trim()
            val eUrl = e.sourceUrl?.substringBefore("?")?.trim()?.lowercase(Locale.ROOT)
            (cleanId != null && !eId.isNullOrBlank() && eId == cleanId) ||
                (cleanUrl != null && !eUrl.isNullOrBlank() && eUrl == cleanUrl)
        }
    }

    fun recordCaption(ctx: Context, captionText: String) {
        val clean = captionText.trim()
        if (clean.isEmpty()) return
        val list = getAll(ctx).toMutableList()
        // Avoid duplicate consecutive identical caption
        if (list.firstOrNull()?.mediaType == "caption" && list.firstOrNull()?.title == clean) return
        list.add(0, Entry("cap_${System.currentTimeMillis() % 100000}", "", clean, "Caption", "", "caption", "", System.currentTimeMillis(), false))
        saveAll(ctx, list.take(100))
    }

    fun toggleFavorite(ctx: Context, timestampMs: Long): List<Entry> {
        val updated = getAll(ctx).map { e ->
            if (e.timestampMs == timestampMs) e.copy(isFavorite = !e.isFavorite) else e
        }
        saveAll(ctx, updated)
        return updated
    }

    fun removeAt(ctx: Context, index: Int) {
        val list = getAll(ctx).toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            saveAll(ctx, list)
        }
    }

    fun removeByTimestamps(ctx: Context, timestamps: Set<Long>) {
        if (timestamps.isEmpty()) return
        val filtered = getAll(ctx).filterNot { it.timestampMs in timestamps }
        saveAll(ctx, filtered)
    }

    fun clearAll(ctx: Context) {
        saveAll(ctx, emptyList())
    }

    private fun saveAll(ctx: Context, list: List<Entry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.itemId); put("url", e.sourceUrl); put("title", e.title); put("author", e.author)
                put("cover", e.coverUrl); put("type", e.mediaType); put("uri", e.savedUri); put("ts", e.timestampMs)
                put("fav", e.isFavorite)
            })
        }
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString("entries", arr.toString()).apply()
    }
}

