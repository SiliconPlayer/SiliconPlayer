package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.platform.ToastHandler
import com.flopster101.siliconplayer.soundfont.SoundFontStore

// Shared core-option push table. Normalization mirrors Android AppNavigationCoreEffects;
// restart policy resolves from the engine (1 = RequiresPlaybackRestart).
private fun pushCoreRate(coreName: String, rateHz: Int) {
    runCatching { NativeBridge.setCoreOutputSampleRate(coreName, rateHz) }
}

private fun applyCoreOption(
    coreName: String,
    optionName: String,
    optionValue: String,
    policy: CoreOptionApplyPolicy,
    optionLabel: String?,
    toast: ToastHandler?,
    isPlaying: Boolean,
    hasCurrentTrack: Boolean,
    activeDecoderName: String?,
    silent: Boolean = false
) {
    runCatching { NativeBridge.setCoreOption(coreName, optionName, optionValue) }
    // Startup sweep only fills the stored map each open reads; no policy
    // probe or toast while the session has not played anything yet.
    if (silent) return
    val resolved = runCatching {
        if (NativeBridge.getCoreOptionApplyPolicy(coreName, optionName) == 1) {
            CoreOptionApplyPolicy.RequiresPlaybackRestart
        } else {
            CoreOptionApplyPolicy.Live
        }
    }.getOrDefault(policy)
    if (resolved != CoreOptionApplyPolicy.RequiresPlaybackRestart) return
    if (!isPlaying || !hasCurrentTrack) return
    if (!activeDecoderName.equals(coreName, ignoreCase = true)) return
    runCatching { toast?.showToast("${optionLabel ?: "This option"} will apply after restarting playback") }
}

internal fun pushCorePrefToNative(
    prefs: AppPreferences,
    key: String,
    toast: ToastHandler?,
    isPlaying: Boolean,
    hasCurrentTrack: Boolean,
    activeDecoderName: String?,
    silent: Boolean = false
) {
    if (key == AppPreferenceKeys.UNKNOWN_TRACK_DURATION_SECONDS) {
        val v = prefs.getInt(key, 0).coerceIn(1, 86400).toString()
        val targets = runCatching {
            org.json.JSONArray(SiliconCoreBridge.corePrefsUnknownDurationTargets())
        }.getOrNull() ?: return
        for (i in 0 until targets.length()) {
            val target = targets.optJSONObject(i) ?: continue
            applyCoreOption(
                coreName = target.optString("core", ""),
                optionName = target.optString("option", ""),
                optionValue = v,
                policy = CoreOptionApplyPolicy.Live,
                optionLabel = "Unknown track duration",
                toast = toast,
                isPlaying = isPlaying,
                hasCurrentTrack = hasCurrentTrack,
                activeDecoderName = activeDecoderName,
                silent = silent
            )
        }
        return
    }
    val value = prefValueJsonFor(prefs, key)
    val extra = if (key == CorePreferenceKeys.FLUIDSYNTH_SOUNDFONTS) SoundFontStore.activePathsValue(prefs) else ""
    val plan = runCatching {
        org.json.JSONObject(SiliconCoreBridge.corePrefsPlanPush(key, value, extra))
    }.getOrNull() ?: return
    when (plan.optString("kind", "none")) {
        "rate" -> pushCoreRate(plan.optString("core", ""), plan.optInt("rate", 0))
        "option" -> applyCoreOption(
            coreName = plan.optString("core", ""),
            optionName = plan.optString("option", ""),
            optionValue = plan.optString("value", ""),
            policy = if (plan.optString("policy", "live") == "restart") {
                CoreOptionApplyPolicy.RequiresPlaybackRestart
            } else {
                CoreOptionApplyPolicy.Live
            },
            optionLabel = plan.optString("label", "").ifEmpty { null },
            toast = toast,
            isPlaying = isPlaying,
            hasCurrentTrack = hasCurrentTrack,
            activeDecoderName = activeDecoderName,
            silent = silent
        )
    }
}

/**
 * Read the stored pref as JSON using the type declared by the Rust value
 * spec, so the applier receives the exact typed value the Kotlin getters used
 * to read.
 */
private fun prefValueJsonFor(prefs: AppPreferences, key: String): String {
    val spec = runCatching {
        org.json.JSONObject(SiliconCoreBridge.corePrefsValueSpec(key))
    }.getOrNull()
    if (spec == null || spec == org.json.JSONObject.NULL) return "null"
    return when (spec.optString("t", "")) {
        "b" -> {
            val default = spec.optBoolean("default", false)
            prefs.getBoolean(key, default).toString()
        }
        "i" -> {
            val default = spec.optInt("default", 0)
            prefs.getInt(key, default).toString()
        }
        "s" -> {
            val default = spec.optString("default", "")
            org.json.JSONObject.quote(prefs.getString(key, default) ?: "")
        }
        else -> "null"
    }
}

internal fun pushStoredCorePreferencesToNative(prefs: AppPreferences) {
    prefs.allKeys().forEach { key ->
        runCatching {
            pushCorePrefToNative(
                prefs = prefs,
                key = key,
                toast = null,
                isPlaying = false,
                hasCurrentTrack = false,
                activeDecoderName = null,
                silent = true
            )
        }
    }
}
