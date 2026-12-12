package com.douyin.downloader.compose

import android.content.Context

data class AppExtraPrefs(
    val defaultQuality: Int = 0,          // 0=Luôn hỏi, 1=Chất lượng cao nhất, 2=1080p, 3=720p
    val defaultLiveFormat: Int = 0,       // 0=Vivo (v2200), 1=Xiaomi (MotionPhoto)
    val defaultLiveDuration: Int = 5,
    val losslessCut: Boolean = true,
    val autoPaste: Boolean = true,
    val silentShare: Boolean = true,
    val geminiApiKey: String = "",
    val outputDir: String = "DCIM/Vexel",
    val outputTreeUri: String = "",
    val glassGradColorA: Int = -16715030, // 0xFF00F2EA
    val glassGradColorB: Int = -65456,    // 0xFFFF0050
    val glassGradIntensity: Int = 55
) {
    fun qualityLabel(): String = when (defaultQuality) {
        1 -> "Chất lượng cao nhất"
        2 -> "1080p"
        3 -> "720p"
        else -> "Luôn hỏi"
    }

    fun liveFormatLabel(): String =
        if (defaultLiveFormat == 1) "Xiaomi (MotionPhoto)" else "Vivo (v2200)"

    companion object {
        private const val PREF = "vexel_v15_extra_prefs"
        private fun p(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        fun load(ctx: Context): AppExtraPrefs {
            val sp = p(ctx)
            return AppExtraPrefs(
                defaultQuality = sp.getInt("default_quality", 0),
                defaultLiveFormat = sp.getInt("default_live_format", 0),
                defaultLiveDuration = sp.getInt("default_live_duration", 5),
                losslessCut = sp.getBoolean("lossless_cut", true),
                autoPaste = sp.getBoolean("auto_paste", true),
                silentShare = sp.getBoolean("silent_share", true),
                geminiApiKey = sp.getString("gemini_api_key", "") ?: "",
                outputDir = sp.getString("output_dir", "DCIM/Vexel") ?: "DCIM/Vexel",
                outputTreeUri = sp.getString("output_tree_uri", "") ?: "",
                glassGradColorA = sp.getInt("glass_grad_a", -16715030),
                glassGradColorB = sp.getInt("glass_grad_b", -65456),
                glassGradIntensity = sp.getInt("glass_grad_intensity", 55)
            )
        }

        fun save(ctx: Context, v: AppExtraPrefs) {
            p(ctx).edit()
                .putInt("default_quality", v.defaultQuality)
                .putInt("default_live_format", v.defaultLiveFormat)
                .putInt("default_live_duration", v.defaultLiveDuration)
                .putBoolean("lossless_cut", v.losslessCut)
                .putBoolean("auto_paste", v.autoPaste)
                .putBoolean("silent_share", v.silentShare)
                .putString("gemini_api_key", v.geminiApiKey)
                .putString("output_dir", v.outputDir)
                .putString("output_tree_uri", v.outputTreeUri)
                .putInt("glass_grad_a", v.glassGradColorA)
                .putInt("glass_grad_b", v.glassGradColorB)
                .putInt("glass_grad_intensity", v.glassGradIntensity)
                .apply()
        }
    }
}
