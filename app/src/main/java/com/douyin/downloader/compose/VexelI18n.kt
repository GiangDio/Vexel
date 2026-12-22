package com.douyin.downloader.compose

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

enum class VexelLang(val code: String, val nativeLabel: String) {
    SYSTEM("system", "Theo ngôn ngữ máy"),
    VI("vi", "Tiếng Việt"),
    EN("en", "English"),
    ZH("zh", "简体中文"),
    JA("ja", "日本語"),
    KO("ko", "한국어"),
    ES("es", "Español"),
    RU("ru", "Русский");

    companion object {
        fun fromCode(code: String?): VexelLang {
            val clean = code?.trim()?.lowercase(Locale.US).orEmpty()
            return entries.firstOrNull { it.code == clean } ?: SYSTEM
        }
    }
}

val LocalVexelLang = compositionLocalOf { VexelLang.VI }

object VexelI18n {
    private const val PREF_NAME = "vexel_i18n"
    private const val KEY_LANG = "app_lang"

    private data class LangPack(
        val exact: Map<String, String>,
        val patterns: List<Pair<Pattern, String>>
    )

    @Volatile
    private var appContext: Context? = null
    private val cache = ConcurrentHashMap<VexelLang, LangPack>()

    private val _selectedPref = MutableStateFlow(VexelLang.SYSTEM)
    val selectedPref: StateFlow<VexelLang> = _selectedPref.asStateFlow()

    private val _activeLang = MutableStateFlow(VexelLang.VI)
    val activeLang: StateFlow<VexelLang> = _activeLang.asStateFlow()

    fun init(ctx: Context) {
        val app = ctx.applicationContext
        appContext = app
        val saved = app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANG, VexelLang.SYSTEM.code)
        val pref = VexelLang.fromCode(saved)
        _selectedPref.value = pref
        val resolved = resolveLanguage(pref, app.resources.configuration)
        _activeLang.value = resolved
        if (resolved != VexelLang.VI) {
            loadPack(app, resolved)
        }
    }

    fun onConfigurationChanged(ctx: Context, newConfig: Configuration?) {
        val app = ctx.applicationContext
        appContext = app
        val pref = _selectedPref.value
        val resolved = resolveLanguage(pref, newConfig ?: app.resources.configuration)
        if (resolved != _activeLang.value) {
            if (resolved != VexelLang.VI) {
                loadPack(app, resolved)
            }
            _activeLang.value = resolved
        }
    }

    fun setLanguage(ctx: Context, lang: VexelLang) {
        val app = ctx.applicationContext
        appContext = app
        app.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANG, lang.code)
            .apply()
        _selectedPref.value = lang
        val resolved = resolveLanguage(lang, app.resources.configuration)
        if (resolved != VexelLang.VI) {
            loadPack(app, resolved)
        }
        _activeLang.value = resolved
    }

    private fun resolveLanguage(pref: VexelLang, config: Configuration?): VexelLang {
        if (pref != VexelLang.SYSTEM) return pref
        val sysLocale = try {
            config?.locales?.get(0) ?: Locale.getDefault()
        } catch (_: Throwable) {
            Locale.getDefault()
        }
        return when (sysLocale.language.lowercase(Locale.US)) {
            "vi" -> VexelLang.VI
            "en" -> VexelLang.EN
            "zh" -> VexelLang.ZH
            "ja" -> VexelLang.JA
            "ko" -> VexelLang.KO
            "es" -> VexelLang.ES
            "ru" -> VexelLang.RU
            else -> VexelLang.EN // International fallback
        }
    }

    private fun loadPack(ctx: Context, lang: VexelLang): LangPack? {
        cache[lang]?.let { return it }
        if (lang == VexelLang.VI || lang == VexelLang.SYSTEM) return null
        return try {
            val raw = ctx.assets.open("i18n/${lang.code}.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(raw)
            val exactObj = root.optJSONObject("exact")
            val exactMap = HashMap<String, String>(exactObj?.length() ?: 64)
            if (exactObj != null) {
                val keys = exactObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = exactObj.optString(k, "")
                    if (v.isNotEmpty()) exactMap[k] = v
                }
            }
            val patArr = root.optJSONArray("patterns")
            val patList = ArrayList<Pair<Pattern, String>>(patArr?.length() ?: 16)
            if (patArr != null) {
                for (i in 0 until patArr.length()) {
                    val pair = patArr.optJSONArray(i) ?: continue
                    if (pair.length() < 2) continue
                    val regexStr = pair.optString(0, "")
                    val repl = pair.optString(1, "")
                    if (regexStr.isNotEmpty()) {
                        runCatching {
                            patList.add(Pattern.compile(regexStr, Pattern.DOTALL) to repl)
                        }
                    }
                }
            }
            val pack = LangPack(exactMap, patList)
            cache[lang] = pack
            pack
        } catch (_: Throwable) {
            null
        }
    }

    fun tr(text: String, langOverride: VexelLang? = null): String {
        if (text.isEmpty()) return text
        val lang = langOverride ?: _activeLang.value
        if (lang == VexelLang.VI || lang == VexelLang.SYSTEM) return text
        val ctx = appContext ?: return text
        val pack = cache[lang] ?: loadPack(ctx, lang) ?: return text

        // 1. Exact O(1) dictionary lookup
        pack.exact[text]?.let { return it }
        val trimmed = text.trim()
        if (trimmed != text) {
            pack.exact[trimmed]?.let { return text.replace(trimmed, it) }
        }

        // 2. Dynamic pattern lookup (preserves numbers, ports, mode titles, file counts)
        for ((pat, repl) in pack.patterns) {
            val m = pat.matcher(text)
            if (m.matches()) {
                return try {
                    m.replaceFirst(repl)
                } catch (_: Throwable) {
                    text
                }
            }
        }

        // 3. Multi-line fallback: translate line by line if any line matches
        if (text.contains('\n')) {
            var changed = false
            val lines = text.split('\n').map { line ->
                val tLine = pack.exact[line] ?: pack.exact[line.trim()]?.let { line.replace(line.trim(), it) }
                if (tLine != null) {
                    changed = true
                    tLine
                } else {
                    line
                }
            }
            if (changed) return lines.joinToString("\n")
        }

        return text
    }

    fun displayLabel(pref: VexelLang): String {
        return if (pref == VexelLang.SYSTEM) tr("Theo ngôn ngữ máy") else pref.nativeLabel
    }
}

@Composable
fun VexelText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current
) {
    val lang = LocalVexelLang.current
    val translated = if (lang == VexelLang.VI) text else VexelI18n.tr(text, lang)
    androidx.compose.material3.Text(
        text = translated,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style
    )
}

@Composable
fun VexelText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current
) {
    androidx.compose.material3.Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style
    )
}
