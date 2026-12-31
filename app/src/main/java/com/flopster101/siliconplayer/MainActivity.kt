package com.flopster101.siliconplayer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.flopster101.siliconplayer.platform.corePreferences
import com.flopster101.siliconplayer.ui.xml.shell.MainXmlShellHost
import com.flopster101.siliconplayer.ui.xml.theme.SiliconXmlThemeManager
import java.io.File

class MainActivity : AppCompatActivity() {
    private var initialFileToOpen: File? = null
    private var xmlShellHost: MainXmlShellHost? = null
    private val xmlAudioExportBinaryPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> xmlShellHost?.onXmlAudioExportBinaryPicked(uri) }
    private val xmlAudioExportDestinationPicker = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri -> xmlShellHost?.onXmlAudioExportDestinationPicked(uri) }

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        delegate.localNightMode = when (ThemeMode.fromStorage(prefs.getString(AppPreferenceKeys.THEME_MODE, null))) {
            ThemeMode.Auto -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bootPrefs = corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
        val bootUseMonet = supportsMonetTheming() && bootPrefs.getBoolean(
            AppPreferenceKeys.THEME_USE_MONET,
            defaultUseMonetForCurrentApi()
        )
        val bootAmoled = bootPrefs.getBoolean("theme_amoled_dark", false)
        SiliconXmlThemeManager.applyThemeOverlays(
            activity = this,
            useMonet = bootUseMonet,
            amoledDark = bootAmoled
        )
        SiliconXmlThemeManager.applySystemBars(this)
        SiliconXmlThemeManager.persistResolvedPaletteForExport(this)
        // Warm the process-cached GPU capability probes off the main thread
        // so the first visualization switch never enumerates devices on it.
        Thread {
            supportsVulkanRendering()
            com.flopster101.siliconplayer.ui.visualization.gl.GpuDeviceDetector.isXclipse()
        }.also { it.isDaemon = true; it.start() }
        NativeBridge.installContext(applicationContext)
        runCatching {
            com.flopster101.siliconplayer.SiliconCoreBridge.healthCheck()
        }.onFailure { t ->
            android.util.Log.e("SiliconCore", "Rust core health check failed", t)
        }
        NetworkCredentialStore.preferencesProvider = {
            com.flopster101.siliconplayer.platform.AndroidPreferencesProvider(applicationContext)
                .getPreferences(AppPreferenceKeys.PREFS_NAME)
        }
        NetworkCredentialStore.configDirProvider = { applicationContext.filesDir }
        DomainStoreDirs.configDir = applicationContext.filesDir
        com.flopster101.siliconplayer.settings.porting.PortingVersionProvider.appVersion = BuildConfig.VERSION_NAME
        com.flopster101.siliconplayer.settings.porting.PortingPlatformInfo.runningPlatform =
            com.flopster101.siliconplayer.settings.porting.PortingPlatformFamily.Android
        pushStoredCoreOptionsToNative(
            com.flopster101.siliconplayer.platform.AndroidPreferencesProvider(applicationContext)
                .getPreferences(AppPreferenceKeys.PREFS_NAME)
        )
        applyRemoteSourceCachePolicyOnLaunch(this, cacheDir)
        applyStreamingSourceCachePolicyOnLaunch(this, cacheDir)
        applyArchiveMountCachePolicyOnLaunch(this, cacheDir)
        resolveInitialFileToOpen(this, intent)?.let { file ->
            initialFileToOpen = file
        }
        xmlShellHost = MainXmlShellHost(this).also { host ->
            host.attach(savedInstanceState)
            if (savedInstanceState == null) initialFileToOpen?.let(host::openExternalFile)
        }
    }

    fun launchXmlAudioExportBinaryPicker() {
        xmlAudioExportBinaryPicker.launch(arrayOf("*/*"))
    }

    fun launchXmlAudioExportDestinationPicker(suggestedName: String) {
        xmlAudioExportDestinationPicker.launch(suggestedName)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (xmlShellHost?.handleKeyEvent(event) == true) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        xmlShellHost?.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        xmlShellHost?.onDestroy()
        xmlShellHost = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveInitialFileToOpen(this, intent)?.let { file ->
            initialFileToOpen = file
            xmlShellHost?.openExternalFile(file)
        }
    }

    override fun onStart() {
        super.onStart()
        NativeBridge.setBackgroundPlaybackMode(false)
    }

    override fun onStop() {
        NativeBridge.setBackgroundPlaybackMode(true)
        com.flopster101.siliconplayer.platform.RustAppPreferences.flushPendingWrites()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        xmlShellHost?.onConfigurationChanged()
    }

    override fun onPause() {
        xmlShellHost?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        xmlShellHost?.onResume()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        xmlShellHost?.onRequestPermissionsResult(requestCode)
    }

    external fun getStringFromJNI(): String
    external fun startEngine()
    external fun stopEngine()
    external fun isEnginePlaying(): Boolean
    external fun loadAudio(path: String)
    external fun getSupportedExtensions(): Array<String>
    external fun getDuration(): Double
    external fun getPosition(): Double
    external fun consumeNaturalEndEvent(): Boolean
    external fun seekTo(seconds: Double)
    external fun isSeekInProgress(): Boolean
    external fun setLooping(enabled: Boolean)
    external fun setRepeatMode(mode: Int)
    external fun getTrackTitle(): String
    external fun getTrackArtist(): String
    external fun getTrackSampleRate(): Int
    external fun hasNativeSampleRate(): Boolean
    external fun getTrackChannelCount(): Int
    external fun getTrackBitDepth(): Int
    external fun getTrackBitDepthLabel(): String
    external fun getRepeatModeCapabilities(): Int
    external fun getPlaybackCapabilities(): Int
    external fun getTimelineMode(): Int
    external fun getCoreCapabilities(coreName: String): Int
    external fun getCoreRepeatModeCapabilities(coreName: String): Int
    external fun getCoreTimelineMode(coreName: String): Int
    external fun getCoreOptionApplyPolicy(coreName: String, optionName: String): Int
    external fun getCoreFixedSampleRateHz(coreName: String): Int
    external fun setCoreOutputSampleRate(coreName: String, sampleRateHz: Int)
    external fun setCoreOption(coreName: String, optionName: String, optionValue: String)
    external fun setAudioPipelineConfig(
        backendPreference: Int,
        performanceMode: Int,
        bufferPreset: Int,
        resamplerPreference: Int,
        allowFallback: Boolean
    )


    companion object {
        init {
            System.loadLibrary("siliconplayer")
        }
    }
}
