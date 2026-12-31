package app.boostz.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DeviceKind { SPEAKER, WIRED, USB, BLUETOOTH }

@Immutable
data class OutputDevice(val kind: DeviceKind, val name: String, val type: Int) {
    val key: String get() = "${kind.name}:$name"
    val isHeadphones: Boolean get() = kind != DeviceKind.SPEAKER
}

/** Suit la sortie audio active (haut-parleur, filaire, USB, Bluetooth). */
object Devices {
    private val _current = MutableStateFlow(OutputDevice(DeviceKind.SPEAKER, "", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
    val current: StateFlow<OutputDevice> = _current.asStateFlow()

    private var started = false

    fun start(context: Context, onChange: (OutputDevice) -> Unit) {
        if (started) return
        val am = context.applicationContext.getSystemService(AudioManager::class.java) ?: return
        started = true
        fun refresh() {
            val next = detect(am)
            if (next != _current.value) {
                _current.value = next
                onChange(next)
            }
        }
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
        }, Handler(Looper.getMainLooper()))
        _current.value = detect(am)
    }

    private fun detect(am: AudioManager): OutputDevice {
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        // Ordre de priorité habituel du routage Android.
        val order = listOf(
            DeviceKind.BLUETOOTH to intArrayOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER),
            DeviceKind.USB to intArrayOf(AudioDeviceInfo.TYPE_USB_HEADSET),
            DeviceKind.WIRED to intArrayOf(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
        )
        for ((kind, types) in order) {
            val d = outputs.firstOrNull { it.type in types } ?: continue
            return OutputDevice(kind, d.productName?.toString().orEmpty().take(40), d.type)
        }
        return OutputDevice(DeviceKind.SPEAKER, "", AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
    }

    private const val TYPE_BLE_HEADSET = 26 // AudioDeviceInfo, API 31
    private const val TYPE_BLE_SPEAKER = 27
}
