package com.douyin.downloader.compose

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import com.douyin.downloader.compose.VexelText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.douyin.downloader.DouyinProfileFetcher

/**
 * Embedded Captcha / Douyin Browser Verification Screen inside Compose (Zero legacy Activity switch!).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaWebViewScreen(
    palette: VexelPalette,
    onClose: (cookie: String) -> Unit
) {
    BackHandler {
        val ck = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
        CookieManager.getInstance().flush()
        onClose(ck)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.secondaryFill)
                    .bouncyClick {
                        val ck = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
                        CookieManager.getInstance().flush()
                        onClose(ck)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Đóng", tint = palette.label, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text("Đăng nhập xác minh Douyin", color = palette.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accent)
                    .bouncyClick {
                        val ck = CookieManager.getInstance().getCookie("https://www.douyin.com") ?: ""
                        CookieManager.getInstance().flush()
                        onClose(ck)
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("Xong", color = palette.onAccent, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        var loadProgress by remember { mutableIntStateOf(15) }
        if (loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = Color(0xFF0A84FF),
                trackColor = Color.Transparent
            )
        }

        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    // Desktop Chrome UA renders full Douyin feed & slider captcha instead of the broken mobile "Get APP" dark shell!
                    settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                            val u = request?.url?.toString() ?: return false
                            return !u.startsWith("http://") && !u.startsWith("https://")
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }
                    }
                    loadUrl("https://www.douyin.com/?recommend=1")
                }
            }
        )
    }
}

/**
 * Profile Video Grid Screen with live Douyin WebView + JS fetch/XHR interceptor!
 * Automatically intercepts Douyin's own signed `/aweme/v1/web/aweme/post/` responses
 * and populates the 3-column video grid; also allows toggling WebView for captcha/login.
 */
@OptIn(ExperimentalFoundationApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ProfileGridScreen(
    palette: VexelPalette,
    profileUrl: String,
    title: String,
    loading: Boolean,
    videos: List<DouyinProfileFetcher.ProfilePost>,
    onPostsIntercepted: (String?, List<DouyinProfileFetcher.ProfilePost>) -> Unit,
    onPickVideo: (DouyinProfileFetcher.ProfilePost) -> Unit,
    onDownloadBatch: (List<DouyinProfileFetcher.ProfilePost>) -> Unit = {},
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val latestVideos by rememberUpdatedState(videos)
    val latestOnIntercept by rememberUpdatedState(onPostsIntercepted)
    var showWebMode by remember { mutableStateOf(false) }
    var webProgress by remember { mutableIntStateOf(10) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    BackHandler {
        if (selectMode) {
            selectMode = false
            selectedIds = emptySet()
        } else {
            onClose()
        }
    }

    // If no videos arrive within 4.5s, reveal WebView so user can pass Douyin slider/login right here
    LaunchedEffect(profileUrl, videos.size) {
        if (videos.isNotEmpty()) {
            showWebMode = false
        } else if (profileUrl.isNotBlank()) {
            delay(4500)
            if (latestVideos.isEmpty()) showWebMode = true
        }
    }

    val isTikTokProfile = remember(profileUrl) { DouyinProfileFetcher.isTikTokProfileUrl(profileUrl) }
    val tkUsername = remember(profileUrl) { DouyinProfileFetcher.extractTikTokUsername(profileUrl) ?: "" }
    val secUid = remember(profileUrl) { DouyinProfileFetcher.extractSecUid(profileUrl) }
    val targetWebUrl = remember(profileUrl, secUid, isTikTokProfile, tkUsername) {
        when {
            isTikTokProfile && tkUsername.isNotBlank() -> "https://www.tiktok.com/@$tkUsername"
            !secUid.isNullOrBlank() -> "https://www.douyin.com/user/$secUid"
            else -> profileUrl.ifBlank { "https://www.douyin.com/" }
        }
    }

    val interceptorJs = remember {
        """
        (function() {
          if (window.__vexelProfileHooked) return;
          window.__vexelProfileHooked = true;
          function report(txt) {
            try {
              if (!txt || !window.VexelProfileBridge) return;
              if (txt.indexOf('aweme_list') !== -1) {
                window.VexelProfileBridge.onAwemeJson(txt);
              } else if (txt.indexOf('itemList') !== -1) {
                window.VexelProfileBridge.onTikTokJson(txt);
              }
            } catch (e) {}
          }
          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function() {
              var args = arguments;
              return origFetch.apply(this, args).then(function(resp) {
                try {
                  var u = (resp && resp.url) ? resp.url : (args[0] ? String(args[0]) : '');
                  if (u.indexOf('aweme/post') !== -1 || u.indexOf('aweme/list') !== -1 || u.indexOf('api/post/item_list') !== -1) {
                    resp.clone().text().then(report).catch(function(){});
                  }
                } catch (e) {}
                return resp;
              });
            };
          }
          var origOpen = XMLHttpRequest.prototype.open;
          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.open = function(m, u) {
            this.__vxUrl = u || '';
            return origOpen.apply(this, arguments);
          };
          XMLHttpRequest.prototype.send = function() {
            this.addEventListener('load', function() {
              try {
                if (this.__vxUrl && (this.__vxUrl.indexOf('aweme/post') !== -1 || this.__vxUrl.indexOf('aweme/list') !== -1 || this.__vxUrl.indexOf('api/post/item_list') !== -1)) {
                  report(this.responseText);
                }
              } catch (e) {}
            });
            return origSend.apply(this, arguments);
          };
        })();
        """.trimIndent()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(palette.secondaryFill)
                    .bouncyClick(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Đóng", tint = palette.label, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = palette.label, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (videos.isNotEmpty()) "${videos.size} bài đăng, chạm vào video để tải" else "Đang quét danh sách video Douyin...",
                    color = palette.secondaryLabel,
                    fontSize = 11.5.sp
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (showWebMode) palette.accent else palette.secondaryFill)
                    .bouncyClick { showWebMode = !showWebMode }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(
                    if (showWebMode) "Lưới (${videos.size})" else "Đăng nhập xác minh",
                    color = if (showWebMode) palette.onAccent else palette.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (!isTikTokProfile) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFFF9F0A).copy(alpha = 0.14f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    "Lưu ý: Cần đăng nhập tài khoản douyin để có thể quét trang cá nhân",
                    color = Color(0xFFFF9F0A),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (videos.isNotEmpty() && !showWebMode) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selectMode) Color(0xFF0A84FF) else palette.secondaryFill)
                        .bouncyClick {
                            selectMode = !selectMode
                            if (!selectMode) selectedIds = emptySet()
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        if (selectMode) "Đang chọn (${selectedIds.size})" else "Chọn nhiều",
                        color = if (selectMode) Color.White else palette.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.secondaryFill)
                        .bouncyClick {
                            if (selectedIds.size == videos.size) {
                                selectedIds = emptySet()
                            } else {
                                selectMode = true
                                selectedIds = videos.map { it.awemeId }.toSet()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text(
                        if (selectedIds.size == videos.size && videos.isNotEmpty()) "Bỏ chọn hết" else "Chọn tất cả",
                        color = palette.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${videos.count { it.mediaType == "video" }} video, ${videos.count { it.mediaType != "video" }} ảnh",
                    color = palette.secondaryLabel,
                    fontSize = 11.sp
                )
            }
        }

        if (webProgress in 1..99 && videos.isEmpty()) {
            LinearProgressIndicator(
                progress = { webProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = Color(0xFF0A84FF),
                trackColor = Color.Transparent
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            // Keep full-size WebView behind the opaque grid so window.scrollTo() always triggers Douyin pagination!
            AndroidView(
                modifier = if (showWebMode) Modifier.fillMaxSize() else Modifier.fillMaxSize().alpha(0f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun onAwemeJson(json: String?) {
                                if (json.isNullOrBlank()) return
                                val parsed = DouyinProfileFetcher.ProfileResult()
                                val added = DouyinProfileFetcher.parseAwemeListJson(json, parsed)
                                if (added > 0) {
                                    Handler(Looper.getMainLooper()).post {
                                        val merged = (latestVideos + parsed.posts).distinctBy { it.awemeId }
                                        latestOnIntercept(parsed.authorName, merged)
                                    }
                                }
                            }

                            @JavascriptInterface
                            fun onTikTokJson(json: String?) {
                                if (json.isNullOrBlank()) return
                                val parsed = DouyinProfileFetcher.ProfileResult()
                                val added = DouyinProfileFetcher.parseTikTokItemListJson(json, parsed, tkUsername)
                                if (added > 0) {
                                    Handler(Looper.getMainLooper()).post {
                                        val merged = (latestVideos + parsed.posts).distinctBy { it.awemeId }
                                        latestOnIntercept(parsed.authorName, merged)
                                    }
                                }
                            }
                        }, "VexelProfileBridge")
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                webProgress = newProgress
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val u = request?.url?.toString() ?: return false
                                return !(u.startsWith("http://") || u.startsWith("https://"))
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                view?.evaluateJavascript(interceptorJs, null)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                CookieManager.getInstance().flush()
                                view?.evaluateJavascript(interceptorJs, null)
                                if (isTikTokProfile) {
                                    val tkDomJs = """
                                        (function(){
                                          try {
                                            var links = document.querySelectorAll('a[href*="/video/"]');
                                            if (!links || !links.length) return;
                                            var arr = [];
                                            var seen = {};
                                            for (var i = 0; i < links.length; i++) {
                                              var h = links[i].getAttribute('href') || '';
                                              var m = h.match(/\/video\/(\d+)/);
                                              if (!m || seen[m[1]]) continue;
                                              seen[m[1]] = true;
                                              var img = links[i].querySelector('img');
                                              var cover = img ? (img.getAttribute('src') || '') : '';
                                              var alt = img ? (img.getAttribute('alt') || '') : '';
                                              arr.push({id: m[1], desc: alt || ('TikTok_' + m[1]), video: {cover: cover, duration: 0}, author: {uniqueId: '${tkUsername}', nickname: ''}});
                                            }
                                            if (arr.length && window.VexelProfileBridge) {
                                              window.VexelProfileBridge.onTikTokJson(JSON.stringify({itemList: arr}));
                                            }
                                          } catch(e){}
                                        })();
                                    """.trimIndent()
                                    view?.evaluateJavascript(tkDomJs, null)
                                }
                            }
                        }
                        loadUrl(targetWebUrl)
                    }
                }
            )

            if (!showWebMode) {
                Box(modifier = Modifier.fillMaxSize().background(palette.canvas)) {
                    if (loading && videos.isEmpty()) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(9) {
                                Box(Modifier.aspectRatio(0.72f).clip(RoundedCornerShape(10.dp)).shimmerEffect(palette.isDark))
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            contentPadding = PaddingValues(top = 6.dp, bottom = if (selectedIds.isNotEmpty()) 90.dp else 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(videos, key = { it.awemeId }) { v ->
                                val isSelected = v.awemeId in selectedIds
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(0.72f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.secondaryFill)
                                        .then(if (isSelected) Modifier.border(2.5.dp, Color(0xFF0A84FF), RoundedCornerShape(10.dp)) else Modifier)
                                        .combinedClickable(
                                            onClick = {
                                                if (selectMode) {
                                                    selectedIds = if (isSelected) selectedIds - v.awemeId else selectedIds + v.awemeId
                                                } else {
                                                    onPickVideo(v)
                                                }
                                            },
                                            onLongClick = {
                                                selectMode = true
                                                selectedIds = if (isSelected) selectedIds - v.awemeId else selectedIds + v.awemeId
                                            }
                                        )
                                ) {
                                    if (!v.coverUrl.isNullOrEmpty()) {
                                        AsyncImage(
                                            model = v.coverUrl,
                                            contentDescription = v.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    // Top-left media type badge (LIVE / ẢNH / VIDEO + duration)
                                    val (badgeText, badgeBg, badgeFg) = when (v.mediaType) {
                                        "live_photo" -> Triple(
                                            if (v.imageCount > 1) "LIVE (${v.imageCount})" else "LIVE",
                                            Color(0xFF1A1600).copy(alpha = 0.82f),
                                            Color(0xFFFFD60A)
                                        )
                                        "photo" -> Triple(
                                            if (v.imageCount > 1) "ẢNH (${v.imageCount})" else "ẢNH",
                                            Color(0xFF0A84FF).copy(alpha = 0.88f),
                                            Color.White
                                        )
                                        else -> {
                                            val secs = (v.durationMs / 1000L).toInt()
                                            val durLabel = if (secs > 0) String.format(java.util.Locale.US, "▶ %d:%02d", secs / 60, secs % 60) else "▶ VIDEO"
                                            Triple(durLabel, Color.Black.copy(alpha = 0.68f), Color.White)
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(5.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(badgeBg)
                                            .padding(horizontal = 5.dp, vertical = 2.dp)
                                    ) {
                                        Text(badgeText, color = badgeFg, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }

                                    // Top-right selection circle when in select mode
                                    if (selectMode) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(5.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(if (isSelected) Color(0xFF0A84FF) else Color.Black.copy(alpha = 0.55f))
                                                .border(1.5.dp, Color.White, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(Color.Black.copy(alpha = 0.55f))
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    ) {
                                        Text(v.title ?: "Video", color = Color.White, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }

                            // Full-width "Tải thêm bài đăng" button at the bottom of the grid
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.secondaryFill)
                                        .bouncyClick {
                                            if (!isLoadingMore) {
                                                isLoadingMore = true
                                                scope.launch {
                                                    val scrollJs = """
                                                        (function(){
                                                          try {
                                                            var h = Math.max(document.body.scrollHeight, document.documentElement.scrollHeight);
                                                            window.scrollTo(0, h + 1500);
                                                            var sc = document.querySelector('[data-e2e="user-post-list"]') || document.querySelector('#douyin-right-container');
                                                            if (sc) sc.scrollTop = sc.scrollHeight + 1500;
                                                          } catch(e){}
                                                        })();
                                                    """.trimIndent()
                                                    repeat(3) {
                                                        webViewRef?.evaluateJavascript(scrollJs, null)
                                                        delay(700)
                                                    }
                                                    isLoadingMore = false
                                                }
                                            }
                                        }
                                        .padding(vertical = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isLoadingMore) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.label)
                                            Text("Đang tải thêm bài đăng...", color = palette.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    } else {
                                        Text("Tải thêm bài đăng", color = palette.label, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Bottom floating batch download bar when items are selected
                    if (selectedIds.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.accent)
                                .bouncyClick {
                                    val chosen = videos.filter { it.awemeId in selectedIds }
                                    if (chosen.isNotEmpty()) {
                                        selectedIds = emptySet()
                                        selectMode = false
                                        onDownloadBatch(chosen)
                                    }
                                }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Tải xuống ${selectedIds.size} mục đã chọn",
                                color = palette.onAccent,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

