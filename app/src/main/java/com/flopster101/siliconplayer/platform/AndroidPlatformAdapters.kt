package com.flopster101.siliconplayer.platform

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.flopster101.siliconplayer.AppPreferenceKeys
import java.io.IOException

class AndroidAppPreferences(val corePreferences: CorePreferences) : AppPreferences by corePreferences

class AndroidPreferencesProvider(private val context: Context) : PreferencesProvider {
    override fun getPreferences(name: String): AppPreferences {
        return AndroidAppPreferences(context.corePreferences(name, Context.MODE_PRIVATE))
    }
}

class AndroidLicenseAssetReader(private val context: Context) : LicenseAssetReader {
    override fun read(assetPath: String): String? {
        return try {
            context.assets.open(assetPath).bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            null
        }
    }
}

class AndroidAudioRouteManager(private val context: Context) : AudioRouteManager {
    override fun openAudioOutputSwitcher() {
        openAudioOutputSwitcher(context)
    }

    override fun formatUsbAudioName(rawName: String): String {
        return formatUsbAudioPillName(context, rawName)
    }
}

internal fun resolveCurrentAudioOutputRoute(context: Context): AudioOutputRouteInfo {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ?: return AudioOutputRouteInfo(AudioOutputRouteType.Speaker, "Speaker")

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val bluetoothDevice = devices.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_HEADSET) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && device.type == AudioDeviceInfo.TYPE_BLE_BROADCAST) ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && device.type == AudioDeviceInfo.TYPE_HEARING_AID)
        }
        if (bluetoothDevice != null) {
            val name = bluetoothDevice.productName?.toString()?.trim()
            val displayName = if (!name.isNullOrBlank()) name else "Bluetooth"
            return AudioOutputRouteInfo(AudioOutputRouteType.Bluetooth, displayName)
        }

        val usbDevice = devices.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (usbDevice != null) {
            val rawName = usbDevice.productName?.toString()?.trim()
            val name = rawName
                ?.removePrefix("USB-Audio - ")
                ?.removePrefix("USB-Audio-")
                ?.removePrefix("USB Audio - ")
                ?.trim()
            val displayName = if (!name.isNullOrBlank()) name else "USB Audio"
            return AudioOutputRouteInfo(AudioOutputRouteType.Usb, displayName)
        }

        val wiredDevice = devices.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
            device.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
            device.type == AudioDeviceInfo.TYPE_AUX_LINE ||
            device.type == AudioDeviceInfo.TYPE_HDMI ||
            device.type == AudioDeviceInfo.TYPE_HDMI_ARC
        }
        if (wiredDevice != null) {
            return AudioOutputRouteInfo(AudioOutputRouteType.Headphones, "Wired Headset")
        }

        return AudioOutputRouteInfo(AudioOutputRouteType.Speaker, "Speaker")
    } else {
        @Suppress("DEPRECATION")
        return when {
            audioManager.isBluetoothA2dpOn || audioManager.isBluetoothScoOn ->
                AudioOutputRouteInfo(AudioOutputRouteType.Bluetooth, "Bluetooth")
            audioManager.isWiredHeadsetOn ->
                AudioOutputRouteInfo(AudioOutputRouteType.Headphones, "Wired Headset")
            else ->
                AudioOutputRouteInfo(AudioOutputRouteType.Speaker, "Speaker")
        }
    }
}

internal fun openAudioOutputSwitcher(context: Context) {
    runCatching {
        val panelIntent = Intent("com.android.settings.panel.action.MEDIA_OUTPUT").apply {
            putExtra("com.android.settings.panel.extra.PACKAGE_NAME", context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(panelIntent)
    }.onFailure {
        runCatching {
            val btIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(btIntent)
        }.onFailure {
            runCatching {
                val soundIntent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(soundIntent)
            }
        }
    }
}

private fun isGenericUsbAudioProductName(name: String?): Boolean {
    if (name.isNullOrBlank()) return true
    val lower = name.trim().lowercase()
    val genericExact = setOf(
        "usb audio",
        "usb-audio",
        "usb audio device",
        "usb-audio device",
        "usb composite device",
        "usb advanced audio device",
        "usb dac",
        "usb audio dac",
        "usb sound device",
        "usb pnp sound device",
        "generic usb audio",
        "audio device",
        "composite device",
        "android audio",
        "android usb audio"
    )
    if (lower in genericExact) return true
    if (lower.startsWith("linux") && (lower.contains("gadget") || lower.contains("uac") || lower.contains("audio"))) return true
    if (lower.contains("uac1_gadget") || lower.contains("uac2_gadget")) return true
    return false
}

private fun getUsbAudioProtocolVersion(device: UsbDevice): String {
    for (i in 0 until device.interfaceCount) {
        val iface = device.getInterface(i)
        if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
            if (iface.interfaceProtocol >= 0x20) {
                return if (iface.interfaceProtocol == 0x30) "USB Audio 3.0" else "USB Audio 2.0"
            }
        }
    }
    return "USB Audio 1.0"
}

private fun formatUsbAudioPillName(context: Context, rawName: String): String {
    if (!isGenericUsbAudioProductName(rawName)) {
        return rawName
    }

    val rawUsb = com.flopster101.siliconplayer.usb.UacDriverCoordinator.findUsbAudioDevice(context)
    val uacVersion = if (rawUsb != null) {
        getUsbAudioProtocolVersion(rawUsb)
    } else {
        "USB Audio 1.0"
    }

    val manufacturer = rawUsb?.manufacturerName?.trim()?.takeIf {
        it.isNotBlank() &&
        !it.equals("Linux Foundation", ignoreCase = true) &&
        !it.equals("Linux", ignoreCase = true) &&
        !it.equals("Android", ignoreCase = true) &&
        !it.equals("Generic", ignoreCase = true)
    }

    return if (manufacturer != null) {
        "$manufacturer $uacVersion"
    } else {
        uacVersion
    }
}
