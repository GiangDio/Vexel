package com.douyin.downloader.compose

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.douyin.downloader.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class CommunityEqItem(
    val id: String,
    val name: String,
    val brand: String,
    val author: String,
    val modeKey: String,
    val code: String,
    val note: String,
    val votes: Int,
    val liked: Boolean,
    val comments: Int,
    val pinned: Boolean,
    val ts: Long
)

data class CommunityEqComment(
    val id: String,
    val author: String,
    val brand: String,
    val model: String = "",
    val text: String,
    val ts: Long,
    val isOwner: Boolean = false
)

object HarmanCommunityHubClient {
    private const val PREF = "vexel_harman_hub"
    private const val KEY_NICKNAME = "hub_nickname"
    private const val KEY_ADMIN_SECRET = "hub_admin_key"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun getAdminKey(ctx: Context): String {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_ADMIN_SECRET, "")
            .orEmpty()
    }

    fun isAdminActive(ctx: Context): Boolean = getAdminKey(ctx).isNotBlank()

    fun clearAdminKey(ctx: Context) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ADMIN_SECRET)
            .apply()
    }

    private fun saveAdminKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ADMIN_SECRET, key.trim())
            .apply()
    }

    private fun baseUrl(): String {
        val ping = BuildConfig.VEXEL_PING_ENDPOINT.trim()
        return if (ping.endsWith("/ping")) ping.removeSuffix("/ping") else ping.trimEnd('/')
    }

    fun normalizeBrandKey(raw: String): String {
        val b = raw.trim().lowercase()
        if (b.isEmpty()) return "other"
        return when {
            b.contains("vivo") || b.contains("iqoo") -> "vivo"
            b.contains("xiaomi") || b.contains("redmi") || b.contains("poco") -> "xiaomi"
            b.contains("oppo") || b.contains("oneplus") || b.contains("realme") -> "oppo"
            b.contains("samsung") -> "samsung"
            b.contains("honor") || b.contains("huawei") -> "honor"
            b.contains("google") || b.contains("pixel") -> "google"
            b.contains("sony") -> "sony"
            b.contains("asus") || b.contains("rog") -> "asus"
            else -> b.take(20)
        }
    }

    fun formatBrandLabel(brandKey: String): String = when (normalizeBrandKey(brandKey)) {
        "vivo" -> "Vivo"
        "xiaomi" -> "Xiaomi"
        "oppo" -> "OPPO"
        "samsung" -> "Samsung"
        "honor" -> "Honor"
        "google" -> "Google"
        "sony" -> "Sony"
        "asus" -> "ASUS"
        "other" -> "Khác"
        else -> brandKey.replaceFirstChar { it.uppercase() }
    }

    fun getSavedNickname(ctx: Context): String {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            .getString(KEY_NICKNAME, "")
            .orEmpty()
    }

    fun saveNickname(ctx: Context, nick: String) {
        val trimmed = nick.trim().take(24)
        if (trimmed.isNotEmpty()) {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_NICKNAME, trimmed)
                .apply()
        }
    }

    val FALLBACK_CURATED: List<CommunityEqItem> = listOf(
        CommunityEqItem(
            id = "seed_vivo_x200_warm",
            name = "Trầm sâu êm tai",
            brand = "vivo",
            author = "Vexel",
            modeKey = "beta",
            code = "VXEQ1-_gQFAgEDAgEDAv8A",
            note = "Giữ tiếng trống chắc và giọng hát ấm, mở to ít rè.",
            votes = 18,
            liked = false,
            comments = 0,
            pinned = false,
            ts = 1797200000
        ),
        CommunityEqItem(
            id = "seed_iqoo_z10_balance",
            name = "Trống căng rõ lời",
            brand = "vivo",
            author = "Vexel",
            modeKey = "prev",
            code = "VXEQ1-AgMCAQMFBAICAQD-",
            note = "Cân đều hai loa, nghe nhạc và xem phim rõ lời.",
            votes = 15,
            liked = false,
            comments = 0,
            pinned = false,
            ts = 1797190000
        ),
        CommunityEqItem(
            id = "seed_xiaomi_mi10s_punch",
            name = "Nhạc sôi động",
            brand = "xiaomi",
            author = "Vexel",
            modeKey = "mi10s",
            code = "VXEQ1-BgcFAQACAwQFBP8A",
            note = "Tiếng trầm chắc và sáng rõ cho loa kép.",
            votes = 14,
            liked = false,
            comments = 0,
            pinned = false,
            ts = 1797180000
        ),
        CommunityEqItem(
            id = "seed_oppo_find_vocal",
            name = "Giọng hát trong trẻo",
            brand = "oppo",
            author = "Vexel",
            modeKey = "smooth",
            code = "VXEQ1-_v8AAgUHBgMCAQAA",
            note = "Tập trung giọng hát tự nhiên, mở loa lớn không chói.",
            votes = 11,
            liked = false,
            comments = 0,
            pinned = false,
            ts = 1797170000
        ),
        CommunityEqItem(
            id = "seed_samsung_s24_bright",
            name = "Xem phim sáng rõ",
            brand = "samsung",
            author = "Vexel",
            modeKey = "smooth",
            code = "VXEQ1-BAQCAQMEBQYFBP8A",
            note = "Tăng nhẹ trầm sâu và độ rõ lời thoại.",
            votes = 9,
            liked = false,
            comments = 0,
            pinned = false,
            ts = 1797160000
        )
    )

    suspend fun fetchList(
        ctx: Context,
        brand: String = "all",
        mode: String = "all",
        query: String = ""
    ): Pair<List<CommunityEqItem>, Boolean> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val devId = VexelErrorReporter.getDeviceId(ctx)
        if (base.isNotBlank()) {
            try {
                val sb = StringBuilder("$base/eq/list?brand=${URLEncoder.encode(brand, "UTF-8")}")
                sb.append("&mode=").append(URLEncoder.encode(mode, "UTF-8"))
                sb.append("&devId=").append(URLEncoder.encode(devId, "UTF-8"))
                if (query.isNotBlank()) {
                    sb.append("&q=").append(URLEncoder.encode(query.trim(), "UTF-8"))
                }
                val req = Request.Builder().url(sb.toString()).get().build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string().orEmpty()
                        val root = JSONObject(body)
                        if (root.optBoolean("ok", false)) {
                            val arr = root.optJSONArray("items")
                            val out = mutableListOf<CommunityEqItem>()
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    val o = arr.optJSONObject(i) ?: continue
                                    val code = o.optString("code").trim()
                                    if (HarmanEqSpec.decodeShareCode(code) == null) continue
                                    out.add(
                                        CommunityEqItem(
                                            id = o.optString("id"),
                                            name = o.optString("name"),
                                            brand = normalizeBrandKey(o.optString("brand", o.optString("device", "other"))),
                                            author = o.optString("author", "Người dùng"),
                                            modeKey = o.optString("mode", "prev"),
                                            code = code,
                                            note = o.optString("note", ""),
                                            votes = o.optInt("votes", 0),
                                            liked = o.optBoolean("liked", false),
                                            comments = o.optInt("comments", 0),
                                            pinned = o.optBoolean("pinned", false),
                                            ts = o.optLong("ts", 0L)
                                        )
                                    )
                                }
                            }
                            return@withContext out to true
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        val bLower = if (brand == "all" || brand.isBlank()) "" else normalizeBrandKey(brand)
        val mLower = if (mode == "all" || mode.isBlank()) "" else mode.trim().lowercase()
        val qLower = query.trim().lowercase()
        val filtered = FALLBACK_CURATED.filter { it ->
            val brandOk = bLower.isEmpty() || it.brand == bLower
            val modeOk = mLower.isEmpty() || it.modeKey == mLower
            val qOk = qLower.isEmpty() ||
                "${it.name} ${it.brand} ${it.note} ${it.author}".lowercase().contains(qLower)
            brandOk && modeOk && qOk
        }
        filtered to false
    }

    suspend fun submitPreset(
        ctx: Context,
        name: String,
        brand: String,
        author: String,
        modeKey: String,
        code: String,
        note: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext false to "Chưa cấu hình máy chủ"
        try {
            val devId = VexelErrorReporter.getDeviceId(ctx)
            val normBrand = normalizeBrandKey(brand)
            val cleanAuthor = author.trim().ifEmpty { "Người dùng" }
            if (author.isNotBlank()) saveNickname(ctx, cleanAuthor)
            val json = JSONObject().apply {
                put("name", name.trim())
                put("brand", normBrand)
                put("author", cleanAuthor)
                put("mode", modeKey)
                put("code", code)
                put("note", note.trim())
                put("devId", devId)
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/submit")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = try { JSONObject(body) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    return@withContext true to "Đã chia sẻ lên cộng đồng"
                }
                val err = obj?.optString("error").orEmpty().ifEmpty { "Máy chủ chưa sẵn sàng (HTTP ${resp.code})" }
                false to err
            }
        } catch (_: Throwable) {
            false to "Không kết nối được máy chủ, kiểm tra mạng rồi thử lại"
        }
    }

    suspend fun toggleVote(ctx: Context, eqId: String): Triple<Boolean, Boolean?, Int?> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext Triple(false, null, null)
        try {
            val devId = VexelErrorReporter.getDeviceId(ctx)
            val json = JSONObject().apply {
                put("eqId", eqId)
                put("devId", devId)
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/vote")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val obj = try { JSONObject(body) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    val liked = if (obj.has("liked")) obj.optBoolean("liked") else null
                    val votes = if (obj.has("votes")) obj.optInt("votes") else null
                    return@withContext Triple(true, liked, votes)
                }
                Triple(false, null, null)
            }
        } catch (_: Throwable) {
            Triple(false, null, null)
        }
    }

    suspend fun fetchComments(ctx: Context, eqId: String): Pair<List<CommunityEqComment>, Boolean> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext emptyList<CommunityEqComment>() to false
        try {
            val devId = VexelErrorReporter.getDeviceId(ctx)
            val req = Request.Builder()
                .url("$base/eq/comments?eqId=${URLEncoder.encode(eqId, "UTF-8")}&devId=${URLEncoder.encode(devId, "UTF-8")}")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val root = JSONObject(resp.body?.string().orEmpty())
                    if (root.optBoolean("ok", false)) {
                        val arr = root.optJSONArray("comments")
                        val out = mutableListOf<CommunityEqComment>()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                out.add(
                                    CommunityEqComment(
                                        id = o.optString("id"),
                                        author = o.optString("author", "Người dùng"),
                                        brand = normalizeBrandKey(o.optString("brand", "other")),
                                        model = o.optString("model", "").trim(),
                                        text = o.optString("text", ""),
                                        ts = o.optLong("ts", 0L),
                                        isOwner = o.optBoolean("isOwner", false)
                                    )
                                )
                            }
                        }
                        return@withContext out to true
                    }
                }
            }
        } catch (_: Throwable) {}
        emptyList<CommunityEqComment>() to false
    }

    suspend fun postComment(
        ctx: Context,
        eqId: String,
        author: String,
        brand: String,
        text: String
    ): Triple<Boolean, CommunityEqComment?, Int?> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext Triple(false, null, null)
        try {
            val devId = VexelErrorReporter.getDeviceId(ctx)
            val cleanAuthor = author.trim().ifEmpty { "Người dùng" }
            if (author.isNotBlank()) saveNickname(ctx, cleanAuthor)
            val rawMfg = Build.MANUFACTURER.orEmpty().trim()
            val rawModel = Build.MODEL.orEmpty().trim()
            val deviceModel = when {
                rawModel.isBlank() -> formatBrandLabel(brand)
                rawMfg.isNotBlank() && rawModel.startsWith(rawMfg, ignoreCase = true) -> rawModel
                rawMfg.isNotBlank() -> "${rawMfg.replaceFirstChar { it.uppercase() }} $rawModel"
                else -> rawModel
            }.take(48)
            val json = JSONObject().apply {
                put("eqId", eqId)
                put("devId", devId)
                put("author", cleanAuthor)
                put("brand", normalizeBrandKey(brand))
                put("model", deviceModel)
                put("text", text.trim())
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/comment")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    val cObj = obj.optJSONObject("comment")
                    val cmt = cObj?.let {
                        CommunityEqComment(
                            id = it.optString("id"),
                            author = it.optString("author", cleanAuthor),
                            brand = normalizeBrandKey(it.optString("brand", brand)),
                            model = it.optString("model", deviceModel).trim(),
                            text = it.optString("text", text.trim()),
                            ts = it.optLong("ts", System.currentTimeMillis() / 1000L),
                            isOwner = true
                        )
                    }
                    val total = if (obj.has("comments")) obj.optInt("comments") else null
                    return@withContext Triple(true, cmt, total)
                }
                Triple(false, null, null)
            }
        } catch (_: Throwable) {
            Triple(false, null, null)
        }
    }

    suspend fun deleteComment(ctx: Context, eqId: String, commentId: String): Pair<Boolean, Int?> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext false to null
        try {
            val devId = VexelErrorReporter.getDeviceId(ctx)
            val adminKey = getAdminKey(ctx)
            val json = JSONObject().apply {
                put("eqId", eqId)
                put("commentId", commentId)
                put("devId", devId)
                if (adminKey.isNotBlank()) put("adminKey", adminKey)
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/comment/delete")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    val total = if (obj.has("comments")) obj.optInt("comments") else null
                    return@withContext true to total
                }
                false to null
            }
        } catch (_: Throwable) {
            false to null
        }
    }

    suspend fun verifyAdminKey(ctx: Context, rawKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        if (base.isBlank()) return@withContext false to "Chưa cấu hình máy chủ"
        val clean = rawKey.trim()
        if (clean.length < 8) return@withContext false to "Mã quản trị không hợp lệ"
        try {
            val json = JSONObject().apply { put("adminKey", clean) }.toString()
            val req = Request.Builder()
                .url("$base/eq/admin/verify")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    saveAdminKey(ctx, clean)
                    return@withContext true to "Đã bật quyền Admin"
                }
                false to (obj?.optString("error").orEmpty().ifEmpty { "Sai mã quản trị" })
            }
        } catch (_: Throwable) {
            false to "Không kết nối được máy chủ"
        }
    }

    suspend fun adminDeletePost(ctx: Context, eqId: String): Boolean = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val adminKey = getAdminKey(ctx)
        if (base.isBlank() || adminKey.isBlank()) return@withContext false
        try {
            val json = JSONObject().apply {
                put("adminKey", adminKey)
                put("eqId", eqId)
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/admin/delete")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                resp.isSuccessful && obj?.optBoolean("ok") == true
            }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun adminTogglePin(ctx: Context, eqId: String): Pair<Boolean, Boolean?> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val adminKey = getAdminKey(ctx)
        if (base.isBlank() || adminKey.isBlank()) return@withContext false to null
        try {
            val json = JSONObject().apply {
                put("adminKey", adminKey)
                put("eqId", eqId)
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/admin/pin")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    return@withContext true to obj.optBoolean("pinned", false)
                }
                false to null
            }
        } catch (_: Throwable) {
            false to null
        }
    }

    suspend fun adminSetVotes(ctx: Context, eqId: String, votes: Int): Pair<Boolean, Int?> = withContext(Dispatchers.IO) {
        val base = baseUrl()
        val adminKey = getAdminKey(ctx)
        if (base.isBlank() || adminKey.isBlank()) return@withContext false to null
        try {
            val json = JSONObject().apply {
                put("adminKey", adminKey)
                put("eqId", eqId)
                put("votes", votes.coerceIn(0, 999999))
            }.toString()
            val req = Request.Builder()
                .url("$base/eq/admin/set-votes")
                .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val obj = try { JSONObject(resp.body?.string().orEmpty()) } catch (_: Throwable) { null }
                if (resp.isSuccessful && obj?.optBoolean("ok") == true) {
                    return@withContext true to obj.optInt("votes", votes)
                }
                false to null
            }
        } catch (_: Throwable) {
            false to null
        }
    }
}

private fun formatRelativeTimeVi(tsSec: Long): String {
    if (tsSec <= 0L) return ""
    val diff = (System.currentTimeMillis() / 1000L - tsSec).coerceAtLeast(0L)
    return when {
        diff < 60 -> "Vừa xong"
        diff < 3600 -> "${diff / 60} phút"
        diff < 86400 -> "${diff / 3600} giờ"
        else -> "${diff / 86400} ngày"
    }
}

@Composable
fun HarmanCommunityPage(
    palette: VexelPalette,
    cardRadius: Dp,
    dspState: HarmanDspState,
    testPlaying: Boolean,
    adminRevision: Int = 0,
    onTogglePreviewPlay: () -> Unit,
    onExportCode: () -> Unit,
    onRequestImportCode: () -> Unit,
    onApplyEntry: (HarmanMode, DecodedEqCode, String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val myBrand = remember { HarmanCommunityHubClient.normalizeBrandKey(Build.MANUFACTURER) }

    var selectedBrand by remember { mutableStateOf("all") }
    var selectedMode by remember { mutableStateOf("all") }
    var searchQuery by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<CommunityEqItem>>(emptyList()) }
    var isOnline by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(true) }
    var appliedId by remember { mutableStateOf<String?>(null) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var commentTarget by remember { mutableStateOf<CommunityEqItem?>(null) }
    var votingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isAdmin by remember { mutableStateOf(HarmanCommunityHubClient.isAdminActive(ctx)) }
    var editVotesTarget by remember { mutableStateOf<CommunityEqItem?>(null) }
    var deletePostTarget by remember { mutableStateOf<CommunityEqItem?>(null) }

    LaunchedEffect(adminRevision) {
        isAdmin = HarmanCommunityHubClient.isAdminActive(ctx)
    }

    fun reload() {
        loading = true
        scope.launch {
            val (list, online) = HarmanCommunityHubClient.fetchList(ctx, selectedBrand, selectedMode, searchQuery)
            items = list
            isOnline = online
            loading = false
        }
    }

    LaunchedEffect(selectedBrand, selectedMode, searchQuery) {
        if (searchQuery.isNotBlank()) {
            kotlinx.coroutines.delay(250L)
        }
        reload()
    }

    val brandChips = remember(myBrand) {
        listOf(
            "all" to "Tất cả hãng",
            myBrand to HarmanCommunityHubClient.formatBrandLabel(myBrand),
            "vivo" to "Vivo",
            "xiaomi" to "Xiaomi",
            "oppo" to "OPPO",
            "samsung" to "Samsung"
        ).distinctBy { it.first }
    }

    val modeChips = remember {
        listOf(
            "all" to "Mọi chế độ",
            "prev" to "JBL",
            "beta" to "BOSE",
            "mi10s" to "Harman Kardon",
            "smooth" to "Cân bằng"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Seamless Control & Filter Section
        item(key = "hub_controls") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .padding(horizontal = 11.dp, vertical = 9.dp)
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                "Tìm theo hãng hoặc tên cấu hình...",
                                color = palette.secondaryLabel,
                                fontSize = 12.5.sp,
                                maxLines = 1
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { reload() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại", tint = palette.label, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (testPlaying) palette.accent else palette.secondaryFill)
                            .bouncyClick { onTogglePreviewPlay() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (testPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (testPlaying) "Tạm dừng" else "Phát nhạc thử",
                            tint = if (testPlaying) palette.onAccent else palette.label,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Filter Row 1: Brand only
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(brandChips, key = { it.first }) { (key, label) ->
                        val active = selectedBrand == key
                        Box(
                            modifier = Modifier
                                .height(29.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accent else palette.secondaryFill)
                                .bouncyClick { selectedBrand = key }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (active) palette.onAccent else palette.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Filter Row 2: Sound Mode classification
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modeChips, key = { it.first }) { (key, label) ->
                        val active = selectedMode == key
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accent.copy(alpha = 0.16f) else palette.secondaryFill)
                                .bouncyClick { selectedMode = key }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (active) palette.accent else palette.secondaryLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.accent)
                            .bouncyClick { showPublishDialog = true }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.onAccent, modifier = Modifier.size(15.dp))
                        Text("Chia sẻ cấu hình", color = palette.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onRequestImportCode() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Nhập mã", color = palette.label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onExportCode() }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Xuất mã", color = palette.label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (isAdmin) {
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                .bouncyClick {
                                    HarmanCommunityHubClient.clearAdminKey(ctx)
                                    isAdmin = false
                                    Toast.makeText(ctx, "Đã tắt quyền Admin", Toast.LENGTH_SHORT).show()
                                }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Admin · Tắt", color = Color(0xFFEF4444), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!isOnline && !loading) {
                    Text(
                        "Không kết nối được máy chủ, đang hiển thị cấu hình sẵn có.",
                        color = palette.secondaryLabel,
                        fontSize = 11.sp
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.45f))
            }
        }

        if (loading) {
            item(key = "hub_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 2.5.dp)
                }
            }
        } else if (items.isEmpty()) {
            item(key = "hub_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Chưa có cấu hình cho bộ lọc này.",
                        color = palette.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            items(items, key = { it.id }) { item ->
                val decoded = remember(item.code) { HarmanEqSpec.decodeShareCode(item.code) }
                val baseMode = HarmanMode.fromKey(item.modeKey).takeIf { it != HarmanMode.OFF } ?: HarmanMode.STRONG_BASS
                val isApplied = appliedId == item.id
                val brandLabel = remember(item.brand) { HarmanCommunityHubClient.formatBrandLabel(item.brand) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.secondaryFill.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (item.pinned) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(palette.accent.copy(alpha = 0.16f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            "Ghim",
                                            color = palette.accent,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Text(
                                    item.name,
                                    color = palette.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "$brandLabel · ${baseMode.title} · ${item.author}",
                                color = palette.secondaryLabel,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (decoded != null) {
                            MiniEqSparkline(
                                bands = decoded.bands,
                                color = palette.accent,
                                modifier = Modifier.width(68.dp).height(26.dp)
                            )
                        }
                    }

                    if (item.note.isNotBlank()) {
                        Text(
                            item.note,
                            color = palette.label.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AnimatedHeartButton(
                            liked = item.liked,
                            votes = item.votes,
                            palette = palette,
                            onClick = {
                                if (votingIds.contains(item.id)) return@AnimatedHeartButton
                                val prevLiked = item.liked
                                val prevVotes = item.votes
                                val optimisticLiked = !prevLiked
                                val optimisticVotes = (prevVotes + if (optimisticLiked) 1 else -1).coerceAtLeast(0)
                                votingIds = votingIds + item.id
                                items = items.map { cur ->
                                    if (cur.id == item.id) cur.copy(liked = optimisticLiked, votes = optimisticVotes) else cur
                                }
                                scope.launch {
                                    val (ok, serverLiked, serverVotes) = HarmanCommunityHubClient.toggleVote(ctx, item.id)
                                    votingIds = votingIds - item.id
                                    if (ok) {
                                        items = items.map { cur ->
                                            if (cur.id == item.id) {
                                                cur.copy(
                                                    liked = serverLiked ?: optimisticLiked,
                                                    votes = serverVotes ?: optimisticVotes
                                                )
                                            } else cur
                                        }
                                    } else {
                                        items = items.map { cur ->
                                            if (cur.id == item.id) cur.copy(liked = prevLiked, votes = prevVotes) else cur
                                        }
                                        Toast.makeText(ctx, "Không đồng bộ được lượt thích", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )

                        Row(
                            modifier = Modifier
                                .height(31.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.canvas.copy(alpha = 0.7f))
                                .bouncyClick { commentTarget = item }
                                .padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = "Bình luận",
                                tint = palette.secondaryLabel,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                "${item.comments}",
                                color = palette.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        Box(
                            modifier = Modifier
                                .height(31.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isApplied) palette.accent.copy(alpha = 0.16f) else palette.accent)
                                .bouncyClick {
                                    if (decoded != null) {
                                        appliedId = item.id
                                        onApplyEntry(baseMode, decoded, item.name)
                                    }
                                }
                                .padding(horizontal = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (isApplied) "Đang dùng" else "Áp dụng",
                                color = if (isApplied) palette.accent else palette.onAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isAdmin) {
                        HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.4f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(27.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (item.pinned) palette.accent.copy(alpha = 0.16f) else palette.canvas.copy(alpha = 0.7f))
                                    .bouncyClick {
                                        scope.launch {
                                            val (ok, pinned) = HarmanCommunityHubClient.adminTogglePin(ctx, item.id)
                                            if (ok && pinned != null) {
                                                Toast.makeText(ctx, if (pinned) "Đã ghim bài" else "Đã bỏ ghim", Toast.LENGTH_SHORT).show()
                                                reload()
                                            } else {
                                                Toast.makeText(ctx, "Không ghim được", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.PushPin, contentDescription = null, tint = if (item.pinned) palette.accent else palette.label, modifier = Modifier.size(13.dp))
                                Text(if (item.pinned) "Bỏ ghim" else "Ghim", color = if (item.pinned) palette.accent else palette.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                modifier = Modifier
                                    .height(27.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(palette.canvas.copy(alpha = 0.7f))
                                    .bouncyClick { editVotesTarget = item }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, tint = palette.label, modifier = Modifier.size(13.dp))
                                Text("Sửa tim", color = palette.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.weight(1f))
                            Row(
                                modifier = Modifier
                                    .height(27.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFFEF4444).copy(alpha = 0.14f))
                                    .bouncyClick { deletePostTarget = item }
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(13.dp))
                                Text("Xóa bài", color = Color(0xFFEF4444), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPublishDialog) {
        PublishCommunityEqDialog(
            palette = palette,
            dspState = dspState,
            defaultBrand = myBrand,
            onDismiss = { showPublishDialog = false },
            onPublished = {
                showPublishDialog = false
                reload()
            }
        )
    }

    val cmtItem = commentTarget
    if (cmtItem != null) {
        CommunityCommentsDialog(
            item = cmtItem,
            myBrand = myBrand,
            isAdmin = isAdmin,
            palette = palette,
            onDismiss = { commentTarget = null },
            onCommentCountUpdated = { newCount ->
                items = items.map { cur ->
                    if (cur.id == cmtItem.id) cur.copy(comments = newCount) else cur
                }
            }
        )
    }

    val voteItem = editVotesTarget
    if (voteItem != null && isAdmin) {
        var votesInput by remember(voteItem.id) { mutableStateOf(voteItem.votes.toString()) }
        var savingVotes by remember { mutableStateOf(false) }
        Dialog(
            onDismissRequest = { editVotesTarget = null },
            properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Chỉnh số tim · ${voteItem.name}", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.inputFill)
                        .padding(horizontal = 11.dp, vertical = 10.dp)
                ) {
                    BasicTextField(
                        value = votesInput,
                        onValueChange = { votesInput = it.filter { c -> c.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { editVotesTarget = null },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Hủy", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accent)
                            .bouncyClick {
                                val target = votesInput.toIntOrNull() ?: return@bouncyClick
                                if (savingVotes) return@bouncyClick
                                savingVotes = true
                                scope.launch {
                                    val (ok, newV) = HarmanCommunityHubClient.adminSetVotes(ctx, voteItem.id, target)
                                    savingVotes = false
                                    if (ok && newV != null) {
                                        items = items.map { cur -> if (cur.id == voteItem.id) cur.copy(votes = newV) else cur }
                                        editVotesTarget = null
                                        Toast.makeText(ctx, "Đã cập nhật $newV tim", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(ctx, "Không cập nhật được", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Lưu", color = palette.onAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    val delItem = deletePostTarget
    if (delItem != null && isAdmin) {
        Dialog(
            onDismissRequest = { deletePostTarget = null },
            properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Xóa bài đăng?", color = palette.label, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("Xóa \"${delItem.name}\" khỏi cộng đồng.", color = palette.secondaryLabel, fontSize = 12.5.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { deletePostTarget = null },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Hủy", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFEF4444))
                            .bouncyClick {
                                scope.launch {
                                    val ok = HarmanCommunityHubClient.adminDeletePost(ctx, delItem.id)
                                    deletePostTarget = null
                                    if (ok) {
                                        items = items.filterNot { it.id == delItem.id }
                                        Toast.makeText(ctx, "Đã xóa bài đăng", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(ctx, "Không xóa được", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Xóa", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedHeartButton(
    liked: Boolean,
    votes: Int,
    palette: VexelPalette,
    onClick: () -> Unit
) {
    val heartRed = Color(0xFFEF4444)
    val scaleAnim = remember { Animatable(1f) }
    val ringProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Row(
        modifier = Modifier
            .height(31.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (liked) heartRed.copy(alpha = 0.14f) else palette.canvas.copy(alpha = 0.7f))
            .bouncyClick {
                val willLike = !liked
                scope.launch {
                    if (willLike) {
                        ringProgress.snapTo(0f)
                        launch {
                            ringProgress.animateTo(1f, animationSpec = tween(380))
                            ringProgress.snapTo(0f)
                        }
                        scaleAnim.snapTo(0.72f)
                        scaleAnim.animateTo(
                            targetValue = 1.38f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                    } else {
                        scaleAnim.snapTo(0.86f)
                        scaleAnim.animateTo(1f, animationSpec = tween(140))
                    }
                }
                onClick()
            }
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center
        ) {
            if (ringProgress.value > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val p = ringProgress.value
                    val r = size.minDimension * (0.35f + p * 0.65f)
                    drawCircle(
                        color = heartRed.copy(alpha = (1f - p) * 0.65f),
                        radius = r,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
            Icon(
                imageVector = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Thích",
                tint = if (liked) heartRed else palette.secondaryLabel,
                modifier = Modifier
                    .size(15.dp)
                    .scale(scaleAnim.value)
            )
        }
        Text(
            "$votes",
            color = if (liked) heartRed else palette.label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CommunityCommentsDialog(
    item: CommunityEqItem,
    myBrand: String,
    isAdmin: Boolean,
    palette: VexelPalette,
    onDismiss: () -> Unit,
    onCommentCountUpdated: (Int) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var comments by remember { mutableStateOf<List<CommunityEqComment>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var sending by remember { mutableStateOf(false) }
    var author by remember { mutableStateOf(HarmanCommunityHubClient.getSavedNickname(ctx)) }
    var text by remember { mutableStateOf("") }

    LaunchedEffect(item.id) {
        loading = true
        val (list, _) = HarmanCommunityHubClient.fetchComments(ctx, item.id)
        comments = list
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = true, usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(min = 280.dp, max = 560.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Bình luận",
                        color = palette.label,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        item.name,
                        color = palette.secondaryLabel,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { onDismiss() }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("Đóng", color = palette.label, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.45f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true)
            ) {
                if (loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                } else if (comments.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "Chưa có bình luận nào.",
                            color = palette.secondaryLabel,
                            fontSize = 12.5.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(comments, key = { it.id }) { cmt ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.secondaryFill.copy(alpha = 0.65f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        cmt.author,
                                        color = palette.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        cmt.model.ifBlank { HarmanCommunityHubClient.formatBrandLabel(cmt.brand) },
                                        color = palette.accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        formatRelativeTimeVi(cmt.ts),
                                        color = palette.secondaryLabel,
                                        fontSize = 10.5.sp
                                    )
                                    if (cmt.isOwner || isAdmin) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(5.dp))
                                                .bouncyClick {
                                                    scope.launch {
                                                        val (ok, total) = HarmanCommunityHubClient.deleteComment(ctx, item.id, cmt.id)
                                                        if (ok) {
                                                            comments = comments.filterNot { it.id == cmt.id }
                                                            onCommentCountUpdated(total ?: comments.size)
                                                        } else {
                                                            Toast.makeText(ctx, "Không xóa được bình luận", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                }
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Xóa bình luận",
                                                tint = Color(0xFFEF4444),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    cmt.text,
                                    color = palette.label.copy(alpha = 0.9f),
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = palette.border.copy(alpha = 0.45f))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HubTextField("Tên hiển thị (tùy chọn)", author, { author = it.take(24) }, palette)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.inputFill)
                            .padding(horizontal = 11.dp, vertical = 10.dp)
                    ) {
                        if (text.isEmpty()) {
                            Text("Viết bình luận...", color = palette.secondaryLabel, fontSize = 12.5.sp)
                        }
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it.take(240) },
                            singleLine = false,
                            maxLines = 3,
                            textStyle = TextStyle(color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (text.trim().isNotEmpty() && !sending) palette.accent else palette.secondaryFill)
                            .bouncyClick {
                                val clean = text.trim()
                                if (sending || clean.isEmpty()) return@bouncyClick
                                sending = true
                                scope.launch {
                                    val (ok, newCmt, total) = HarmanCommunityHubClient.postComment(
                                        ctx = ctx,
                                        eqId = item.id,
                                        author = author,
                                        brand = myBrand,
                                        text = clean
                                    )
                                    sending = false
                                    if (ok && newCmt != null) {
                                        comments = listOf(newCmt) + comments
                                        text = ""
                                        onCommentCountUpdated(total ?: comments.size)
                                    } else {
                                        Toast.makeText(ctx, "Không gửi được bình luận lúc này", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (sending) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = palette.onAccent, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Gửi",
                                tint = if (text.trim().isNotEmpty()) palette.onAccent else palette.secondaryLabel,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminUnlockDialog(
    palette: VexelPalette,
    onDismiss: () -> Unit,
    onStateChanged: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = remember { HarmanCommunityHubClient.isAdminActive(ctx) }
    var keyInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (active) "Quyền Admin đang bật" else "Xác thực Admin",
                color = palette.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            if (active) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Đóng", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFEF4444))
                            .bouncyClick {
                                HarmanCommunityHubClient.clearAdminKey(ctx)
                                Toast.makeText(ctx, "Đã tắt quyền Admin", Toast.LENGTH_SHORT).show()
                                onStateChanged()
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Tắt Admin", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                HubTextField("Nhập mã Admin", keyInput, { keyInput = it.take(40) }, palette)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.secondaryFill)
                            .bouncyClick { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Hủy", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (keyInput.trim().length >= 8 && !busy) palette.accent else palette.secondaryFill)
                            .bouncyClick {
                                if (busy || keyInput.trim().length < 8) return@bouncyClick
                                busy = true
                                scope.launch {
                                    val (ok, msg) = HarmanCommunityHubClient.verifyAdminKey(ctx, keyInput)
                                    busy = false
                                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                                    if (ok) {
                                        onStateChanged()
                                        onDismiss()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = palette.onAccent, strokeWidth = 2.dp)
                        } else {
                            Text("Xác nhận", color = if (keyInput.trim().length >= 8) palette.onAccent else palette.secondaryLabel, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PublishCommunityEqDialog(
    palette: VexelPalette,
    dspState: HarmanDspState,
    defaultBrand: String,
    onDismiss: () -> Unit,
    onPublished: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val activeMode = if (dspState.mode != HarmanMode.OFF) dspState.mode else HarmanMode.STRONG_BASS
    val effectiveBands = remember(activeMode, dspState.bandOffsets, dspState.mi10sEq7Bands) {
        if (activeMode == HarmanMode.MI10S_HARMAN) {
            Mi10sHarmanSpec.project7BandsTo10Bands(dspState.mi10sEq7Bands).toList()
        } else {
            dspState.bandOffsets
        }
    }
    val shareCode = remember(effectiveBands, dspState.preampOffset, dspState.balanceDb) {
        HarmanEqSpec.encodeShareCode(effectiveBands, dspState.preampOffset, dspState.balanceDb)
    }

    val brandChoices = remember(defaultBrand) {
        listOf(defaultBrand, "vivo", "xiaomi", "oppo", "samsung", "other").distinct()
    }
    var pubName by remember { mutableStateOf("") }
    var pubBrand by remember { mutableStateOf(defaultBrand) }
    var pubAuthor by remember { mutableStateOf(HarmanCommunityHubClient.getSavedNickname(ctx)) }
    var pubNote by remember { mutableStateOf("") }
    var publishing by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Chia sẻ cấu hình âm thanh",
                color = palette.label,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            HubTextField("Tên cấu hình (vd: Bass gọn rõ lời)", pubName, { pubName = it.take(32) }, palette)

            // Brand selector chips (brand only, no phone model)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("Hãng điện thoại", color = palette.secondaryLabel, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(brandChoices, key = { it }) { bKey ->
                        val active = pubBrand == bKey
                        Box(
                            modifier = Modifier
                                .height(29.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.accent else palette.secondaryFill)
                                .bouncyClick { pubBrand = bKey }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                HarmanCommunityHubClient.formatBrandLabel(bKey),
                                color = if (active) palette.onAccent else palette.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            HubTextField("Tên hiển thị (tùy chọn)", pubAuthor, { pubAuthor = it.take(24) }, palette)
            HubTextField("Mô tả ngắn (tùy chọn)", pubNote, { pubNote = it.take(100) }, palette)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.secondaryFill.copy(alpha = 0.55f))
                    .padding(10.dp)
            ) {
                Text(
                    "Chế độ: ${activeMode.title} · Hãng: ${HarmanCommunityHubClient.formatBrandLabel(pubBrand)}",
                    color = palette.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Quay lại", color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (pubName.trim().length >= 2 && !publishing) palette.accent else palette.secondaryFill)
                        .bouncyClick {
                            if (publishing || pubName.trim().length < 2) return@bouncyClick
                            publishing = true
                            scope.launch {
                                val (ok, msg) = HarmanCommunityHubClient.submitPreset(
                                    ctx = ctx,
                                    name = pubName,
                                    brand = pubBrand,
                                    author = pubAuthor,
                                    modeKey = activeMode.key,
                                    code = shareCode,
                                    note = pubNote
                                )
                                publishing = false
                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                if (ok) onPublished()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (publishing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.onAccent, strokeWidth = 2.dp)
                    } else {
                        Text(
                            "Đăng ngay",
                            color = if (pubName.trim().length >= 2) palette.onAccent else palette.secondaryLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTextField(
    placeholder: String,
    value: String,
    onChange: (String) -> Unit,
    palette: VexelPalette
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.inputFill)
            .padding(horizontal = 11.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = palette.secondaryLabel, fontSize = 12.5.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.label, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MiniEqSparkline(
    bands: List<Float>,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val count = bands.size.coerceAtLeast(2)
        val step = w / (count - 1)
        val path = Path()
        for (i in 0 until count) {
            val v = bands[i].coerceIn(-8f, 8f)
            val norm = (v + 8f) / 16f
            val x = i * step
            val y = h * (1f - norm)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawLine(
            color = color.copy(alpha = 0.25f),
            start = Offset(0f, h / 2f),
            end = Offset(w, h / 2f),
            strokeWidth = 0.8.dp.toPx()
        )
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
